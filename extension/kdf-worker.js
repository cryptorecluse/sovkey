/* SovKey Off-Thread Argon2id Web Worker (Zero UI Freeze) */
importScripts("crypto.js");

self.onmessage = (ev) => {
  const { id, passwordBytes, saltBytes, params } = ev.data || {};
  try {
    const pwd = passwordBytes instanceof Uint8Array ? passwordBytes : new Uint8Array(passwordBytes || []);
    const salt = saltBytes instanceof Uint8Array ? saltBytes : new Uint8Array(saltBytes || []);
    const raw = globalThis.VaultCrypto.argon2idRaw(pwd, salt, {
      memoryKiB: Number(params?.memoryKiB) || 65536,
      iterations: Number(params?.iterations) || 3,
      parallelism: Number(params?.parallelism) || 1,
      outLen: 32
    });
    const outBuf = raw.buffer.slice(raw.byteOffset, raw.byteOffset + raw.byteLength);
    raw.fill(0);
    pwd.fill(0);
    self.postMessage({ id, ok: true, keyBuf: outBuf }, [outBuf]);
  } catch (err) {
    self.postMessage({ id, ok: false, error: err?.message || "Argon2id worker error" });
  }
};
