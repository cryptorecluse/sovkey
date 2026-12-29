param(
    [switch]$Install,
    [switch]$Clean,
    [switch]$Debug,
    [switch]$Aab,
    [switch]$GenerateKeystore
)

$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
Add-Type -AssemblyName System.IO.Compression.FileSystem

$ProjectDir = if ($PSScriptRoot) { $PSScriptRoot } else { (Get-Location).Path }
$ParentDir  = Split-Path -Parent $ProjectDir
$ToolsRoot  = Join-Path $ParentDir "android-tools"
$JdkRoot    = Join-Path $ToolsRoot "jdk-17"
$GradleRoot = Join-Path $ToolsRoot "gradle-8.11.1"
$GradleHome = Join-Path $ToolsRoot "gradle-home"
$SdkRoot    = Join-Path $ToolsRoot "android-sdk"
$TempDir    = Join-Path $ToolsRoot "downloads"

New-Item -ItemType Directory -Force -Path $ToolsRoot, $SdkRoot, $TempDir, $GradleHome | Out-Null

function Get-FileFast([string]$Url, [string]$Dest) {
    if (Test-Path $Dest) { return }
    Write-Host "Downloading: $Url" -ForegroundColor Cyan
    $ProgressPreference = "SilentlyContinue"
    Invoke-WebRequest -UseBasicParsing -Uri $Url -OutFile $Dest
}

function Expand-ZipFast([string]$ZipFile, [string]$DestDir) {
    if (Test-Path $DestDir) { Remove-Item -Recurse -Force $DestDir }
    New-Item -ItemType Directory -Force -Path $DestDir | Out-Null
    [System.IO.Compression.ZipFile]::ExtractToDirectory($ZipFile, $DestDir)
}

# 1. Portable OpenJDK 17 (Adoptium Temurin)
$JavaExe = Get-ChildItem -Path $JdkRoot -Filter "java.exe" -Recurse -ErrorAction SilentlyContinue | Where-Object { $_.Directory.Name -eq "bin" } | Select-Object -First 1
if (-not $JavaExe) {
    $JdkZip = Join-Path $TempDir "temurin-jdk17.zip"
    Get-FileFast -Url "https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse?project=jdk" -Dest $JdkZip
    Write-Host "Extracting OpenJDK 17..." -ForegroundColor Cyan
    Expand-ZipFast -ZipFile $JdkZip -DestDir $JdkRoot
    $JavaExe = Get-ChildItem -Path $JdkRoot -Filter "java.exe" -Recurse | Where-Object { $_.Directory.Name -eq "bin" } | Select-Object -First 1
}
if (-not $JavaExe) { throw "Failed to locate java.exe inside $JdkRoot" }
$JavaHome = Split-Path -Parent $JavaExe.DirectoryName
$env:JAVA_HOME = $JavaHome
Write-Host "[OK] JDK 17: $JavaHome" -ForegroundColor Green

# Optional: Generate permanent Release Keystore for public GitHub / Play Store releases
if ($GenerateKeystore) {
    $KeytoolExe = Join-Path $JavaHome "bin\keytool.exe"
    $KeystorePath = Join-Path $ParentDir "sovkey-release.keystore"
    $PropsPath = Join-Path $ProjectDir "keystore.properties"
    if (Test-Path $KeystorePath) {
        Write-Host "[INFO] Release keystore already exists: $KeystorePath" -ForegroundColor Yellow
    } else {
        $secPass = Read-Host "Enter new Release Keystore password (min 8 chars)" -AsSecureString
        $plainPass = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secPass)).Trim()
        if ($plainPass.Length -lt 8) { throw "Keystore password must be at least 8 characters." }
        & $KeytoolExe -genkeypair -v -keystore $KeystorePath -storetype PKCS12 -alias sovkey -keyalg RSA -keysize 4096 -validity 10000 -storepass $plainPass -keypass $plainPass -dname "CN=SovKey, O=SovKey, C=US"
        if ($LASTEXITCODE -ne 0) { throw "keytool failed with exit code $LASTEXITCODE" }
        $escStore = $KeystorePath.Replace("\", "\\")
        $propsBody = "storeFile=$escStore`r`nstorePassword=$plainPass`r`nkeyAlias=sovkey`r`nkeyPassword=$plainPass`r`n"
        [System.IO.File]::WriteAllText($PropsPath, $propsBody, (New-Object System.Text.UTF8Encoding($false)))
        Write-Host "[OK] Release keystore created: $KeystorePath" -ForegroundColor Green
        Write-Host "[OK] Wrote $PropsPath (excluded from git by .gitignore)" -ForegroundColor Green
        Write-Host "[WARN] Back up $KeystorePath safely! Never commit it to GitHub." -ForegroundColor Yellow
    }
    return
}

