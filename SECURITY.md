# Security Policy & Cryptographic Specification — SovKey (`v2.3.2`)

SovKey is designed around a **zero-knowledge, local-first** architecture: your master password and plaintext vault data never leave your device.

---

## 1. Cryptographic Design (`.skdb` Format v2)

### Key Derivation Function (KDF)
- **Default (v2):** **Argon2id (RFC 9106, v1.3)**
  - Memory cost: **65,536 KiB (64 MiB)**
  - Time cost (iterations): **3**
  - Parallelism: **1 lane**
  - Salt: **128-bit (16 bytes)** cryptographically random (`crypto.getRandomValues` / `java.security.SecureRandom`)
  - Output key length: **256 bits (32 bytes)**
  - Implementation: Pure 32-bit JS offloaded to a same-origin Web Worker (`kdf-worker.js` + `crypto.js`, zero WASM / strict CSP without `wasm-unsafe-eval`) and pure 64-bit Kotlin (`Argon2id.kt`, zero native `.so` dependencies, compliant with 16 KB Android 15+ page alignment). Both implementations are verified bit-for-bit against the official RFC 9106 Section 5.3 test vector and OpenSSL.
- **Legacy Compatibility (v1):** **PBKDF2-HMAC-SHA256** with **600,000 iterations** (OWASP baseline) and 128-bit salt. Legacy vaults can be upgraded to Argon2id v2 with one click in *Settings → Security*.
- **DoS / OOM Parameter Bounds:** When parsing external `.skdb` / `.vkdb` bundles, both Android and the browser extension enforce strict KDF bounds (Argon2id: `memoryKiB ≤ 524,288` [512 MiB], `iterations ≤ 20`, `parallelism ≤ 16`; PBKDF2: `iterations ≤ 5,000,000`; all parameters strictly `> 0`) so malformed or malicious files are rejected safely instead of causing OOM or hangs.

### Authenticated Encryption
- **Cipher:** **AES-256-GCM**
- **Nonce / IV:** Fresh **96-bit (12 bytes)** random IV generated on every single vault write.
- **Authentication Tag:** **128-bit** GCM tag (rejects any tampering or wrong master password before JSON parsing).

### Encrypted Vault Envelope (`.skdb`)
```json
{
  "format": "sovkey-encrypted",
  "version": 2,
  "kdf": "Argon2id",
  "iterations": 3,
  "memoryKiB": 65536,
  "parallelism": 1,
  "salt": "<base64 16 bytes>",
  "iv": "<base64 12 bytes>",
  "data": "<base64 AES-256-GCM ciphertext + 16-byte auth tag>"
}
```
Legacy `"vaultkey-encrypted"` (`.vkdb`) bundles remain supported for transparent migration and import.

---

## 2. Sub-System Security Controls

- **2FA (TOTP & HOTP):** Implements RFC 6238 (TOTP) and RFC 4226 (HOTP) using HMAC-SHA1/256/512. Multi-device sync enforces monotonic `max(localCounter, remoteCounter)` for HOTP so counters never regress. When "Hide 2FA codes" is enabled, codes are masked across Android Autofill, Quick Copy, and copy confirmation Toasts.
- **Passkeys (WebAuthn / FIDO2):** Keys are generated locally as **ECDSA P-256** keypairs (`ES256`), stored inside the encrypted vault, and strictly isolated to exact Relying Party ID (`rpId`) matches (no equivalent-domain sharing). Both the browser extension and Android (`CredentialProviderService`) enforce `https://` / `localhost` secure origins, validate `rpId` against an expanded Public Suffix list (including 2- and 3-level ICANN/cloud suffixes), and on Android reject unverified browser origins or missing app signing certificates with zero insecure fallback.
- **Autofill Defenses (Browser & Android):**
  - **Browser Extension:** Matching and autofill are blocked on insecure `http://` pages for `https://` or schemeless entries (exceptions: `localhost`, `127.0.0.1`, or explicitly saved `http://` URLs). Automatic login/TOTP fill checks element visibility, viewport bounds, opacity (`≥ 0.2`), and clickjacking occlusion (`isInputSafeFromClickjacking`) before requesting credentials. Manual/hotkey login and identity fill target the top-level frame (`frameId: 0`) and are blocked inside cross-origin `iframe`s; payment cards remain allowed inside cross-origin payment frames only upon explicit user click.
  - **Android Autofill:** Accepts `webDomain` only from verified browsers whose APK SHA-256 signing certificate matches the pinned release fingerprint, requires `webScheme == "https"` (or `http` on `localhost`/`127.0.0.1`), and rejects auto-suggestions if multiple conflicting `webDomain` hosts appear in the view tree (cross-origin `iframe` protection). Native Android apps match exclusively via explicit `androidapp://<package>` bindings.
  - **Payment Cards & Identities:** Never silently auto-filled on page load; executed exclusively after an explicit user click.
