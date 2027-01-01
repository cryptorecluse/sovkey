$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
Add-Type -AssemblyName System.Drawing
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

$Root = if ($PSScriptRoot) { $PSScriptRoot } else { (Get-Location).Path }
$IconsDir = Join-Path $Root "icons"
$LibDir = Join-Path $Root "lib"
$LocalesDir = Join-Path $Root "_locales"
New-Item -ItemType Directory -Force -Path $IconsDir, $LibDir | Out-Null

function New-VaultIcon([int]$Size, [string]$OutPath) {
    $bmp = New-Object System.Drawing.Bitmap($Size, $Size)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.Clear([System.Drawing.Color]::Transparent)
    $s = [float]$Size
    $pad = $s * 0.06
    $w = $s - 2 * $pad
    $r = $s * 0.22
    $bgPath = New-Object System.Drawing.Drawing2D.GraphicsPath
    $bgPath.AddArc($pad, $pad, $r * 2, $r * 2, 180, 90)
    $bgPath.AddArc($pad + $w - $r * 2, $pad, $r * 2, $r * 2, 270, 90)
    $bgPath.AddArc($pad + $w - $r * 2, $pad + $w - $r * 2, $r * 2, $r * 2, 0, 90)
    $bgPath.AddArc($pad, $pad + $w - $r * 2, $r * 2, $r * 2, 90, 90)
    $bgPath.CloseFigure()
    $bgBrush = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
        (New-Object System.Drawing.PointF(0, 0)),
        (New-Object System.Drawing.PointF($s, $s)),
        [System.Drawing.Color]::FromArgb(255, 24, 31, 48),
        [System.Drawing.Color]::FromArgb(255, 13, 17, 26)
    )
    $g.FillPath($bgBrush, $bgPath)
    $shield = New-Object System.Drawing.Drawing2D.GraphicsPath
    $pts = @(
        (New-Object System.Drawing.PointF(($s * 0.50), ($s * 0.16))),
        (New-Object System.Drawing.PointF(($s * 0.80), ($s * 0.28))),
        (New-Object System.Drawing.PointF(($s * 0.78), ($s * 0.56))),
        (New-Object System.Drawing.PointF(($s * 0.50), ($s * 0.84))),
        (New-Object System.Drawing.PointF(($s * 0.22), ($s * 0.56))),
        (New-Object System.Drawing.PointF(($s * 0.20), ($s * 0.28)))
    )
    $shield.AddPolygon($pts)
    $shieldBrush = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
        (New-Object System.Drawing.PointF(0, $s * 0.16)),
        (New-Object System.Drawing.PointF(0, $s * 0.84)),
        [System.Drawing.Color]::FromArgb(255, 96, 165, 250),
        [System.Drawing.Color]::FromArgb(255, 59, 120, 240)
    )
    $g.FillPath($shieldBrush, $shield)
    $whiteBrush = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::White)
    $holeR = $s * 0.085
    $g.FillEllipse($whiteBrush, ($s * 0.50 - $holeR), ($s * 0.44 - $holeR), ($holeR * 2), ($holeR * 2))
    $stemW = $s * 0.075
    $stemH = $s * 0.16
    $g.FillRectangle($whiteBrush, ($s * 0.50 - $stemW / 2), ($s * 0.48), $stemW, $stemH)
    $bmp.Save($OutPath, [System.Drawing.Imaging.ImageFormat]::Png)
    $whiteBrush.Dispose(); $shieldBrush.Dispose(); $shield.Dispose()
    $bgBrush.Dispose(); $bgPath.Dispose(); $g.Dispose(); $bmp.Dispose()
}

foreach ($sz in @(16, 32, 48, 128)) {
    $iconPath = Join-Path $IconsDir "icon$sz.png"
    if (-not (Test-Path $iconPath)) {
        New-VaultIcon -Size $sz -OutPath $iconPath
    }
}
Write-Host "[OK] Icons ready in $IconsDir" -ForegroundColor Green

$JsQrPath = Join-Path $LibDir "jsQR.js"
$JsQrUrl = "https://cdn.jsdelivr.net/npm/jsqr@1.4.0/dist/jsQR.js"
$JsQrExpectedSha256 = "BC40C8A15196236B2314DB0856F72CA0B49980CD5413B8C852A7349F5FEE0859"
if (-not (Test-Path $JsQrPath)) {
    Write-Host "Downloading official unminified jsQR.js (jsqr@1.4.0)..." -ForegroundColor Cyan
    Invoke-WebRequest -UseBasicParsing -Uri $JsQrUrl -OutFile $JsQrPath
}
$JsQrActualSha256 = (Get-FileHash -Algorithm SHA256 -Path $JsQrPath).Hash
if ($JsQrActualSha256 -ne $JsQrExpectedSha256) {
    Write-Host "[ERROR] lib/jsQR.js SHA-256 mismatch! Expected $JsQrExpectedSha256, got $JsQrActualSha256" -ForegroundColor Red
    exit 1
}
Write-Host "[OK] lib/jsQR.js ready (SHA-256 verified)" -ForegroundColor Green

