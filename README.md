# SovKey — Sovereign Open-Source Password, 2FA & Passkey Manager

**SovKey** (*Sovereign Key*) is a zero-knowledge, local-first password manager, 2FA authenticator (TOTP + HOTP), Passkey provider, payment card & identity wallet, and encrypted file vault for **Brave / Chrome**, **Firefox**, and **Android** — completely free, without proprietary servers or paywalled security features.

---

## Download & Install

* **Android (API 26–36):** Download `sovkey-android-v2.3.2.apk` from the [Latest GitHub Release](https://github.com/cryptorecluse/sovkey/releases/latest) (SHA-256 checksums included).
  * **Auto-updates via Obtainium:** Add `https://github.com/cryptorecluse/sovkey` in [Obtainium](https://obtainium.imranr.dev/) to receive updates directly from GitHub Releases.
  * **F-Droid:** Official packaging request submitted (pending review).
* **Firefox:** Download `sovkey-firefox-v2.3.2.zip` from [Release v2.3.2](https://github.com/cryptorecluse/sovkey/releases/tag/v2.3.2) *(official Firefox Add-ons listing pending Mozilla review)*.
* **Brave / Chrome:** Download `sovkey-chrome-v2.3.2.zip` from [Release v2.3.2](https://github.com/cryptorecluse/sovkey/releases/tag/v2.3.2), extract it, open `brave://extensions` or `chrome://extensions`, enable **Developer Mode**, and click **Load unpacked**.

## Screenshots

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="230" alt="SovKey Android screenshot 1" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="230" alt="SovKey Android screenshot 2" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="230" alt="SovKey Android screenshot 3" />
</p>
<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="230" alt="SovKey Android screenshot 4" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="230" alt="SovKey Android screenshot 5" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="230" alt="SovKey Android screenshot 6" />
</p>

## Core Features

| Category | Capabilities |
| :--- | :--- |
| **Encryption** | **Argon2id (RFC 9106, 64 MiB, 3 iterations, p=1)** + **AES-256-GCM** (v2 format). Runs off-thread in a dedicated Web Worker on desktop (zero UI freeze) and pure Kotlin on Android (16 KB page-size compliant). Full backward compatibility with PBKDF2-SHA256 (`v1`) vaults + one-click upgrade. |
| **4 Entry Types** | **Logins**, **Bank Cards** (Luhn check + Visa/MC/Mir/Amex/UnionPay/Discover/JCB detection + click-to-autofill), **Identity / Documents** (name, contact, address, masked ID/passport + click-to-autofill), and **Secure Notes**. |
| **2FA Authenticator** | Built-in **TOTP (RFC 6238)** with live countdown and **HOTP (RFC 4226)** counter-based codes with monotonic `max(counter)` cross-device merge. Supports QR scanning, `otpauth://`, and **Google Authenticator migration** (`otpauth-migration://`). |
| **Passkeys (WebAuthn)** | Native **ECDSA P-256** Passkeys inside your encrypted vault — works in Desktop browsers (Brave/Chrome/Firefox) and Android 14–16 (`CredentialProviderService`). |
| **Encrypted Attachments** | Attach recovery codes, SSH/PGP keys, certificates, or scans to any entry (up to **1 MB per file / 5 MB per vault**) with local gzip compression inside AES-256-GCM. |
| **Zero-Server Sync** | Free encrypted sync via your own **Private GitHub Gist** (`sovkey-vault.skdb`), custom **WebDAV**, or offline **P2P QR transfer**, with 10-second QR pairing (`SKGH:`). |
| **Backup Verification & Import** | **Read-only Backup Verification** tests `.skdb` / `.vkdb` decryption in memory without touching your active vault. Built-in import for **Bitwarden JSON/CSV**, **Proton Pass JSON/CSV**, **Chrome/Brave CSV**, **Firefox CSV**, **KeePassXC CSV**, **1Password CSV**, **Aegis**, **2FAS**, and **Google Authenticator**. |
| **Security & Hygiene** | Offline password strength audit, reused password detector, opt-in **HIBP (k-Anonymity)** breach checks, password history, 30-day Trash, biometric unlock (Windows Hello / WebAuthn PRF in Chrome & Brave; Android Keystore on Android), Emergency Recovery Sheet, and email aliases (SimpleLogin / Addy.io). |
| **Localization** | **24 languages (100% translated)** with full RTL support. |

---

## Repository Structure

```text
sovkey/
├── extension/                  # Manifest V3 browser extension (Brave/Chrome & Firefox)
├── android/                    # Native Kotlin + Jetpack Compose Android app (API 26–36)
├── fastlane/metadata/android/  # F-Droid / IzzyOnDroid / Play Store metadata
├── .github/workflows/ci.yml    # Automated lint, locale & Android build CI
├── README.md
├── SECURITY.md
├── PRIVACY.md
└── LICENSE
```

---

## Quick Start & Local Build

### Browser Extension (`extension/`)
1. Run the packaging script in PowerShell:
   ```powershell
   powershell -ExecutionPolicy Bypass -File ".\extension\setup-sovkey.ps1"
   ```
   This verifies icons, checks the SHA-256 of official unminified `lib/jsQR.js`, and creates two clean store-ready archives:
   - `sovkey-chrome-v2.3.2.zip` (Chrome Web Store / Brave — `service_worker` only)
   - `sovkey-firefox-v2.3.2.zip` (Firefox AMO — `scripts` + `gecko` settings)
2. **Brave / Chrome:** Open `brave://extensions` or `chrome://extensions` → enable **Developer Mode** → **Load unpacked** → select `extension/`.
3. **Firefox:** Open `about:debugging#/runtime/this-firefox` → **Load Temporary Add-on** (or install signed `sovkey-firefox-v2.3.2.zip`).
4. **Verify Cryptography:** Open `extension/tests/self-test.html` in your browser to run all **14 built-in unit tests** (RFC 9106 Argon2id, RFC 6238 TOTP, RFC 4226 HOTP, Passkey ECDSA P-256, Luhn, attachments, extended importers, and read-only backup verification).

### Android Application (`android/`, Android 8–16 / `targetSdk 36`)
1. *(Optional, for public releases)* Generate a permanent Release Keystore (excluded by `.gitignore`):
   ```powershell
   powershell -ExecutionPolicy Bypass -File ".\android\build-android.ps1" -GenerateKeystore
   ```
2. Build APK and install via USB (auto-downloads portable JDK 17, Gradle 8.11.1, and Android 16 SDK on first run):
   ```powershell
   powershell -ExecutionPolicy Bypass -File ".\android\build-android.ps1" -Install
   ```
3. Build Android App Bundle (`.aab`) for Google Play Console:
   ```powershell
   powershell -ExecutionPolicy Bypass -File ".\android\build-android.ps1" -Aab
   ```

---

## Security & Privacy

- Detailed cryptographic specification & threat model: **[SECURITY.md](SECURITY.md)**
- Zero-telemetry store-compliant privacy policy: **[PRIVACY.md](PRIVACY.md)**
- License: **[MIT License](LICENSE)**