- **Atomic Storage, Sync Integrity & Bounded Parsing:**
  - Android persists `.skdb` via a synchronized lock, writes to a temporary file with `fsync` (`fd.sync()`), atomically renames into place, and keeps a rolling `.skdb.bak` recovery copy without non-atomic truncation fallbacks.
  - Both Android and the browser extension re-read local storage after cloud sync and re-merge (`mergeVaults`) if local edits occurred while sync was in-flight.
  - File imports, backups, and GZIP decompression enforce strict size bounds (**1 MB** per attachment, **5 MB** total attachments, **32 MB** max import/transfer payload) to prevent OOM and GZIP-bomb DoS.
- **Backup & Network Isolation (Android):** Disables both cloud Auto Backup and Device-to-Device (D2D) transfers (`allowBackup="false"`, `data_extraction_rules.xml`, `backup_rules.xml`), blocks cleartext HTTP globally via `usesCleartextTraffic="false"` and `network_security_config.xml` (except `localhost`/`127.0.0.1`), and stores optional favicon cache files under SHA-256 hashed filenames wiped on vault deletion or toggle-off.
- **Biometric Unlock:**
  - **Desktop (Windows Hello / Platform Authenticator):** Uses WebAuthn PRF credential wrapping in **Chromium browsers (Chrome / Brave)**; no plaintext master password is stored. *(Note: Firefox does not currently support WebAuthn PRF inside `moz-extension:` popups.)*
  - **Android:** Wraps the derived AES-256 key inside **Android Keystore** requiring `BiometricPrompt` (`BIOMETRIC_STRONG`) authentication, wiping temporary raw key buffers in `finally`.
- **Session & Clipboard Hygiene:** Unlocked AES key lives exclusively in RAM (`storage.session` / `VaultSessionHolder`), auto-locks on idle timeout or OS/screen lock, marks copied secrets (including `SKGH:` pairing codes) as `EXTRA_IS_SENSITIVE` on Android 13+, and schedules best-effort automatic clipboard clearing.
- **HIBP Breach Checking:** Strictly opt-in and uses the **k-Anonymity** range API — only the first 5 hex characters of the SHA-1 password hash are transmitted; full passwords and full hashes are never sent.
- **Pairing Codes (`SKGH:`):** Pairing QR codes transmit only the user's scoped GitHub `gist` token and Gist ID — **never** the master password or encryption key. Scanning an `SKGH:` / `VKGH:` code in Android Smart QR requires explicit user confirmation before replacing cloud sync settings.

---

## 3. Threat Model & Known Limitations

- **Protected against:** Cloud storage compromise (GitHub/WebDAV sees only AES-256-GCM ciphertext), offline GPU brute-force attacks (mitigated by 64 MiB Argon2id), `http://` downgrade autofill, clickjacking/cross-origin `iframe` credential exfiltration, spoofed Android `webDomain` / Passkey origins, GZIP-bomb / KDF-parameter DoS, and unauthorized physical access while locked.
- **Platform Limitations:**
  - **Firefox Desktop Biometrics:** WebAuthn PRF is not supported by Firefox inside `moz-extension:` extension popups; biometric unlock on desktop is available in Chromium-based browsers (Chrome / Brave), while Firefox users unlock with their master password.
  - **Background Clipboard Clearing:** Automatic clipboard clearing is best-effort. Android 10+ restricts background apps from reading/modifying the clipboard when the app is not in focus, and browser extensions may be suspended by the browser before a clipboard timer fires.
- **Out of scope:** A device already compromised by root/admin malware, keyloggers, or malicious OS-level memory scrapers while the vault is actively unlocked.
- **Independent Audit Status:** SovKey is an open-source community project and has not yet undergone a formal third-party commercial audit. All cryptographic primitives use standard Web Crypto API / JCA (`AES-GCM`, `HMAC`, `ECDSA`) plus an auditable, self-tested RFC 9106 Argon2id implementation (`extension/tests/self-test.html`).

---

## 4. Reporting a Vulnerability

If you discover a security issue, please **do not** open a public issue with exploit details. Report it privately via GitHub Security Advisories (**Security → Advisories → Report a vulnerability**) with reproduction steps and affected version.
