(() => {
  if (window.__vaultKeyPasskeyBridgeLoaded) return;
  window.__vaultKeyPasskeyBridgeLoaded = true;

  if (!navigator.credentials || typeof navigator.credentials.create !== "function") return;

  const CHANNEL = "vaultkey-passkey-v1";
  const origCreate = navigator.credentials.create.bind(navigator.credentials);
  const origGet = navigator.credentials.get.bind(navigator.credentials);
  const pending = new Map();

  function bufferToBase64Url(buf) {
    if (!buf) return "";
    let bytes;
    if (buf instanceof ArrayBuffer) {
      bytes = new Uint8Array(buf);
    } else if (ArrayBuffer.isView(buf)) {
      bytes = new Uint8Array(buf.buffer, buf.byteOffset, buf.byteLength);
    } else {
      return "";
    }
    let binary = "";
    const chunk = 0x8000;
    for (let i = 0; i < bytes.length; i += chunk) {
      binary += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
    }
    return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
  }

  function base64UrlToArrayBuffer(str) {
    if (!str) return null;
    const clean = String(str).replace(/-/g, "+").replace(/_/g, "/");
    const pad = clean.length % 4 === 0 ? "" : "=".repeat(4 - (clean.length % 4));
    const binary = atob(clean + pad);
    const bytes = new Uint8Array(binary.length);
    for (let i = 0; i < binary.length; i++) {
      bytes[i] = binary.charCodeAt(i);
    }
    return bytes.buffer;
  }

  function makeProtoObject(Ctor, descriptors) {
    const obj = typeof Ctor === "function" && Ctor.prototype ? Object.create(Ctor.prototype) : {};
    const normalized = {};
    for (const [key, desc] of Object.entries(descriptors)) {
      normalized[key] = {
        writable: true,
        configurable: true,
        ...desc
      };
    }
    Object.defineProperties(obj, normalized);
    return obj;
  }

  function buildAttestationCredential(data) {
    const rawId = base64UrlToArrayBuffer(data.rawIdB64);
    const clientDataJSON = base64UrlToArrayBuffer(data.response.clientDataJSONB64);
    const attestationObject = base64UrlToArrayBuffer(data.response.attestationObjectB64);
    const authenticatorData = base64UrlToArrayBuffer(data.response.authenticatorDataB64);
    const publicKey = base64UrlToArrayBuffer(data.response.publicKeyB64);
    const transports = Array.isArray(data.response.transports) ? [...data.response.transports] : ["internal"];

    const responseObj = makeProtoObject(window.AuthenticatorAttestationResponse, {
      clientDataJSON: { value: clientDataJSON, enumerable: true },
      attestationObject: { value: attestationObject, enumerable: true },
      getTransports: { value: () => [...transports], enumerable: false },
      getAuthenticatorData: { value: () => authenticatorData.slice(0), enumerable: false },
      getPublicKey: { value: () => publicKey.slice(0), enumerable: false },
      getPublicKeyAlgorithm: { value: () => data.response.publicKeyAlgorithm ?? -7, enumerable: false }
    });

    const extResults = data.clientExtensionResults || {};

    return makeProtoObject(window.PublicKeyCredential, {
      id: { value: data.id, enumerable: true },
      rawId: { value: rawId, enumerable: true },
      type: { value: "public-key", enumerable: true },
      authenticatorAttachment: { value: data.authenticatorAttachment || "platform", enumerable: true },
      response: { value: responseObj, enumerable: true },
      getClientExtensionResults: { value: () => ({ ...extResults }), enumerable: false },
      toJSON: {
        value: () => ({
          id: data.id,
          rawId: data.rawIdB64,
          type: "public-key",
          authenticatorAttachment: data.authenticatorAttachment || "platform",
          clientExtensionResults: { ...extResults },
          response: {
            clientDataJSON: data.response.clientDataJSONB64,
            attestationObject: data.response.attestationObjectB64,
            authenticatorData: data.response.authenticatorDataB64,
            publicKey: data.response.publicKeyB64,
            publicKeyAlgorithm: data.response.publicKeyAlgorithm ?? -7,
            transports: [...transports]
          }
        }),
        enumerable: false
      }
    });
  }

  function buildAssertionCredential(data) {
    const rawId = base64UrlToArrayBuffer(data.rawIdB64);
    const clientDataJSON = base64UrlToArrayBuffer(data.response.clientDataJSONB64);
    const authenticatorData = base64UrlToArrayBuffer(data.response.authenticatorDataB64);
    const signature = base64UrlToArrayBuffer(data.response.signatureB64);
    const userHandle = data.response.userHandleB64 ? base64UrlToArrayBuffer(data.response.userHandleB64) : null;

    const responseObj = makeProtoObject(window.AuthenticatorAssertionResponse, {
      clientDataJSON: { value: clientDataJSON, enumerable: true },
      authenticatorData: { value: authenticatorData, enumerable: true },
      signature: { value: signature, enumerable: true },
      userHandle: { value: userHandle, enumerable: true }
    });

    const extResults = data.clientExtensionResults || {};

    return makeProtoObject(window.PublicKeyCredential, {
      id: { value: data.id, enumerable: true },
      rawId: { value: rawId, enumerable: true },
      type: { value: "public-key", enumerable: true },
      authenticatorAttachment: { value: data.authenticatorAttachment || "platform", enumerable: true },
      response: { value: responseObj, enumerable: true },
      getClientExtensionResults: { value: () => ({ ...extResults }), enumerable: false },
      toJSON: {
        value: () => {
          const resp = {
            clientDataJSON: data.response.clientDataJSONB64,
            authenticatorData: data.response.authenticatorDataB64,
            signature: data.response.signatureB64
          };
          if (data.response.userHandleB64) {
            resp.userHandle = data.response.userHandleB64;
          }
          return {
            id: data.id,
            rawId: data.rawIdB64,
            type: "public-key",
            authenticatorAttachment: data.authenticatorAttachment || "platform",
            clientExtensionResults: { ...extResults },
            response: resp
          };
        },
        enumerable: false
      }
    });
  }

  function sendToRelay(action, payload, signal) {
    return new Promise((resolve, reject) => {
      if (signal?.aborted) {
        reject(new DOMException("The operation was aborted.", "AbortError"));
        return;
      }

      const requestId = `${Date.now()}-${Math.random().toString(36).slice(2)}`;
      const onAbort = () => {
        if (!pending.has(requestId)) return;
        pending.delete(requestId);
        window.postMessage({ channel: CHANNEL, direction: "to-relay", action: "abort", requestId }, window.location.origin);
        reject(new DOMException("The operation was aborted.", "AbortError"));
      };

      if (signal) signal.addEventListener("abort", onAbort, { once: true });

      const timer = setTimeout(() => {
        if (!pending.has(requestId)) return;
        pending.delete(requestId);
        if (signal) signal.removeEventListener("abort", onAbort);
        resolve({ fallback: true });
      }, 120000);

      pending.set(requestId, {
        resolve: (msg) => {
          clearTimeout(timer);
          if (signal) signal.removeEventListener("abort", onAbort);
          resolve(msg);
        }
      });

      window.postMessage(
        {
          channel: CHANNEL,
          direction: "to-relay",
          action,
          requestId,
          payload
        },
        window.location.origin
      );
    });
  }

  window.addEventListener("message", (event) => {
    if (event.source !== window || event.origin !== window.location.origin) return;
    const msg = event.data;
    if (!msg || msg.channel !== CHANNEL || msg.direction !== "to-bridge") return;
    const entry = pending.get(msg.requestId);
    if (!entry) return;
    pending.delete(msg.requestId);
    entry.resolve(msg);
  });

  navigator.credentials.create = async function (options) {
    if (!options || !options.publicKey) {
      return origCreate(options);
    }

    const pk = options.publicKey;
    const params = Array.isArray(pk.pubKeyCredParams) ? pk.pubKeyCredParams : [];
    if (params.length > 0 && !params.some((p) => p && Number(p.alg) === -7)) {
      return origCreate(options);
    }

    const payload = {
      rpId: pk.rp?.id || window.location.hostname,
      rpName: pk.rp?.name || window.location.hostname,
      challengeB64: bufferToBase64Url(pk.challenge),
      userIdB64: bufferToBase64Url(pk.user?.id),
      userName: String(pk.user?.name || ""),
      userDisplayName: String(pk.user?.displayName || pk.user?.name || ""),
      excludeCredentialIds: Array.isArray(pk.excludeCredentials)
        ? pk.excludeCredentials.map((c) => bufferToBase64Url(c?.id)).filter(Boolean)
        : [],
      credPropsRequested: Boolean(pk.extensions?.credProps)
    };

    const reply = await sendToRelay("create", payload, options.signal);
    if (!reply || reply.fallback) {
      return origCreate(options);
    }
    if (reply.error) {
      throw new DOMException(reply.error.message || "Operation cancelled", reply.error.name || "NotAllowedError");
    }
    if (reply.credential) {
      return buildAttestationCredential(reply.credential);
    }
    return origCreate(options);
  };

  navigator.credentials.get = async function (options) {
    if (!options || !options.publicKey || options.mediation === "conditional") {
      return origGet(options);
    }

    const pk = options.publicKey;
    const payload = {
      rpId: pk.rpId || window.location.hostname,
      challengeB64: bufferToBase64Url(pk.challenge),
      allowCredentialIds: Array.isArray(pk.allowCredentials)
        ? pk.allowCredentials.map((c) => bufferToBase64Url(c?.id)).filter(Boolean)
        : []
    };

    const reply = await sendToRelay("get", payload, options.signal);
    if (!reply || reply.fallback) {
      return origGet(options);
    }
    if (reply.error) {
      throw new DOMException(reply.error.message || "Operation cancelled", reply.error.name || "NotAllowedError");
    }
    if (reply.credential) {
      return buildAssertionCredential(reply.credential);
    }
    return origGet(options);
  };
})();
