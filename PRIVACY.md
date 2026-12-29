# Privacy Policy — SovKey (`v2.3.0`)

**Effective Date:** December 2026  
**Applies to:** SovKey Browser Extension (Brave, Chrome, Firefox) and SovKey Android Application (`dev.sovkey.app`)

---

## 1. Zero Data Collection Guarantee

**SovKey does not collect, sell, transmit, log, or analyze any personal data.**
- **No developer servers:** SovKey operates with zero proprietary backend infrastructure.
- **No analytics or telemetry:** Zero tracking pixels, crash reporters, advertising SDKs, or usage counters.
- **Local-first storage:** All passwords, 2FA secrets, Passkeys, payment cards, identity/document entries, notes, and file attachments are encrypted locally on your device using **Argon2id + AES-256-GCM** before being written to disk.

---

## 2. Optional Network Requests (Strictly User-Initiated)

SovKey makes network connections **only** when you explicitly enable or trigger one of the following optional features:

| Feature | Destination | Data Sent | Default State |
| :--- | :--- | :--- | :--- |
| **Cloud Sync (GitHub Gist)** | `api.github.com` | Only your end-to-end encrypted `.skdb` ciphertext + your personal `gist` token | **Off** (opt-in) |
| **Cloud Sync (WebDAV)** | Your custom WebDAV URL | Only your end-to-end encrypted `.skdb` ciphertext | **Off** (opt-in) |
| **Breach Audit (HIBP)** | `api.pwnedpasswords.com` | Only the first 5 characters of each password's SHA-1 hash (k-Anonymity) | **Manual click only** |
| **Website Favicons** | DuckDuckGo (`icons.duckduckgo.com`) | Domain hostname of saved entries only (never URL paths, logins, or passwords) | **Off** (opt-in toggle) |
| **Email Aliases** | `app.simplelogin.io` or `app.addy.io` | Your configured API key and site note when you click "Generate alias" | **Off** (opt-in) |

If you do not enable these features, SovKey operates **100% offline**.

---

## 3. Permissions Justification (Store Compliance)

### Browser Extension (`manifest.json`)
- `storage`: Stores your encrypted vault (`.skdb`) and preferences locally; keeps the unlocked session key in RAM (`storage.session`).
- `activeTab` & `scripting`: Required to detect login/2FA/card fields and insert credentials only when you interact with a page.
- `clipboardWrite`: Copies passwords, 2FA codes, and card fields with automatic clearing.
- `contextMenus`: Adds right-click "Fill login / Generate password" menu items.
- `alarms` & `idle`: Enforces auto-lock timers and debounced background sync.
- `host_permissions` (`http://*/*`, `https://*/*`): Required for autofill, Passkey interception, and user-configured WebDAV/GitHub Gist sync across arbitrary user domains.

### Android Application (`AndroidManifest.xml`)
- `INTERNET`: Used solely for optional user-configured GitHub Gist / WebDAV sync, HIBP checks, favicons, and email aliases.
- `CAMERA`: Used solely on-device to scan 2FA QR codes (`otpauth://`, Google Authenticator migration), P2P transfer QRs, and GitHub pairing QRs. Camera frames are never stored or transmitted.
- `BIND_AUTOFILL_SERVICE` / `BIND_CREDENTIAL_PROVIDER_SERVICE` / `BIND_QUICK_SETTINGS_TILE`: System bindings for Android Autofill, Android 14+ Passkeys, and Quick Copy tile.
- `android:allowBackup="false"`: Prevents Android Auto Backup from silently uploading local app data to third-party cloud backups.

---

## 4. Data Retention & Deletion

Because SovKey has no central servers, you retain full ownership of your data. Deleting the vault inside *Settings → Wipe Vault* or uninstalling the extension/app permanently removes all local data. If you enabled GitHub Gist or WebDAV sync, you can delete your encrypted `.skdb` file directly from your own GitHub Gist or WebDAV server at any time.
