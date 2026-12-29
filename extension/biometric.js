window.VaultBiometric = (() => {
  const ext = globalThis.browser ?? globalThis.chrome;
  const STORAGE_BIO = "vk_bio";
  const FIREFOX_RP_ID = "sovkey.invalid";
  const t = (k, fallback) => (globalThis.VaultI18n ? globalThis.VaultI18n.t(k) : fallback);

  function isFirefoxExtension() {
    return location.protocol === "moz-extension:";
  }

  function getRpId() {
    return isFirefoxExtension() ? FIREFOX_RP_ID : undefined;
  }

  async function isPlatformAvailable() {
    if (!window.PublicKeyCredential || !navigator.credentials) return false;
    try {
      return await PublicKeyCredential.isUserVerifyingPlatformAuthenticatorAvailable();
    } catch (_) {
      return false;
    }
  }

  async function getConfig() {
    const res = await ext.storage.local.get(STORAGE_BIO);
    return res[STORAGE_BIO] || null;
  }

  async function isEnabled() {
    const cfg = await getConfig();
    return Boolean(cfg && cfg.credentialIdB64 && cfg.wrappedB64 && cfg.prfSaltB64 && cfg.ivB64);
  }

  async function disable() {
    await ext.storage.local.remove(STORAGE_BIO);
  }

  async function deriveWrappingKey(prfOutputBuffer, prfSaltBytes) {
    const baseKey = await crypto.subtle.importKey(
      "raw",
      prfOutputBuffer,
      "HKDF",
      false,
      ["deriveKey"]
    );

    return crypto.subtle.deriveKey(
      {
        name: "HKDF",
        hash: "SHA-256",
        salt: prfSaltBytes,
        info: new TextEncoder().encode("vaultkey-bio-wrap-v1")
      },
      baseKey,
      { name: "AES-GCM", length: 256 },
      false,
      ["encrypt", "decrypt"]
    );
  }

  function formatBioError(err) {
    if (!err) return t("bioErrUnavailable", "Windows Hello error");
    if (err.name === "NotAllowedError") {
      return t("bioErrCancelled", "Fingerprint sign-in cancelled or timed out");
    }
    if (err.name === "SecurityError") {
      if (isFirefoxExtension()) {
        return t("bioErrFirefox", "Firefox blocked WebAuthn");
      }
      return t("bioErrSecurity", "Browser blocked WebAuthn");
    }
    if (err.name === "NotSupportedError") {
      return t("bioErrNoPrf", "Windows Hello PRF is not supported");
    }
    return err.message || t("bioErrUnavailable", "Biometric error");
  }

  async function register(aesKey, saltBytes) {
    const available = await isPlatformAvailable();
    if (!available) {
      throw new Error(t("bioErrUnavailable", "Windows Hello unavailable"));
    }

    const rpId = getRpId();
    const challenge = window.VaultCrypto.randomBytes(32);
    const userId = window.VaultCrypto.randomBytes(16);
    const prfSalt = window.VaultCrypto.randomBytes(32);

    const rpConfig = rpId ? { name: "SovKey", id: rpId } : { name: "SovKey" };

    let credential;
    try {
      credential = await navigator.credentials.create({
        publicKey: {
          challenge,
          rp: rpConfig,
          user: {
            id: userId,
            name: "vaultkey-local",
            displayName: "SovKey Owner"
          },
          pubKeyCredParams: [
            { type: "public-key", alg: -7 },
            { type: "public-key", alg: -257 }
          ],
          authenticatorSelection: {
            authenticatorAttachment: "platform",
            userVerification: "required",
            residentKey: "preferred"
          },
          timeout: 60000,
          extensions: {
            prf: {
              eval: { first: prfSalt }
            }
          }
        }
      });
    } catch (err) {
      throw new Error(formatBioError(err));
    }

    if (!credential) {
      throw new Error(t("bioErrUnavailable", "Failed to create Windows Hello key"));
    }

    const extResults = typeof credential.getClientExtensionResults === "function"
      ? credential.getClientExtensionResults()
      : {};

    let prfOutput = extResults?.prf?.results?.first || null;

    if (!prfOutput && extResults?.prf?.enabled !== false) {
      try {
        const getPublicKey = {
          challenge: window.VaultCrypto.randomBytes(32),
          allowCredentials: [{ type: "public-key", id: credential.rawId }],
          userVerification: "required",
          timeout: 60000,
          extensions: {
            prf: {
              eval: { first: prfSalt }
            }
          }
        };
        if (rpId) getPublicKey.rpId = rpId;

        const assertion = await navigator.credentials.get({ publicKey: getPublicKey });
        prfOutput = assertion?.getClientExtensionResults?.()?.prf?.results?.first || null;
      } catch (err) {
        throw new Error(formatBioError(err));
      }
    }

    if (!prfOutput) {
      throw new Error(t("bioErrNoPrf", "Windows Hello PRF is not supported"));
    }

    const wrappingKey = await deriveWrappingKey(prfOutput, prfSalt);
    const keyB64 = await window.VaultCrypto.exportKeyBase64(aesKey);
    const saltB64 = window.VaultCrypto.bytesToBase64(saltBytes);

    const iv = window.VaultCrypto.randomBytes(12);
    const payloadBytes = new TextEncoder().encode(JSON.stringify({ keyB64, saltB64 }));
    const wrapped = await crypto.subtle.encrypt(
      { name: "AES-GCM", iv },
      wrappingKey,
      payloadBytes
    );

    const record = {
      version: 1,
      rpId: rpId || null,
      credentialIdB64: window.VaultCrypto.bytesToBase64(new Uint8Array(credential.rawId)),
      prfSaltB64: window.VaultCrypto.bytesToBase64(prfSalt),
      ivB64: window.VaultCrypto.bytesToBase64(iv),
      wrappedB64: window.VaultCrypto.bytesToBase64(new Uint8Array(wrapped))
    };

    await ext.storage.local.set({ [STORAGE_BIO]: record });
    return true;
  }

  async function unlock() {
    const cfg = await getConfig();
    if (!cfg) {
      throw new Error(t("bioErrUnavailable", "Fingerprint not configured"));
    }

    const credIdBytes = window.VaultCrypto.base64ToBytes(cfg.credentialIdB64);
    const prfSaltBytes = window.VaultCrypto.base64ToBytes(cfg.prfSaltB64);

    const getPublicKey = {
      challenge: window.VaultCrypto.randomBytes(32),
      allowCredentials: [{ type: "public-key", id: credIdBytes }],
      userVerification: "required",
      timeout: 60000,
      extensions: {
        prf: {
          eval: { first: prfSaltBytes }
        }
      }
    };
    if (cfg.rpId) {
      getPublicKey.rpId = cfg.rpId;
    }

    let assertion;
    try {
      assertion = await navigator.credentials.get({ publicKey: getPublicKey });
    } catch (err) {
      throw new Error(formatBioError(err));
    }

    const prfOutput = assertion?.getClientExtensionResults?.()?.prf?.results?.first;
    if (!prfOutput) {
      throw new Error(t("bioErrNoPrf", "Failed to get PRF key"));
    }

    try {
      const wrappingKey = await deriveWrappingKey(prfOutput, prfSaltBytes);
      const iv = window.VaultCrypto.base64ToBytes(cfg.ivB64);
      const wrappedBytes = window.VaultCrypto.base64ToBytes(cfg.wrappedB64);
      const decrypted = await crypto.subtle.decrypt(
        { name: "AES-GCM", iv },
        wrappingKey,
        wrappedBytes
      );
      const parsed = JSON.parse(new TextDecoder().decode(decrypted));
      const aesKey = await window.VaultCrypto.importKeyBase64(parsed.keyB64);
      const saltBytes = window.VaultCrypto.base64ToBytes(parsed.saltB64);
      return { aesKey, saltBytes };
    } catch (_) {
      throw new Error(t("bioErrDecrypt", "Failed to decrypt key"));
    }
  }

  return {
    isPlatformAvailable,
    isEnabled,
    register,
    unlock,
    disable
  };
})();
