globalThis.VaultPasskey = (() => {
  function bytesToBase64Url(bytes) {
    let binary = "";
    const chunk = 0x8000;
    for (let i = 0; i < bytes.length; i += chunk) {
      binary += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
    }
    return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
  }

  function base64UrlToBytes(str) {
    const clean = String(str || "").replace(/-/g, "+").replace(/_/g, "/");
    const pad = clean.length % 4 === 0 ? "" : "=".repeat(4 - (clean.length % 4));
    const binary = atob(clean + pad);
    const out = new Uint8Array(binary.length);
    for (let i = 0; i < binary.length; i++) {
      out[i] = binary.charCodeAt(i);
    }
    return out;
  }

  function concatBytes(...arrays) {
    const total = arrays.reduce((sum, a) => sum + a.length, 0);
    const out = new Uint8Array(total);
    let offset = 0;
    for (const a of arrays) {
      out.set(a, offset);
      offset += a.length;
    }
    return out;
  }

  async function sha256Bytes(data) {
    const bytes = typeof data === "string" ? new TextEncoder().encode(data) : data;
    const digest = await crypto.subtle.digest("SHA-256", bytes);
    return new Uint8Array(digest);
  }

  async function hashRpId(rpId) {
    const digest = await sha256Bytes(String(rpId || "").toLowerCase().trim());
    return bytesToBase64Url(digest);
  }

  function cborHead(major, n) {
    const m = major << 5;
    if (n < 24) return new Uint8Array([m | n]);
    if (n < 0x100) return new Uint8Array([m | 24, n]);
    if (n < 0x10000) return new Uint8Array([m | 25, (n >>> 8) & 0xff, n & 0xff]);
    return new Uint8Array([
      m | 26,
      (n >>> 24) & 0xff,
      (n >>> 16) & 0xff,
      (n >>> 8) & 0xff,
      n & 0xff
    ]);
  }

  function cborInt(n) {
    if (n >= 0) return cborHead(0, n);
    return cborHead(1, -1 - n);
  }

  function cborBytes(bytes) {
    return concatBytes(cborHead(2, bytes.length), bytes);
  }

  function cborText(str) {
    const encoded = new TextEncoder().encode(str);
    return concatBytes(cborHead(3, encoded.length), encoded);
  }

  function cborMap(pairs) {
    const parts = [cborHead(5, pairs.length)];
    for (const [k, v] of pairs) {
      parts.push(k, v);
    }
    return concatBytes(...parts);
  }

  function rawSignatureToDer(raw64) {
    const encodeInt = (slice) => {
      let i = 0;
      while (i < slice.length - 1 && slice[i] === 0) i++;
      let trimmed = slice.subarray(i);
      if (trimmed[0] & 0x80) {
        trimmed = concatBytes(new Uint8Array([0x00]), trimmed);
      }
      return concatBytes(new Uint8Array([0x02, trimmed.length]), trimmed);
    };

    const r = encodeInt(raw64.subarray(0, 32));
    const s = encodeInt(raw64.subarray(32, 64));
    return concatBytes(new Uint8Array([0x30, r.length + s.length]), r, s);
  }

  async function createPasskey({ rpId, rpName, origin, challengeB64, userIdB64, userName, userDisplayName, credPropsRequested }) {
    const keyPair = await crypto.subtle.generateKey(
      { name: "ECDSA", namedCurve: "P-256" },
      true,
      ["sign", "verify"]
    );

    const privateJwk = await crypto.subtle.exportKey("jwk", keyPair.privateKey);
    const spkiBuf = await crypto.subtle.exportKey("spki", keyPair.publicKey);
    const spkiBytes = new Uint8Array(spkiBuf);

    const xBytes = base64UrlToBytes(privateJwk.x);
    const yBytes = base64UrlToBytes(privateJwk.y);

    const cosePublicKey = cborMap([
      [cborInt(1), cborInt(2)],
      [cborInt(3), cborInt(-7)],
      [cborInt(-1), cborInt(1)],
      [cborInt(-2), cborBytes(xBytes)],
      [cborInt(-3), cborBytes(yBytes)]
    ]);

    const credentialId = new Uint8Array(32);
    crypto.getRandomValues(credentialId);
    const credentialIdB64 = bytesToBase64Url(credentialId);

    const rpIdHash = await sha256Bytes(rpId);
    const flags = new Uint8Array([0x5d]);
    const signCount = new Uint8Array([0, 0, 0, 0]);
    const aaguid = new Uint8Array(16);
    const credIdLen = new Uint8Array([(credentialId.length >>> 8) & 0xff, credentialId.length & 0xff]);

    const authData = concatBytes(rpIdHash, flags, signCount, aaguid, credIdLen, credentialId, cosePublicKey);

    const attestationObject = cborMap([
      [cborText("fmt"), cborText("none")],
      [cborText("attStmt"), cborMap([])],
      [cborText("authData"), cborBytes(authData)]
    ]);

    const clientDataObj = {
      type: "webauthn.create",
      challenge: challengeB64,
      origin,
      crossOrigin: false
    };
    const clientDataBytes = new TextEncoder().encode(JSON.stringify(clientDataObj));

    const record = {
      id: credentialIdB64,
      rpId,
      rpName: rpName || rpId,
      userName: userName || "",
      userDisplayName: userDisplayName || userName || "",
      userHandleB64: userIdB64 || "",
      alg: -7,
      privateJwk,
      createdAt: Date.now()
    };

    const clientExtensionResults = credPropsRequested ? { credProps: { rk: true } } : {};

    const response = {
      id: credentialIdB64,
      rawIdB64: credentialIdB64,
      type: "public-key",
      authenticatorAttachment: "platform",
      clientExtensionResults,
      response: {
        clientDataJSONB64: bytesToBase64Url(clientDataBytes),
        attestationObjectB64: bytesToBase64Url(attestationObject),
        authenticatorDataB64: bytesToBase64Url(authData),
        publicKeyB64: bytesToBase64Url(spkiBytes),
        publicKeyAlgorithm: -7,
        transports: ["internal", "hybrid"]
      }
    };

    return { record, response };
  }

  async function signAssertion({ passkeyRecord, rpId, origin, challengeB64 }) {
    const privateKey = await crypto.subtle.importKey(
      "jwk",
      passkeyRecord.privateJwk,
      { name: "ECDSA", namedCurve: "P-256" },
      false,
      ["sign"]
    );

    const rpIdHash = await sha256Bytes(rpId);
    const flags = new Uint8Array([0x1d]);
    const signCount = new Uint8Array([0, 0, 0, 0]);
    const authData = concatBytes(rpIdHash, flags, signCount);

    const clientDataObj = {
      type: "webauthn.get",
      challenge: challengeB64,
      origin,
      crossOrigin: false
    };
    const clientDataBytes = new TextEncoder().encode(JSON.stringify(clientDataObj));
    const clientDataHash = await sha256Bytes(clientDataBytes);

    const signedPayload = concatBytes(authData, clientDataHash);
    const rawSigBuf = await crypto.subtle.sign(
      { name: "ECDSA", hash: "SHA-256" },
      privateKey,
      signedPayload
    );
    const derSig = rawSignatureToDer(new Uint8Array(rawSigBuf));

    return {
      id: passkeyRecord.id,
      rawIdB64: passkeyRecord.id,
      type: "public-key",
      authenticatorAttachment: "platform",
      clientExtensionResults: {},
      response: {
        clientDataJSONB64: bytesToBase64Url(clientDataBytes),
        authenticatorDataB64: bytesToBase64Url(authData),
        signatureB64: bytesToBase64Url(derSig),
        userHandleB64: passkeyRecord.userHandleB64 || null
      }
    };
  }

  return {
    bytesToBase64Url,
    base64UrlToBytes,
    hashRpId,
    createPasskey,
    signAssertion
  };
})();
