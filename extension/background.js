if (typeof importScripts === "function") {
  importScripts("crypto.js", "totp.js", "passkey.js", "i18n.js", "sync.js");
}

(() => {
  const ext = globalThis.browser ?? globalThis.chrome;
  const STORAGE_VAULT = "vk_vault";
  const STORAGE_SETTINGS = "vk_settings";
  const STORAGE_PK_HINTS = "vk_pk_hints";
  const SESSION_KEY = "vk_session";
  const SESSION_FLOWS = "vk_flows";
  const SESSION_PENDING_SAVES = "vk_pending_saves";
  const SESSION_GEN_HISTORY = "vk_gen_history";
  const FLOW_TTL_MS = 10 * 60 * 1000;
  const PENDING_SAVE_TTL_MS = 90 * 1000;
  const TRASH_RETENTION_MS = 30 * 24 * 60 * 60 * 1000;

  const CTX_FILL_ID = "vk-ctx-fill";
  const CTX_GEN_PASS_ID = "vk-ctx-gen-pass";

  const ALARM_CLIPBOARD = "vk-clear-clipboard";
  const ALARM_AUTOLOCK = "vk-autolock-check";
  const ALARM_WEBDAV_SYNC = "vk-webdav-autosync";
  const ALARM_WEBDAV_PERIODIC = "vk-webdav-periodic";
  let webdavSyncInFlight = false;
  let webdavPendingResync = false;
  let fastSyncTimer = null;

  const DEFAULT_SETTINGS = {
    autoLockMinutes: 15,
    autoFillLogin: true,
    autoFillTotp: false,
    showInlineWidget: true,
    matchEquivalentDomains: true,
    enablePasskeys: true,
    promptSavePasswords: true,
    clipboardClearSeconds: 30,
    theme: "auto",
    language: "auto",
    widePopup: false,
    showFavicons: false,
    hideTotpCodes: false,
    compactCards: false,
    showFavoritesStrip: true,
    sortOrder: "recent",
    lockOnSystemLock: true,
    lastBackupAt: 0,
    lastSyncAt: 0,
    lastSyncStats: null,
    safeTotpDefaultV142: true
  };

  const EQUIVALENT_DOMAIN_GROUPS = [
    ["binance.com", "binance.me", "binance.info"],
    ["bybit.com", "bybit.eu", "bybitglobal.com"],
    ["okx.com", "okex.com"],
    ["mexc.com", "mexc.co"],
    ["gate.io", "gate.com"],
    ["kucoin.com", "kucoin.eu"],
    ["bitget.com", "bitget.site"],
    ["google.com", "google.ru", "google.de", "google.co.uk"],
    ["yandex.ru", "ya.ru", "yandex.com", "yandex.by", "yandex.kz"],
    ["amazon.com", "amazon.de", "amazon.co.uk"],
    ["microsoft.com", "live.com", "outlook.com", "hotmail.com"],
    ["apple.com", "icloud.com"]
  ];

  const SSO_SELF_DOMAINS = {
    google: ["google.com", "google.ru", "google.de", "google.co.uk", "youtube.com", "gmail.com"],
    microsoft: ["microsoft.com", "live.com", "outlook.com", "hotmail.com", "office.com", "microsoftonline.com"],
    apple: ["apple.com", "icloud.com"],
    github: ["github.com"],
    discord: ["discord.com", "discordapp.com"],
    x: ["x.com", "twitter.com"],
    telegram: ["telegram.org", "t.me"],
    yandex: ["yandex.ru", "ya.ru", "yandex.com", "yandex.by", "yandex.kz"],
    vk: ["vk.com", "vk.ru"],
    facebook: ["facebook.com", "fb.com", "messenger.com"],
    steam: ["steampowered.com", "steamcommunity.com"]
  };

  const SHARED_ROOT_DOMAINS = new Set([
    "github.io", "gitlab.io", "pages.dev", "netlify.app", "vercel.app",
    "herokuapp.com", "appspot.com", "firebaseapp.com", "web.app",
    "blogspot.com", "wordpress.com", "amazonaws.com", "azurewebsites.net", "workers.dev",
    "cloudfront.net", "fly.dev", "onrender.com", "railway.app", "supabase.co",
    "r2.dev", "surge.sh", "replit.app", "repl.co", "glitch.me",
    "pythonanywhere.com", "myshopify.com", "wixsite.com", "webflow.io", "notion.site",
    "bitbucket.io", "sourceforge.io", "codeberg.page", "deno.dev", "hf.space",
    "ngrok.io", "ngrok-free.app", "trycloudflare.com", "ddns.net", "duckdns.org"
  ]);

  const MULTI_PART_TLDS = new Set([
    // UK / AU / NZ
    "co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk", "ltd.uk", "plc.uk", "net.uk", "nhs.uk", "sch.uk",
    "com.au", "net.au", "org.au", "gov.au", "edu.au", "asn.au", "id.au",
    "co.nz", "net.nz", "org.nz", "govt.nz", "ac.nz", "geek.nz", "gen.nz", "school.nz",
    // East / South / SE Asia
    "co.jp", "or.jp", "ne.jp", "go.jp", "ac.jp", "ed.jp", "gr.jp", "lg.jp", "ad.jp",
    "co.kr", "or.kr", "ne.kr", "go.kr", "ac.kr", "re.kr", "pe.kr", "kg.kr",
    "com.cn", "net.cn", "org.cn", "gov.cn", "edu.cn", "ac.cn",
    "com.hk", "org.hk", "net.hk", "gov.hk", "edu.hk",
    "com.tw", "org.tw", "net.tw", "gov.tw", "edu.tw", "idv.tw",
    "com.sg", "org.sg", "net.sg", "gov.sg", "edu.sg", "com.mo",
    "co.in", "net.in", "org.in", "gov.in", "ac.in", "edu.in", "res.in", "nic.in", "gen.in", "firm.in", "ind.in",
    "co.id", "or.id", "ac.id", "go.id", "web.id", "my.id", "biz.id", "sch.id",
    "co.th", "or.th", "ac.th", "go.th", "in.th", "mi.th",
    "com.my", "net.my", "org.my", "gov.my", "edu.my",
    "com.ph", "net.ph", "org.ph", "gov.ph", "edu.ph",
    "com.vn", "net.vn", "org.vn", "gov.vn", "edu.vn", "biz.vn", "info.vn",
    "com.pk", "org.pk", "net.pk", "gov.pk", "edu.pk",
    "com.bd", "org.bd", "gov.bd", "edu.bd", "com.lk", "gov.lk", "com.np",
    // Africa / Middle East
    "co.za", "org.za", "net.za", "gov.za", "ac.za", "edu.za", "web.za",
    "co.il", "org.il", "net.il", "gov.il", "ac.il", "muni.il",
    "com.sa", "org.sa", "net.sa", "gov.sa", "edu.sa",
    "co.ae", "net.ae", "org.ae", "gov.ae", "ac.ae",
    "com.eg", "org.eg", "gov.eg", "edu.eg",
    "com.ng", "org.ng", "gov.ng", "edu.ng",
    "co.ke", "or.ke", "go.ke", "ac.ke", "co.tz", "co.ug", "co.ma", "com.gh",
    "co.ir", "ac.ir", "gov.ir", "com.bh", "com.kw", "com.om", "com.qa", "com.jo", "com.lb",
    // Americas
    "com.br", "net.br", "org.br", "gov.br", "edu.br", "adv.br", "eng.br", "ind.br", "inf.br",
    "com.mx", "org.mx", "net.mx", "gob.mx", "edu.mx",
    "com.ar", "org.ar", "net.ar", "gob.ar", "gov.ar", "edu.ar",
    "com.co", "org.co", "net.co", "gov.co", "edu.co",
    "com.pe", "org.pe", "gob.pe", "edu.pe",
    "com.ve", "com.uy", "com.ec", "com.py", "com.bo", "com.do", "com.gt",
    "com.pa", "com.sv", "com.hn", "com.ni", "co.cr", "com.pr", "com.jm", "co.tt",
    // Europe / CIS
    "com.ru", "net.ru", "org.ru", "spb.ru", "msk.ru", "pp.ru",
    "com.ua", "net.ua", "org.ua", "gov.ua", "edu.ua", "in.ua", "kiev.ua", "kyiv.ua",
    "com.pl", "net.pl", "org.pl", "gov.pl", "edu.pl", "info.pl", "biz.pl", "waw.pl",
    "com.tr", "org.tr", "net.tr", "gov.tr", "edu.tr", "gen.tr", "biz.tr", "web.tr",
    "com.es", "nom.es", "org.es", "gob.es", "edu.es",
    "co.at", "or.at", "gv.at", "ac.at",
    "com.pt", "org.pt", "edu.pt", "gov.pt",
    "com.gr", "org.gr", "net.gr", "gov.gr", "edu.gr",
    "com.ro", "org.ro", "tm.ro", "nt.ro",
    "com.hr", "co.rs", "org.rs", "gov.rs", "edu.rs",
    "com.cy", "com.mt", "com.lv", "com.ee", "com.by",
    "com.kz", "org.kz", "gov.kz", "edu.kz", "co.uz", "com.ge", "com.az", "com.am",
    "com.al", "com.ba", "com.mk", "eu.org",
    // 3-label public & multi-tenant cloud suffixes
    "blogspot.co.uk", "blogspot.com.au", "blogspot.co.jp", "blogspot.com.br",
    "blogspot.co.nz", "blogspot.co.za", "blogspot.co.id", "blogspot.co.il",
    "blogspot.com.tr", "blogspot.com.ar", "blogspot.com.co", "blogspot.com.mx",
    "blogspot.com.es", "blogspot.co.in",
    "s3.amazonaws.com", "compute.amazonaws.com", "elb.amazonaws.com", "execute-api.amazonaws.com"
  ]);

  function isActiveItem(item) {
    return Boolean(item) && !item.deletedAt;
  }

  function isLoginItem(item) {
    return isActiveItem(item) && item.type !== "note" && item.type !== "card" && item.type !== "identity";
  }

  function splitUrls(urlField) {
    return String(urlField || "")
      .split(/[\r\n,]+/)
      .map((s) => s.trim())
      .filter(Boolean);
  }

  function parseUrlSafe(urlStr) {
    if (!urlStr) return null;
    try {
      const normalized = /^https?:\/\//i.test(urlStr) ? urlStr : `https://${urlStr}`;
      return new URL(normalized);
    } catch (_) {
      return null;
    }
  }

  function extractHost(urlStr) {
    const first = splitUrls(urlStr).find((u) => !/^androidapp:\/\//i.test(u)) || "";
    const u = parseUrlSafe(first);
    return u ? u.hostname.replace(/^www\./i, "").toLowerCase() : "";
  }

  function cleanSiteName(rawTitle, fallbackHost) {
    const host = String(fallbackHost || "").trim();
    const title = String(rawTitle || "").replace(/\s+/g, " ").trim();
    if (!title) return host;
    // Если заголовок короткий (1-2 слова, без слоганов) — оставляем; иначе берём короткий бренд или домен
    if (title.length <= 22 && title.split(" ").length <= 2 && !/[|/\\—–:]/.test(title)) {
      return title;
    }
    const parts = title.split(/\s*[|/—–:]\s*|\s+-\s+/).map((s) => s.trim()).filter(Boolean);
    const shortBrand = parts.find((p) => p.length >= 2 && p.length <= 18 && p.split(" ").length <= 2);
    if (shortBrand && !/^(login|log in|sign in|home|welcome|вход|войти|главная)$/i.test(shortBrand)) {
      return shortBrand;
    }
    return host || title.slice(0, 28);
  }

  function getBaseDomain(host) {
    if (!host || /^\d+(\.\d+){3}$/.test(host) || host.includes(":") || !host.includes(".")) {
      return host;
    }
    const parts = host.split(".");
    if (parts.length <= 2) return host;
    const last2 = parts.slice(-2).join(".");
    const last3 = parts.length >= 3 ? parts.slice(-3).join(".") : "";
    if (SHARED_ROOT_DOMAINS.has(last2) || (last3 && SHARED_ROOT_DOMAINS.has(last3))) {
      return host;
    }
    if (last3 && MULTI_PART_TLDS.has(last3)) {
      return parts.length >= 4 ? parts.slice(-4).join(".") : host;
    }
    if (MULTI_PART_TLDS.has(last2)) {
      return parts.length >= 3 ? parts.slice(-3).join(".") : host;
    }
    return last2;
  }

  function isValidRpIdForHost(rpId, rawHostname) {
    const cleanRp = String(rpId || "").toLowerCase().trim();
    const cleanHost = String(rawHostname || "").toLowerCase().trim();
    if (!cleanRp || !cleanHost) return false;
    if (cleanRp === cleanHost) return true;
    if (/^\d+(\.\d+){3}$/.test(cleanHost) || cleanHost.includes(":")) return false;
    if (!cleanRp.includes(".")) return false;
    if (SHARED_ROOT_DOMAINS.has(cleanRp) || MULTI_PART_TLDS.has(cleanRp)) return false;
    const rpParts = cleanRp.split(".");
    const rpLast2 = rpParts.slice(-2).join(".");
    const rpLast3 = rpParts.length >= 3 ? rpParts.slice(-3).join(".") : "";
    if (SHARED_ROOT_DOMAINS.has(rpLast2) && rpParts.length <= 2) return false;
    if (rpLast3 && (SHARED_ROOT_DOMAINS.has(rpLast3) || MULTI_PART_TLDS.has(rpLast3)) && rpParts.length <= 3) return false;
    return cleanHost.endsWith(`.${cleanRp}`);
  }

  function isLocalHttpHost(rawHost) {
    const h = String(rawHost || "").toLowerCase();
    return h === "localhost" || h === "127.0.0.1" || h === "::1" || h === "[::1]" || h.endsWith(".localhost");
  }

  function domainsMatch(hostA, hostB, useEquiv = true) {
    if (!hostA || !hostB) return false;
    if (hostA === hostB) return true;
    if (!hostA.includes(".") || !hostB.includes(".")) return false;

    const baseA = getBaseDomain(hostA);
    const baseB = getBaseDomain(hostB);
    if (baseA === baseB) return true;
    if (!useEquiv) return false;

    return EQUIVALENT_DOMAIN_GROUPS.some(
      (group) => group.includes(baseA) && group.includes(baseB)
    );
  }

  function hostMatches(itemUrlField, pageHost, useEquiv = true) {
    if (!itemUrlField || !pageHost) return false;
    return splitUrls(itemUrlField).some((u) => domainsMatch(extractHost(u), pageHost, useEquiv));
  }

  // Точное правило совпадения URL для конкретной записи (base / host / origin / never)
  function entryMatchesPage(item, pageUrlObj, useEquiv = true) {
    if (!item?.url || !pageUrlObj) return false;
    const mode = item.urlMatchMode || "base";
    if (mode === "never") return false;

    const pageRawHost = pageUrlObj.hostname.toLowerCase();
    const pageHost = pageRawHost.replace(/^www\./i, "");
    const pageOrigin = pageUrlObj.origin.toLowerCase();
    const isInsecureHttp = pageUrlObj.protocol === "http:" && !isLocalHttpHost(pageRawHost);

    return splitUrls(item.url).some((raw) => {
      // Запрещаем автозаполнение https:// или бессхемных записей на небезопасных http:// страницах
      if (isInsecureHttp && !/^http:\/\//i.test(raw)) return false;
      const u = parseUrlSafe(raw);
      if (!u) return false;
      const itemRawHost = u.hostname.toLowerCase();
      const itemHost = itemRawHost.replace(/^www\./i, "");

      if (mode === "origin") {
        // Если протокол не был указан явно в записи, сравниваем host + port
        if (!/^https?:\/\//i.test(raw)) {
          const itemPort = u.port || (pageUrlObj.protocol === "https:" ? "443" : "80");
          const pagePort = pageUrlObj.port || (pageUrlObj.protocol === "https:" ? "443" : "80");
          return itemRawHost === pageRawHost && itemPort === pagePort;
        }
        return u.origin.toLowerCase() === pageOrigin;
      }
      if (mode === "host") {
        return itemHost === pageHost;
      }
      return domainsMatch(itemHost, pageHost, useEquiv);
    });
  }

  function sortMatchedEntries(items) {
    return [...items].sort((a, b) => {
      const fa = a.favorite ? 1 : 0;
      const fb = b.favorite ? 1 : 0;
      if (fa !== fb) return fb - fa;
      const ua = Number(a.lastUsedAt) || 0;
      const ub = Number(b.lastUsedAt) || 0;
      if (ua !== ub) return ub - ua;
      return (a.name || "").localeCompare(b.name || "");
    });
  }

  function getFlowKey(host) {
    const base = getBaseDomain(host);
    const group = EQUIVALENT_DOMAIN_GROUPS.find((g) => g.includes(base));
    return group ? group[0] : base;
  }

  const RECENT_PREV_PW_MS = 30 * 60 * 1000;

  function getRecentPreviousPassword(item) {
    const prev = Array.isArray(item?.passwordHistory) ? item.passwordHistory[0] : null;
    if (!prev?.value || prev.value === item?.password) return "";
    const changedAt = Number(prev.changedAt) || 0;
    if (!changedAt || Date.now() - changedAt > RECENT_PREV_PW_MS) return "";
    return prev.value;
  }

  function pushPasswordHistory(item, oldPassword) {
    if (!item || !oldPassword) return;
    if (!Array.isArray(item.passwordHistory)) item.passwordHistory = [];
    if (item.passwordHistory[0]?.value === oldPassword) return;
    item.passwordHistory.unshift({ value: oldPassword, changedAt: Date.now() });
    if (item.passwordHistory.length > 5) {
      item.passwordHistory = item.passwordHistory.slice(0, 5);
    }
  }

  async function buildUiPayload(settings) {
    if (globalThis.VaultI18n) {
      await globalThis.VaultI18n.loadLocale(settings.language || "auto");
      const t = (k) => globalThis.VaultI18n.t(k);
      return {
        theme: settings.theme || "auto",
        dir: globalThis.VaultI18n.getDir(),
        widgetPassword: t("widgetPassword"),
        widgetLockedInfo: t("widgetLockedInfo"),
        noLogin: t("noLogin"),
        pkLockedDesc: t("pkLockedDesc"),
        pkSite: t("pkSite"),
        pkDomain: t("pkDomain"),
        pkAccount: t("pkAccount"),
        pkUnnamed: t("pkUnnamed"),
        pkContinueUnlocked: t("pkContinueUnlocked"),
        pkCancel: t("pkCancel"),
        pkSavePrompt: t("pkSavePrompt"),
        pkCreateTitle: t("pkCreateTitle"),
        pkAlreadyExistsWarn: t("pkAlreadyExistsWarn"),
        pkWhereToSave: t("pkWhereToSave"),
        pkAttachTo: t("pkAttachTo"),
        pkCreateNewEntry: t("pkCreateNewEntry"),
        pkSaveBtn: t("pkSaveBtn"),
        pkLoginPrompt: t("pkLoginPrompt"),
        pkConfirmTitle: t("pkConfirmTitle"),
        pkConfirmBtn: t("pkConfirmBtn"),
        saveBarCreateTitle: t("saveBarCreateTitle"),
        saveBarUpdateTitle: t("saveBarUpdateTitle"),
        saveBarSaveBtn: t("saveBarSaveBtn"),
        saveBarUpdateBtn: t("saveBarUpdateBtn"),
        saveBarSaveNewBtn: t("saveBarSaveNewBtn"),
        saveBarDismissBtn: t("saveBarDismissBtn"),
        saveBarSavedMsg: t("saveBarSavedMsg"),
        pageToastLocked: t("pageToastLocked"),
        pageToastNoMatch: t("pageToastNoMatch"),
        pageToastFilled: t("pageToastFilled"),
        pageToastPassGen: t("pageToastPassGen"),
        toastLocked: t("toastLocked"),
        ssoWallet: t("ssoWallet"),
        ssoReminderTitle: t("ssoReminderTitle"),
        ssoReminderHint: t("ssoReminderHint"),
        ssoSaveBarTitle: t("ssoSaveBarTitle"),
        ssoHighlightBtn: t("ssoHighlightBtn")
      };
    }
    return { theme: settings.theme || "auto", dir: "ltr" };
  }

  async function getSettings() {
    const res = await ext.storage.local.get(STORAGE_SETTINGS);
    const saved = res[STORAGE_SETTINGS] || {};
    const merged = { ...DEFAULT_SETTINGS, ...saved };
    if (!saved.safeTotpDefaultV142) {
      merged.autoFillTotp = false;
      merged.safeTotpDefaultV142 = true;
      await ext.storage.local.set({ [STORAGE_SETTINGS]: merged });
    }
    return merged;
  }

  function purgeExpiredTrash(vault) {
    if (!Array.isArray(vault?.items)) return false;
    const now = Date.now();
    const before = vault.items.length;
    vault.items = vault.items.filter(
      (item) => !item?.deletedAt || now - item.deletedAt < TRASH_RETENTION_MS
    );
    return vault.items.length !== before;
  }

  async function getUnlockedContext() {
    if (!ext.storage.session) return null;
    const [sessRes, vaultRes] = await Promise.all([
      ext.storage.session.get(SESSION_KEY),
      ext.storage.local.get(STORAGE_VAULT)
    ]);

    const sess = sessRes[SESSION_KEY];
    const bundle = vaultRes[STORAGE_VAULT];
    if (!sess?.keyB64 || !sess?.saltB64 || !bundle) return null;

    if (sess.expiresAt > 0 && Date.now() > sess.expiresAt) {
      await ext.storage.session.remove([SESSION_KEY, SESSION_FLOWS, SESSION_PENDING_SAVES, SESSION_GEN_HISTORY]);
      return null;
    }

    try {
      const aesKey = await globalThis.VaultCrypto.importKeyBase64(sess.keyB64);
      const saltBytes = globalThis.VaultCrypto.base64ToBytes(sess.saltB64);
      const kdfParams = sess.kdfParams || globalThis.VaultCrypto.kdfParamsFromBundle(bundle);
      const vault = await globalThis.VaultCrypto.decryptVault(bundle, aesKey);
      if (!Array.isArray(vault?.items)) vault.items = [];
      const ctx = { aesKey, saltBytes, kdfParams, vault };
      if (purgeExpiredTrash(vault)) {
        await saveUnlockedContext(ctx);
      }
      return ctx;
    } catch (_) {
      return null;
    }
  }

  async function saveUnlockedContext(ctx, triggerAutoSync = false) {
    let kdfToUse = ctx.kdfParams;
    if (!kdfToUse) {
      const curRes = await ext.storage.local.get(STORAGE_VAULT);
      kdfToUse = curRes[STORAGE_VAULT]
        ? globalThis.VaultCrypto.kdfParamsFromBundle(curRes[STORAGE_VAULT])
        : globalThis.VaultCrypto.ARGON2ID_DEFAULTS;
      ctx.kdfParams = kdfToUse;
    }
    const bundle = await globalThis.VaultCrypto.encryptVault(ctx.vault, ctx.aesKey, ctx.saltBytes, kdfToUse);
    const rpSet = new Set();
    for (const item of ctx.vault.items) {
      if (!isActiveItem(item)) continue;
      if (Array.isArray(item.passkeys)) {
        for (const pk of item.passkeys) {
          if (pk?.rpId) rpSet.add(pk.rpId.toLowerCase());
        }
      }
    }
    const hints = [];
    for (const rp of rpSet) {
      hints.push(await globalThis.VaultPasskey.hashRpId(rp));
    }
    await ext.storage.local.set({
      [STORAGE_VAULT]: bundle,
      [STORAGE_PK_HINTS]: hints
    });
    if (triggerAutoSync && globalThis.VaultSync.isSyncConfigured(ctx.vault?.meta?.webdav) && ctx.vault?.meta?.webdav?.autoSync) {
      await scheduleFastAutoSync();
    }
  }

  async function hasPasskeyHint(rpId) {
    const res = await ext.storage.local.get(STORAGE_PK_HINTS);
    const hints = Array.isArray(res[STORAGE_PK_HINTS]) ? res[STORAGE_PK_HINTS] : [];
    if (hints.length === 0) return false;
    const targetHash = await globalThis.VaultPasskey.hashRpId(rpId);
    return hints.includes(targetHash);
  }

  async function setActiveFlow(pageHost, itemId) {
    if (!ext.storage.session || !pageHost || !itemId) return;
    const key = getFlowKey(pageHost);
    const res = await ext.storage.session.get(SESSION_FLOWS);
    const flows = res[SESSION_FLOWS] || {};
    const now = Date.now();

    for (const k of Object.keys(flows)) {
      if (!flows[k] || flows[k].expiresAt < now) delete flows[k];
    }

    flows[key] = { itemId, expiresAt: now + FLOW_TTL_MS };
    await ext.storage.session.set({ [SESSION_FLOWS]: flows });
  }

  async function getActiveFlowItemId(pageHost) {
    if (!ext.storage.session || !pageHost) return null;
    const key = getFlowKey(pageHost);
    const res = await ext.storage.session.get(SESSION_FLOWS);
    const flow = res[SESSION_FLOWS]?.[key];
    if (!flow || flow.expiresAt < Date.now()) return null;
    return flow.itemId || null;
  }

  // --- Счётчик (бейдж) на иконке щита ---
  async function updateTabBadge(tabId, tabUrl) {
    if (!ext.action?.setBadgeText || !tabId) return;
    try {
      const urlObj = parseUrlSafe(tabUrl || "");
      if (!urlObj || (urlObj.protocol !== "http:" && urlObj.protocol !== "https:")) {
        await ext.action.setBadgeText({ tabId, text: "" });
        return;
      }
      const ctx = await getUnlockedContext();
      if (!ctx) {
        await ext.action.setBadgeText({ tabId, text: "" });
        return;
      }
      const settings = await getSettings();
      const useEquiv = Boolean(settings.matchEquivalentDomains);
      const count = ctx.vault.items.filter(
        (item) => isLoginItem(item) && entryMatchesPage(item, urlObj, useEquiv)
      ).length;

      await ext.action.setBadgeText({ tabId, text: count > 0 ? String(count) : "" });
      if (count > 0) {
        await ext.action.setBadgeBackgroundColor({ tabId, color: "#2563eb" });
        if (ext.action.setBadgeTextColor) {
          await ext.action.setBadgeTextColor({ tabId, color: "#ffffff" });
        }
      }
    } catch (_) {}
  }

  async function refreshActiveTabBadge() {
    try {
      const tabs = await ext.tabs.query({ active: true, currentWindow: true });
      if (tabs && tabs[0]?.id) {
        await updateTabBadge(tabs[0].id, tabs[0].url || "");
      }
    } catch (_) {}
  }

  // --- Контекстное меню ПКМ ---
  async function rebuildContextMenus() {
    if (!ext.contextMenus) return;
    try {
      const settings = await getSettings();
      let fillTitle = "SovKey: Fill login / 2FA";
      let genTitle = "SovKey: Generate & insert password";
      if (globalThis.VaultI18n) {
        await globalThis.VaultI18n.loadLocale(settings.language || "auto");
        fillTitle = globalThis.VaultI18n.t("ctxFill");
        genTitle = globalThis.VaultI18n.t("ctxGenPass");
      }

      await new Promise((resolve) => {
        try {
          const maybePromise = ext.contextMenus.removeAll(() => resolve());
          if (maybePromise?.then) maybePromise.then(resolve, resolve);
        } catch (_) {
          resolve();
        }
      });

      ext.contextMenus.create({
        id: CTX_FILL_ID,
        title: fillTitle,
        contexts: ["editable", "page"]
      });
      ext.contextMenus.create({
        id: CTX_GEN_PASS_ID,
        title: genTitle,
        contexts: ["editable"]
      });
    } catch (_) {}
  }

  // --- Автоочистка буфера обмена через chrome.alarms (надёжно даже при сне Service Worker) ---
  async function scheduleClipboardClear(seconds) {
    const sec = Number(seconds) || 0;
    if (ext.alarms) {
      await ext.alarms.clear(ALARM_CLIPBOARD);
      if (sec > 0) {
        ext.alarms.create(ALARM_CLIPBOARD, { when: Date.now() + sec * 1000 });
      }
    }
  }

  async function lockVaultNow(showToastOnTab = false) {
    if (ext.storage.session) {
      await ext.storage.session.remove([SESSION_KEY, SESSION_FLOWS, SESSION_PENDING_SAVES, SESSION_GEN_HISTORY]);
    }
    await refreshActiveTabBadge();
    if (showToastOnTab) {
      try {
        const tabs = await ext.tabs.query({ active: true, currentWindow: true });
        if (tabs?.[0]?.id) {
          const settings = await getSettings();
          const ui = await buildUiPayload(settings);
          await ext.tabs.sendMessage(tabs[0].id, {
            type: "SHOW_PAGE_TOAST",
            text: ui.toastLocked || "Vault locked",
            ui
          });
        }
      } catch (_) {}
    }
  }

  async function scheduleFastAutoSync() {
    if (fastSyncTimer) {
      clearTimeout(fastSyncTimer);
      fastSyncTimer = null;
    }
    // Fast 1.5s debounce while service worker is awake (bypasses Chromium MV3 30s alarm clamp)
    fastSyncTimer = setTimeout(() => {
      fastSyncTimer = null;
      runBackgroundWebdavSync(true).catch(() => {});
    }, 1500);
    // Backup MV3 alarm in case service worker goes idle before 1.5s
    if (ext.alarms) {
      try {
        await ext.alarms.clear(ALARM_WEBDAV_SYNC);
        ext.alarms.create(ALARM_WEBDAV_SYNC, { delayInMinutes: 0.5 });
      } catch (_) {}
    }
  }

  async function runBackgroundWebdavSync(force = false, overrideConfig = null, masterPassword = "") {
    if (webdavSyncInFlight) {
      if (force) webdavPendingResync = true;
      return { ok: false, skipped: true, error: "Sync already in progress" };
    }
    const ctx = await getUnlockedContext();
    if (!ctx) return { ok: false, locked: true, error: "Vault locked" };
    const wd = overrideConfig || ctx.vault?.meta?.webdav;
    if (!globalThis.VaultSync.isSyncConfigured(wd)) return { ok: false, disabled: true, error: "Sync not configured" };
    if (!overrideConfig && !wd.autoSync) return { ok: false, disabled: true };

    const settings = await getSettings();
    const lastAt = Number(settings.lastSyncAt) || 0;
    if (!force && !overrideConfig && lastAt > 0 && Date.now() - lastAt < 8 * 1000) {
      return { ok: true, skipped: true };
    }

    webdavSyncInFlight = true;
    const preSyncAesKey = ctx.aesKey;
    const preSyncBundleIv = (await ext.storage.local.get(STORAGE_VAULT))[STORAGE_VAULT]?.iv || "";
    try {
      if (ext.alarms) {
        ext.alarms.clear(ALARM_WEBDAV_SYNC).catch(() => {});
      }
      const res = await globalThis.VaultSync.webdavSync({
        config: wd,
        localVault: ctx.vault,
        localAesKey: ctx.aesKey,
        localSaltBytes: ctx.saltBytes,
        localKdfParams: ctx.kdfParams,
        masterPassword
      });
      if (res?.ok) {
        const finalCfg = {
          ...wd,
          url: res.updatedUrl ? res.updatedUrl : (wd.url || "")
        };
        let bioCleared = false;
        if (res.saltAdopted && res.adoptedAesKey && res.adoptedSaltBytes) {
          ctx.aesKey = res.adoptedAesKey;
          ctx.saltBytes = res.adoptedSaltBytes;
          if (res.adoptedKdfParams) ctx.kdfParams = res.adoptedKdfParams;
          if (ext.storage.session) {
            const curSessRes = await ext.storage.session.get(SESSION_KEY);
            const curSess = curSessRes[SESSION_KEY] || {};
            const keyB64 = await globalThis.VaultCrypto.exportKeyBase64(ctx.aesKey);
            const saltB64 = globalThis.VaultCrypto.bytesToBase64(ctx.saltBytes);
            await ext.storage.session.set({
              [SESSION_KEY]: {
                ...curSess,
                keyB64,
                saltB64,
                kdfParams: ctx.kdfParams
              }
            });
          }
          try {
            const bioRes = await ext.storage.local.get("vk_bio");
            if (bioRes?.vk_bio) {
              await ext.storage.local.remove("vk_bio");
              bioCleared = true;
            }
          } catch (_) {}
        }

        // Re-read current local storage in case edits landed while network sync was in-flight
        let finalVault = res.vault;
        let localMutatedDuringSync = false;
        const latestRawBundle = (await ext.storage.local.get(STORAGE_VAULT))[STORAGE_VAULT];
        if (latestRawBundle && (latestRawBundle.iv || "") !== preSyncBundleIv) {
          try {
            const latestLocalVault = await globalThis.VaultCrypto.decryptVault(latestRawBundle, preSyncAesKey);
            finalVault = globalThis.VaultSync.mergeVaults(latestLocalVault, res.vault).vault;
            localMutatedDuringSync = true;
            webdavPendingResync = true;
          } catch (_) {}
        }

        const cfgChanged =
          Boolean(overrideConfig) ||
          Boolean(res.saltAdopted) ||
          finalCfg.url !== (ctx.vault?.meta?.webdav?.url || "");
        if (res.changedLocal !== false || cfgChanged || localMutatedDuringSync) {
          ctx.vault = finalVault;
          if (!ctx.vault.meta || typeof ctx.vault.meta !== "object") ctx.vault.meta = {};
          ctx.vault.meta.webdav = finalCfg;
          await saveUnlockedContext(ctx, false);
        }
        const freshSettings = await getSettings();
        freshSettings.lastSyncAt = res.syncedAt;
        freshSettings.lastSyncStats = res.stats;
        await ext.storage.local.set({ [STORAGE_SETTINGS]: freshSettings });
        if (res.changedLocal !== false || res.saltAdopted) {
          await refreshActiveTabBadge();
        }
        return {
          ok: true,
          stats: res.stats,
          syncedAt: res.syncedAt,
          updatedUrl: finalCfg.url,
          changedLocal: res.changedLocal !== false,
          uploaded: res.uploaded !== false,
          saltAdopted: Boolean(res.saltAdopted),
          bioCleared
        };
      }
      return { ok: false, needMasterPassword: Boolean(res?.needMasterPassword) };
    } catch (err) {
      return { ok: false, error: err?.message || "Sync error" };
    } finally {
      webdavSyncInFlight = false;
      if (webdavPendingResync) {
        webdavPendingResync = false;
        scheduleFastAutoSync().catch(() => {});
      }
    }
  }

  // --- Предложение сохранить / обновить пароль (RAM-only в storage.session) ---
  async function getPendingSave(pageHost) {
    if (!ext.storage.session || !pageHost) return null;
    const key = getFlowKey(pageHost);
    const res = await ext.storage.session.get(SESSION_PENDING_SAVES);
    const map = res[SESSION_PENDING_SAVES] || {};
    const entry = map[key];
    if (!entry || entry.expiresAt < Date.now()) {
      if (entry) {
        delete map[key];
        await ext.storage.session.set({ [SESSION_PENDING_SAVES]: map });
      }
      return null;
    }
    return entry;
  }

  async function setPendingSave(pageHost, entry) {
    if (!ext.storage.session || !pageHost) return;
    const key = getFlowKey(pageHost);
    const res = await ext.storage.session.get(SESSION_PENDING_SAVES);
    const map = res[SESSION_PENDING_SAVES] || {};
    const now = Date.now();
    for (const k of Object.keys(map)) {
      if (!map[k] || map[k].expiresAt < now) delete map[k];
    }
    map[key] = { ...entry, expiresAt: now + PENDING_SAVE_TTL_MS };
    await ext.storage.session.set({ [SESSION_PENDING_SAVES]: map });
  }

  async function clearPendingSave(pageHost) {
    if (!ext.storage.session || !pageHost) return;
    const key = getFlowKey(pageHost);
    const res = await ext.storage.session.get(SESSION_PENDING_SAVES);
    const map = res[SESSION_PENDING_SAVES] || {};
    if (map[key]) {
      delete map[key];
      await ext.storage.session.set({ [SESSION_PENDING_SAVES]: map });
    }
  }

  function findPasskeysForRp(items, rpId, allowIds = []) {
    const targetRp = String(rpId || "").toLowerCase();
    const allowSet = allowIds.length > 0 ? new Set(allowIds) : null;
    const found = [];

    for (const item of items) {
      if (!isActiveItem(item)) continue;
      if (!Array.isArray(item.passkeys)) continue;
      for (const pk of item.passkeys) {
        if (!pk?.id || !pk?.rpId) continue;
        if (pk.rpId.toLowerCase() !== targetRp) continue;
        if (allowSet && !allowSet.has(pk.id)) continue;
        found.push({ item, pk });
      }
    }
    return found;
  }

  // Общее действие заполнения для Ctrl+Shift+L и ПКМ-меню
  async function triggerAutofillOnTab(tab, frameId = undefined, frameUrl = undefined) {
    if (!tab?.id) return;
    const targetUrl =
      typeof frameId === "number" && frameId !== 0
        ? frameUrl || ""
        : frameUrl || tab.url || "";
    const urlObj = parseUrlSafe(targetUrl);
    if (!urlObj || (urlObj.protocol !== "http:" && urlObj.protocol !== "https:")) return;
    const pageHost = urlObj.hostname.replace(/^www\./i, "").toLowerCase();

    const settings = await getSettings();
    const ui = await buildUiPayload(settings);
    const ctx = await getUnlockedContext();
    const sendOpts = typeof frameId === "number" ? { frameId } : { frameId: 0 };

    if (!ctx) {
      await ext.tabs.sendMessage(
        tab.id,
        {
          type: "SHOW_PAGE_TOAST",
          text: ui.pageToastLocked,
          ui
        },
        { frameId: 0 }
      );
      return;
    }

    const useEquiv = Boolean(settings.matchEquivalentDomains);
    const matches = sortMatchedEntries(
      ctx.vault.items.filter((i) => isLoginItem(i) && entryMatchesPage(i, urlObj, useEquiv))
    );

    if (matches.length === 0) {
      await ext.tabs.sendMessage(
        tab.id,
        {
          type: "SHOW_PAGE_TOAST",
          text: ui.pageToastNoMatch,
          ui
        },
        { frameId: 0 }
      );
      return;
    }

    const preferredId = await getActiveFlowItemId(pageHost);
    const single =
      matches.length === 1
        ? matches[0]
        : matches.find((m) => m.id === preferredId) || null;

    if (single) {
      if (single.ssoProvider && !single.password && !single.totp) {
        single.lastUsedAt = Date.now();
        await saveUnlockedContext(ctx);
        await ext.tabs.sendMessage(
          tab.id,
          {
            type: "SHOW_SSO_REMINDER",
            match: {
              id: single.id,
              name: single.name || pageHost,
              username: single.username || "",
              ssoProvider: single.ssoProvider
            },
            ui
          },
          { frameId: 0 }
        );
        return;
      }
      let totpCode = "";
      if (single.totp) {
        try {
          const res = await globalThis.VaultTotp.generateTotp(single.totp);
          totpCode = res.code;
        } catch (_) {}
      }
      single.lastUsedAt = Date.now();
      await saveUnlockedContext(ctx);
      await setActiveFlow(pageHost, single.id);
      await ext.tabs.sendMessage(
        tab.id,
        {
          type: "HOTKEY_FILL",
          username: single.username || "",
          password: single.password || "",
          previousPassword: getRecentPreviousPassword(single),
          totpCode,
          ui
        },
        sendOpts
      );
    } else {
      await ext.tabs.sendMessage(tab.id, { type: "HOTKEY_PICKER", ui }, sendOpts);
    }
  }

  async function handleMessage(msg, sender) {
    if (msg?.type === "SET_ACTIVE_FLOW") {
      const host = extractHost(msg.url || sender?.url || sender?.tab?.url || "");
      if (host && msg.itemId) {
        await setActiveFlow(host, msg.itemId);
      }
      return { ok: true };
    }

    if (msg?.type === "SCHEDULE_CLIPBOARD_CLEAR") {
      scheduleClipboardClear(msg.seconds);
      return { ok: true };
    }

    if (msg?.type === "REFRESH_BADGE") {
      await refreshActiveTabBadge();
      return { ok: true };
    }

    if (msg?.type === "REFRESH_CONTEXT_MENUS") {
      await rebuildContextMenus();
      return { ok: true };
    }

    if (msg?.type === "SCHEDULE_WEBDAV_SYNC") {
      await scheduleFastAutoSync();
      return { ok: true };
    }

    if (msg?.type === "TRIGGER_WEBDAV_PULL") {
      return await runBackgroundWebdavSync(Boolean(msg.force));
    }

    if (msg?.type === "RUN_WEBDAV_SYNC_NOW") {
      return await runBackgroundWebdavSync(true, msg.config || null, String(msg.masterPassword || ""));
    }

    const pageUrl = sender?.url || sender?.tab?.url || "";
    const parsedUrl = parseUrlSafe(pageUrl);
    if (!parsedUrl) {
      return { ok: false, locked: true, matches: [] };
    }

    const rawHostname = parsedUrl.hostname.toLowerCase();
    const pageHost = rawHostname.replace(/^www\./i, "");
    const origin = parsedUrl.origin;
    const settings = await getSettings();
    const useEquiv = Boolean(settings.matchEquivalentDomains);

    if (msg?.type === "GET_PAGE_STATUS") {
      const ui = await buildUiPayload(settings);
      const ctx = await getUnlockedContext();
      if (!ctx) {
        if (sender?.tab?.id) await updateTabBadge(sender.tab.id, pageUrl);
        return { ok: true, locked: true, settings, ui, matches: [], preferredItemId: null };
      }

      const matched = sortMatchedEntries(
        ctx.vault.items.filter((item) => isLoginItem(item) && entryMatchesPage(item, parsedUrl, useEquiv))
      );

      const matches = matched.map((item) => ({
        id: item.id,
        name: item.name || extractHost(item.url) || ui.pkAccount || "Account",
        username: item.username || "",
        hasPassword: Boolean(item.password),
        hasTotp: Boolean(item.totp),
        hasPasskey: Array.isArray(item.passkeys) && item.passkeys.length > 0,
        ssoProvider: item.ssoProvider || ""
      }));

      if (sender?.tab?.id) await updateTabBadge(sender.tab.id, pageUrl);

      const savedId = await getActiveFlowItemId(pageHost);
      const preferredItemId = matches.some((m) => m.id === savedId) ? savedId : null;

      return { ok: true, locked: false, settings, ui, matches, preferredItemId };
    }

    if (msg?.type === "GET_CREDENTIALS") {
      const ctx = await getUnlockedContext();
      if (!ctx) return { ok: false, locked: true };

      const item = ctx.vault.items.find(
        (i) => isLoginItem(i) && i.id === msg.itemId && entryMatchesPage(i, parsedUrl, useEquiv)
      );
      if (!item) return { ok: false, error: "Entry not found" };

      item.lastUsedAt = Date.now();
      await saveUnlockedContext(ctx);
      await setActiveFlow(pageHost, item.id);

      let totpCode = "";
      if (msg.wantTotp && item.totp) {
        try {
          const res = await globalThis.VaultTotp.generateTotp(item.totp);
          totpCode = res.code;
        } catch (_) {}
      }

      return {
        ok: true,
        username: item.username || "",
        password: msg.wantPassword ? item.password || "" : "",
        previousPassword: msg.wantPassword ? getRecentPreviousPassword(item) : "",
        totpCode
      };
    }

    // --- Автопредложение сохранения / обновления пароля ---
    if (msg?.type === "REPORT_LOGIN_SUBMIT") {
      if (!settings.promptSavePasswords) return { ok: false };
      const ctx = await getUnlockedContext();
      if (!ctx) return { ok: false };

      const username = String(msg.username || "").trim();
      const password = String(msg.password || "");
      if (password.length < 2) return { ok: false };

      const siteMatches = ctx.vault.items.filter(
        (i) => isLoginItem(i) && entryMatchesPage(i, parsedUrl, useEquiv)
      );

      const exactSame = siteMatches.find(
        (i) =>
          i.password === password &&
          (!username || !i.username || i.username.toLowerCase() === username.toLowerCase())
      );
      if (exactSame) {
        await clearPendingSave(pageHost);
        return { ok: true, pending: null };
      }

      let existing = null;
      if (username) {
        existing = siteMatches.find(
          (i) => (i.username || "").toLowerCase() === username.toLowerCase()
        ) || null;
      } else if (siteMatches.length === 1) {
        existing = siteMatches[0];
      }

      const siteTitle = String(msg.title || "").trim();
      const cleanName = existing?.name || cleanSiteName(siteTitle, pageHost);

      const pending = {
        mode: existing ? "update" : "create",
        existingItemId: existing ? existing.id : null,
        name: cleanName,
        host: pageHost,
        origin,
        username: username || existing?.username || "",
        password
      };

      await setPendingSave(pageHost, pending);
      const ui = await buildUiPayload(settings);

      return {
        ok: true,
        ui,
        pending: {
          mode: pending.mode,
          name: pending.name,
          host: pending.host,
          username: pending.username
        }
      };
    }

    if (msg?.type === "REPORT_SSO_CLICK") {
      if (!settings.promptSavePasswords) return { ok: false };
      const ctx = await getUnlockedContext();
      if (!ctx) return { ok: false };

      const provider = String(msg.provider || "").toLowerCase().trim();
      if (!provider) return { ok: false };

      const baseHost = getBaseDomain(pageHost);
      const selfList = SSO_SELF_DOMAINS[provider] || [];
      if (selfList.includes(baseHost) || selfList.includes(pageHost)) {
        return { ok: false };
      }

      const siteMatches = sortMatchedEntries(
        ctx.vault.items.filter((i) => isLoginItem(i) && entryMatchesPage(i, parsedUrl, useEquiv))
      );

      // Если для этого сайта уже привязан этот же провайдер — не дублируем и не беспокоим
      if (siteMatches.some((i) => (i.ssoProvider || "").toLowerCase() === provider)) {
        return { ok: true, pending: null };
      }

      const existing =
        siteMatches.find((i) => !i.ssoProvider) ||
        siteMatches[0] ||
        null;

      const siteItems = siteMatches.map((i) => ({
        id: i.id,
        name: i.name || extractHost(i.url) || pageHost,
        username: i.username || ""
      }));

      const cleanName = existing
        ? (existing.name || pageHost)
        : cleanSiteName(msg.title, pageHost);

      const pending = {
        mode: existing ? "sso_attach" : "sso",
        existingItemId: existing ? existing.id : null,
        siteItems,
        ssoProvider: provider,
        name: cleanName,
        host: pageHost,
        origin,
        username: existing?.username || "",
        password: ""
      };

      await setPendingSave(pageHost, pending);
      const ui = await buildUiPayload(settings);
      return {
        ok: true,
        ui,
        pending: {
          mode: pending.mode,
          existingItemId: pending.existingItemId,
          siteItems: pending.siteItems,
          ssoProvider: provider,
          name: pending.name,
          host: pending.host,
          username: pending.username
        }
      };
    }

    if (msg?.type === "GET_PENDING_SAVE") {
      if (!settings.promptSavePasswords) return { ok: true, pending: null };
      const ctx = await getUnlockedContext();
      if (!ctx) return { ok: true, pending: null };
      const pending = await getPendingSave(pageHost);
      if (!pending) return { ok: true, pending: null };
      const ui = await buildUiPayload(settings);
      return {
        ok: true,
        ui,
        pending: {
          mode: pending.mode,
          existingItemId: pending.existingItemId || null,
          siteItems: Array.isArray(pending.siteItems) ? pending.siteItems : [],
          ssoProvider: pending.ssoProvider || "",
          name: pending.name,
          host: pending.host,
          username: pending.username || ""
        }
      };
    }

    if (msg?.type === "DISMISS_PENDING_SAVE") {
      await clearPendingSave(pageHost);
      return { ok: true };
    }

    if (msg?.type === "ACCEPT_PENDING_SAVE") {
      const ctx = await getUnlockedContext();
      if (!ctx) return { ok: false, locked: true };
      const pending = await getPendingSave(pageHost);
      if (!pending) return { ok: false };

      const saveAsNew = Boolean(msg.saveAsNew) || msg.targetItemId === "__new__";
      const chosenId = msg.targetItemId && msg.targetItemId !== "__new__"
        ? msg.targetItemId
        : pending.existingItemId;

      if ((pending.mode === "sso_attach" || pending.mode === "sso") && pending.ssoProvider) {
        const target = !saveAsNew && chosenId
          ? ctx.vault.items.find((i) => isLoginItem(i) && i.id === chosenId)
          : null;

        if (target) {
          target.ssoProvider = pending.ssoProvider;
          target.lastUsedAt = Date.now();
          target.updatedAt = Date.now();
        } else {
          ctx.vault.items.push({
            id: crypto.randomUUID(),
            type: "login",
            name: cleanSiteName(pending.name, pending.host),
            url: pending.origin,
            urlMatchMode: "base",
            ssoProvider: pending.ssoProvider,
            username: pending.username || "",
            password: "",
            passwordHistory: [],
            customFields: [],
            totp: null,
            passkeys: [],
            favorite: false,
            notes: "",
            lastUsedAt: Date.now(),
            updatedAt: Date.now()
          });
        }
      } else if (!saveAsNew && pending.mode === "update" && pending.existingItemId) {
        const target = ctx.vault.items.find((i) => isLoginItem(i) && i.id === pending.existingItemId);
        if (target) {
          if (target.password && target.password !== pending.password) {
            pushPasswordHistory(target, target.password);
            target.hibpBreached = false;
          }
          target.password = pending.password;
          if (!target.username && pending.username) target.username = pending.username;
          target.lastUsedAt = Date.now();
          target.updatedAt = Date.now();
        } else {
          ctx.vault.items.push({
            id: crypto.randomUUID(),
            type: "login",
            name: cleanSiteName(pending.name, pending.host),
            url: pending.origin,
            urlMatchMode: "base",
            username: pending.username,
            password: pending.password,
            passwordHistory: [],
            customFields: [],
            totp: null,
            passkeys: [],
            favorite: false,
            notes: "",
            lastUsedAt: Date.now(),
            updatedAt: Date.now()
          });
        }
      } else {
        ctx.vault.items.push({
          id: crypto.randomUUID(),
          type: "login",
          name: cleanSiteName(pending.name, pending.host),
          url: pending.origin,
          urlMatchMode: "base",
          username: pending.username,
          password: pending.password,
          passwordHistory: [],
          customFields: [],
          totp: null,
          passkeys: [],
          favorite: false,
          notes: "",
          lastUsedAt: Date.now(),
          updatedAt: Date.now()
        });
      }

      await saveUnlockedContext(ctx, true);
      await clearPendingSave(pageHost);
      await refreshActiveTabBadge();
      return { ok: true };
    }

    // --- Passkey: создание ---
    if (msg?.type === "PASSKEY_PREPARE_CREATE") {
      if (!settings.enablePasskeys) return { fallback: true };
      if (!(parsedUrl.protocol === "https:" || (parsedUrl.protocol === "http:" && rawHostname === "localhost"))) {
        return { error: { name: "SecurityError", message: "WebAuthn requires HTTPS or localhost" } };
      }

      const rpId = String(msg.payload?.rpId || rawHostname).toLowerCase().trim();
      if (!isValidRpIdForHost(rpId, rawHostname)) {
        return { error: { name: "SecurityError", message: "rpId mismatch" } };
      }

      const ui = await buildUiPayload(settings);
      const ctx = await getUnlockedContext();
      if (!ctx) {
        const vaultExists = Boolean((await ext.storage.local.get(STORAGE_VAULT))[STORAGE_VAULT]);
        if (!vaultExists) return { fallback: true };
        return { locked: true, rpId, ui };
      }

      const siteItems = sortMatchedEntries(
        ctx.vault.items.filter(
          (item) =>
            isLoginItem(item) &&
            (entryMatchesPage(item, parsedUrl, useEquiv) || hostMatches(item.url, rpId, useEquiv))
        )
      ).map((item) => ({
        id: item.id,
        name: item.name || extractHost(item.url) || rpId,
        username: item.username || ""
      }));

      const reqUser = String(msg.payload?.userName || "").toLowerCase();
      let recommendedItemId = null;
      if (reqUser) {
        const byUser = siteItems.find((i) => i.username.toLowerCase() === reqUser);
        if (byUser) recommendedItemId = byUser.id;
      }
      if (!recommendedItemId && siteItems.length === 1) {
        recommendedItemId = siteItems[0].id;
      }

      const excludeIds = Array.isArray(msg.payload?.excludeCredentialIds) ? msg.payload.excludeCredentialIds : [];
      const alreadyExcluded =
        excludeIds.length > 0 && findPasskeysForRp(ctx.vault.items, rpId, excludeIds).length > 0;

      return { locked: false, rpId, ui, siteItems, recommendedItemId, alreadyExcluded };
    }

    if (msg?.type === "PASSKEY_COMPLETE_CREATE") {
      if (!settings.enablePasskeys) return { ok: false };
      if (!(parsedUrl.protocol === "https:" || (parsedUrl.protocol === "http:" && rawHostname === "localhost"))) {
        return { ok: false, error: { name: "SecurityError", message: "WebAuthn requires HTTPS or localhost" } };
      }

      const rpId = String(msg.payload?.rpId || rawHostname).toLowerCase().trim();
      if (!isValidRpIdForHost(rpId, rawHostname)) {
        return { ok: false, error: { name: "SecurityError", message: "rpId mismatch" } };
      }

      const ctx = await getUnlockedContext();
      if (!ctx) {
        return { ok: false, error: { name: "NotAllowedError", message: "Vault is locked" } };
      }

      const { record, response } = await globalThis.VaultPasskey.createPasskey({
        rpId,
        rpName: msg.payload?.rpName || rpId,
        origin,
        challengeB64: msg.payload?.challengeB64 || "",
        userIdB64: msg.payload?.userIdB64 || "",
        userName: msg.payload?.userName || "",
        userDisplayName: msg.payload?.userDisplayName || "",
        credPropsRequested: Boolean(msg.payload?.credPropsRequested)
      });

      let targetItem = msg.targetItemId
        ? ctx.vault.items.find((i) => isLoginItem(i) && i.id === msg.targetItemId)
        : null;

      if (targetItem) {
        if (!Array.isArray(targetItem.passkeys)) targetItem.passkeys = [];
        targetItem.passkeys.push(record);
        const urls = splitUrls(targetItem.url);
        if (!urls.some((u) => domainsMatch(extractHost(u), pageHost, useEquiv))) {
          urls.push(origin);
          targetItem.url = urls.join("\n");
        }
        if (!targetItem.username && record.userName) {
          targetItem.username = record.userName;
        }
        targetItem.lastUsedAt = Date.now();
        targetItem.updatedAt = Date.now();
      } else {
        targetItem = {
          id: crypto.randomUUID(),
          type: "login",
          name: msg.payload?.rpName || rpId,
          url: origin,
          urlMatchMode: "base",
          username: record.userName || "",
          password: "",
          passwordHistory: [],
          customFields: [],
          totp: null,
          passkeys: [record],
          favorite: false,
          notes: "",
          lastUsedAt: Date.now(),
          updatedAt: Date.now()
        };
        ctx.vault.items.push(targetItem);
      }

      await saveUnlockedContext(ctx, true);
      await refreshActiveTabBadge();
      return { ok: true, credential: response };
    }

    // --- Passkey: вход / подпись ---
    if (msg?.type === "PASSKEY_PREPARE_GET") {
      if (!settings.enablePasskeys) return { fallback: true };
      if (!(parsedUrl.protocol === "https:" || (parsedUrl.protocol === "http:" && rawHostname === "localhost"))) {
        return { error: { name: "SecurityError", message: "WebAuthn requires HTTPS or localhost" } };
      }

      const rpId = String(msg.payload?.rpId || rawHostname).toLowerCase().trim();
      if (!isValidRpIdForHost(rpId, rawHostname)) {
        return { error: { name: "SecurityError", message: "rpId mismatch" } };
      }

      const ui = await buildUiPayload(settings);
      const ctx = await getUnlockedContext();
      if (!ctx) {
        const maybeHas = await hasPasskeyHint(rpId);
        if (!maybeHas) return { fallback: true };
        return { locked: true, rpId, ui };
      }

      const allowIds = Array.isArray(msg.payload?.allowCredentialIds) ? msg.payload.allowCredentialIds : [];
      const found = findPasskeysForRp(ctx.vault.items, rpId, allowIds);
      if (found.length === 0) {
        return { fallback: true };
      }

      const candidates = found.map(({ item, pk }) => ({
        credentialId: pk.id,
        itemId: item.id,
        itemName: item.name || pk.rpName || pk.rpId,
        rpId: pk.rpId,
        userName: pk.userName || item.username || "",
        userDisplayName: pk.userDisplayName || ""
      }));

      return { locked: false, rpId, ui, candidates };
    }

    if (msg?.type === "PASSKEY_COMPLETE_GET") {
      if (!settings.enablePasskeys) return { ok: false };
      if (!(parsedUrl.protocol === "https:" || (parsedUrl.protocol === "http:" && rawHostname === "localhost"))) {
        return { ok: false, error: { name: "SecurityError", message: "WebAuthn requires HTTPS or localhost" } };
      }

      const rpId = String(msg.payload?.rpId || rawHostname).toLowerCase().trim();
      if (!isValidRpIdForHost(rpId, rawHostname)) {
        return { ok: false, error: { name: "SecurityError", message: "rpId mismatch" } };
      }

      const ctx = await getUnlockedContext();
      if (!ctx) {
        return { ok: false, error: { name: "NotAllowedError", message: "Vault is locked" } };
      }

      const found = findPasskeysForRp(ctx.vault.items, rpId, [msg.credentialId]);
      if (found.length === 0) {
        return { ok: false, error: { name: "NotAllowedError", message: "Passkey not found" } };
      }

      const { item, pk } = found[0];
      item.lastUsedAt = Date.now();
      await saveUnlockedContext(ctx);
      await setActiveFlow(pageHost, item.id);

      const response = await globalThis.VaultPasskey.signAssertion({
        passkeyRecord: pk,
        rpId,
        origin,
        challengeB64: msg.payload?.challengeB64 || ""
      });

      return { ok: true, credential: response };
    }

    return { ok: false };
  }

  // --- Горячие клавиши: Ctrl+Shift+L (заполнить) и Ctrl+Shift+K (заблокировать) ---
  if (ext.commands?.onCommand) {
    ext.commands.onCommand.addListener(async (command) => {
      try {
        if (command === "lock-vault") {
          await lockVaultNow(true);
          return;
        }
        if (command === "autofill-credentials") {
          const tabs = await ext.tabs.query({ active: true, currentWindow: true });
          if (tabs?.[0]) await triggerAutofillOnTab(tabs[0]);
        }
      } catch (_) {}
    });
  }

  async function ensurePeriodicAlarms() {
    if (!ext.alarms) return;
    try {
      if (!(await ext.alarms.get(ALARM_AUTOLOCK))) {
        ext.alarms.create(ALARM_AUTOLOCK, { periodInMinutes: 1 });
      }
      if (!(await ext.alarms.get(ALARM_WEBDAV_PERIODIC))) {
        ext.alarms.create(ALARM_WEBDAV_PERIODIC, { periodInMinutes: 2 });
      }
    } catch (_) {}
  }

  // --- Надёжные будильники (MV3 Alarms): очистка буфера, автоблокировка, автосинк ---
  if (ext.alarms?.onAlarm) {
    ext.alarms.onAlarm.addListener(async (alarm) => {
      if (alarm.name === ALARM_CLIPBOARD) {
        try {
          const tabs = await ext.tabs.query({ active: true, currentWindow: true });
          if (tabs?.[0]?.id) {
            await ext.tabs.sendMessage(tabs[0].id, { type: "CLEAR_CLIPBOARD" });
          }
        } catch (_) {}
        return;
      }
      if (alarm.name === ALARM_AUTOLOCK) {
        if (!ext.storage.session) return;
        const res = await ext.storage.session.get(SESSION_KEY);
        const sess = res[SESSION_KEY];
        if (sess && sess.expiresAt > 0 && Date.now() > sess.expiresAt) {
          await lockVaultNow(false);
        }
        return;
      }
      if (alarm.name === ALARM_WEBDAV_SYNC) {
        await runBackgroundWebdavSync(true);
        return;
      }
      if (alarm.name === ALARM_WEBDAV_PERIODIC) {
        await runBackgroundWebdavSync(false);
      }
    });
  }

  // --- Блокировка при блокировке Windows / экрана (Win+L) ---
  if (ext.idle?.onStateChanged) {
    try {
      ext.idle.setDetectionInterval(60);
    } catch (_) {}
    ext.idle.onStateChanged.addListener(async (newState) => {
      if (newState !== "locked") return;
      const settings = await getSettings();
      if (settings.lockOnSystemLock !== false) {
        await lockVaultNow(false);
      }
    });
  }

  // --- Обработка кликов в контекстном меню ПКМ ---
  if (ext.contextMenus?.onClicked) {
    ext.contextMenus.onClicked.addListener(async (info, tab) => {
      if (!tab?.id) return;
      try {
        if (info.menuItemId === CTX_FILL_ID) {
          await triggerAutofillOnTab(tab, info.frameId, info.frameUrl);
          return;
        }
        if (info.menuItemId === CTX_GEN_PASS_ID) {
          const settings = await getSettings();
          const ui = await buildUiPayload(settings);
          const pw = globalThis.VaultCrypto.generatePassword(20);
          if (ext.storage.session) {
            const histRes = await ext.storage.session.get(SESSION_GEN_HISTORY);
            const prev = Array.isArray(histRes[SESSION_GEN_HISTORY]) ? histRes[SESSION_GEN_HISTORY] : [];
            const next = [pw, ...prev.filter((x) => x !== pw)].slice(0, 5);
            await ext.storage.session.set({ [SESSION_GEN_HISTORY]: next });
          }
          const sendOpts = typeof info.frameId === "number" ? { frameId: info.frameId } : undefined;
          await ext.tabs.sendMessage(
            tab.id,
            {
              type: "INSERT_GENERATED_PASSWORD",
              password: pw,
              clipboardClearSeconds: settings.clipboardClearSeconds ?? 30,
              ui
            },
            sendOpts
          );
          if ((settings.clipboardClearSeconds ?? 30) > 0) {
            scheduleClipboardClear(settings.clipboardClearSeconds ?? 30);
          }
        }
      } catch (_) {}
    });
  }

  if (ext.runtime?.onInstalled) {
    ext.runtime.onInstalled.addListener(() => {
      ensurePeriodicAlarms();
      rebuildContextMenus();
      refreshActiveTabBadge();
    });
  }

  if (ext.runtime?.onStartup) {
    ext.runtime.onStartup.addListener(() => {
      ensurePeriodicAlarms();
      rebuildContextMenus();
      refreshActiveTabBadge();
    });
  }

  if (ext.tabs?.onActivated) {
    ext.tabs.onActivated.addListener(async ({ tabId }) => {
      try {
        const tab = await ext.tabs.get(tabId);
        await updateTabBadge(tabId, tab?.url || "");
      } catch (_) {}
    });
  }

  if (ext.tabs?.onUpdated) {
    ext.tabs.onUpdated.addListener((tabId, changeInfo, tab) => {
      if (changeInfo.url || changeInfo.status === "complete") {
        updateTabBadge(tabId, changeInfo.url || tab?.url || "");
      }
    });
  }

  if (ext.windows?.onFocusChanged) {
    ext.windows.onFocusChanged.addListener(() => {
      refreshActiveTabBadge();
    });
  }

  if (ext.storage?.onChanged) {
    ext.storage.onChanged.addListener((changes) => {
      if (changes[SESSION_KEY] || changes[STORAGE_VAULT] || changes[STORAGE_SETTINGS]) {
        refreshActiveTabBadge();
      }
      if (changes[STORAGE_SETTINGS]) {
        const oldLang = changes[STORAGE_SETTINGS].oldValue?.language;
        const newLang = changes[STORAGE_SETTINGS].newValue?.language;
        if (oldLang !== newLang) {
          rebuildContextMenus();
        }
      }
    });
  }

  if (globalThis.browser?.runtime?.onMessage) {
    globalThis.browser.runtime.onMessage.addListener((msg, sender) => handleMessage(msg, sender));
  } else {
    globalThis.chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
      handleMessage(msg, sender)
        .then(sendResponse)
        .catch((err) => sendResponse({ ok: false, error: err?.message || "Error" }));
      return true;
    });
  }

  refreshActiveTabBadge();
})();