# 2. Portable Gradle 8.11.1
$GradleBat = Get-ChildItem -Path $GradleRoot -Filter "gradle.bat" -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $GradleBat) {
    $GradleZip = Join-Path $TempDir "gradle-8.11.1-bin.zip"
    Get-FileFast -Url "https://services.gradle.org/distributions/gradle-8.11.1-bin.zip" -Dest $GradleZip
    Write-Host "Extracting Gradle 8.11.1..." -ForegroundColor Cyan
    Expand-ZipFast -ZipFile $GradleZip -DestDir $GradleRoot
    $GradleBat = Get-ChildItem -Path $GradleRoot -Filter "gradle.bat" -Recurse | Select-Object -First 1
}
if (-not $GradleBat) { throw "Failed to locate gradle.bat inside $GradleRoot" }
$env:GRADLE_USER_HOME = $GradleHome
Write-Host "[OK] Gradle: $($GradleBat.FullName)" -ForegroundColor Green

# 3. Android Command-Line Tools
$CmdLatestDir = Join-Path $SdkRoot "cmdline-tools\latest"
$SdkManager = Join-Path $CmdLatestDir "bin\sdkmanager.bat"
if (-not (Test-Path $SdkManager)) {
    $CmdZip = Join-Path $TempDir "cmdline-tools-win.zip"
    Get-FileFast -Url "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip" -Dest $CmdZip
    Write-Host "Extracting Android Command-Line Tools..." -ForegroundColor Cyan
    $ExtractTmp = Join-Path $TempDir "cmd-extract"
    Expand-ZipFast -ZipFile $CmdZip -DestDir $ExtractTmp
    New-Item -ItemType Directory -Force -Path (Join-Path $SdkRoot "cmdline-tools") | Out-Null
    if (Test-Path $CmdLatestDir) { Remove-Item -Recurse -Force $CmdLatestDir }
    Move-Item -Path (Join-Path $ExtractTmp "cmdline-tools") -Destination $CmdLatestDir
    Remove-Item -Recurse -Force $ExtractTmp
}
if (-not (Test-Path $SdkManager)) { throw "Failed to set up sdkmanager.bat at $SdkManager" }

$env:ANDROID_HOME = $SdkRoot
$env:ANDROID_SDK_ROOT = $SdkRoot
$env:PATH = "$JavaHome\bin;$SdkRoot\platform-tools;$CmdLatestDir\bin;$env:PATH"

# 4. Install Android 16 (API 36) SDK, Build-Tools 35.0.0 & Platform-Tools (ADB)
$Platform36 = Join-Path $SdkRoot "platforms\android-36\android.jar"
$BuildTools36 = Join-Path $SdkRoot "build-tools\36.0.0"
$AdbExe = Join-Path $SdkRoot "platform-tools\adb.exe"

