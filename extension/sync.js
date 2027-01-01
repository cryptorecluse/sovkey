globalThis.VaultSync = (() => {
  const PRESET_URLS = {
    github_gist: "",
    custom: ""
  };

  function getItemTimestamp(item) {
    return Math.max(Number(item?.updatedAt) || 0, Number(item?.deletedAt) || 0);
  }

  function mergePasskeys(listA, listB) {
    const map = new Map();
    for (const pk of [...(Array.isArray(listA) ? listA : []), ...(Array.isArray(listB) ? listB : [])]) {
      if (!pk?.id) continue;
      if (!map.has(pk.id)) map.set(pk.id, pk);
    }
    return Array.from(map.values());
  }

  function mergePassHistory(histA, histB) {
    const map = new Map();
    for (const h of [...(Array.isArray(histA) ? histA : []), ...(Array.isArray(histB) ? histB : [])]) {
      if (!h?.value) continue;
      const prev = map.get(h.value);
      if (!prev || (Number(h.changedAt) || 0) > (Number(prev.changedAt) || 0)) {
        map.set(h.value, h);
      }
    }
    return Array.from(map.values())
      .sort((a, b) => (Number(b.changedAt) || 0) - (Number(a.changedAt) || 0))
      .slice(0, 5);
  }

  function newestPasskeyCreatedAt(passkeys) {
    if (!Array.isArray(passkeys)) return 0;
    let maxTs = 0;
    for (const pk of passkeys) {
      const ts = Number(pk?.createdAt) || 0;
      if (ts > maxTs) maxTs = ts;
    }
    return maxTs;
  }

  function mergeTwoItems(localItem, remoteItem) {
    const localTs = getItemTimestamp(localItem);
    const remoteTs = getItemTimestamp(remoteItem);
    let winner = remoteTs > localTs ? { ...remoteItem } : { ...localItem };
    const loser = remoteTs > localTs ? localItem : remoteItem;

    // If winner is trashed, revive if active peer gained a newer Passkey after deletion
    if (winner.deletedAt && !loser.deletedAt) {
      const loserNewestPk = newestPasskeyCreatedAt(loser.passkeys);
      if (loserNewestPk > Number(winner.deletedAt || 0)) {
        winner = {
          ...loser,
          deletedAt: undefined,
          updatedAt: Math.max(localTs, remoteTs, loserNewestPk)
        };
      }
    }

    // Never silently drop Passkeys, Password History, or roll back HOTP counter during multi-device edits
    if (!winner.deletedAt) {
      winner.passkeys = mergePasskeys(winner.passkeys, loser.passkeys);
      winner.passwordHistory = mergePassHistory(winner.passwordHistory, loser.passwordHistory);
      if (
        winner.totp?.type === "hotp" &&
        loser.totp?.type === "hotp" &&
        winner.totp.secret === loser.totp.secret
      ) {
        winner.totp = {
          ...winner.totp,
          counter: Math.max(Number(winner.totp.counter) || 0, Number(loser.totp.counter) || 0)
        };
      }
    }
    winner.lastUsedAt = Math.max(Number(localItem.lastUsedAt) || 0, Number(remoteItem.lastUsedAt) || 0);

    const localPkSig = JSON.stringify(Array.isArray(localItem.passkeys) ? localItem.passkeys.map((p) => p?.id) : []);
    const winnerPkSig = JSON.stringify(Array.isArray(winner.passkeys) ? winner.passkeys.map((p) => p?.id) : []);
    const localTagsSig = JSON.stringify(Array.isArray(localItem.tags) ? localItem.tags : []);
    const winnerTagsSig = JSON.stringify(Array.isArray(winner.tags) ? winner.tags : []);
    const changedFromLocal =
      remoteTs > localTs ||
      localPkSig !== winnerPkSig ||
      localTagsSig !== winnerTagsSig ||
      Number(localItem.totp?.counter || 0) !== Number(winner.totp?.counter || 0) ||
      Boolean(localItem.deletedAt) !== Boolean(winner.deletedAt);

    return {
      item: winner,
      changedFromLocal
    };
  }

  function mergeVaults(localVault, remoteVault) {
    const localItems = Array.isArray(localVault?.items) ? localVault.items : [];
    const remoteItems = Array.isArray(remoteVault?.items) ? remoteVault.items : [];

    const byId = new Map();
    for (const item of localItems) {
      if (item?.id) byId.set(item.id, item);
    }

    let added = 0;
    let updated = 0;
    let kept = 0;

    for (const rItem of remoteItems) {
      if (!rItem?.id) continue;
      const lItem = byId.get(rItem.id);
      if (!lItem) {
        byId.set(rItem.id, { ...rItem });
        if (!rItem.deletedAt) added++;
      } else {
        const res = mergeTwoItems(lItem, rItem);
        byId.set(rItem.id, res.item);
        if (res.changedFromLocal) updated++;
        else kept++;
      }
    }

    // Merge encrypted vault.meta (alias, webdav) preserving configured values
    const localMeta = localVault?.meta && typeof localVault.meta === "object" ? localVault.meta : {};
    const remoteMeta = remoteVault?.meta && typeof remoteVault.meta === "object" ? remoteVault.meta : {};
    const mergedMeta = { ...remoteMeta, ...localMeta };

    if (remoteMeta.alias?.apiKey && !localMeta.alias?.apiKey) {
      mergedMeta.alias = remoteMeta.alias;
    }
    if (remoteMeta.webdav?.url && !localMeta.webdav?.url) {
      mergedMeta.webdav = remoteMeta.webdav;
    }

    return {
      vault: {
        items: Array.from(byId.values()),
        meta: mergedMeta
      },
      stats: { added, updated, kept }
    };
  }

  // --- Decrypt remote bundle (handles same-salt automatically or cross-salt with masterPassword) ---
  async function decryptIncomingBundle(bundle, localAesKey, localSaltBytes, masterPassword = "", localKdfParams = null) {
    if (!globalThis.VaultCrypto.isValidBundle(bundle)) {
      throw new Error("Invalid encrypted SovKey bundle");
    }

    const remoteKdf = globalThis.VaultCrypto.kdfParamsFromBundle(bundle);
    const localSaltB64 = localSaltBytes ? globalThis.VaultCrypto.bytesToBase64(localSaltBytes) : "";
    const localKdfName = localKdfParams?.kdf || "";
    const kdfMatches = !localKdfName || localKdfName === remoteKdf.kdf;

    if (bundle.salt === localSaltB64 && localAesKey && kdfMatches) {
      try {
        const vault = await globalThis.VaultCrypto.decryptVault(bundle, localAesKey);
        return { ok: true, vault, remoteKdfParams: remoteKdf };
      } catch (_) {
        // Fall through if password changed while salt somehow collided
      }
    }

    if (!masterPassword) {
      return { ok: false, needMasterPassword: true };
    }

    try {
      const { vault, aesKey: remoteKey, saltBytes: remoteSalt, kdfParams, headerHealed } =
        await globalThis.VaultCrypto.decryptBundleWithPassword(bundle, masterPassword);
      const saltAdopted = bundle.salt !== localSaltB64 || localKdfName !== kdfParams.kdf || headerHealed;
      return {
        ok: true,
        vault,
        remoteKdfParams: kdfParams,
        adoptedAesKey: saltAdopted ? remoteKey : null,
        adoptedSaltBytes: saltAdopted ? remoteSalt : null,
        adoptedKdfParams: saltAdopted ? kdfParams : null,
        saltAdopted,
        headerHealed
      };
    } catch (_) {
      throw new Error("Incorrect master password for incoming vault");
    }
  }

  function vaultContentSignature(vaultObj) {
    const items = Array.isArray(vaultObj?.items) ? vaultObj.items : [];
    const sorted = items
      .filter((it) => it && it.id)
      .slice()
      .sort((a, b) => String(a.id).localeCompare(String(b.id)))
      .map((it) => ({
        id: it.id,
        type: it.type || "login",
        name: it.name || "",
        url: it.url || "",
        urlMatchMode: it.urlMatchMode || "base",
        ssoProvider: it.ssoProvider || "",
        username: it.username || "",
        password: it.password || "",
        hibpBreached: Boolean(it.hibpBreached),
        passwordHistory: Array.isArray(it.passwordHistory) ? it.passwordHistory : [],
        customFields: Array.isArray(it.customFields) ? it.customFields : [],
        totp: it.totp || null,
        card: it.card || null,
        identity: it.identity || null,
        attachments: Array.isArray(it.attachments)
          ? it.attachments.map((a) => ({ id: a?.id || "", name: a?.name || "", size: Number(a?.size) || 0, gz: Boolean(a?.gz), len: (a?.data || "").length }))
          : [],
        passkeys: Array.isArray(it.passkeys) ? it.passkeys : [],
        tags: Array.isArray(it.tags) ? it.tags : [],
        favorite: Boolean(it.favorite),
        notes: it.notes || "",
        updatedAt: Number(it.updatedAt) || 0,
        deletedAt: it.deletedAt == null ? null : Number(it.deletedAt)
      }));
    const alias = vaultObj?.meta?.alias || null;
    return JSON.stringify({ items: sorted, alias });
  }

  const GIST_FILENAME = "sovkey-vault.skdb";
  const LEGACY_GIST_FILENAME = "vaultkey-vault.vkdb";
  const GIST_DESCRIPTION = "SovKey Encrypted Vault (Argon2id + AES-256-GCM)";

  function isSyncConfigured(cfg) {
    if (!cfg || !cfg.preset || cfg.preset === "off") return false;
    if (cfg.preset === "github_gist") return Boolean(String(cfg.password || "").trim());
    return Boolean(String(cfg.url || "").trim());
  }

  function extractGistId(raw) {
    const s = String(raw || "").trim();
    if (!s) return "";
    const urlMatch = s.match(/\/([a-f0-9]{10,64})(?:\/|$|\?|#)/i);
    if (urlMatch) return urlMatch[1];
    if (/^[a-f0-9]{10,64}$/i.test(s)) return s;
    return "";
  }

  function buildGithubPairCode(gistId, token) {
    const cleanId = extractGistId(gistId);
    const cleanToken = String(token || "").trim();
    if (!cleanToken) return "";
    return `SKGH:${cleanId}:${cleanToken}`;
  }

  function parseGithubPairCode(raw) {
    const m = String(raw || "").trim().match(/^(?:SKGH|VKGH):([a-f0-9]{0,64}):(\S+)$/i);
    if (!m) return null;
    return { gistId: m[1] || "", token: m[2] };
  }

  async function fetchGistVaultForSetup({ token, gistId = "", masterPassword }) {
    const cleanToken = String(token || "").trim();
    if (!cleanToken) throw new Error("GitHub token is required");
    if (!masterPassword) throw new Error("Master password is required");

    const ghHeaders = {
      "Authorization": `Bearer ${cleanToken}`,
      "Accept": "application/vnd.github+json",
      "X-GitHub-Api-Version": "2022-11-28"
    };

    async function readGhErr(resp) {
      try {
        const j = await resp.json();
        if (j?.message) return j.message;
      } catch (_) {}
      return `HTTP ${resp.status}`;
    }

    let resolvedId = extractGistId(gistId);
    if (!resolvedId) {
      const listResp = await fetch("https://api.github.com/gists?per_page=100", {
        method: "GET",
        headers: ghHeaders,
        credentials: "omit",
        cache: "no-store"
      });
      if (listResp.status === 401 || listResp.status === 403) {
        throw new Error(`GitHub auth failed (HTTP ${listResp.status}): ${await readGhErr(listResp)}`);
      }
      if (!listResp.ok) {
        throw new Error(`GitHub list failed (HTTP ${listResp.status}): ${await readGhErr(listResp)}`);
      }
      const list = await listResp.json();
      if (Array.isArray(list)) {
        const hasVaultFile = (g) => Boolean(g && g.files && (g.files[GIST_FILENAME] || g.files[LEGACY_GIST_FILENAME]));
        const match =
          list.find((g) => g && g.public === false && g.files && g.files[GIST_FILENAME]) ||
          list.find((g) => g && g.public === false && hasVaultFile(g)) ||
          list.find((g) => hasVaultFile(g));
        if (match?.id) resolvedId = String(match.id);
      }
    }

    if (!resolvedId) {
      throw new Error("SovKey Gist (sovkey-vault.skdb) not found on this GitHub account");
    }

    const getResp = await fetch(`https://api.github.com/gists/${encodeURIComponent(resolvedId)}`, {
      method: "GET",
      headers: ghHeaders,
      credentials: "omit",
      cache: "no-store"
    });
    if (getResp.status === 401 || getResp.status === 403) {
      throw new Error(`GitHub auth failed (HTTP ${getResp.status}): ${await readGhErr(getResp)}`);
    }
    if (!getResp.ok) {
      throw new Error(`GitHub download failed (HTTP ${getResp.status}): ${await readGhErr(getResp)}`);
    }

    const gistData = await getResp.json();
    const fileObj = gistData?.files?.[GIST_FILENAME] || gistData?.files?.[LEGACY_GIST_FILENAME];
    let content = fileObj?.content || "";
    if (fileObj?.truncated && fileObj?.raw_url) {
      const rawResp = await fetch(fileObj.raw_url, { method: "GET", credentials: "omit", cache: "no-store" });
      if (rawResp.ok) content = await rawResp.text();
    }
    if (!String(content).trim()) {
      throw new Error("Remote Gist file is empty");
    }

    let remoteBundle;
    try {
      remoteBundle = JSON.parse(content);
    } catch (_) {
      throw new Error("Remote Gist file is not a valid SovKey JSON");
    }
    if (!globalThis.VaultCrypto.isValidBundle(remoteBundle)) {
      throw new Error("Invalid encrypted SovKey bundle");
    }

    let aesKey, remoteSalt, kdfParams, vault;
    try {
      const unlocked = await globalThis.VaultCrypto.decryptBundleWithPassword(remoteBundle, masterPassword);
      aesKey = unlocked.aesKey;
      remoteSalt = unlocked.saltBytes;
      kdfParams = unlocked.kdfParams;
      vault = unlocked.vault;
    } catch (_) {
      throw new Error("Incorrect master password");
    }

    if (!vault || typeof vault !== "object") vault = { items: [] };
    if (!Array.isArray(vault.items)) vault.items = [];
    if (!vault.meta || typeof vault.meta !== "object") vault.meta = {};
    vault.meta.webdav = {
      preset: "github_gist",
      url: resolvedId,
      username: "",
      password: cleanToken,
      autoSync: true
    };

    return {
      ok: true,
      vault,
      aesKey,
      saltBytes: remoteSalt,
      kdfParams,
      gistId: resolvedId,
      syncedAt: Date.now()
    };
  }

  async function githubGistSync({ config, localVault, localAesKey, localSaltBytes, localKdfParams = null, masterPassword = "" }) {
    const token = String(config?.password || "").trim();
    if (!token) throw new Error("GitHub token is required");

    const ghHeaders = {
      "Authorization": `Bearer ${token}`,
      "Accept": "application/vnd.github+json",
      "X-GitHub-Api-Version": "2022-11-28"
    };

    async function readGhErr(resp) {
      try {
        const j = await resp.json();
        if (j?.message) return j.message;
      } catch (_) {}
      return `HTTP ${resp.status}`;
    }

    let gistId = extractGistId(config?.url);

    // 1. Auto-discover existing secret SovKey gist if Gist ID is blank
    if (!gistId) {
      const listResp = await fetch("https://api.github.com/gists?per_page=100", {
        method: "GET",
        headers: ghHeaders,
        credentials: "omit",
        cache: "no-store"
      });
      if (listResp.status === 401 || listResp.status === 403) {
        const msg = await readGhErr(listResp);
        throw new Error(`GitHub auth failed (HTTP ${listResp.status}): ${msg}`);
      }
      if (!listResp.ok) {
        const msg = await readGhErr(listResp);
        throw new Error(`GitHub list failed (HTTP ${listResp.status}): ${msg}`);
      }
      const list = await listResp.json();
      if (Array.isArray(list)) {
        const hasVaultFile = (g) => Boolean(g && g.files && (g.files[GIST_FILENAME] || g.files[LEGACY_GIST_FILENAME]));
        const match =
          list.find((g) => g && g.public === false && g.files && g.files[GIST_FILENAME]) ||
          list.find((g) => g && g.public === false && hasVaultFile(g)) ||
          list.find((g) => hasVaultFile(g));
        if (match?.id) gistId = String(match.id);
      }
    }

    const localSig = vaultContentSignature(localVault);
    const localSaltB64 = globalThis.VaultCrypto.bytesToBase64(localSaltBytes);
    let mergedVault = localVault;
    let remoteVault = null;
    let remoteSaltMatches = false;
    let remoteHasPrimaryFile = true;
    let activeAesKey = localAesKey;
    let activeSaltBytes = localSaltBytes;
    let activeKdfParams = localKdfParams || globalThis.VaultCrypto.ARGON2ID_DEFAULTS;
    let saltAdopted = false;
    let stats = { added: 0, updated: 0, kept: Array.isArray(localVault?.items) ? localVault.items.length : 0 };

    // 2. Download & merge existing gist content
    if (gistId) {
      const getResp = await fetch(`https://api.github.com/gists/${encodeURIComponent(gistId)}`, {
        method: "GET",
        headers: ghHeaders,
        credentials: "omit",
        cache: "no-store"
      });
      if (getResp.status === 404) {
        gistId = "";
      } else if (getResp.status === 401 || getResp.status === 403) {
        const msg = await readGhErr(getResp);
        throw new Error(`GitHub auth failed (HTTP ${getResp.status}): ${msg}`);
      } else if (!getResp.ok) {
        const msg = await readGhErr(getResp);
        throw new Error(`GitHub download failed (HTTP ${getResp.status}): ${msg}`);
      } else {
        const gistData = await getResp.json();
        remoteHasPrimaryFile = Boolean(gistData?.files?.[GIST_FILENAME]);
        const fileObj = gistData?.files?.[GIST_FILENAME] || gistData?.files?.[LEGACY_GIST_FILENAME];
        let content = fileObj?.content || "";
        if (fileObj?.truncated && fileObj?.raw_url) {
          const rawResp = await fetch(fileObj.raw_url, { method: "GET", credentials: "omit", cache: "no-store" });
          if (rawResp.ok) content = await rawResp.text();
        }
        if (String(content).trim()) {
          let remoteBundle;
          try {
            remoteBundle = JSON.parse(content);
          } catch (_) {
            throw new Error("Remote Gist file is not a valid SovKey JSON");
          }
          remoteSaltMatches = remoteBundle.salt === localSaltB64;
          const dec = await decryptIncomingBundle(remoteBundle, localAesKey, localSaltBytes, masterPassword, localKdfParams);
          if (!dec.ok && dec.needMasterPassword) {
            return { ok: false, needMasterPassword: true };
          }
          if (dec.saltAdopted && dec.adoptedAesKey && dec.adoptedSaltBytes) {
            activeAesKey = dec.adoptedAesKey;
            activeSaltBytes = dec.adoptedSaltBytes;
            if (dec.adoptedKdfParams) activeKdfParams = dec.adoptedKdfParams;
            saltAdopted = true;
            remoteSaltMatches = !dec.headerHealed;
          } else if (dec.remoteKdfParams) {
            activeKdfParams = dec.remoteKdfParams;
          }
          remoteVault = dec.vault;
          const merged = mergeVaults(localVault, dec.vault);
          mergedVault = merged.vault;
          stats = merged.stats;
        }
      }
    }

    // Preserve active GitHub Gist config inside mergedVault.meta.webdav
    if (!mergedVault.meta || typeof mergedVault.meta !== "object") mergedVault.meta = {};
    mergedVault.meta.webdav = {
      preset: "github_gist",
      url: gistId,
      username: "",
      password: token,
      autoSync: Boolean(config?.autoSync)
    };

    const mergedSig = vaultContentSignature(mergedVault);
    const changedLocal = mergedSig !== localSig;
    const remoteSig = remoteVault ? vaultContentSignature(remoteVault) : "";
    const needUpload = !gistId || !remoteVault || !remoteSaltMatches || !remoteHasPrimaryFile || mergedSig !== remoteSig;

    if (!needUpload) {
      return {
        ok: true,
        vault: mergedVault,
        bundle: null,
        stats,
        syncedAt: Date.now(),
        updatedUrl: gistId,
        changedLocal: changedLocal || saltAdopted,
        uploaded: false,
        saltAdopted,
        adoptedAesKey: saltAdopted ? activeAesKey : null,
        adoptedSaltBytes: saltAdopted ? activeSaltBytes : null,
        adoptedKdfParams: saltAdopted ? activeKdfParams : null
      };
    }

    // 3. Encrypt and upload (PATCH existing or POST new secret Gist)
    const uploadBundle = await globalThis.VaultCrypto.encryptVault(mergedVault, activeAesKey, activeSaltBytes, activeKdfParams);
    const bodyStr = JSON.stringify(uploadBundle, null, 2);

    const payload = gistId
      ? { description: GIST_DESCRIPTION, files: { [GIST_FILENAME]: { content: bodyStr } } }
      : { description: GIST_DESCRIPTION, public: false, files: { [GIST_FILENAME]: { content: bodyStr } } };

    const upResp = await fetch(
      gistId ? `https://api.github.com/gists/${encodeURIComponent(gistId)}` : "https://api.github.com/gists",
      {
        method: gistId ? "PATCH" : "POST",
        headers: { ...ghHeaders, "Content-Type": "application/json; charset=utf-8" },
        credentials: "omit",
        cache: "no-store",
        body: JSON.stringify(payload)
      }
    );

    if (!upResp.ok) {
      const msg = await readGhErr(upResp);
      throw new Error(`GitHub upload failed (HTTP ${upResp.status}): ${msg}`);
    }

    let finalGistId = gistId;
    try {
      const created = await upResp.json();
      if (created?.id) finalGistId = String(created.id);
    } catch (_) {}

    if (finalGistId) {
      mergedVault.meta.webdav.url = finalGistId;
    }

    return {
      ok: true,
      vault: mergedVault,
      bundle: uploadBundle,
      stats,
      syncedAt: Date.now(),
      updatedUrl: finalGistId,
      changedLocal: changedLocal || saltAdopted,
      uploaded: true,
      saltAdopted,
      adoptedAesKey: saltAdopted ? activeAesKey : null,
      adoptedSaltBytes: saltAdopted ? activeSaltBytes : null,
        adoptedKdfParams: saltAdopted ? activeKdfParams : null
    };
  }

  // --- WebDAV Sync ---
  function buildBasicAuthHeader(username, password) {
    const raw = `${String(username || "").trim()}:${String(password || "").trim()}`;
    const bytes = new TextEncoder().encode(raw);
    let bin = "";
    for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
    return `Basic ${btoa(bin)}`;
  }

  function validateWebdavUrl(urlStr) {
    let u;
    try {
      u = new URL(String(urlStr || "").trim());
    } catch (_) {
      throw new Error("Invalid WebDAV URL");
    }
    const isLocal = u.hostname === "localhost" || u.hostname === "127.0.0.1";
    if (u.protocol !== "https:" && !(u.protocol === "http:" && isLocal)) {
      throw new Error("WebDAV URL must use HTTPS");
    }
    return u;
  }

  async function ensureWebdavParentDir(fileUrlObj, headers) {
    const parts = fileUrlObj.pathname.split("/").filter(Boolean);
    if (parts.length < 2) return;
    const parentPath = "/" + parts.slice(0, -1).join("/") + "/";
    const parentUrl = `${fileUrlObj.origin}${parentPath}`;
    try {
      await fetch(parentUrl, { method: "MKCOL", headers, credentials: "omit", cache: "no-store" });
    } catch (_) {
      // Ignore if directory already exists or server forbids MKCOL
    }
  }

  async function webdavSync({ config, localVault, localAesKey, localSaltBytes, localKdfParams = null, masterPassword = "" }) {
    if (config?.preset === "github_gist") {
      return await githubGistSync({ config, localVault, localAesKey, localSaltBytes, localKdfParams, masterPassword });
    }
    const urlObj = validateWebdavUrl(config?.url);
    const headers = {};
    if (config?.username || config?.password) {
      headers["Authorization"] = buildBasicAuthHeader(config.username, config.password);
    }

    // 1. Download remote encrypted vault (if present)
    const getResp = await fetch(urlObj.toString(), {
      method: "GET",
      headers: { ...headers, "Cache-Control": "no-cache" },
      credentials: "omit",
      cache: "no-store"
    });

    const localSig = vaultContentSignature(localVault);
    const localSaltB64 = globalThis.VaultCrypto.bytesToBase64(localSaltBytes);
    let mergedVault = localVault;
    let remoteVault = null;
    let remoteSaltMatches = false;
    let activeAesKey = localAesKey;
    let activeSaltBytes = localSaltBytes;
    let activeKdfParams = localKdfParams || globalThis.VaultCrypto.ARGON2ID_DEFAULTS;
    let saltAdopted = false;
    let stats = { added: 0, updated: 0, kept: Array.isArray(localVault?.items) ? localVault.items.length : 0 };

    if (getResp.status === 200) {
      const text = await getResp.text();
      if (text.trim()) {
        let remoteBundle;
        try {
          remoteBundle = JSON.parse(text);
        } catch (_) {
          throw new Error("Remote file is not a valid SovKey JSON");
        }
        remoteSaltMatches = remoteBundle.salt === localSaltB64;
        const dec = await decryptIncomingBundle(remoteBundle, localAesKey, localSaltBytes, masterPassword, localKdfParams);
        if (!dec.ok && dec.needMasterPassword) {
          return { ok: false, needMasterPassword: true };
        }
        if (dec.saltAdopted && dec.adoptedAesKey && dec.adoptedSaltBytes) {
          activeAesKey = dec.adoptedAesKey;
          activeSaltBytes = dec.adoptedSaltBytes;
          if (dec.adoptedKdfParams) activeKdfParams = dec.adoptedKdfParams;
          saltAdopted = true;
          remoteSaltMatches = true;
        } else if (dec.remoteKdfParams) {
          activeKdfParams = dec.remoteKdfParams;
        }
        remoteVault = dec.vault;
        const merged = mergeVaults(localVault, dec.vault);
        mergedVault = merged.vault;
        stats = merged.stats;
      }
    } else if (getResp.status === 401 || getResp.status === 403) {
      throw new Error(`Auth failed (HTTP ${getResp.status})`);
    } else if (getResp.status !== 404) {
      throw new Error(`Download failed (HTTP ${getResp.status})`);
    }

    const mergedSig = vaultContentSignature(mergedVault);
    const changedLocal = mergedSig !== localSig;
    const remoteSig = remoteVault ? vaultContentSignature(remoteVault) : "";
    const needUpload = !remoteVault || !remoteSaltMatches || mergedSig !== remoteSig;

    if (!needUpload) {
      return {
        ok: true,
        vault: mergedVault,
        bundle: null,
        stats,
        syncedAt: Date.now(),
        changedLocal: changedLocal || saltAdopted,
        uploaded: false,
        saltAdopted,
        adoptedAesKey: saltAdopted ? activeAesKey : null,
        adoptedSaltBytes: saltAdopted ? activeSaltBytes : null,
        adoptedKdfParams: saltAdopted ? activeKdfParams : null
      };
    }

    // 2. Encrypt merged vault and upload back via PUT
    const uploadBundle = await globalThis.VaultCrypto.encryptVault(mergedVault, activeAesKey, activeSaltBytes, activeKdfParams);
    const bodyStr = JSON.stringify(uploadBundle, null, 2);

    await ensureWebdavParentDir(urlObj, headers);

    const putResp = await fetch(urlObj.toString(), {
      method: "PUT",
      headers: {
        ...headers,
        "Content-Type": "application/json; charset=utf-8"
      },
      credentials: "omit",
      cache: "no-store",
      body: bodyStr
    });

    if (!putResp.ok && putResp.status !== 201 && putResp.status !== 204) {
      if (putResp.status === 402) {
        throw new Error("Cloud requires paid plan or storage full (HTTP 402)");
      }
      throw new Error(`Upload failed (HTTP ${putResp.status})`);
    }

    return {
      ok: true,
      vault: mergedVault,
      bundle: uploadBundle,
      stats,
      syncedAt: Date.now(),
      changedLocal: changedLocal || saltAdopted,
      uploaded: true,
      saltAdopted,
      adoptedAesKey: saltAdopted ? activeAesKey : null,
      adoptedSaltBytes: saltAdopted ? activeSaltBytes : null,
        adoptedKdfParams: saltAdopted ? activeKdfParams : null
    };
  }

  // --- Offline / QR Transfer Package (Zero-Cloud, Gzip + Base64URL chunks) ---
  function bytesToBase64Url(bytes) {
    let bin = "";
    const step = 0x8000;
    for (let i = 0; i < bytes.length; i += step) {
      bin += String.fromCharCode.apply(null, bytes.subarray(i, i + step));
    }
    return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
  }

  function base64UrlToBytes(str) {
    const clean = String(str || "").replace(/-/g, "+").replace(/_/g, "/");
    const pad = clean.length % 4 === 0 ? "" : "=".repeat(4 - (clean.length % 4));
    const bin = atob(clean + pad);
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  }

  async function compressBytes(rawBytes) {
    if (typeof CompressionStream === "function") {
      try {
        const stream = new Blob([rawBytes]).stream().pipeThrough(new CompressionStream("gzip"));
        const buf = await new Response(stream).arrayBuffer();
        return { gz: true, bytes: new Uint8Array(buf) };
      } catch (_) {}
    }
    return { gz: false, bytes: rawBytes };
  }

  async function decompressBytes(bytes, gz) {
    if (gz && typeof DecompressionStream === "function") {
      const stream = new Blob([bytes]).stream().pipeThrough(new DecompressionStream("gzip"));
      const buf = await new Response(stream).arrayBuffer();
      return new Uint8Array(buf);
    }
    return bytes;
  }

  async function createTransferChunks(encryptedBundle, chunkSize = 340) {
    const jsonBytes = new TextEncoder().encode(JSON.stringify(encryptedBundle));
    const { gz, bytes } = await compressBytes(jsonBytes);
    const payload = bytesToBase64Url(bytes);
    const sid = Array.from(globalThis.VaultCrypto.randomBytes(2))
      .map((b) => b.toString(16).padStart(2, "0"))
      .join("");
    const prefixTag = gz ? "VK1G" : "VK1R";

    const total = Math.max(1, Math.ceil(payload.length / chunkSize));
    const chunks = [];
    for (let i = 0; i < total; i++) {
      const slice = payload.slice(i * chunkSize, (i + 1) * chunkSize);
      chunks.push(`${prefixTag}:${sid}:${i + 1}/${total}:${slice}`);
    }
    return { sid, total, chunks, fullText: chunks.join("\n") };
  }

  // VK2G / VK2R: Compress plaintext JSON BEFORE AES-256-GCM + single binary packet [salt(16) | iv(12) | ciphertext]
  // Cuts QR transfer size by ~5x (e.g., 79 frames -> ~14 frames) with identical AES-256-GCM security!
  async function createCompactTransferChunks(vaultObj, aesKey, saltBytes, chunkSize = 340) {
    let skippedAttachmentsCount = 0;
    const qrItems = Array.isArray(vaultObj?.items)
      ? vaultObj.items.map((it) => {
          if (Array.isArray(it?.attachments) && it.attachments.length > 0) {
            skippedAttachmentsCount += it.attachments.length;
            const copy = { ...it };
            delete copy.attachments;
            return copy;
          }
          return it;
        })
      : [];
    const qrVault = { ...vaultObj, items: qrItems };
    const plainBytes = new TextEncoder().encode(JSON.stringify(qrVault));
    const { gz, bytes: payloadBytes } = await compressBytes(plainBytes);
    const iv = globalThis.VaultCrypto.randomBytes(globalThis.VaultCrypto.IV_LENGTH || 12);
    const ctBuf = await crypto.subtle.encrypt(
      { name: "AES-GCM", iv },
      aesKey,
      payloadBytes
    );
    const ctBytes = new Uint8Array(ctBuf);

    const packed = new Uint8Array(saltBytes.length + iv.length + ctBytes.length);
    packed.set(saltBytes, 0);
    packed.set(iv, saltBytes.length);
    packed.set(ctBytes, saltBytes.length + iv.length);

    const payload = bytesToBase64Url(packed);
    const sid = Array.from(globalThis.VaultCrypto.randomBytes(2))
      .map((b) => b.toString(16).padStart(2, "0"))
      .join("");
    const prefixTag = gz ? "VK2G" : "VK2R";

    const total = Math.max(1, Math.ceil(payload.length / chunkSize));
    const chunks = [];
    for (let i = 0; i < total; i++) {
      const slice = payload.slice(i * chunkSize, (i + 1) * chunkSize);
      chunks.push(`${prefixTag}:${sid}:${i + 1}/${total}:${slice}`);
    }
    return { sid, total, chunks, fullText: chunks.join("\n"), skippedAttachmentsCount };
  }

  function parseTransferChunk(text) {
    const m = String(text || "").trim().match(/^([SV]K[12][GR]):([0-9a-f]{4}):(\d+)\/(\d+):([A-Za-z0-9_-]+)$/);
    if (!m) return null;
    const index = parseInt(m[3], 10);
    const total = parseInt(m[4], 10);
    if (!index || !total || index < 1 || index > total) return null;
    return {
      version: m[1].charAt(2) === "2" ? 2 : 1,
      gz: m[1].endsWith("G"),
      sid: m[2],
      index,
      total,
      data: m[5]
    };
  }

  async function reassembleTransfer(chunksMap, total, gz, version = 1) {
    let joined = "";
    for (let i = 1; i <= total; i++) {
      const part = chunksMap.get(i);
      if (typeof part !== "string") throw new Error("Missing transfer chunk");
      joined += part;
    }
    const raw = base64UrlToBytes(joined);
    if (version === 2) {
      if (raw.length < 44) throw new Error("Invalid VK2 transfer packet");
      return {
        format: "vaultkey-vk2",
        gz: Boolean(gz),
        saltBytes: raw.slice(0, 16),
        ivBytes: raw.slice(16, 28),
        ctBytes: raw.slice(28)
      };
    }
    const plainBytes = await decompressBytes(raw, gz);
    const jsonText = new TextDecoder().decode(plainBytes);
    return JSON.parse(jsonText);
  }

  async function decryptIncomingTransfer(assembled, localAesKey, localSaltBytes, masterPassword = "") {
    if (assembled?.format === "vaultkey-vk2") {
      const saltB64 = globalThis.VaultCrypto.bytesToBase64(assembled.saltBytes);
      const localSaltB64 = globalThis.VaultCrypto.bytesToBase64(localSaltBytes);

      async function decryptWithKey(key) {
        const decBuf = await crypto.subtle.decrypt(
          { name: "AES-GCM", iv: assembled.ivBytes },
          key,
          assembled.ctBytes
        );
        const plainBytes = await decompressBytes(new Uint8Array(decBuf), assembled.gz);
        const jsonText = new TextDecoder().decode(plainBytes);
        return JSON.parse(jsonText);
      }

      if (saltB64 === localSaltB64 && localAesKey) {
        try {
          return { ok: true, vault: await decryptWithKey(localAesKey) };
        } catch (_) {}
      }
      if (!masterPassword) {
        return { ok: false, needMasterPassword: true };
      }
      try {
        const remoteKeyA2 = await globalThis.VaultCrypto.deriveKeyArgon2id(masterPassword, assembled.saltBytes);
        return { ok: true, vault: await decryptWithKey(remoteKeyA2) };
      } catch (_) {
        try {
          const remoteKeyPb = await globalThis.VaultCrypto.deriveKeyPbkdf2(masterPassword, assembled.saltBytes);
          return { ok: true, vault: await decryptWithKey(remoteKeyPb) };
        } catch (_) {
          throw new Error("Incorrect master password for incoming vault");
        }
      }
    }
    return decryptIncomingBundle(assembled, localAesKey, localSaltBytes, masterPassword);
  }

  return {
    PRESET_URLS,
    isSyncConfigured,
    buildGithubPairCode,
    parseGithubPairCode,
    fetchGistVaultForSetup,
    mergeVaults,
    vaultContentSignature,
    decryptIncomingBundle,
    decryptIncomingTransfer,
    webdavSync,
    createTransferChunks,
    createCompactTransferChunks,
    parseTransferChunk,
    reassembleTransfer
  };
})();
