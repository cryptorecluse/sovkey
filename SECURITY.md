# Security Policy & Cryptographic Specification — SovKey (`v2.3.0`)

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

- **2FA (TOTP & HOTP):** Implements RFC 6238 (TOTP) and RFC 4226 (HOTP) using HMAC-SHA1/256/512. Multi-device sync enforces monotonic `max(localCounter, remoteCounter)` for HOTP so counters never regress.
- **Passkeys (WebAuthn / FIDO2):** Keys are generated locally as **ECDSA P-256** keypairs (`ES256`), stored inside the encrypted vault, and bound strictly to the exact Relying Party ID (`rpId`).
- **Payment Card Autofill:** Payment cards and Identity/Document entries are **never** silently auto-filled on page load. Autofill executes exclusively after an explicit user click (extension button or Android system Autofill prompt), mitigating invisible/off-screen phishing inputs.
- **Encrypted File Attachments:** Compressed locally with gzip and serialized inside the AES-256-GCM encrypted vault payload. Hard limits (**1 MB per file**, **5 MB total**) prevent browser storage quota exhaustion and keep sync payloads fast.
- **Biometric Unlock:**
  - **Desktop (Windows Hello / Platform Authenticator):** Uses WebAuthn PRF / hardware-backed credential wrapping; no plaintext master password is stored.
  - **Android:** Wraps the derived AES-256 key inside **Android Keystore** requiring `BiometricPrompt` authentication.
- **Session & Clipboard Hygiene:** Unlocked AES key lives exclusively in RAM (`chrome.storage.session` / `VaultSessionHolder`), auto-locks on idle timeout or OS/screen lock, marks copied secrets as `EXTRA_IS_SENSITIVE` on Android 13+, and auto-clears the clipboard after the configured timer.
- **HIBP Breach Checking:** Strictly opt-in and uses the **k-Anonymity** range API — only the first 5 hex characters of the SHA-1 password hash are transmitted; full passwords and full hashes are never sent.
- **Pairing Codes (`SKGH:`):** Pairing QR codes transmit only the user's scoped GitHub `gist` token and Gist ID — **never** the master password or encryption key.

---

## 3. Threat Model & Known Limitations

- **Protected against:** Cloud storage compromise (GitHub/WebDAV sees only AES-256-GCM ciphertext), offline GPU brute-force attacks (mitigated by 64 MiB Argon2id), silent form-jacking of credit cards, and unauthorized physical access while locked.
- **Out of scope:** A device already compromised by root/admin malware, keyloggers, or malicious OS-level memory scrapers while the vault is actively unlocked.
- **Independent Audit Status:** SovKey is an open-source community project and has not yet undergone a formal third-party commercial audit. All cryptographic primitives use standard Web Crypto API / JCA (`AES-GCM`, `HMAC`, `ECDSA`) plus an auditable, self-tested RFC 9106 Argon2id implementation (`tests/self-test.html`).

---

## 4. Reporting a Vulnerability

If you discover a security issue, please **do not** open a public issue with exploit details. Report it privately via GitHub Security Advisories (**Security → Advisories → Report a vulnerability**) with reproduction steps and affected version.