if (-not (Test-Path $Platform36) -or -not (Test-Path $BuildTools36) -or -not (Test-Path $AdbExe)) {
    Write-Host "Accepting Android SDK licenses and installing Android 16 (API 36) SDK..." -ForegroundColor Cyan
    $yesLines = ("y`n" * 30)
    $yesLines | & $SdkManager "--sdk_root=$SdkRoot" "--licenses" | Out-Null
    $yesLines | & $SdkManager "--sdk_root=$SdkRoot" "platform-tools" "platforms;android-36" "build-tools;36.0.0"
    if ($LASTEXITCODE -ne 0) { throw "sdkmanager failed with exit code $LASTEXITCODE" }
}
Write-Host "[OK] Android 16 SDK ready: $SdkRoot" -ForegroundColor Green

# 5. Write local.properties
$EscapedSdk = $SdkRoot.Replace("\", "\\")
[System.IO.File]::WriteAllText((Join-Path $ProjectDir "local.properties"), "sdk.dir=$EscapedSdk`r`n", (New-Object System.Text.UTF8Encoding($false)))

$KeyPropsPath = Join-Path $ProjectDir "keystore.properties"
if (Test-Path $KeyPropsPath) {
    Write-Host "[OK] Signing mode: Release Keystore ($KeyPropsPath)" -ForegroundColor Green
} else {
    Write-Host "[INFO] Signing mode: Local dev key (run with -GenerateKeystore to create permanent Release Keystore)" -ForegroundColor Yellow
}

# 6. Build APK or Google Play AAB via Gradle
Push-Location $ProjectDir
try {
    $BuildTask = if ($Aab) { "bundleRelease" } elseif ($Debug) { "assembleDebug" } else { "assembleRelease" }
    $Tasks = @()
    if ($Clean) { $Tasks += "clean" }
    $Tasks += $BuildTask
    Write-Host "Building SovKey Android (Gradle $($Tasks -join ' '))..." -ForegroundColor Cyan
    & $GradleBat.FullName @Tasks
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed with exit code $LASTEXITCODE" }
} finally {
    Pop-Location
}

if ($Aab) {
    $BuiltAab = Join-Path $ProjectDir "app\build\outputs\bundle\release\app-release.aab"
    if (-not (Test-Path $BuiltAab)) { throw "AAB not found at $BuiltAab" }
    $OutAab = Join-Path $ParentDir "sovkey-android-v2.3.0.aab"
    Copy-Item -Path $BuiltAab -Destination $OutAab -Force
    $SizeMb = [Math]::Round((Get-Item $OutAab).Length / 1MB, 2)
    Write-Host ""
    Write-Host "[OK] GOOGLE PLAY AAB READY: $OutAab ($SizeMb MB)" -ForegroundColor Green
    return
}

$BuiltApk = if ($Debug) {
    Join-Path $ProjectDir "app\build\outputs\apk\debug\app-debug.apk"
} else {
    Join-Path $ProjectDir "app\build\outputs\apk\release\app-release.apk"
}
if (-not (Test-Path $BuiltApk)) { throw "APK not found at $BuiltApk" }

$OutApk = Join-Path $ParentDir "sovkey-android-v2.3.0.apk"
Copy-Item -Path $BuiltApk -Destination $OutApk -Force
$SizeMb = [Math]::Round((Get-Item $OutApk).Length / 1MB, 2)
Write-Host ""
Write-Host "[OK] APK READY: $OutApk ($SizeMb MB)" -ForegroundColor Green

if ($Install) {
    Write-Host "Installing APK to connected Android device via ADB..." -ForegroundColor Cyan
    & $AdbExe install -r $OutApk
    if ($LASTEXITCODE -eq 0) {
        Write-Host "[OK] Installed on device!" -ForegroundColor Green
    } else {
        Write-Host "[WARN] ADB install failed. Enable USB Debugging on phone, or copy $OutApk manually." -ForegroundColor Yellow
    }
} else {
    Write-Host "Next: copy $OutApk to your phone, run with -Install via USB, or run with -Aab for Google Play." -ForegroundColor Cyan
}
