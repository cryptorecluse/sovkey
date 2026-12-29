window.VaultImporter = (() => {
  const BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  const t = (k, fallback) => (globalThis.VaultI18n ? globalThis.VaultI18n.t(k) : fallback);

  function bytesToBase32(bytes) {
    let bits = 0;
    let value = 0;
    let out = "";
    for (let i = 0; i < bytes.length; i++) {
      value = (value << 8) | bytes[i];
      bits += 8;
      while (bits >= 5) {
        out += BASE32_ALPHABET[(value >>> (bits - 5)) & 31];
        bits -= 5;
      }
    }
    if (bits > 0) {
      out += BASE32_ALPHABET[(value << (5 - bits)) & 31];
    }
    return out;
  }

  function hostFromUrl(urlStr) {
    if (!urlStr) return "";
    try {
      const normalized = /^https?:\/\//i.test(urlStr) ? urlStr : `https://${urlStr}`;
      return new URL(normalized).hostname.replace(/^www\./i, "");
    } catch (_) {
      return urlStr;
    }
  }

  function makeItem({ name, url, username, password, totpRaw, totpObj, notes, tags }) {
    const cleanUrl = String(url || "").trim();
    const cleanName = String(name || "").trim() || hostFromUrl(cleanUrl) || t("untitled", "Untitled");
    const parsedTotp = totpObj || (totpRaw ? window.VaultTotp.parseOtpInput(totpRaw) : null);

    return {
      id: crypto.randomUUID(),
      name: cleanName,
      url: cleanUrl,
      username: String(username || "").trim(),
      password: String(password || ""),
      totp: parsedTotp
        ? {
            type: parsedTotp.type === "hotp" ? "hotp" : "totp",
            secret: parsedTotp.secret,
            digits: parsedTotp.digits || 6,
            period: parsedTotp.period || 30,
            counter: Number(parsedTotp.counter) || 0,
            algorithm: parsedTotp.algorithm || "SHA-1"
          }
        : null,
      tags: Array.isArray(tags) ? tags.map((x) => String(x || "").trim()).filter(Boolean) : [],
      notes: String(notes || "").trim(),
      updatedAt: Date.now()
    };
  }

  function readVarint(buf, state) {
    let result = 0;
    let factor = 1;
    while (state.pos < buf.length) {
      const byte = buf[state.pos++];
      result += (byte & 0x7f) * factor;
      if ((byte & 0x80) === 0) return result;
      factor *= 128;
      if (factor > Number.MAX_SAFE_INTEGER) {
        while (state.pos < buf.length && (buf[state.pos++] & 0x80) !== 0) {}
        return result;
      }
    }
    return result;
  }

  function skipProtobufField(buf, state, wireType) {
    if (wireType === 0) {
      readVarint(buf, state);
    } else if (wireType === 1) {
      state.pos += 8;
    } else if (wireType === 2) {
      const len = readVarint(buf, state);
      state.pos += len;
    } else if (wireType === 5) {
      state.pos += 4;
    } else {
      throw new Error(t("impErrBadFile", "Corrupted Google Authenticator payload"));
    }
  }

  function decodeOtpParameters(buf) {
    const decoder = new TextDecoder("utf-8");
    const state = { pos: 0 };
    const entry = {
      secretBytes: null,
      name: "",
      issuer: "",
      algorithm: 1,
      digits: 1,
      type: 2,
      counter: 0
    };

    while (state.pos < buf.length) {
      const tag = readVarint(buf, state);
      const fieldNum = tag >>> 3;
      const wireType = tag & 7;

      if (fieldNum === 1 && wireType === 2) {
        const len = readVarint(buf, state);
        entry.secretBytes = buf.subarray(state.pos, state.pos + len);
        state.pos += len;
      } else if (fieldNum === 2 && wireType === 2) {
        const len = readVarint(buf, state);
        entry.name = decoder.decode(buf.subarray(state.pos, state.pos + len));
        state.pos += len;
      } else if (fieldNum === 3 && wireType === 2) {
        const len = readVarint(buf, state);
        entry.issuer = decoder.decode(buf.subarray(state.pos, state.pos + len));
        state.pos += len;
      } else if (fieldNum === 4 && wireType === 0) {
        entry.algorithm = readVarint(buf, state);
      } else if (fieldNum === 5 && wireType === 0) {
        entry.digits = readVarint(buf, state);
      } else if (fieldNum === 6 && wireType === 0) {
        entry.type = readVarint(buf, state);
      } else if (fieldNum === 7 && wireType === 0) {
        entry.counter = readVarint(buf, state);
      } else {
        skipProtobufField(buf, state, wireType);
      }
    }

    return entry;
  }

  function parseGoogleMigrationUri(uri) {
    const url = new URL(uri.trim());
    if (url.protocol.toLowerCase() !== "otpauth-migration:") {
      throw new Error(t("impErrBadFile", "Not an otpauth-migration:// URI"));
    }

    let dataParam = url.searchParams.get("data");
    if (!dataParam) {
      throw new Error(t("impErrBadFile", "Missing data parameter in Google Authenticator URI"));
    }

    dataParam = dataParam.replace(/\s+/g, "+").replace(/-/g, "+").replace(/_/g, "/");
    while (dataParam.length % 4 !== 0) dataParam += "=";

    const binary = atob(dataParam);
    const buf = new Uint8Array(binary.length);
    for (let i = 0; i < binary.length; i++) {
      buf[i] = binary.charCodeAt(i);
    }

    const state = { pos: 0 };
    const items = [];
    let skippedHotp = 0;

    while (state.pos < buf.length) {
      const tag = readVarint(buf, state);
      const fieldNum = tag >>> 3;
      const wireType = tag & 7;

      if (fieldNum === 1 && wireType === 2) {
        const len = readVarint(buf, state);
        const sub = buf.subarray(state.pos, state.pos + len);
        state.pos += len;

        const otp = decodeOtpParameters(sub);
        if (!otp.secretBytes || otp.secretBytes.length === 0) continue;
        const isHotp = otp.type === 1;

        const algMap = { 0: "SHA-1", 1: "SHA-1", 2: "SHA-256", 3: "SHA-512" };
        const algorithm = algMap[otp.algorithm] || "SHA-1";
        const digits = otp.digits === 2 ? 8 : 6;
        const secret = bytesToBase32(otp.secretBytes);

        let issuer = (otp.issuer || "").trim();
        let account = (otp.name || "").trim();
        if (account.includes(":")) {
          const [prefix, rest] = account.split(":", 2);
          if (!issuer) issuer = prefix.trim();
          account = rest.trim();
        }

        items.push(
          makeItem({
            name: issuer || account || "Google Authenticator",
            username: account,
            totpObj: { type: isHotp ? "hotp" : "totp", secret, digits, period: 30, counter: isHotp ? (Number(otp.counter) || 0) : 0, algorithm }
          })
        );
      } else {
        skipProtobufField(buf, state, wireType);
      }
    }

    return {
      type: "items",
      formatName: "Google Authenticator",
      items
    };
  }

  function parseCsvRows(text) {
    const rows = [];
    let row = [];
    let field = "";
    let inQuotes = false;

    for (let i = 0; i < text.length; i++) {
      const ch = text[i];
      const next = text[i + 1];

      if (inQuotes) {
        if (ch === '"' && next === '"') {
          field += '"';
          i++;
        } else if (ch === '"') {
          inQuotes = false;
        } else {
          field += ch;
        }
      } else {
        if (ch === '"') {
          inQuotes = true;
        } else if (ch === ",") {
          row.push(field);
          field = "";
        } else if (ch === "\r" && next === "\n") {
          row.push(field);
          rows.push(row);
          row = [];
          field = "";
          i++;
        } else if (ch === "\n" || ch === "\r") {
          row.push(field);
          rows.push(row);
          row = [];
          field = "";
        } else {
          field += ch;
        }
      }
    }

    if (field.length > 0 || row.length > 0) {
      row.push(field);
      rows.push(row);
    }

    return rows.filter((r) => r.some((cell) => cell.trim() !== ""));
  }

  function cleanIdentityObj(raw) {
    if (!raw || typeof raw !== "object") return null;
    const obj = {
      fullName: String(raw.fullName || "").trim(),
      email: String(raw.email || "").trim(),
      phone: String(raw.phone || "").trim(),
      company: String(raw.company || "").trim(),
      address: String(raw.address || "").trim(),
      city: String(raw.city || "").trim(),
      postalCode: String(raw.postalCode || "").trim(),
      country: String(raw.country || "").trim(),
      idNumber: String(raw.idNumber || "").trim()
    };
    return Object.values(obj).some(Boolean) ? obj : null;
  }

  function parseJsonImport(data) {
    if (
      data &&
      (data.format === "sovkey-encrypted" || data.format === "vaultkey-encrypted") &&
      data.salt &&
      data.iv &&
      data.data
    ) {
      return { type: "backup", bundle: data };
    }

    const items = [];

    // 1. SovKey / VaultKey Plaintext JSON (extension & Android formats)
    const plainFormats = new Set(["sovkey-plaintext", "vaultkey-plaintext", "sovkey-plain-json", "vaultkey-plain-json"]);
    if (data && plainFormats.has(data.format) && Array.isArray(data.items)) {
      for (const entry of data.items) {
        if (!entry || entry.deletedAt) continue;
        const tVal = entry.type === "note" ? "note" : entry.type === "card" ? "card" : entry.type === "identity" ? "identity" : "login";
        const isLogin = tVal === "login";
        const totpObj =
          isLogin && entry.totp?.secret
            ? {
                type: entry.totp.type === "hotp" ? "hotp" : "totp",
                secret: entry.totp.secret,
                digits: Number(entry.totp.digits) || 6,
                period: Number(entry.totp.period) || 30,
                counter: Number(entry.totp.counter) || 0,
                algorithm: entry.totp.algorithm || "SHA-1"
              }
            : null;
        items.push({
          id: entry.id || crypto.randomUUID(),
          type: tVal,
          card: tVal === "card" && entry.card ? entry.card : null,
          identity: tVal === "identity" ? cleanIdentityObj(entry.identity) : null,
          attachments: Array.isArray(entry.attachments) ? entry.attachments : [],
          name: String(entry.name || "").trim() || t("untitled", "Untitled"),
          url: isLogin ? String(entry.url || "").trim() : "",
          urlMatchMode: isLogin ? (entry.urlMatchMode || "base") : "base",
          ssoProvider: isLogin ? String(entry.ssoProvider || "") : "",
          username: isLogin ? String(entry.username || "").trim() : "",
          password: isLogin ? String(entry.password || "") : "",
          passwordHistory: Array.isArray(entry.passwordHistory) ? entry.passwordHistory.slice(0, 5) : [],
          customFields: Array.isArray(entry.customFields) ? entry.customFields : [],
          tags: Array.isArray(entry.tags) ? entry.tags : [],
          totp: totpObj,
          passkeys: Array.isArray(entry.passkeys) ? entry.passkeys : [],
          favorite: Boolean(entry.favorite),
          notes: String(entry.notes || "").trim(),
          lastUsedAt: Number(entry.lastUsedAt) || 0,
          updatedAt: Number(entry.updatedAt) || Date.now()
        });
      }
      return { type: "items", formatName: "SovKey JSON", items };
    }

    // 2. Proton Pass JSON export ({ vaults: { ...: { items: [...] } } })
    if (data && data.vaults && typeof data.vaults === "object" && !Array.isArray(data.vaults)) {
      for (const vaultObj of Object.values(data.vaults)) {
        const vName = String(vaultObj?.name || "").trim();
        const vItems = Array.isArray(vaultObj?.items) ? vaultObj.items : [];
        for (const entry of vItems) {
          if (entry?.state === 2) continue;
          const meta = entry?.data?.metadata || {};
          const content = entry?.data?.content || {};
          const pType = String(entry?.data?.type || "").toLowerCase();
          const name = String(meta.name || "").trim() || t("untitled", "Untitled");
          const notes = String(meta.note || "").trim();
          const tags = vName && vName.toLowerCase() !== "personal" ? [vName] : [];

          if (pType === "note") {
            items.push({
              id: crypto.randomUUID(),
              type: "note",
              name,
              url: "",
              username: "",
              password: "",
              totp: null,
              passkeys: [],
              tags,
              notes,
              updatedAt: Date.now()
            });
          } else if (pType === "creditcard") {
            const num = globalThis.VaultCrypto.cleanCardNumber(content.number || "");
            const expParts = String(content.expirationDate || "").split("-");
            items.push({
              id: crypto.randomUUID(),
              type: "card",
              name,
              url: "",
              username: "",
              password: "",
              totp: null,
              passkeys: [],
              tags,
              card: {
                number: num,
                holder: String(content.cardholderName || "").trim(),
                expMonth: (expParts[1] || "").padStart(2, "0").slice(-2),
                expYear: (expParts[0] || "").slice(-2),
                cvv: String(content.verificationNumber || "").trim(),
                pin: String(content.pin || "").trim(),
                brand: globalThis.VaultCrypto.detectCardBrand(num)
              },
              notes,
              updatedAt: Date.now()
            });
          } else if (pType === "identity") {
            items.push({
              id: crypto.randomUUID(),
              type: "identity",
              name,
              url: "",
              username: "",
              password: "",
              totp: null,
              passkeys: [],
              tags,
              identity: cleanIdentityObj({
                fullName: content.fullName || [content.firstName, content.lastName].filter(Boolean).join(" "),
                email: content.email,
                phone: content.phoneNumber,
                company: content.organization,
                address: content.streetAddress,
                city: content.city,
                postalCode: content.zipOrPostalCode,
                country: content.countryOrRegion,
                idNumber: content.passportNumber || content.socialSecurityNumber
              }),
              notes,
              updatedAt: Date.now()
            });
          } else if (pType === "login") {
            const urls = Array.isArray(content.urls) ? content.urls.filter(Boolean).join("\n") : "";
            items.push(
              makeItem({
                name,
                url: urls,
                username: content.itemEmail || content.itemUsername || content.username || "",
                password: content.password || "",
                totpRaw: content.totpUri || "",
                notes,
                tags
              })
            );
          }
        }
      }
      if (items.length > 0) {
        return { type: "items", formatName: "Proton Pass JSON", items };
      }
    }

    // 3. Bitwarden JSON export (Logins + Notes + Cards + Identities)
    if (Array.isArray(data.items)) {
      for (const entry of data.items) {
        if (entry.type === 2) {
          items.push({
            id: crypto.randomUUID(),
            type: "note",
            name: entry.name || t("untitled", "Untitled"),
            url: "",
            username: "",
            password: "",
            totp: null,
            passkeys: [],
            favorite: Boolean(entry.favorite),
            notes: entry.notes || "",
            updatedAt: Date.now()
          });
          continue;
        }
        if (entry.type === 3 && entry.card) {
          const num = globalThis.VaultCrypto.cleanCardNumber(entry.card.number || "");
          items.push({
            id: crypto.randomUUID(),
            type: "card",
            name: entry.name || entry.card.brand || "Card",
            url: "",
            username: "",
            password: "",
            totp: null,
            passkeys: [],
            card: {
              number: num,
              holder: String(entry.card.cardholderName || "").trim(),
              expMonth: String(entry.card.expMonth || "").padStart(2, "0").slice(-2),
              expYear: String(entry.card.expYear || "").trim().slice(-2),
              cvv: String(entry.card.code || "").trim(),
              pin: "",
              brand: entry.card.brand || globalThis.VaultCrypto.detectCardBrand(num)
            },
            favorite: Boolean(entry.favorite),
            notes: entry.notes || "",
            updatedAt: Date.now()
          });
          continue;
        }
        if (entry.type === 4 && entry.identity) {
          const idObj = entry.identity;
          const fullName = [idObj.firstName, idObj.middleName, idObj.lastName].filter(Boolean).join(" ").trim();
          items.push({
            id: crypto.randomUUID(),
            type: "identity",
            name: entry.name || fullName || "Identity",
            url: "",
            username: "",
            password: "",
            totp: null,
            passkeys: [],
            identity: cleanIdentityObj({
              fullName,
              email: idObj.email,
              phone: idObj.phone,
              company: idObj.company,
              address: [idObj.address1, idObj.address2].filter(Boolean).join(", "),
              city: idObj.city,
              postalCode: idObj.postalCode,
              country: idObj.country,
              idNumber: idObj.passportNumber || idObj.ssn || idObj.licenseNumber
            }),
            favorite: Boolean(entry.favorite),
            notes: entry.notes || "",
            updatedAt: Date.now()
          });
          continue;
        }
        if (entry.type && entry.type !== 1) continue;
        const login = entry.login || {};
        const uris = Array.isArray(login.uris)
          ? login.uris.map((u) => u?.uri).filter(Boolean).join("\n")
          : "";
        items.push(
          makeItem({
            name: entry.name,
            url: uris,
            username: login.username,
            password: login.password,
            totpRaw: login.totp,
            notes: entry.notes
          })
        );
      }
      return { type: "items", formatName: "Bitwarden JSON", items };
    }

    // 4. Aegis JSON (TOTP & HOTP)
    if (data.db && Array.isArray(data.db.entries)) {
      for (const entry of data.db.entries) {
        if ((entry.type !== "totp" && entry.type !== "hotp") || !entry.info?.secret) continue;
        const parsed = window.VaultTotp.parseOtpInput(entry.info.secret);
        if (!parsed) continue;
        parsed.type = entry.type === "hotp" ? "hotp" : "totp";
        parsed.digits = entry.info.digits || 6;
        parsed.period = entry.info.period || 30;
        parsed.counter = Number(entry.info.counter) || 0;
        parsed.algorithm = entry.info.algo || "SHA-1";
        items.push(
          makeItem({
            name: entry.issuer || entry.name,
            username: entry.name,
            totpObj: parsed
          })
        );
      }
      return { type: "items", formatName: "Aegis JSON", items };
    }

    // 5. 2FAS JSON
    if (Array.isArray(data.services)) {
      for (const svc of data.services) {
        if (!svc.secret) continue;
        const parsed = window.VaultTotp.parseOtpInput(svc.secret);
        if (!parsed) continue;
        const isHotp = String(svc.otp?.tokenType || "").toUpperCase() === "HOTP";
        parsed.type = isHotp ? "hotp" : "totp";
        parsed.digits = svc.otp?.digits || 6;
        parsed.period = svc.otp?.period || 30;
        parsed.counter = Number(svc.otp?.counter) || 0;
        parsed.algorithm = svc.otp?.algorithm || "SHA-1";
        items.push(
          makeItem({
            name: svc.name || svc.otp?.issuer,
            username: svc.otp?.account || "",
            totpObj: parsed
          })
        );
      }
      return { type: "items", formatName: "2FAS JSON", items };
    }

    throw new Error(t("impErrBadFile", "Unsupported JSON file"));
  }

  function parseCsvImport(text) {
    const rows = parseCsvRows(text);
    if (rows.length < 2) {
      throw new Error(t("impErrBadFile", "Empty CSV file"));
    }

    const headers = rows[0].map((h) => h.trim().toLowerCase());
    const has = (col) => headers.includes(col);
    const findCol = (...names) => headers.findIndex((h) => names.includes(h));

    let formatName = "CSV";
    if (has("httprealm") || has("formactionorigin") || has("timecreated")) {
      formatName = "Firefox CSV";
    } else if (has("login_uri") && has("login_username")) {
      formatName = "Bitwarden CSV";
    } else if (has("group") && has("title") && has("url") && has("totp")) {
      formatName = "KeePassXC CSV";
    } else if (has("otpauth") || (has("title") && has("url") && has("tags"))) {
      formatName = "1Password CSV";
    } else if (has("vault") && has("totp") && has("name")) {
      formatName = "Proton Pass CSV";
    } else if (has("name") && has("url") && has("username") && has("password")) {
      formatName = "Chrome / Brave CSV";
    }

    const idxName = findCol("name", "title", "service", "account");
    const idxUrl = findCol("url", "login_uri", "origin", "website", "uri", "urls");
    const idxUser = findCol("username", "login_username", "login", "email", "user");
    const idxPass = findCol("password", "login_password", "pass");
    const idxTotp = findCol("totp", "login_totp", "otp", "otpauth", "secret", "one-time password");
    const idxNote = findCol("note", "notes", "comment", "extra");
    const idxTags = findCol("tags", "tag", "group", "folder", "vault");

    if (idxUrl === -1 && idxUser === -1 && idxPass === -1 && idxTotp === -1) {
      throw new Error(t("impErrBadFile", "Invalid CSV columns"));
    }

    const items = [];
    for (let i = 1; i < rows.length; i++) {
      const r = rows[i];
      const url = idxUrl >= 0 ? (r[idxUrl] || "") : "";
      const username = idxUser >= 0 ? (r[idxUser] || "") : "";
      const password = idxPass >= 0 ? (r[idxPass] || "") : "";
      const totpRaw = idxTotp >= 0 ? (r[idxTotp] || "") : "";
      const name = idxName >= 0 ? (r[idxName] || "") : "";
      const notes = idxNote >= 0 ? (r[idxNote] || "") : "";
      const rawTagCell = idxTags >= 0 ? (r[idxTags] || "") : "";
      const tags = rawTagCell
        .split(/[,;/]/)
        .map((s) => s.trim())
        .filter((s) => s && s.toLowerCase() !== "root" && s.toLowerCase() !== "personal");

      if (!url && !username && !password && !totpRaw && !notes) continue;
      items.push(makeItem({ name, url, username, password, totpRaw, notes, tags }));
    }

    return { type: "items", formatName, items };
  }

  function parseOtpText(rawText) {
    const lines = String(rawText || "")
      .split(/\r?\n/)
      .map((l) => l.trim())
      .filter(Boolean);

    const items = [];
    let hasMigration = false;
    let hasStandard = false;

    for (const line of lines) {
      const lower = line.toLowerCase();
      if (lower.startsWith("otpauth-migration://")) {
        const res = parseGoogleMigrationUri(line);
        items.push(...res.items);
        hasMigration = true;
      } else if (lower.startsWith("otpauth://")) {
        const parsed = window.VaultTotp.parseOtpInput(line);
        if (!parsed) continue;
        hasStandard = true;
        items.push(
          makeItem({
            name: parsed.issuer || parsed.account || "2FA",
            username: parsed.account,
            totpObj: parsed
          })
        );
      }
    }

    if (items.length === 0) {
      throw new Error(t("impErrBadFile", "No valid otpauth links"));
    }

    const formatName = hasMigration && !hasStandard
      ? "Google Authenticator"
      : hasMigration && hasStandard
        ? "Google Authenticator + otpauth://"
        : "otpauth://";

    return { type: "items", formatName, items };
  }

  function parseImportFile(filename, rawText) {
    const text = String(rawText || "").replace(/^\uFEFF/, "").trim();
    if (!text) throw new Error(t("impErrBadFile", "File is empty"));

    if (text.startsWith("{") || filename.toLowerCase().endsWith(".json")) {
      const parsedJson = JSON.parse(text);
      return parseJsonImport(parsedJson);
    }

    if (/^otpauth(-migration)?:\/\//im.test(text) && !text.includes(",")) {
      return parseOtpText(text);
    }

    return parseCsvImport(text);
  }

  return {
    parseImportFile,
    parseOtpText,
    parseGoogleMigrationUri
  };
})();