$FilesToPack = @(
    "manifest.json",
    "popup.html",
    "popup.css",
    "crypto.js",
    "kdf-worker.js",
    "totp.js",
    "passkey.js",
    "i18n.js",
    "biometric.js",
    "qr-encode.js",
    "qr.js",
    "sync.js",
    "recovery.html",
    "recovery.js",
    "importer.js",
    "background.js",
    "content.js",
    "passkey-bridge.js",
    "passkey-relay.js",
    "popup.js",
    "lib/jsQR.js",
    "icons/icon16.png",
    "icons/icon32.png",
    "icons/icon48.png",
    "icons/icon128.png"
)

if (-not (Test-Path $LocalesDir)) {
    Write-Host "[ERROR] Missing _locales folder!" -ForegroundColor Red
    exit 1
}

$localeFiles = Get-ChildItem -Path $LocalesDir -Recurse -Filter "messages.json" | Sort-Object FullName
if ($localeFiles.Count -eq 0) {
    Write-Host "[ERROR] No _locales/*/messages.json files found!" -ForegroundColor Red
    exit 1
}

foreach ($lf in $localeFiles) {
    $rel = $lf.FullName.Substring($Root.Length).TrimStart("\", "/") -replace "\\", "/"
    $FilesToPack += $rel
}

$missing = @()
foreach ($rel in $FilesToPack) {
    $full = Join-Path $Root ($rel -replace "/", "\")
    if (-not (Test-Path $full) -or (Get-Item $full).Length -eq 0) {
        $missing += $rel
    }
}

if ($missing.Count -gt 0) {
    Write-Host "[ERROR] Missing or empty files:" -ForegroundColor Red
    $missing | ForEach-Object { Write-Host "  - $_" -ForegroundColor Red }
    exit 1
}

$manifestRaw = Get-Content (Join-Path $Root "manifest.json") -Raw -Encoding UTF8
$manifestObj = $manifestRaw | ConvertFrom-Json
$ver = if ($manifestObj.version) { $manifestObj.version } else { "2.3.0" }
$ParentDir = Split-Path -Parent $Root
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

function Build-TargetZip([string]$TargetName, [string]$OutZipPath, [string]$ManifestJsonText) {
    if (Test-Path $OutZipPath) { Remove-Item -Force $OutZipPath }
    $failed = $false
    $zipStream = [System.IO.File]::Create($OutZipPath)
    $archive = New-Object System.IO.Compression.ZipArchive($zipStream, [System.IO.Compression.ZipArchiveMode]::Create)
    try {
        foreach ($rel in $FilesToPack) {
            $entry = $archive.CreateEntry($rel, [System.IO.Compression.CompressionLevel]::Optimal)
            $outStream = $entry.Open()
            try {
                if ($rel -eq "manifest.json") {
                    $bytes = $utf8NoBom.GetBytes($ManifestJsonText)
                    $outStream.Write($bytes, 0, $bytes.Length)
                } else {
                    $full = Join-Path $Root ($rel -replace "/", "\")
                    $inStream = [System.IO.File]::OpenRead($full)
                    try { $inStream.CopyTo($outStream) } finally { $inStream.Dispose() }
                }
            } finally {
                $outStream.Dispose()
            }
        }
    } catch {
        $failed = $true
        throw
    } finally {
        $archive.Dispose()
        $zipStream.Dispose()
        if ($failed -and (Test-Path $OutZipPath)) { Remove-Item -Force $OutZipPath }
    }
    $check = [System.IO.Compression.ZipFile]::OpenRead($OutZipPath)
    $cnt = $check.Entries.Count
    $check.Dispose()
    Write-Host "[OK] $TargetName archive ready: $OutZipPath ($cnt files)" -ForegroundColor Green
}

# Build Chrome / Brave clean manifest (service_worker only, no Firefox-specific keys)
$chromeObj = $manifestRaw | ConvertFrom-Json
$chromeObj.background.PSObject.Properties.Remove("scripts")
$chromeObj.PSObject.Properties.Remove("browser_specific_settings")
$chromeManifestJson = $chromeObj | ConvertTo-Json -Depth 12

# Build Firefox AMO clean manifest (background.scripts + gecko settings, no service_worker)
$firefoxObj = $manifestRaw | ConvertFrom-Json
$firefoxObj.background.PSObject.Properties.Remove("service_worker")
$firefoxManifestJson = $firefoxObj | ConvertTo-Json -Depth 12

$ChromeZipPath = Join-Path $ParentDir "sovkey-chrome-v$ver.zip"
$FirefoxZipPath = Join-Path $ParentDir "sovkey-firefox-v$ver.zip"

Build-TargetZip -TargetName "Chrome / Brave" -OutZipPath $ChromeZipPath -ManifestJsonText $chromeManifestJson
Build-TargetZip -TargetName "Firefox AMO" -OutZipPath $FirefoxZipPath -ManifestJsonText $firefoxManifestJson
Write-Host "Store packages ready: Chrome Web Store ($ChromeZipPath) & Firefox AMO ($FirefoxZipPath)" -ForegroundColor Cyan
