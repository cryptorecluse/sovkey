globalThis.VaultTotp = (() => {
  const BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

  function normalizeAlgorithm(alg) {
    const clean = String(alg || "SHA-1").toUpperCase().replace(/[^A-Z0-9]/g, "");
    if (clean === "SHA256") return "SHA-256";
    if (clean === "SHA512") return "SHA-512";
    return "SHA-1";
  }

  function normalizeType(t) {
    return String(t || "totp").toLowerCase() === "hotp" ? "hotp" : "totp";
  }

  function cleanSecret(secret) {
    return String(secret || "")
      .replace(/[\s-]/g, "")
      .toUpperCase()
      .replace(/=+$/, "");
  }

  function base32ToBytes(base32) {
    const cleaned = cleanSecret(base32);
    if (!cleaned || !/^[A-Z2-7]+$/.test(cleaned)) {
      throw new Error("Invalid Base32 2FA secret");
    }

    let bits = 0;
    let value = 0;
    const output = [];

    for (let i = 0; i < cleaned.length; i++) {
      const idx = BASE32_ALPHABET.indexOf(cleaned[i]);
      value = (value << 5) | idx;
      bits += 5;

      if (bits >= 8) {
        output.push((value >>> (bits - 8)) & 0xff);
        bits -= 8;
      }
    }
    return new Uint8Array(output);
  }

  function parseOtpInput(rawInput) {
    const text = String(rawInput || "").trim();
    if (!text) return null;

    if (text.toLowerCase().startsWith("otpauth://")) {
      try {
        const url = new URL(text);
        const hostType = url.host.toLowerCase();
        if (hostType !== "totp" && hostType !== "hotp") return null;

        const secret = cleanSecret(url.searchParams.get("secret"));
        if (!secret || !/^[A-Z2-7]{8,}$/.test(secret)) return null;

        let rawLabel = url.pathname.replace(/^\/+/, "");
        try {
          rawLabel = decodeURIComponent(rawLabel);
        } catch (_) {}

        let issuer = url.searchParams.get("issuer") || "";
        let account = rawLabel;
        if (rawLabel.includes(":")) {
          const [prefix, rest] = rawLabel.split(":", 2);
          if (!issuer) issuer = prefix.trim();
          account = rest.trim();
        }

        const digits = Math.min(8, Math.max(6, parseInt(url.searchParams.get("digits") || "6", 10) || 6));
        const period = Math.max(10, parseInt(url.searchParams.get("period") || "30", 10) || 30);
        const counterRaw = parseInt(url.searchParams.get("counter") || "0", 10);
        const counter = Number.isFinite(counterRaw) && counterRaw >= 0 ? counterRaw : 0;
        const algorithm = normalizeAlgorithm(url.searchParams.get("algorithm"));

        return {
          type: hostType,
          secret,
          digits,
          period,
          counter,
          algorithm,
          issuer,
          account
        };
      } catch (_) {
        return null;
      }
    }

    const secret = cleanSecret(text);
    if (!/^[A-Z2-7]{8,}$/.test(secret)) return null;

    return {
      type: "totp",
      secret,
      digits: 6,
      period: 30,
      counter: 0,
      algorithm: "SHA-1",
      issuer: "",
      account: ""
    };
  }

  async function computeHmacOtp(secret, counterVal, digits, algorithm) {
    const counter = Math.max(0, Math.floor(Number(counterVal) || 0));
    const counterBuffer = new ArrayBuffer(8);
    const view = new DataView(counterBuffer);
    view.setUint32(0, Math.floor(counter / 0x100000000), false);
    view.setUint32(4, counter >>> 0, false);

    const keyBytes = base32ToBytes(secret);
    const hmacKey = await crypto.subtle.importKey(
      "raw",
      keyBytes,
      { name: "HMAC", hash: { name: algorithm } },
      false,
      ["sign"]
    );

    const signature = new Uint8Array(await crypto.subtle.sign("HMAC", hmacKey, counterBuffer));
    const offset = signature[signature.length - 1] & 0x0f;

    const binary =
      ((signature[offset] & 0x7f) << 24) |
      ((signature[offset + 1] & 0xff) << 16) |
      ((signature[offset + 2] & 0xff) << 8) |
      (signature[offset + 3] & 0xff);

    const code = String(binary % Math.pow(10, digits)).padStart(digits, "0");
    const formatted = digits === 6 ? `${code.slice(0, 3)} ${code.slice(3)}` : code;
    return { code, formatted };
  }

  async function generateHotp(config) {
    const digits = Math.min(8, Math.max(6, Number(config.digits) || 6));
    const algorithm = normalizeAlgorithm(config.algorithm);
    const counter = Math.max(0, Math.floor(Number(config.counter) || 0));
    const { code, formatted } = await computeHmacOtp(config.secret, counter, digits, algorithm);
    return { type: "hotp", code, formatted, counter, remaining: null, period: 0 };
  }

  async function generateTotp(config, nowMs = Date.now()) {
    if (normalizeType(config?.type) === "hotp") {
      return generateHotp(config);
    }
    const period = Math.max(10, Number(config.period) || 30);
    const digits = Math.min(8, Math.max(6, Number(config.digits) || 6));
    const algorithm = normalizeAlgorithm(config.algorithm);

    const epochSec = Math.floor(nowMs / 1000);
    const counter = Math.floor(epochSec / period);
    const remaining = period - (epochSec % period);

    const { code, formatted } = await computeHmacOtp(config.secret, counter, digits, algorithm);
    return { type: "totp", code, formatted, counter, remaining, period };
  }

  return {
    parseOtpInput,
    generateTotp,
    generateHotp
  };
})();
