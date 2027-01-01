(() => {
  const ext = globalThis.browser ?? globalThis.chrome;
  const STORAGE_VAULT = "vk_vault";
  const STORAGE_SETTINGS = "vk_settings";
  const STORAGE_PK_HINTS = "vk_pk_hints";
  const SESSION_KEY = "vk_session";
  const SESSION_FLOWS = "vk_flows";
  const SESSION_PENDING_SAVES = "vk_pending_saves";
  const SESSION_GEN_HISTORY = "vk_gen_history";
  const TRASH_RETENTION_MS = 30 * 24 * 60 * 60 * 1000;

  const t = (key, vars) => window.VaultI18n.t(key, vars);

  const SSO_LABELS = {
    google: "Google",
    microsoft: "Microsoft",
    apple: "Apple",
    github: "GitHub",
    discord: "Discord",
    x: "X",
    telegram: "Telegram",
    yandex: "Yandex",
    vk: "VK",
    facebook: "Facebook",
    steam: "Steam"
  };

  function getSsoProviderLabel(code) {
    if (!code) return "";
    if (code === "wallet") return t("ssoWallet");
    return SSO_LABELS[code] || code;
  }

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

  const urlParams = new URLSearchParams(location.search);
  const lightMedia = window.matchMedia ? window.matchMedia("(prefers-color-scheme: light)") : null;

  const state = {
    aesKey: null,
    saltBytes: null,
    kdfParams: null,
    vault: { items: [] },
    editingPasskeys: [],
    removedPasskeyIds: new Set(),
    lastVaultBundleHash: "",
    isWritingVault: false,
    editingPasswordHistory: [],
    editingCustomFields: [],
    editingAttachments: [],
    verifyBackupBundle: null,
    editingType: "login",
    editingFavorite: false,
    breachedItemIds: new Set(),
    selectedItemId: null,
    selectedTag: null,
    revealedTotpUntil: new Map(),
    settingsTab: "general",
    failedUnlockCount: 0,
    unlockBlockedUntil: 0,
    unlockCooldownTimer: null,
    p2pChunks: [],
    p2pFullText: "",
    p2pFrameIdx: 0,
    p2pTimer: null,
    p2pPlaying: true,
    recvSid: "",
    recvTotal: 0,
    recvGz: true,
    recvVersion: 1,
    recvMap: new Map(),
    pendingFileMergeBundle: null,
    cameraStream: null,
    cameraScanTimer: null,
    genMode: "password",
    genHistory: [],
    settings: {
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
    },
    filter: "all",
    search: "",
    currentView: "",
    currentTab: null,
    currentHost: "",
    totpInterval: null,
    previewInterval: null,
    localClipTimer: null,
    isTabMode: urlParams.has("tab"),
    bioAction: urlParams.get("bio") || "",
    isFirefox: location.protocol === "moz-extension:"
  };

  const $ = (id) => document.getElementById(id);

  function isActiveItem(item) {
    return Boolean(item) && !item.deletedAt;
  }

  function isTrashedItem(item) {
    return Boolean(item) && Boolean(item.deletedAt);
  }

  function activeItems() {
    return state.vault.items.filter(isActiveItem);
  }

  function trashedItems() {
    return state.vault.items.filter(isTrashedItem);
  }

  function purgeExpiredTrash() {
    const now = Date.now();
    const before = state.vault.items.length;
    state.vault.items = state.vault.items.filter(
      (item) => !item?.deletedAt || now - item.deletedAt < TRASH_RETENTION_MS
    );
    return state.vault.items.length !== before;
  }

  function applyTheme(themePref = state.settings.theme) {
    let resolved = themePref;
    if (resolved !== "light" && resolved !== "dark") {
      resolved = lightMedia?.matches ? "light" : "dark";
    }
    document.documentElement.setAttribute("data-theme", resolved);
  }

  function populateLanguageSelect() {
    const sel = $("select-language");
    sel.textContent = "";

    const autoOpt = document.createElement("option");
    autoOpt.value = "auto";
    autoOpt.textContent = t("languageAuto");
    sel.appendChild(autoOpt);

    for (const lang of window.VaultI18n.SUPPORTED_LOCALES) {
      const opt = document.createElement("option");
      opt.value = lang.code;
      opt.textContent = lang.label;
      sel.appendChild(opt);
    }
    sel.value = state.settings.language || "auto";
  }

  async function applyLanguage(langPref = state.settings.language) {
    await window.VaultI18n.loadLocale(langPref);
    window.VaultI18n.applyDom(document);
    populateLanguageSelect();
    updateSortButtonUI();
    updateHealthBadge();
  }

  let toastTimer = null;
  function showToast(msg) {
    const el = $("toast");
    el.textContent = msg;
    el.classList.remove("hidden");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.add("hidden"), 3200);
  }

  function isMobileNarrowViewport() {
    if (state.isTabMode) {
      return window.innerWidth > 0 && window.innerWidth <= 520;
    }
    const screenW = window.screen?.availWidth || window.screen?.width || 0;
    return screenW > 0 && screenW <= 520;
  }

  function isSplitLayout() {
    if (isMobileNarrowViewport()) return false;
    return state.isTabMode || Boolean(state.settings.widePopup);
  }

  function applyLayoutMode() {
    const narrow = isMobileNarrowViewport();
    const split = !narrow && (state.isTabMode || Boolean(state.settings.widePopup));
    const widePopup = !state.isTabMode && Boolean(state.settings.widePopup) && !narrow;
    document.body.classList.toggle("is-split", split);
    document.body.classList.toggle("is-wide-popup", widePopup);
    document.body.classList.toggle("is-compact", Boolean(state.settings.compactCards));
  }

  function needsBackupReminder() {
    if (activeItems().length < 3) return false;
    const last = Number(state.settings.lastBackupAt) || 0;
    if (!last) return true;
    return Date.now() - last > 30 * 24 * 60 * 60 * 1000;
  }

  function updateBackupReminderUI() {
    const need = needsBackupReminder();
    $("backup-dot").classList.toggle("hidden", !need);
    const box = $("backup-reminder-box");
    if (box) {
      box.classList.toggle("hidden", !need || state.settingsTab !== "data");
    }
  }

  function computeHealthIssueCount() {
    const logins = activeItems().filter((i) => i.type !== "note" && i.type !== "card" && i.type !== "identity" && i.password && i.password.trim().length > 0);
    if (logins.length === 0) return 0;
    const pwCounts = new Map();
    for (const item of logins) {
      pwCounts.set(item.password, (pwCounts.get(item.password) || 0) + 1);
    }
    let issues = 0;
    for (const item of logins) {
      const isWeak = window.VaultCrypto.evaluatePasswordStrength(item.password).isWeak;
      const isReused = (pwCounts.get(item.password) || 0) >= 2;
      const isBreached = Boolean(item.hibpBreached || state.breachedItemIds.has(item.id));
      if (isWeak || isReused || isBreached) issues++;
    }
    return issues;
  }

  function updateHealthBadge() {
    const btn = $("btn-health");
    const dot = $("health-dot");
    if (!btn || !dot) return;
    const count = state.aesKey ? computeHealthIssueCount() : 0;
    btn.classList.toggle("has-issues", count > 0);
    dot.classList.toggle("hidden", count === 0);
    const baseTitle = t("healthAuditBtnTitle");
    btn.title = count > 0 ? `${baseTitle} (${count})` : baseTitle;
  }

  function getSortOrder() {
    const cur = state.settings.sortOrder;
    return cur === "name" || cur === "updated" ? cur : "recent";
  }

  function updateSortButtonUI() {
    const lbl = $("sort-order-label");
    const btn = $("btn-sort-order");
    if (!lbl || !btn) return;
    const mode = getSortOrder();
    const key = mode === "name" ? "sortName" : mode === "updated" ? "sortUpdated" : "sortRecent";
    const text = t(key);
    lbl.textContent = text;
    btn.title = `${t("sortBtnTitle")}: ${text}`;
  }

  function applySettingsTab(tabName = state.settingsTab) {
    state.settingsTab = tabName || "general";
    document.querySelectorAll("[data-stab]").forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.stab === state.settingsTab);
    });
    document.querySelectorAll("[data-stab-panel]").forEach((card) => {
      if (card.id === "backup-reminder-box") return;
      card.classList.toggle("hidden", card.dataset.stabPanel !== state.settingsTab);
    });
    const showNotice = !state.isTabMode && (state.settingsTab === "data" || state.settingsTab === "security");
    $("popup-file-notice").classList.toggle("hidden", !showNotice);
    updateBackupReminderUI();
  }

  function flashCopiedButton(btn) {
    if (!btn) return;
    if (!btn._vkOrigNodes) {
      btn._vkOrigNodes = Array.from(btn.childNodes).map((n) => n.cloneNode(true));
    }
    clearTimeout(btn._vkCopyTimer);
    btn.classList.add("copied");
    btn.replaceChildren(createIconSvg('<polyline points="20 6 9 17 4 12"/>'));
    btn._vkCopyTimer = setTimeout(() => {
      btn.classList.remove("copied");
      if (btn._vkOrigNodes) {
        btn.replaceChildren(...btn._vkOrigNodes.map((n) => n.cloneNode(true)));
      }
    }, 1200);
  }

  function getAvatarPaletteIndex(seed) {
    const str = String(seed || "sovkey").toLowerCase();
    let hash = 0;
    for (let i = 0; i < str.length; i++) {
      hash = (hash * 31 + str.charCodeAt(i)) >>> 0;
    }
    return hash % 10;
  }

  function createAvatarElement(item, large = false) {
    const isNote = item.type === "note";
    const isCard = item.type === "card";
    const isIdentity = item.type === "identity";
    const host = (isNote || isCard || isIdentity) ? "" : extractHost(item.url);
    const seed = host || item.name || "?";
    const av = document.createElement("div");

    if (isCard) {
      av.className = large ? "item-avatar card-avatar av-lg" : "item-avatar card-avatar";
      av.appendChild(createIconSvg('<rect x="2" y="5" width="20" height="14" rx="2"/><line x1="2" y1="10" x2="22" y2="10"/>'));
      return av;
    }

    if (isIdentity) {
      av.className = large ? "item-avatar identity-avatar av-lg" : "item-avatar identity-avatar";
      av.appendChild(createIconSvg('<path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/>'));
      return av;
    }

    if (isNote) {
      av.className = large ? "item-avatar note-avatar av-lg" : "item-avatar note-avatar";
    } else {
      const idx = getAvatarPaletteIndex(seed);
      av.className = large ? `item-avatar av-${idx} av-lg` : `item-avatar av-${idx}`;
    }

    const letter = document.createElement("span");
    letter.textContent = (item.name || host || "?").trim().charAt(0) || "?";
    av.appendChild(letter);

    if (!isNote && state.settings.showFavicons && host && host.includes(".") && !/^\d+(\.\d+){3}$/.test(host)) {
      const img = document.createElement("img");
      img.className = "avatar-favicon";
      img.alt = "";
      img.loading = "lazy";
      img.referrerPolicy = "no-referrer";
      img.src = `https://icons.duckduckgo.com/ip3/${encodeURIComponent(host)}.ico`;
      img.addEventListener("load", () => {
        if (img.naturalWidth > 0) img.classList.add("loaded");
      });
      img.addEventListener("error", () => {
        img.remove();
      });
      av.appendChild(img);
    }

    return av;
  }

  function stopP2pSendAnim() {
    if (state.p2pTimer) {
      clearInterval(state.p2pTimer);
      state.p2pTimer = null;
    }
  }

  function stopP2pCamera() {
    if (state.cameraScanTimer) {
      clearInterval(state.cameraScanTimer);
      state.cameraScanTimer = null;
    }
    if (state.cameraStream) {
      state.cameraStream.getTracks().forEach((tr) => tr.stop());
      state.cameraStream = null;
    }
    const vid = $("p2p-camera-video");
    if (vid) vid.srcObject = null;
    $("p2p-camera-wrap")?.classList.add("hidden");
  }

  function showView(viewId) {
    state.currentView = viewId;
    document.querySelectorAll("[data-toggle-pass]").forEach((btn) => {
      const inp = $(btn.dataset.togglePass);
      if (inp && inp.type !== "password") {
        inp.type = "password";
        btn.textContent = t("showBtn");
      }
    });
    ["view-setup", "view-unlock", "view-main", "view-detail", "view-editor", "view-settings", "view-trash", "view-p2p-send", "view-p2p-recv"].forEach((id) => {
      $(id).classList.toggle("hidden", id !== viewId);
    });

    if (viewId !== "view-main" && viewId !== "view-detail") stopTotpTicker();
    if (viewId !== "view-editor") stopPreviewTicker();
    if (viewId !== "view-p2p-send") stopP2pSendAnim();
    if (viewId !== "view-p2p-recv") stopP2pCamera();
    if (viewId === "view-main") {
      setTimeout(() => {
        if (state.currentView === "view-main" && document.activeElement !== $("search-input")) {
          $("search-input")?.focus();
        }
      }, 40);
    }
  }

  async function copySensitiveText(text, toastMessage) {
    await navigator.clipboard.writeText(text);
    showToast(toastMessage);

    const sec = Number(state.settings.clipboardClearSeconds) || 0;
    clearTimeout(state.localClipTimer);
    if (sec > 0) {
      state.localClipTimer = setTimeout(() => {
        navigator.clipboard.writeText("").catch(() => {});
      }, sec * 1000);
      try {
        await ext.runtime.sendMessage({ type: "SCHEDULE_CLIPBOARD_CLEAR", seconds: sec });
      } catch (_) {}
    }
  }

  async function openBioPopupWindow(action) {
    const url = ext.runtime.getURL(`popup.html?tab=1&bio=${encodeURIComponent(action)}`);
    try {
      if (ext.windows?.create) {
        await ext.windows.create({
          url,
          type: "popup",
          width: 490,
          height: 540,
          focused: true
        });
      } else {
        await ext.tabs.create({ url });
      }
    } catch (_) {
      await ext.tabs.create({ url });
    }
    window.close();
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

  function isLocalHttpHost(rawHost) {
    const h = String(rawHost || "").toLowerCase();
    return h === "localhost" || h === "127.0.0.1" || h === "::1" || h === "[::1]" || h.endsWith(".localhost");
  }

  function domainsMatch(hostA, hostB) {
    if (!hostA || !hostB) return false;
    if (hostA === hostB) return true;
    if (!hostA.includes(".") || !hostB.includes(".")) return false;

    const baseA = getBaseDomain(hostA);
    const baseB = getBaseDomain(hostB);
    if (baseA === baseB) return true;
    if (!state.settings.matchEquivalentDomains) return false;

    return EQUIVALENT_DOMAIN_GROUPS.some(
      (group) => group.includes(baseA) && group.includes(baseB)
    );
  }

  function hostMatches(itemUrlField, currentHost) {
    if (!itemUrlField || !currentHost) return false;
    return splitUrls(itemUrlField).some((u) => domainsMatch(extractHost(u), currentHost));
  }

  function itemMatchesCurrentSite(item) {
    if (!item || item.type === "note" || item.type === "card" || item.type === "identity" || !item.url || !state.currentHost) return false;
    const mode = item.urlMatchMode || "base";
    if (mode === "never") return false;
    const tabUrlObj = parseUrlSafe(state.currentTab?.url || "");
    if (!tabUrlObj) return hostMatches(item.url, state.currentHost);

    const pageRawHost = tabUrlObj.hostname.toLowerCase();
    const pageHost = pageRawHost.replace(/^www\./i, "");
    const pageOrigin = tabUrlObj.origin.toLowerCase();
    const isInsecureHttp = tabUrlObj.protocol === "http:" && !isLocalHttpHost(pageRawHost);

    return splitUrls(item.url).some((raw) => {
      if (isInsecureHttp && !/^http:\/\//i.test(raw)) return false;
      const u = parseUrlSafe(raw);
      if (!u) return false;
      const itemRawHost = u.hostname.toLowerCase();
      const itemHost = itemRawHost.replace(/^www\./i, "");
      if (mode === "origin") {
        if (!/^https?:\/\//i.test(raw)) {
          const itemPort = u.port || (tabUrlObj.protocol === "https:" ? "443" : "80");
          const pagePort = tabUrlObj.port || (tabUrlObj.protocol === "https:" ? "443" : "80");
          return itemRawHost === pageRawHost && itemPort === pagePort;
        }
        return u.origin.toLowerCase() === pageOrigin;
      }
      if (mode === "host") return itemHost === pageHost;
      return domainsMatch(itemHost, pageHost);
    });
  }

  function currentSiteOrigin() {
    try {
      const u = new URL(state.currentTab?.url || "");
      if (u.protocol === "http:" || u.protocol === "https:") return u.origin;
    } catch (_) {}
    return "";
  }

  async function refreshCurrentTab() {
    if (state.isTabMode) return;
    try {
      const tabs = await ext.tabs.query({ active: true, currentWindow: true });
      if (tabs && tabs[0]) {
        state.currentTab = tabs[0];
        state.currentHost = extractHost(tabs[0].url || "");
      }
    } catch (_) {}
  }

  async function loadSettings() {
    const res = await ext.storage.local.get(STORAGE_SETTINGS);
    const saved = res[STORAGE_SETTINGS] || {};
    if (res[STORAGE_SETTINGS]) {
      state.settings = { ...state.settings, ...saved };
    }
    if (!saved.safeTotpDefaultV142) {
      state.settings.autoFillTotp = false;
      state.settings.safeTotpDefaultV142 = true;
      await ext.storage.local.set({ [STORAGE_SETTINGS]: state.settings });
    }

    applyTheme(state.settings.theme);
    await applyLanguage(state.settings.language);

    $("select-theme").value = state.settings.theme || "auto";
    $("select-language").value = state.settings.language || "auto";
    $("select-autolock").value = String(state.settings.autoLockMinutes);
    $("select-clipboard").value = String(state.settings.clipboardClearSeconds ?? 30);
    $("opt-autofill-login").checked = Boolean(state.settings.autoFillLogin);
    $("opt-prompt-save").checked = state.settings.promptSavePasswords !== false;
    $("opt-autofill-totp").checked = Boolean(state.settings.autoFillTotp);
    $("opt-inline-widget").checked = Boolean(state.settings.showInlineWidget);
    $("opt-equiv-domains").checked = Boolean(state.settings.matchEquivalentDomains);
    $("opt-enable-passkeys").checked = Boolean(state.settings.enablePasskeys);
    $("opt-wide-layout").checked = Boolean(state.settings.widePopup);
    $("opt-show-favicons").checked = Boolean(state.settings.showFavicons);
    $("opt-hide-totp").checked = Boolean(state.settings.hideTotpCodes);
    $("opt-compact-cards").checked = Boolean(state.settings.compactCards);
    $("opt-favorites-strip").checked = state.settings.showFavoritesStrip !== false;
    $("opt-lock-system").checked = state.settings.lockOnSystemLock !== false;
    $("row-wide-layout").classList.toggle("hidden", state.isTabMode);
    applyLayoutMode();
  }

  async function saveSettings() {
    await ext.storage.local.set({ [STORAGE_SETTINGS]: state.settings });
    if (state.aesKey && state.saltBytes) {
      await saveSession();
    }
  }

  async function syncPasskeyHints() {
    const rpSet = new Set();
    for (const item of activeItems()) {
      if (Array.isArray(item.passkeys)) {
        for (const pk of item.passkeys) {
          if (pk?.rpId) rpSet.add(pk.rpId.toLowerCase());
        }
      }
    }
    const hints = [];
    for (const rp of rpSet) {
      hints.push(await window.VaultPasskey.hashRpId(rp));
    }
    await ext.storage.local.set({ [STORAGE_PK_HINTS]: hints });
  }

  function bundleSignature(bundle) {
    if (!bundle) return "";
    return `${bundle.iv || ""}:${(bundle.data || "").length}:${(bundle.data || "").slice(0, 24)}`;
  }

  async function reloadVaultFromStorage(rerender = false) {
    if (!state.aesKey) return false;
    try {
      const res = await ext.storage.local.get(STORAGE_VAULT);
      const bundle = res[STORAGE_VAULT];
      if (!bundle) return false;
      const sig = bundleSignature(bundle);
      if (sig === state.lastVaultBundleHash) return false;

      const fresh = await window.VaultCrypto.decryptVault(bundle, state.aesKey);
      state.vault = Array.isArray(fresh?.items) ? fresh : { items: [] };
      state.lastVaultBundleHash = sig;

      if (rerender) {
        if (state.currentView === "view-main") {
          renderItems();
        } else if (state.currentView === "view-detail" && state.selectedItemId) {
          const cur = activeItems().find((i) => i.id === state.selectedItemId);
          if (cur) openDetailView(cur);
        } else if (state.currentView === "view-settings") {
          renderPasswordHealth();
          updateTrashButton();
          updateBackupReminderUI();
        } else if (state.currentView === "view-editor") {
          const editId = $("item-id")?.value;
          if (editId) {
            const latest = state.vault.items.find((i) => i.id === editId);
            if (latest && Array.isArray(latest.passkeys)) {
              const existingIds = new Set(state.editingPasskeys.map((p) => p.id));
              let addedNew = false;
              for (const pk of latest.passkeys) {
                if (pk?.id && !existingIds.has(pk.id) && !state.removedPasskeyIds.has(pk.id)) {
                  state.editingPasskeys.push(pk);
                  addedNew = true;
                }
              }
              if (addedNew) renderEditorPasskeys();
            }
          }
        }
      }
      updateHealthBadge();
      return true;
    } catch (_) {
      return false;
    }
  }

  async function saveVault(skipAutoSync = false, allowOverwrite = false) {
    state.isWritingVault = true;
    try {
      // Защита от затирания фоновых изменений (например, только что созданного Passkey из background.js)
      if (!allowOverwrite && state.aesKey && window.VaultSync) {
        try {
          const diskRes = await ext.storage.local.get(STORAGE_VAULT);
          const diskBundle = diskRes[STORAGE_VAULT];
          if (diskBundle && state.lastVaultBundleHash && bundleSignature(diskBundle) !== state.lastVaultBundleHash) {
            const diskVault = await window.VaultCrypto.decryptVault(diskBundle, state.aesKey);
            if (Array.isArray(diskVault?.items)) {
              const merged = window.VaultSync.mergeVaults(state.vault, diskVault);
              // Уважаем явные удаления Passkey из текущего редактора
              if (state.removedPasskeyIds.size > 0) {
                for (const item of merged.vault.items) {
                  if (Array.isArray(item.passkeys)) {
                    item.passkeys = item.passkeys.filter((pk) => !state.removedPasskeyIds.has(pk?.id));
                  }
                }
              }
              state.vault = merged.vault;
            }
          }
        } catch (_) {}
      }

      if (!state.kdfParams) {
        const curDisk = await ext.storage.local.get(STORAGE_VAULT);
        state.kdfParams = curDisk[STORAGE_VAULT]
          ? window.VaultCrypto.kdfParamsFromBundle(curDisk[STORAGE_VAULT])
          : window.VaultCrypto.ARGON2ID_DEFAULTS;
      }
      const bundle = await window.VaultCrypto.encryptVault(state.vault, state.aesKey, state.saltBytes, state.kdfParams);
      state.lastVaultBundleHash = bundleSignature(bundle);
      await ext.storage.local.set({ [STORAGE_VAULT]: bundle });
      await syncPasskeyHints();
      updateBackupReminderUI();
      try {
        await ext.runtime.sendMessage({ type: "REFRESH_BADGE" });
        if (!skipAutoSync && window.VaultSync?.isSyncConfigured(state.vault?.meta?.webdav) && state.vault?.meta?.webdav?.autoSync) {
          await ext.runtime.sendMessage({ type: "SCHEDULE_WEBDAV_SYNC" });
        }
      } catch (_) {}
    } finally {
      state.isWritingVault = false;
    }
  }

  async function saveSession() {
    if (!ext.storage.session) return;
    const keyB64 = await window.VaultCrypto.exportKeyBase64(state.aesKey);
    const saltB64 = window.VaultCrypto.bytesToBase64(state.saltBytes);
    const minutes = Number(state.settings.autoLockMinutes);
    const expiresAt = minutes > 0 ? Date.now() + minutes * 60 * 1000 : 0;

    await ext.storage.session.set({
      [SESSION_KEY]: { keyB64, saltB64, kdfParams: state.kdfParams, expiresAt }
    });
  }

  async function clearSession() {
    state.aesKey = null;
    state.saltBytes = null;
    state.kdfParams = null;
    state.vault = { items: [] };
    state.genHistory = [];
    state.breachedItemIds = new Set();
    state.revealedTotpUntil.clear();
    if (ext.storage.session) {
      await ext.storage.session.remove([SESSION_KEY, SESSION_FLOWS, SESSION_PENDING_SAVES, SESSION_GEN_HISTORY]);
    }
  }

  async function loadGenHistory() {
    if (!ext.storage.session) return;
    try {
      const res = await ext.storage.session.get(SESSION_GEN_HISTORY);
      state.genHistory = Array.isArray(res[SESSION_GEN_HISTORY]) ? res[SESSION_GEN_HISTORY] : [];
    } catch (_) {
      state.genHistory = [];
    }
  }

  async function pushGenHistory(pw) {
    if (!pw) return;
    state.genHistory = [pw, ...state.genHistory.filter((x) => x !== pw)].slice(0, 5);
    if (ext.storage.session) {
      try {
        await ext.storage.session.set({ [SESSION_GEN_HISTORY]: state.genHistory });
      } catch (_) {}
    }
    renderGenHistory();
  }

  function renderGenHistory() {
    const list = $("gen-history-list");
    list.textContent = "";
    if (!state.genHistory || state.genHistory.length === 0) {
      const empty = document.createElement("div");
      empty.className = "muted";
      empty.textContent = t("genHistoryEmpty");
      list.appendChild(empty);
      return;
    }
    for (const pw of state.genHistory) {
      const row = document.createElement("div");
      row.className = "gen-hist-row";

      const span = document.createElement("span");
      span.className = "gen-hist-val";
      span.textContent = pw;

      const useBtn = document.createElement("button");
      useBtn.type = "button";
      useBtn.className = "link-btn";
      useBtn.textContent = t("genUseBtn");
      useBtn.addEventListener("click", () => {
        $("item-password").value = pw;
        $("item-password").type = "text";
        $("btn-toggle-pass").textContent = t("hideBtn");
        updatePasswordStrengthUI(pw);
      });

      row.append(span, useBtn);
      list.appendChild(row);
    }
  }

  function updatePasswordStrengthUI(pw) {
    const wrap = $("pass-strength-wrap");
    const bar = $("pass-strength-bar");
    const label = $("pass-strength-label");
    if (!pw) {
      wrap.classList.add("hidden");
      return;
    }
    const res = window.VaultCrypto.evaluatePasswordStrength(pw);
    wrap.classList.remove("hidden");
    bar.className = `strength-bar-fill ${res.level}`;
    const map = {
      weak: t("strengthWeak"),
      fair: t("strengthFair"),
      good: t("strengthGood"),
      strong: t("strengthStrong")
    };
    label.textContent = map[res.level] || "";
  }

  async function tryRestoreSession(bundle) {
    if (!ext.storage.session) return false;
    const res = await ext.storage.session.get(SESSION_KEY);
    const sess = res[SESSION_KEY];
    if (!sess || !sess.keyB64) return false;

    if (sess.expiresAt > 0 && Date.now() > sess.expiresAt) {
      await ext.storage.session.remove([SESSION_KEY, SESSION_FLOWS, SESSION_PENDING_SAVES, SESSION_GEN_HISTORY]);
      return false;
    }

    try {
      const aesKey = await window.VaultCrypto.importKeyBase64(sess.keyB64);
      const vault = await window.VaultCrypto.decryptVault(bundle, aesKey);
      state.aesKey = aesKey;
      state.saltBytes = window.VaultCrypto.base64ToBytes(sess.saltB64);
      state.kdfParams = sess.kdfParams || window.VaultCrypto.kdfParamsFromBundle(bundle);
      state.vault = Array.isArray(vault.items) ? vault : { items: [] };
      state.lastVaultBundleHash = bundleSignature(bundle);
      if (purgeExpiredTrash()) {
        await saveVault();
      }
      await saveSession();
      await syncPasskeyHints();
      await loadGenHistory();
      return true;
    } catch (_) {
      await ext.storage.session.remove([SESSION_KEY, SESSION_FLOWS, SESSION_PENDING_SAVES, SESSION_GEN_HISTORY]);
      return false;
    }
  }

  async function updateUnlockBioUI() {
    const enabled = await window.VaultBiometric.isEnabled();
    $("unlock-bio-wrap").classList.toggle("hidden", !enabled);
  }

  async function updateSettingsBioUI() {
    const statusEl = $("bio-status-text");
    const btnEnable = $("btn-bio-enable");
    const btnDisable = $("btn-bio-disable");

    const available = await window.VaultBiometric.isPlatformAvailable();
    const enabled = await window.VaultBiometric.isEnabled();

    if (enabled) {
      statusEl.textContent = t("bioEnabledDesc");
      btnEnable.textContent = t("bioRelinkBtn");
      btnEnable.disabled = false;
      btnDisable.classList.remove("hidden");
    } else if (available) {
      statusEl.textContent = t("bioAvailableDesc");
      btnEnable.textContent = t("bioEnableBtn");
      btnEnable.disabled = false;
      btnDisable.classList.add("hidden");
    } else {
      statusEl.textContent = window.VaultBiometric.isFirefoxUnsupported?.()
        ? t("bioErrFirefox")
        : t("bioUnavailableDesc");
      btnEnable.textContent = t("bioUnavailableBtn");
      btnEnable.disabled = true;
      btnDisable.classList.add("hidden");
    }
  }

  // --- Офлайн-проверка надёжности паролей ---
  function renderPasswordHealth() {
    const summaryEl = $("health-summary");
    const listEl = $("health-list");
    listEl.textContent = "";

    const logins = activeItems().filter((i) => i.type !== "note" && i.type !== "card" && i.type !== "identity" && i.password && i.password.trim().length > 0);
    if (logins.length === 0) {
      summaryEl.className = "health-summary";
      summaryEl.textContent = t("healthNoPasswords");
      listEl.classList.add("hidden");
      updateHealthBadge();
      return;
    }

    const pwGroups = new Map();
    for (const item of logins) {
      if (!pwGroups.has(item.password)) pwGroups.set(item.password, []);
      pwGroups.get(item.password).push(item);
    }

    const issues = [];
    let weakCount = 0;
    let reusedCount = 0;

    for (const item of logins) {
      const strength = window.VaultCrypto.evaluatePasswordStrength(item.password);
      const peers = (pwGroups.get(item.password) || []).filter((other) => other.id !== item.id);
      const count = peers.length + 1;
      const isWeak = strength.isWeak;
      const isReused = count >= 2;
      const isBreached = Boolean(item.hibpBreached || state.breachedItemIds.has(item.id));
      if (isWeak) weakCount++;
      if (isReused) reusedCount++;
      if (isWeak || isReused || isBreached) {
        issues.push({ item, isWeak, count, peers, isBreached });
      }
    }

    if (issues.length === 0) {
      summaryEl.className = "health-summary good";
      summaryEl.textContent = t("healthAllGood");
      listEl.classList.add("hidden");
      updateHealthBadge();
      return;
    }

    const breachedCount = issues.filter((x) => x.isBreached).length;
    summaryEl.className = "health-summary warn";
    summaryEl.textContent =
      breachedCount > 0 && weakCount === 0 && reusedCount === 0
        ? t("hibpFoundCount", { count: breachedCount })
        : breachedCount > 0
          ? `${t("healthSummary", { weak: weakCount, reused: reusedCount })} • ${t("healthBreachedTag")}: ${breachedCount}`
          : t("healthSummary", { weak: weakCount, reused: reusedCount });
    listEl.classList.remove("hidden");

    for (const issue of issues) {
      const row = document.createElement("button");
      row.type = "button";
      row.className = "health-row";

      const infoBox = document.createElement("div");
      infoBox.className = "health-row-info";

      const name = document.createElement("span");
      name.className = "health-name";
      name.textContent = issue.item.name || t("untitled");
      infoBox.appendChild(name);

      if (issue.peers && issue.peers.length > 0) {
        const sub = document.createElement("span");
        sub.className = "health-sub";
        const peerNames = issue.peers.map((p) => p.name || extractHost(p.url) || t("untitled")).join(", ");
        sub.textContent = t("healthSharedWith", { names: peerNames });
        infoBox.appendChild(sub);
      }

      const tags = document.createElement("div");
      tags.className = "health-tags";
      if (issue.isBreached) {
        const pill = document.createElement("span");
        pill.className = "health-pill breached";
        pill.textContent = t("healthBreachedTag");
        tags.appendChild(pill);
      }
      if (issue.isWeak) {
        const pill = document.createElement("span");
        pill.className = "health-pill weak";
        pill.textContent = t("healthWeakTag");
        tags.appendChild(pill);
      }
      if (issue.count >= 2) {
        const pill = document.createElement("span");
        pill.className = "health-pill reused";
        pill.textContent = t("healthReusedTag", { count: issue.count });
        tags.appendChild(pill);
      }

      row.append(infoBox, tags);
      row.addEventListener("click", () => openEditor(issue.item));
      listEl.appendChild(row);
    }
    updateHealthBadge();
  }

  function updateTrashButton() {
    const count = trashedItems().length;
    $("btn-open-trash").textContent = t("openTrashBtn", { count });
  }

  async function sha1HexUpper(text) {
    const bytes = new TextEncoder().encode(text);
    const digest = await crypto.subtle.digest("SHA-1", bytes);
    return Array.from(new Uint8Array(digest))
      .map((b) => b.toString(16).padStart(2, "0"))
      .join("")
      .toUpperCase();
  }

  async function runHibpBreachCheck() {
    const btn = $("btn-hibp-check");
    const statusEl = $("hibp-status");
    const logins = activeItems().filter((i) => i.type !== "note" && i.password);
    if (logins.length === 0) {
      statusEl.className = "health-summary";
      statusEl.textContent = t("healthNoPasswords");
      statusEl.classList.remove("hidden");
      return;
    }

    btn.disabled = true;
    statusEl.className = "health-summary";
    statusEl.textContent = t("hibpChecking");
    statusEl.classList.remove("hidden");

    try {
      const prefixMap = new Map(); // prefix5 -> [{ itemId, suffix }]
      for (const item of logins) {
        const hash = await sha1HexUpper(item.password);
        const prefix = hash.slice(0, 5);
        const suffix = hash.slice(5);
        if (!prefixMap.has(prefix)) prefixMap.set(prefix, []);
        prefixMap.get(prefix).push({ itemId: item.id, suffix });
      }

      const breached = new Set();
      for (const [prefix, entries] of prefixMap.entries()) {
        const resp = await fetch(`https://api.pwnedpasswords.com/range/${prefix}`, {
          headers: { "Add-Padding": "true" }
        });
        if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
        const text = await resp.text();
        const foundSuffixes = new Set();
        for (const line of text.split(/\r?\n/)) {
          const [suf, cntStr] = line.split(":");
          if (suf && parseInt(cntStr || "0", 10) > 0) {
            foundSuffixes.add(suf.trim().toUpperCase());
          }
        }
        for (const entry of entries) {
          if (foundSuffixes.has(entry.suffix)) breached.add(entry.itemId);
        }
      }

      state.breachedItemIds = breached;
      let changed = false;
      for (const item of logins) {
        const isB = breached.has(item.id);
        if (Boolean(item.hibpBreached) !== isB) {
          item.hibpBreached = isB;
          changed = true;
        }
      }
      if (changed) {
        await saveVault(true);
      }
      if (breached.size === 0) {
        statusEl.className = "health-summary good";
        statusEl.textContent = t("hibpAllClean");
      } else {
        statusEl.className = "health-summary warn";
        statusEl.textContent = t("hibpFoundCount", { count: breached.size });
      }
      renderPasswordHealth();
    } catch (_) {
      statusEl.className = "health-summary warn";
      statusEl.textContent = t("hibpError");
    } finally {
      btn.disabled = false;
    }
  }

  function getAliasConfig() {
    const alias = state.vault?.meta?.alias;
    if (!alias || !alias.provider || alias.provider === "off" || !alias.apiKey) {
      return { provider: "off", apiKey: "" };
    }
    return { provider: alias.provider, apiKey: alias.apiKey };
  }

  function updateAliasSettingsUI() {
    const cfg = getAliasConfig();
    $("select-alias-provider").value = cfg.provider || "off";
    $("input-alias-key").value = cfg.apiKey || "";
    $("alias-key-wrap").classList.toggle("hidden", cfg.provider === "off");
  }

  async function generateEmailAlias() {
    const cfg = getAliasConfig();
    if (cfg.provider === "off" || !cfg.apiKey) return;

    const btn = $("btn-gen-alias");
    btn.disabled = true;
    const siteHint = extractHost($("item-url").value) || state.currentHost || $("item-name").value.trim() || "SovKey";

    try {
      let email = "";
      if (cfg.provider === "simplelogin") {
        const resp = await fetch("https://app.simplelogin.io/api/alias/random/new", {
          method: "POST",
          headers: {
            "Authentication": cfg.apiKey,
            "Content-Type": "application/json"
          },
          body: JSON.stringify({ note: `SovKey: ${siteHint}` })
        });
        const data = await resp.json().catch(() => ({}));
        if (!resp.ok || !data.alias) {
          throw new Error(data.error || `HTTP ${resp.status}`);
        }
        email = data.alias;
      } else if (cfg.provider === "addy") {
        const resp = await fetch("https://app.addy.io/api/v1/aliases", {
          method: "POST",
          headers: {
            "Authorization": `Bearer ${cfg.apiKey}`,
            "Content-Type": "application/json",
            "X-Requested-With": "XMLHttpRequest"
          },
          body: JSON.stringify({ description: `SovKey: ${siteHint}` })
        });
        const data = await resp.json().catch(() => ({}));
        email = data?.data?.email || "";
        if (!resp.ok || !email) {
          throw new Error(data.message || `HTTP ${resp.status}`);
        }
      }

      if (email) {
        $("item-username").value = email;
        await navigator.clipboard.writeText(email).catch(() => {});
        showToast(t("toastAliasCreated"));
      }
    } catch (err) {
      showToast(t("toastAliasErr", { msg: err.message || "API" }));
    } finally {
      btn.disabled = false;
    }
  }

  function renderTrashList() {
    const list = $("trash-list");
    list.textContent = "";
    const items = trashedItems().sort((a, b) => (b.deletedAt || 0) - (a.deletedAt || 0));

    $("btn-empty-trash").classList.toggle("hidden", items.length === 0);

    if (items.length === 0) {
      const empty = document.createElement("div");
      empty.className = "empty-state";
      const p = document.createElement("p");
      p.textContent = t("trashEmpty");
      empty.appendChild(p);
      list.appendChild(empty);
      return;
    }

    const now = Date.now();
    for (const item of items) {
      const card = document.createElement("div");
      card.className = "item-card";

      const top = document.createElement("div");
      top.className = "item-top";

      const avatar = document.createElement("div");
      avatar.className = item.type === "note" ? "item-avatar note-avatar" : "item-avatar";
      avatar.textContent = (item.name || "?").trim().charAt(0) || "?";

      const info = document.createElement("div");
      info.className = "item-info";

      const nameEl = document.createElement("div");
      nameEl.className = "item-name";
      nameEl.textContent = item.name || t("untitled");

      const daysLeft = Math.max(
        1,
        Math.ceil((TRASH_RETENTION_MS - (now - (item.deletedAt || now))) / (24 * 60 * 60 * 1000))
      );
      const subEl = document.createElement("div");
      subEl.className = "item-sub";
      subEl.textContent = `${item.username || extractHost(item.url) || t("typeNote")} • ${t("trashDaysLeft", { days: daysLeft })}`;

      info.append(nameEl, subEl);
      top.append(avatar, info);

      const actions = document.createElement("div");
      actions.className = "trash-card-actions";

      const btnRestore = document.createElement("button");
      btnRestore.type = "button";
      btnRestore.className = "btn btn-secondary btn-sm";
      btnRestore.textContent = t("restoreBtn");
      btnRestore.addEventListener("click", async () => {
        delete item.deletedAt;
        item.updatedAt = Date.now();
        await saveVault();
        renderTrashList();
        showToast(t("toastRestored"));
      });

      const btnDel = document.createElement("button");
      btnDel.type = "button";
      btnDel.className = "btn btn-danger btn-sm";
      btnDel.textContent = t("deleteForeverBtn");
      btnDel.addEventListener("click", async () => {
        if (!confirm(t("confirmDeleteForever"))) return;
        state.vault.items = state.vault.items.filter((i) => i.id !== item.id);
        await saveVault(false, true);
        renderTrashList();
        showToast(t("toastDeleted"));
      });

      actions.append(btnRestore, btnDel);
      card.append(top, actions);
      list.appendChild(card);
    }
  }

  async function mergeImportedItems(items, formatName) {
    let added = 0;
    let skipped = 0;
    const current = [...activeItems()];

    const itemType = (it) =>
      it?.type === "card" || it?.type === "identity" || it?.type === "note" ? it.type : "login";
    const normCardNum = (n) => String(n || "").replace(/\D/g, "");
    const normExpMonth = (v) => String(v || "").trim().replace(/^0+(?=\d)/, "");
    const normExpYear = (v) => String(v || "").trim().slice(-2);

    for (const incoming of items) {
      const inType = itemType(incoming);
      const exists = current.some((ex) => {
        if (itemType(ex) !== inType) return false;
        if (inType === "card") {
          return (
            normCardNum(ex.card?.number) === normCardNum(incoming.card?.number) &&
            normExpMonth(ex.card?.expMonth) === normExpMonth(incoming.card?.expMonth) &&
            normExpYear(ex.card?.expYear) === normExpYear(incoming.card?.expYear)
          );
        }
        if (inType === "identity") {
          return (
            (ex.name || "").trim() === (incoming.name || "").trim() &&
            (ex.identity?.fullName || "").trim() === (incoming.identity?.fullName || "").trim() &&
            (ex.identity?.email || "").trim().toLowerCase() === (incoming.identity?.email || "").trim().toLowerCase() &&
            (ex.identity?.idNumber || "").trim() === (incoming.identity?.idNumber || "").trim()
          );
        }
        if (inType === "note") {
          return (
            (ex.name || "").trim() === (incoming.name || "").trim() &&
            (ex.notes || "") === (incoming.notes || "")
          );
        }
        return (
          extractHost(ex.url) === extractHost(incoming.url) &&
          (ex.username || "") === (incoming.username || "") &&
          (ex.password || "") === (incoming.password || "") &&
          (ex.totp?.secret || "") === (incoming.totp?.secret || "")
        );
      });
      if (exists) {
        skipped++;
        continue;
      }
      state.vault.items.push(incoming);
      current.push(incoming);
      added++;
    }

    await saveVault();
    const resultEl = $("import-result");
    resultEl.textContent = t("toastImportSummary", { format: formatName, added, skipped });
    resultEl.classList.remove("hidden");
    showToast(t("toastAddedCount", { added }));
    return { added, skipped };
  }

  async function scanQrFromCurrentTab() {
    if (state.isTabMode) {
      throw new Error(t("toastOpenOnSite"));
    }
    const dataUrl = await ext.tabs.captureVisibleTab(null, { format: "png" });
    return window.VaultQR.decodeDataUrl(dataUrl);
  }

  async function applyScannedQrText(qrText, targetMode) {
    const clean = String(qrText || "").trim();
    if (!clean) throw new Error(t("toastQrNoTotp"));

    if (clean.toLowerCase().startsWith("otpauth-migration://")) {
      const parsed = window.VaultImporter.parseGoogleMigrationUri(clean);
      await mergeImportedItems(parsed.items, parsed.formatName);
      if (targetMode === "editor") {
        showView("view-main");
        renderItems();
      }
      return;
    }

    const parsedTotp = window.VaultTotp.parseOtpInput(clean);
    if (!parsedTotp) {
      throw new Error(t("toastQrNoTotp"));
    }

    if (targetMode === "editor") {
      $("item-totp").value = clean;
      if (!$("item-name").value.trim() && (parsedTotp.issuer || parsedTotp.account)) {
        $("item-name").value = parsedTotp.issuer || parsedTotp.account;
      }
      if (!$("item-username").value.trim() && parsedTotp.account) {
        $("item-username").value = parsedTotp.account;
      }
      await updateTotpPreview();
      showToast(t("toastQrLoaded"));
    } else {
      const parsed = window.VaultImporter.parseOtpText(clean);
      await mergeImportedItems(parsed.items, "QR 2FA");
    }
  }

  async function advanceHotpCounter(item) {
    if (!item?.totp || item.totp.type !== "hotp") return;
    item.totp.counter = (Number(item.totp.counter) || 0) + 1;
    item.updatedAt = Date.now();
    await saveVault();
    await updateAllTotpNodes();
    showToast(t("toastHotpNext", { counter: item.totp.counter }));
  }

  async function autofillCardOnCurrentTab(item) {
    if (!item?.card) return;
    if (!state.currentTab?.id) {
      showToast(t("toastOpenOnSite"));
      return;
    }
    try {
      const res = await ext.tabs.sendMessage(state.currentTab.id, {
        type: "FILL_CARD",
        card: item.card,
        ui: { pageToastFilled: t("pageToastFilled") }
      });
      if (res?.filled > 0) {
        await markItemUsed(item);
        showToast(t("toastCardFilled"));
      } else {
        showToast(t("toastNoCardFields"));
      }
    } catch (_) {
      showToast(t("toastReloadPage"));
    }
  }

  async function autofillIdentityOnCurrentTab(item) {
    if (!item?.identity) return;
    if (!state.currentTab?.id) {
      showToast(t("toastOpenOnSite"));
      return;
    }
    try {
      const res = await ext.tabs.sendMessage(
        state.currentTab.id,
        {
          type: "FILL_IDENTITY",
          identity: item.identity,
          ui: { pageToastFilled: t("pageToastFilled") }
        },
        { frameId: 0 }
      );
      if (res?.filled > 0) {
        await markItemUsed(item);
        showToast(t("toastIdentityFilled"));
      } else {
        showToast(t("toastNoIdentityFields"));
      }
    } catch (_) {
      showToast(t("toastReloadPage"));
    }
  }

  async function autofillOnCurrentTab(item) {
    if (!state.currentTab?.id) {
      showToast(t("toastOpenOnSite"));
      return;
    }

    let totpCode = "";
    if (item.totp) {
      try {
        const res = await window.VaultTotp.generateTotp(item.totp);
        totpCode = res.code;
      } catch (_) {}
    }

    try {
      await ext.runtime.sendMessage({
        type: "SET_ACTIVE_FLOW",
        itemId: item.id,
        url: state.currentTab.url || ""
      });
    } catch (_) {}

    try {
      const prevHist = Array.isArray(item.passwordHistory) ? item.passwordHistory[0] : null;
      const recentPrevPw =
        prevHist?.value &&
        prevHist.value !== item.password &&
        Date.now() - (Number(prevHist.changedAt) || 0) <= 30 * 60 * 1000
          ? prevHist.value
          : "";

      const res = await ext.tabs.sendMessage(
        state.currentTab.id,
        {
          type: "MANUAL_FILL",
          username: item.username || "",
          password: item.password || "",
          previousPassword: recentPrevPw,
          totpCode
        },
        { frameId: 0 }
      );
      if (res?.filled > 0) {
        await markItemUsed(item);
        showToast(t("toastFilled"));
      } else {
        showToast(t("toastNoFields"));
      }
    } catch (_) {
      showToast(t("toastReloadPage"));
    }
  }

  async function linkCurrentSiteToItem(item) {
    const origin = currentSiteOrigin();
    if (!origin || !state.currentHost) {
      showToast(t("toastOpenOnSite"));
      return;
    }

    const existing = splitUrls(item.url);
    if (!existing.some((u) => extractHost(u) === state.currentHost)) {
      existing.push(origin);
      item.url = existing.join("\n");
      item.updatedAt = Date.now();
      await saveVault();
    }

    renderItems();
    await autofillOnCurrentTab(item);
    showToast(t("toastLinkedSite", { host: state.currentHost }));
  }

  function hasPasskeys(item) {
    return Array.isArray(item.passkeys) && item.passkeys.length > 0;
  }

  async function markItemUsed(item) {
    if (!item) return;
    item.lastUsedAt = Date.now();
    await saveVault();
  }

  function normalizeTags(raw) {
    const arr = Array.isArray(raw) ? raw : String(raw || "").split(",");
    const seen = new Set();
    const out = [];
    for (const entry of arr) {
      const clean = String(entry || "").replace(/^#+/, "").trim();
      if (!clean) continue;
      const key = clean.toLowerCase();
      if (!seen.has(key)) {
        seen.add(key);
        out.push(clean);
      }
    }
    return out;
  }

  function getAllVaultTags() {
    const seen = new Map();
    for (const item of activeItems()) {
      for (const tag of normalizeTags(item.tags)) {
        const key = tag.toLowerCase();
        if (!seen.has(key)) seen.set(key, tag);
      }
    }
    const loc = window.VaultI18n.getLocale().replace("_", "-");
    return Array.from(seen.values()).sort((a, b) => a.localeCompare(b, loc));
  }

  function renderTagFilterBar() {
    const bar = $("tag-filter-bar");
    if (!bar) return;
    const tags = getAllVaultTags();
    if (state.selectedTag && !tags.some((tg) => tg.toLowerCase() === state.selectedTag.toLowerCase())) {
      state.selectedTag = null;
    }
    bar.textContent = "";
    if (tags.length === 0) {
      bar.classList.add("hidden");
      return;
    }
    bar.classList.remove("hidden");
    for (const tag of tags) {
      const btn = document.createElement("button");
      btn.type = "button";
      const isSel = Boolean(state.selectedTag && state.selectedTag.toLowerCase() === tag.toLowerCase());
      btn.className = isSel ? "tag-chip active" : "tag-chip";
      btn.textContent = `#${tag}`;
      btn.addEventListener("click", () => {
        state.selectedTag = isSel ? null : tag;
        renderItems();
      });
      bar.appendChild(btn);
    }
  }

  function renderEditorTagPresets() {
    const box = $("editor-tag-presets");
    if (!box) return;
    const loc = window.VaultI18n.getLocale();
    const basePresets = loc === "ru" || loc === "uk"
      ? ["Крипта", "Почта", "Банки", "Игры", "Работа", "Соцсети"]
      : ["Crypto", "Mail", "Banking", "Gaming", "Work", "Social"];
    const merged = normalizeTags([...basePresets, ...getAllVaultTags()]);
    const current = normalizeTags($("item-tags").value);
    const curLower = new Set(current.map((tg) => tg.toLowerCase()));

    box.textContent = "";
    for (const preset of merged.slice(0, 12)) {
      const btn = document.createElement("button");
      btn.type = "button";
      const active = curLower.has(preset.toLowerCase());
      btn.className = active ? "tag-chip active" : "tag-chip";
      btn.textContent = `#${preset}`;
      btn.addEventListener("click", () => {
        const nowTags = normalizeTags($("item-tags").value);
        const exists = nowTags.some((tg) => tg.toLowerCase() === preset.toLowerCase());
        const next = exists
          ? nowTags.filter((tg) => tg.toLowerCase() !== preset.toLowerCase())
          : [...nowTags, preset];
        $("item-tags").value = next.join(", ");
        renderEditorTagPresets();
      });
      box.appendChild(btn);
    }
  }

  function getFilteredItems() {
    const q = state.search.trim().toLowerCase();
    const loc = window.VaultI18n.getLocale().replace("_", "-");
    return activeItems()
      .filter((item) => {
        if (state.filter === "current" && !itemMatchesCurrentSite(item)) return false;
        if (state.filter === "totp" && !item.totp) return false;
        if (state.filter === "passkey" && !hasPasskeys(item)) return false;
        if (state.filter === "card" && item.type !== "card") return false;
        if (state.filter === "identity" && item.type !== "identity") return false;
        const itemTags = normalizeTags(item.tags);
        if (state.selectedTag && !itemTags.some((tg) => tg.toLowerCase() === state.selectedTag.toLowerCase())) {
          return false;
        }
        if (!q) return true;
        const qNoHash = q.replace(/^#+/, "");
        const cfText = Array.isArray(item.customFields)
          ? item.customFields.map((f) => `${f.name || ""} ${f.hidden ? "" : (f.value || "")}`).join(" ").toLowerCase()
          : "";
        return (
          (item.name || "").toLowerCase().includes(q) ||
          (item.url || "").toLowerCase().includes(q) ||
          (item.username || "").toLowerCase().includes(q) ||
          (item.notes || "").toLowerCase().includes(q) ||
          (item.ssoProvider || "").toLowerCase().includes(q) ||
          getSsoProviderLabel(item.ssoProvider).toLowerCase().includes(q) ||
          itemTags.some((tg) => tg.toLowerCase().includes(qNoHash)) ||
          cfText.includes(q) ||
          (item.card?.holder || "").toLowerCase().includes(q) ||
          (item.card?.brand || "").toLowerCase().includes(q) ||
          (item.card?.number || "").slice(-4).includes(q) ||
          (item.identity?.fullName || "").toLowerCase().includes(q) ||
          (item.identity?.email || "").toLowerCase().includes(q) ||
          (item.identity?.phone || "").toLowerCase().includes(q) ||
          (item.identity?.company || "").toLowerCase().includes(q) ||
          (item.identity?.city || "").toLowerCase().includes(q)
        );
      })
      .sort((a, b) => {
        const aFav = a.favorite ? 1 : 0;
        const bFav = b.favorite ? 1 : 0;
        if (aFav !== bFav) return bFav - aFav;

        const mode = getSortOrder();
        const cmpName = () =>
          (a.name || "").toLowerCase().localeCompare((b.name || "").toLowerCase(), loc);

        if (mode === "name") {
          return cmpName();
        }
        if (mode === "updated") {
          const aUpd = Number(a.updatedAt) || 0;
          const bUpd = Number(b.updatedAt) || 0;
          if (aUpd !== bUpd) return bUpd - aUpd;
          return cmpName();
        }
        // "recent" — exact parity with Android VaultListScreen
        const aUsed = Number(a.lastUsedAt) || 0;
        const bUsed = Number(b.lastUsedAt) || 0;
        if (aUsed !== bUsed) return bUsed - aUsed;
        return cmpName();
      });
  }

  function updateCounters() {
    const all = activeItems();
    $("count-all").textContent = String(all.length);
    $("count-current").textContent = String(all.filter(itemMatchesCurrentSite).length);
    $("count-totp").textContent = String(all.filter((i) => Boolean(i.totp)).length);
    $("count-passkey").textContent = String(all.filter(hasPasskeys).length);
    if ($("count-card")) $("count-card").textContent = String(all.filter((i) => i.type === "card").length);
    if ($("count-identity")) $("count-identity").textContent = String(all.filter((i) => i.type === "identity").length);
  }

  function createIconSvg(pathMarkup) {
    const ns = "http://www.w3.org/2000/svg";
    const svg = document.createElementNS(ns, "svg");
    svg.setAttribute("width", "15");
    svg.setAttribute("height", "15");
    svg.setAttribute("viewBox", "0 0 24 24");
    svg.setAttribute("fill", "none");
    svg.setAttribute("stroke", "currentColor");
    svg.setAttribute("stroke-width", "2");
    const allowedTags = new Set(["path", "circle", "rect", "line", "polyline", "polygon"]);
    const tagRe = /<([a-z]+)\s+([^>]*?)\/>/gi;
    const attrRe = /([a-zA-Z0-9_-]+)="([^"]*)"/g;
    let m;
    while ((m = tagRe.exec(String(pathMarkup || ""))) !== null) {
      const tag = m[1].toLowerCase();
      if (!allowedTags.has(tag)) continue;
      const el = document.createElementNS(ns, tag);
      let am;
      attrRe.lastIndex = 0;
      while ((am = attrRe.exec(m[2])) !== null) {
        el.setAttribute(am[1], am[2]);
      }
      svg.appendChild(el);
    }
    return svg;
  }

  async function duplicateItem(item) {
    if (!item) return;
    const suffix = t("copySuffix");
    const cloneType =
      item.type === "note" || item.type === "card" || item.type === "identity" ? item.type : "login";
    const clone = {
      id: crypto.randomUUID(),
      type: cloneType,
      name: `${item.name || t("untitled")} ${suffix}`.trim(),
      url: cloneType === "login" ? (item.url || "") : "",
      urlMatchMode: cloneType === "login" ? (item.urlMatchMode || "base") : "base",
      ssoProvider: cloneType === "login" ? (item.ssoProvider || "") : "",
      username: cloneType === "login" ? (item.username || "") : "",
      password: cloneType === "login" ? (item.password || "") : "",
      passwordHistory: [],
      customFields: Array.isArray(item.customFields)
        ? item.customFields.map((f) => ({ name: f.name || "", value: f.value || "", hidden: Boolean(f.hidden) }))
        : [],
      totp: cloneType === "login" && item.totp ? { ...item.totp } : null,
      card: cloneType === "card" && item.card ? { ...item.card } : null,
      identity: cloneType === "identity" && item.identity ? { ...item.identity } : null,
      attachments: Array.isArray(item.attachments)
        ? item.attachments.map((a) => ({ ...a, id: crypto.randomUUID() }))
        : [],
      passkeys: [],
      tags: normalizeTags(item.tags),
      favorite: false,
      notes: item.notes || "",
      lastUsedAt: 0,
      updatedAt: Date.now()
    };
    state.vault.items.push(clone);
    state.selectedItemId = clone.id;
    await saveVault();
    showToast(t("toastDuplicated"));
    openEditor(clone);
  }

  function getMatchModeLabel(mode) {
    if (mode === "host") return t("matchHost");
    if (mode === "origin") return t("matchOrigin");
    if (mode === "never") return t("matchNever");
    return t("matchBase");
  }

  function renderDetailInto(container, item, includeHeaderActions) {
    container.textContent = "";

    if (!item) {
      const empty = document.createElement("div");
      empty.className = "detail-empty";
      const iconBox = document.createElement("div");
      iconBox.className = "detail-empty-icon";
      iconBox.appendChild(
        createIconSvg('<path d="M12 2L4 5v6c0 5.55 3.84 10.74 8 12 4.16-1.26 8-6.45 8-12V5l-8-3z"/>')
      );
      const p = document.createElement("p");
      p.textContent = t("detailSelectPrompt");
      empty.append(iconBox, p);
      container.appendChild(empty);
      return;
    }

    const isNote = item.type === "note";
    const isCard = item.type === "card";
    const isIdentity = item.type === "identity";
    const firstUrl = (isNote || isCard || isIdentity) ? "" : (splitUrls(item.url).find((u) => !/^androidapp:\/\//i.test(u)) || "");
    const firstHost = extractHost(firstUrl);

    // 1. Hero card
    const hero = document.createElement("div");
    hero.className = "detail-hero";

    const heroTop = document.createElement("div");
    heroTop.className = "detail-hero-top";
    heroTop.appendChild(createAvatarElement(item, true));

    const heroInfo = document.createElement("div");
    heroInfo.className = "detail-hero-info";

    const hTitle = document.createElement("div");
    hTitle.className = "detail-hero-title";
    hTitle.textContent = item.name || t("untitled");
    if (isNote) {
      const nb = document.createElement("span");
      nb.className = "note-badge";
      nb.textContent = t("noteTag");
      hTitle.appendChild(nb);
    } else if (isCard) {
      const cb = document.createElement("span");
      cb.className = "card-badge";
      cb.textContent = item.card?.brand || window.VaultCrypto.detectCardBrand(item.card?.number) || t("cardTag");
      hTitle.appendChild(cb);
    } else if (isIdentity) {
      const ib = document.createElement("span");
      ib.className = "identity-badge";
      ib.textContent = t("identityTag");
      hTitle.appendChild(ib);
    }
    heroInfo.appendChild(hTitle);

    if (firstUrl) {
      const openHref = /^https?:\/\//i.test(firstUrl) ? firstUrl : `https://${firstUrl}`;
      const urlBtn = document.createElement("button");
      urlBtn.type = "button";
      urlBtn.className = "detail-hero-url";
      urlBtn.title = t("openUrlTip");
      urlBtn.textContent = `${firstHost || firstUrl} ↗`;
      urlBtn.addEventListener("click", () => {
        ext.tabs.create({ url: openHref });
      });
      heroInfo.appendChild(urlBtn);
    }

    heroTop.appendChild(heroInfo);
    hero.appendChild(heroTop);
    const detailTags = normalizeTags(item.tags);
    if (detailTags.length > 0) {
      const dtRow = document.createElement("div");
      dtRow.className = "detail-tags-row";
      for (const tg of detailTags) {
        const tBtn = document.createElement("button");
        tBtn.type = "button";
        tBtn.className = "detail-tag-pill";
        tBtn.textContent = `#${tg}`;
        tBtn.addEventListener("click", () => {
          state.selectedTag = tg;
          if (!isSplitLayout()) showView("view-main");
          renderItems();
        });
        dtRow.appendChild(tBtn);
      }
      hero.appendChild(dtRow);
    }

    const heroActions = document.createElement("div");
    heroActions.className = "detail-hero-actions";

    if (isCard && !state.isTabMode && item.card?.number) {
      const btnFillCard = document.createElement("button");
      btnFillCard.type = "button";
      btnFillCard.className = "btn btn-primary btn-sm";
      btnFillCard.textContent = t("fillCardBtn");
      btnFillCard.addEventListener("click", () => autofillCardOnCurrentTab(item));
      heroActions.appendChild(btnFillCard);
    } else if (isIdentity && !state.isTabMode && item.identity) {
      const btnFillId = document.createElement("button");
      btnFillId.type = "button";
      btnFillId.className = "btn btn-primary btn-sm";
      btnFillId.textContent = t("fillIdentityBtn");
      btnFillId.addEventListener("click", () => autofillIdentityOnCurrentTab(item));
      heroActions.appendChild(btnFillId);
    } else if (!isNote && !isCard && !isIdentity && !state.isTabMode && (item.username || item.password || item.totp)) {
      const btnFill = document.createElement("button");
      btnFill.type = "button";
      btnFill.className = "btn btn-primary btn-sm";
      btnFill.textContent = t("fillBtn");
      btnFill.addEventListener("click", () => autofillOnCurrentTab(item));
      heroActions.appendChild(btnFill);
    }

    if (!isNote && !isCard && !isIdentity && !state.isTabMode && currentSiteOrigin() && state.currentHost && !itemMatchesCurrentSite(item) && item.urlMatchMode !== "never") {
      const btnLink = document.createElement("button");
      btnLink.type = "button";
      btnLink.className = "btn btn-secondary btn-sm";
      btnLink.title = t("tipLinkSite", { host: state.currentHost });
      btnLink.textContent = "🔗";
      btnLink.addEventListener("click", () => linkCurrentSiteToItem(item));
      heroActions.appendChild(btnLink);
    }

    if (includeHeaderActions) {
      const btnFav = document.createElement("button");
      btnFav.type = "button";
      btnFav.className = item.favorite ? "icon-btn fav-btn is-fav" : "icon-btn fav-btn";
      btnFav.title = t("tipFavorite");
      btnFav.appendChild(
        createIconSvg('<polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2"/>')
      );
      btnFav.addEventListener("click", async () => {
        item.favorite = !item.favorite;
        item.updatedAt = Date.now();
        await saveVault();
        renderItems();
        showToast(item.favorite ? t("toastFavAdded") : t("toastFavRemoved"));
      });

      const btnDup = document.createElement("button");
      btnDup.type = "button";
      btnDup.className = "icon-btn";
      btnDup.title = t("duplicateBtn");
      btnDup.appendChild(
        createIconSvg('<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>')
      );
      btnDup.addEventListener("click", () => duplicateItem(item));

      const btnEdit = document.createElement("button");
      btnEdit.type = "button";
      btnEdit.className = "btn btn-secondary btn-sm";
      btnEdit.textContent = t("tipEdit");
      btnEdit.addEventListener("click", () => openEditor(item));

      heroActions.append(btnFav, btnDup, btnEdit);
    }

    if (heroActions.children.length > 0) {
      hero.appendChild(heroActions);
    }
    container.appendChild(hero);

    // 1.5. SSO Provider Banner (Google / Microsoft / Apple / etc.)
    if (!isNote && !isCard && !isIdentity && item.ssoProvider) {
      const ssoBanner = document.createElement("div");
      ssoBanner.className = `detail-sso-banner sso-${item.ssoProvider}`;
      const left = document.createElement("div");
      left.className = "detail-sso-left";
      const dot = document.createElement("span");
      dot.className = "detail-sso-dot";
      const text = document.createElement("span");
      text.textContent = t("ssoSignInWith", { provider: getSsoProviderLabel(item.ssoProvider) });
      left.append(dot, text);
      ssoBanner.appendChild(left);
      container.appendChild(ssoBanner);
    }

    // 1.8. Payment Card visual + fields (if type === "card")
    if (isCard && item.card) {
      const c = item.card;
      const brandName = c.brand || window.VaultCrypto.detectCardBrand(c.number) || t("cardTag");
      const expStr = c.expMonth && c.expYear ? `${c.expMonth}/${c.expYear}` : "";

      const vis = document.createElement("div");
      vis.className = "detail-card-visual";
      const visTop = document.createElement("div");
      visTop.className = "detail-card-visual-top";
      const bSpan = document.createElement("span");
      bSpan.textContent = brandName;
      const luhnSpan = document.createElement("span");
      if (c.number) luhnSpan.textContent = window.VaultCrypto.isValidLuhn(c.number) ? "✓" : "";
      visTop.append(bSpan, luhnSpan);

      const visNum = document.createElement("div");
      visNum.className = "detail-card-visual-num";
      visNum.textContent = c.number ? window.VaultCrypto.maskCardNumber(c.number) : "•••• •••• •••• ••••";

      const visBot = document.createElement("div");
      visBot.className = "detail-card-visual-bottom";
      const hSpan = document.createElement("span");
      hSpan.textContent = c.holder || "—";
      const eSpan = document.createElement("span");
      eSpan.textContent = expStr || "--/--";
      visBot.append(hSpan, eSpan);

      vis.append(visTop, visNum, visBot);
      container.appendChild(vis);

      const cardGroup = document.createElement("div");
      cardGroup.className = "detail-group";

      function addCardRow(labelText, rawVal, formattedVal, secretMask, toastKey) {
        if (!rawVal) return;
        const row = document.createElement("div");
        row.className = "detail-row";
        const main = document.createElement("div");
        main.className = "detail-row-main";
        const lbl = document.createElement("span");
        lbl.className = "detail-label";
        lbl.textContent = labelText;
        const val = document.createElement("span");
        val.className = "detail-value mono";
        let revealed = !secretMask;
        val.textContent = revealed ? formattedVal : secretMask;
        main.append(lbl, val);

        const btns = document.createElement("div");
        btns.className = "detail-row-btns";
        if (secretMask) {
          const eyeBtn = document.createElement("button");
          eyeBtn.type = "button";
          eyeBtn.className = "icon-btn";
          eyeBtn.title = t("showBtn");
          eyeBtn.appendChild(createIconSvg('<path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/>'));
          eyeBtn.addEventListener("click", () => {
            revealed = !revealed;
            val.textContent = revealed ? formattedVal : secretMask;
            if (labelText === t("cardNumberLabel")) {
              visNum.textContent = revealed ? formattedVal : window.VaultCrypto.maskCardNumber(rawVal);
            }
          });
          btns.appendChild(eyeBtn);
        }
        const cpBtn = document.createElement("button");
        cpBtn.type = "button";
        cpBtn.className = "icon-btn";
        cpBtn.title = t("copyBtn");
        cpBtn.appendChild(createIconSvg('<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>'));
        cpBtn.addEventListener("click", async () => {
          await copySensitiveText(rawVal, t(toastKey));
          flashCopiedButton(cpBtn);
          await markItemUsed(item);
        });
        btns.appendChild(cpBtn);
        row.append(main, btns);
        cardGroup.appendChild(row);
      }

      addCardRow(t("cardHolderLabel"), c.holder, c.holder, "", "toastCardHolderCopied");
      addCardRow(t("cardNumberLabel"), window.VaultCrypto.cleanCardNumber(c.number), window.VaultCrypto.formatCardNumber(c.number), window.VaultCrypto.maskCardNumber(c.number), "toastCardNumCopied");
      if (expStr) addCardRow(t("cardExpiryLabel"), expStr, expStr, "", "toastCardExpCopied");
      addCardRow(t("cardCvvLabel"), c.cvv, c.cvv, "•••", "toastCardCvvCopied");
      addCardRow(t("cardPinLabel"), c.pin, c.pin, "••••", "toastCardPinCopied");

      if (cardGroup.children.length > 0) container.appendChild(cardGroup);
    }

    // 1.9. Identity / Documents block (if type === "identity")
    if (isIdentity && item.identity) {
      const id = item.identity;
      const idGroup = document.createElement("div");
      idGroup.className = "detail-group";

      function addIdRow(labelText, valStr, sensitive = false) {
        if (!valStr) return;
        const row = document.createElement("div");
        row.className = "detail-row";
        const main = document.createElement("div");
        main.className = "detail-row-main";
        const lbl = document.createElement("span");
        lbl.className = "detail-label";
        lbl.textContent = labelText;
        const val = document.createElement("span");
        val.className = sensitive ? "detail-value mono" : "detail-value";
        let revealed = !sensitive;
        val.textContent = revealed ? valStr : "••••••••";
        main.append(lbl, val);

        const btns = document.createElement("div");
        btns.className = "detail-row-btns";
        if (sensitive) {
          const eyeBtn = document.createElement("button");
          eyeBtn.type = "button";
          eyeBtn.className = "icon-btn";
          eyeBtn.title = t("showBtn");
          eyeBtn.appendChild(createIconSvg('<path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/>'));
          eyeBtn.addEventListener("click", () => {
            revealed = !revealed;
            val.textContent = revealed ? valStr : "••••••••";
          });
          btns.appendChild(eyeBtn);
        }
        const cpBtn = document.createElement("button");
        cpBtn.type = "button";
        cpBtn.className = "icon-btn";
        cpBtn.title = t("copyBtn");
        cpBtn.appendChild(createIconSvg('<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>'));
        cpBtn.addEventListener("click", async () => {
          if (sensitive) {
            await copySensitiveText(valStr, t("toastIdFieldCopied", { label: labelText }));
          } else {
            await navigator.clipboard.writeText(valStr);
            showToast(t("toastIdFieldCopied", { label: labelText }));
          }
          flashCopiedButton(cpBtn);
          await markItemUsed(item);
        });
        btns.appendChild(cpBtn);
        row.append(main, btns);
        idGroup.appendChild(row);
      }

      addIdRow(t("idFullNameLabel"), id.fullName, false);
      addIdRow(t("idEmailLabel"), id.email, false);
      addIdRow(t("idPhoneLabel"), id.phone, false);
      addIdRow(t("idCompanyLabel"), id.company, false);
      const addrFull = [id.address, id.city, id.postalCode, id.country].filter(Boolean).join(", ");
      addIdRow(t("idAddressLabel"), addrFull, false);
      addIdRow(t("idNumberLabel"), id.idNumber, true);

      if (idGroup.children.length > 0) container.appendChild(idGroup);
    }

    // 2. Live 2FA box (TOTP & HOTP)
    if (!isNote && !isCard && !isIdentity && item.totp) {
      const isHotp = item.totp.type === "hotp";
      const totpBox = document.createElement("div");
      totpBox.className = "detail-totp-box";
      totpBox.title = t("tipCopyTotp");
      totpBox.dataset.totpItemId = item.id;

      const left = document.createElement("div");
      left.className = "detail-row-main";
      const lbl = document.createElement("span");
      lbl.className = "detail-label";
      lbl.textContent = isHotp ? `2FA (HOTP #${Number(item.totp.counter) || 0})` : "2FA (TOTP)";
      const codeEl = document.createElement("span");
      codeEl.className = "detail-totp-code totp-code";
      codeEl.textContent = "--- ---";
      left.append(lbl, codeEl);

      const right = document.createElement("div");
      right.className = "totp-right";
      if (isHotp) {
        const nextBtn = document.createElement("button");
        nextBtn.type = "button";
        nextBtn.className = "hotp-next-btn";
        nextBtn.textContent = t("hotpNextBtn");
        nextBtn.addEventListener("click", async (ev) => {
          ev.stopPropagation();
          await advanceHotpCounter(item);
        });
        right.appendChild(nextBtn);
      } else {
        const barBg = document.createElement("div");
        barBg.className = "totp-bar-bg";
        const barFill = document.createElement("div");
        barFill.className = "totp-bar-fill";
        barBg.appendChild(barFill);
        const timerEl = document.createElement("span");
        timerEl.className = "totp-timer";
        timerEl.textContent = `--${t("secSuffix")}`;
        right.append(barBg, timerEl);
      }
      const copyBtn = document.createElement("button");
      copyBtn.type = "button";
      copyBtn.className = "icon-btn";
      copyBtn.title = t("copyBtn");
      copyBtn.appendChild(
        createIconSvg('<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>')
      );
      right.appendChild(copyBtn);

      totpBox.append(left, right);
      totpBox.addEventListener("click", async (e) => {
        if (e.target.closest(".hotp-next-btn")) return;
        const clickedCopyBtn = Boolean(e.target.closest("button"));
        const masked = isTotpMasked(item.id);
        if (masked && !clickedCopyBtn) {
          state.revealedTotpUntil.set(item.id, Date.now() + 12000);
          await updateAllTotpNodes();
          return;
        }
        const res = await window.VaultTotp.generateTotp(item.totp);
        const toastMsg = masked
          ? t("toastTotpCopiedHidden")
          : t("toastTotpCopied", { code: res.formatted });
        await copySensitiveText(res.code, toastMsg);
        flashCopiedButton(copyBtn);
        await markItemUsed(item);
      });
      container.appendChild(totpBox);
    }

    // 3. Credentials group (Login & Password)
    if (!isNote && !isCard && !isIdentity && (item.username || item.password)) {
      const credGroup = document.createElement("div");
      credGroup.className = "detail-group";

      if (item.username) {
        const row = document.createElement("div");
        row.className = "detail-row";
        const main = document.createElement("div");
        main.className = "detail-row-main";
        const lbl = document.createElement("span");
        lbl.className = "detail-label";
        lbl.textContent = t("fieldUsername");
        const val = document.createElement("span");
        val.className = "detail-value";
        val.textContent = item.username;
        main.append(lbl, val);

        const btns = document.createElement("div");
        btns.className = "detail-row-btns";
        const cBtn = document.createElement("button");
        cBtn.type = "button";
        cBtn.className = "icon-btn";
        cBtn.title = t("tipCopyUser");
        cBtn.appendChild(
          createIconSvg('<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>')
        );
        cBtn.addEventListener("click", async () => {
          await navigator.clipboard.writeText(item.username);
          flashCopiedButton(cBtn);
          showToast(t("toastLoginCopied"));
        });
        btns.appendChild(cBtn);
        row.append(main, btns);
        credGroup.appendChild(row);
      }

      if (item.password) {
        const row = document.createElement("div");
        row.className = "detail-row";
        const main = document.createElement("div");
        main.className = "detail-row-main";
        const labelRow = document.createElement("div");
        labelRow.className = "detail-label-row";

        const st = window.VaultCrypto.evaluatePasswordStrength(item.password);
        const stMap = { weak: t("strengthWeak"), fair: t("strengthFair"), good: t("strengthGood"), strong: t("strengthStrong") };
        const reusePeers = activeItems().filter(
          (other) =>
            other.id !== item.id &&
            other.type !== "note" &&
            other.password &&
            other.password.trim().length > 0 &&
            other.password === item.password
        );
        const reuseCount = reusePeers.length + 1;
        const isReused = reusePeers.length > 0;
        const isBreached = Boolean(item.hibpBreached || state.breachedItemIds.has(item.id));

        const lbl = document.createElement("span");
        lbl.className = "detail-label";
        lbl.textContent =
          !isBreached && !isReused
            ? `${t("fieldPassword")} • ${stMap[st.level] || ""}`
            : t("fieldPassword");
        labelRow.appendChild(lbl);

        if (isBreached) {
          const pill = document.createElement("span");
          pill.className = "health-pill breached";
          pill.textContent = t("healthBreachedTag");
          labelRow.appendChild(pill);
        }
        if (isReused) {
          const pill = document.createElement("span");
          pill.className = "health-pill reused";
          pill.textContent = t("healthReusedTag", { count: reuseCount });
          labelRow.appendChild(pill);
        }
        if ((isBreached || isReused) && st.isWeak) {
          const pill = document.createElement("span");
          pill.className = "health-pill weak";
          pill.textContent = t("healthWeakTag");
          labelRow.appendChild(pill);
        }

        const val = document.createElement("span");
        val.className = "detail-value mono";
        val.textContent = "••••••••••••";
        let revealed = false;
        main.append(labelRow, val);

        if (isReused) {
          const sharedRow = document.createElement("div");
          sharedRow.className = "detail-shared-row";
          const prefix = document.createElement("span");
          prefix.textContent = t("healthSharedWith", { names: "" }).trim();
          sharedRow.appendChild(prefix);

          for (const peer of reusePeers.slice(0, 4)) {
            const pBtn = document.createElement("button");
            pBtn.type = "button";
            pBtn.className = "detail-shared-link";
            pBtn.textContent = peer.name || extractHost(peer.url) || t("untitled");
            pBtn.addEventListener("click", () => openDetailView(peer));
            sharedRow.appendChild(pBtn);
          }
          main.appendChild(sharedRow);
        }

        const btns = document.createElement("div");
        btns.className = "detail-row-btns";

        const eyeBtn = document.createElement("button");
        eyeBtn.type = "button";
        eyeBtn.className = "icon-btn";
        eyeBtn.title = t("showBtn");
        eyeBtn.appendChild(
          createIconSvg('<path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/>')
        );
        eyeBtn.addEventListener("click", () => {
          revealed = !revealed;
          val.textContent = revealed ? item.password : "••••••••••••";
          eyeBtn.title = revealed ? t("hideBtn") : t("showBtn");
        });

        const cBtn = document.createElement("button");
        cBtn.type = "button";
        cBtn.className = "icon-btn";
        cBtn.title = t("tipCopyPass");
        cBtn.appendChild(
          createIconSvg('<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>')
        );
        cBtn.addEventListener("click", async () => {
          await copySensitiveText(item.password, t("toastPassCopied"));
          flashCopiedButton(cBtn);
          await markItemUsed(item);
        });

        btns.append(eyeBtn, cBtn);
        row.append(main, btns);
        credGroup.appendChild(row);
      }

      container.appendChild(credGroup);
    }

    // 4. Passkeys block
    if (!isNote && !isCard && !isIdentity && hasPasskeys(item)) {
      const pkGroup = document.createElement("div");
      pkGroup.className = "detail-group";
      const loc = window.VaultI18n.getLocale().replace("_", "-");
      for (const pk of item.passkeys) {
        const row = document.createElement("div");
        row.className = "detail-row";
        const main = document.createElement("div");
        main.className = "detail-row-main";
        const lbl = document.createElement("span");
        lbl.className = "detail-label";
        lbl.textContent = t("passkeysLabel");
        const val = document.createElement("span");
        val.className = "detail-value";
        const dt = pk.createdAt ? new Date(pk.createdAt).toLocaleDateString(loc) : "";
        val.textContent = [pk.rpId, pk.userName, dt].filter(Boolean).join(" • ");
        main.append(lbl, val);

        const tag = document.createElement("span");
        tag.className = "passkey-tag";
        tag.textContent = "PASSKEY";

        row.append(main, tag);
        pkGroup.appendChild(row);
      }
      container.appendChild(pkGroup);
    }

    // 5. Custom Fields block
    const validCustom = Array.isArray(item.customFields)
      ? item.customFields.filter((f) => f && (f.name || f.value))
      : [];
    if (validCustom.length > 0) {
      const cfGroup = document.createElement("div");
      cfGroup.className = "detail-group";
      for (const field of validCustom) {
        const row = document.createElement("div");
        row.className = "detail-row";
        const main = document.createElement("div");
        main.className = "detail-row-main";
        const lbl = document.createElement("span");
        lbl.className = "detail-label";
        lbl.textContent = field.name || t("customFieldsTitle");

        const val = document.createElement("span");
        val.className = field.hidden ? "detail-value mono" : "detail-value";
        val.textContent = field.hidden ? "••••••••" : (field.value || "");
        let revealed = !field.hidden;
        main.append(lbl, val);

        const btns = document.createElement("div");
        btns.className = "detail-row-btns";
        if (field.hidden) {
          const eyeBtn = document.createElement("button");
          eyeBtn.type = "button";
          eyeBtn.className = "icon-btn";
          eyeBtn.title = t("showBtn");
          eyeBtn.appendChild(
            createIconSvg('<path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/>')
          );
          eyeBtn.addEventListener("click", () => {
            revealed = !revealed;
            val.textContent = revealed ? (field.value || "") : "••••••••";
          });
          btns.appendChild(eyeBtn);
        }

        if (field.value) {
          const cBtn = document.createElement("button");
          cBtn.type = "button";
          cBtn.className = "icon-btn";
          cBtn.title = t("copyBtn");
          cBtn.appendChild(
            createIconSvg('<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>')
          );
          cBtn.addEventListener("click", async () => {
            if (field.hidden) {
              await copySensitiveText(field.value, t("toastFieldCopied", { name: field.name || "" }));
            } else {
              await navigator.clipboard.writeText(field.value);
              showToast(t("toastFieldCopied", { name: field.name || "" }));
            }
            flashCopiedButton(cBtn);
            await markItemUsed(item);
          });
          btns.appendChild(cBtn);
        }

        row.append(main, btns);
        cfGroup.appendChild(row);
      }
      container.appendChild(cfGroup);
    }

    // 5.5. Encrypted File Attachments block
    if (Array.isArray(item.attachments) && item.attachments.length > 0) {
      const attGroup = document.createElement("div");
      attGroup.className = "detail-group";
      for (const att of item.attachments) {
        const row = document.createElement("div");
        row.className = "detail-row";
        const main = document.createElement("div");
        main.className = "detail-row-main";
        const lbl = document.createElement("span");
        lbl.className = "detail-label";
        lbl.textContent = `${t("attachmentSingleLabel")} · ${window.VaultCrypto.formatFileSize(att.size)}`;
        const val = document.createElement("span");
        val.className = "detail-value";
        val.textContent = att.name || "file";
        main.append(lbl, val);

        const btns = document.createElement("div");
        btns.className = "detail-row-btns";
        const dlBtn = document.createElement("button");
        dlBtn.type = "button";
        dlBtn.className = "icon-btn accent";
        dlBtn.title = t("downloadAttachmentBtn");
        dlBtn.appendChild(
          createIconSvg('<path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/>')
        );
        dlBtn.addEventListener("click", async () => {
          try {
            const bytes = await window.VaultCrypto.decodeAttachmentBytes(att);
            triggerFileDownload(bytes, att.name || "attachment.bin", att.mime || "application/octet-stream");
            showToast(t("toastAttachmentDownloaded"));
          } catch (err) {
            showToast(err?.message || t("errorWord"));
          }
        });
        btns.appendChild(dlBtn);
        row.append(main, btns);
        attGroup.appendChild(row);
      }
      container.appendChild(attGroup);
    }

    // 6. Notes block
    if (item.notes) {
      const notesGroup = document.createElement("div");
      notesGroup.className = "detail-group";
      const row = document.createElement("div");
      row.className = "detail-row";
      const main = document.createElement("div");
      main.className = "detail-row-main";
      const lbl = document.createElement("span");
      lbl.className = "detail-label";
      lbl.textContent = t("fieldNotes");
      const val = document.createElement("div");
      val.className = "detail-value multiline";
      val.textContent = item.notes;
      main.append(lbl, val);

      const btns = document.createElement("div");
      btns.className = "detail-row-btns";
      const cBtn = document.createElement("button");
      cBtn.type = "button";
      cBtn.className = "icon-btn";
      cBtn.title = t("tipCopyNote");
      cBtn.appendChild(
        createIconSvg('<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>')
      );
      cBtn.addEventListener("click", async () => {
        await copySensitiveText(item.notes, t("toastNoteCopied"));
        flashCopiedButton(cBtn);
        await markItemUsed(item);
      });
      btns.appendChild(cBtn);
      row.append(main, btns);
      notesGroup.appendChild(row);
      container.appendChild(notesGroup);
    }

    // 7. Footer metadata
    const footer = document.createElement("div");
    footer.className = "detail-meta-footer";
    if (!isNote && !isCard && !isIdentity && item.url) {
      const pill = document.createElement("span");
      pill.className = "detail-meta-pill";
      pill.textContent = getMatchModeLabel(item.urlMatchMode || "base");
      footer.appendChild(pill);
    }
    if (item.updatedAt) {
      const loc = window.VaultI18n.getLocale().replace("_", "-");
      const dt = document.createElement("span");
      dt.textContent = `${t("updatedLabel")} ${new Date(item.updatedAt).toLocaleDateString(loc)}`;
      footer.appendChild(dt);
    }
    if (footer.children.length > 0) {
      container.appendChild(footer);
    }
  }

  function openDetailView(item) {
    if (!item) return;
    state.selectedItemId = item.id;

    if (isSplitLayout()) {
      document.querySelectorAll("#items-list .item-card").forEach((el) => {
        el.classList.toggle("selected", el.dataset.itemId === item.id);
      });
      renderDetailInto($("split-detail-body"), item, true);
      updateAllTotpNodes();
      startTotpTicker();
      return;
    }

    $("detail-topbar-title").textContent = item.name || t("untitled");
    $("btn-detail-fav").classList.toggle("is-fav", Boolean(item.favorite));
    renderDetailInto($("standalone-detail-body"), item, false);
    showView("view-detail");
    updateAllTotpNodes();
    startTotpTicker();
  }

  function renderFavoritesStrip() {
    const strip = $("favorites-strip");
    if (!strip) return;
    if (state.settings.showFavoritesStrip === false || state.search.trim().length > 0) {
      strip.classList.add("hidden");
      strip.textContent = "";
      return;
    }
    const favs = activeItems()
      .filter((i) => Boolean(i.favorite))
      .sort((a, b) => (Number(b.lastUsedAt) || 0) - (Number(a.lastUsedAt) || 0))
      .slice(0, 8);

    if (favs.length === 0) {
      strip.classList.add("hidden");
      strip.textContent = "";
      return;
    }

    strip.textContent = "";
    for (const fav of favs) {
      const chip = document.createElement("button");
      chip.type = "button";
      chip.className = "fav-chip";
      chip.title = fav.name || t("untitled");

      const av = createAvatarElement(fav, false);
      const nameSpan = document.createElement("span");
      nameSpan.className = "fav-chip-name";
      nameSpan.textContent = fav.name || t("untitled");

      chip.append(av, nameSpan);
      chip.addEventListener("click", () => openDetailView(fav));
      strip.appendChild(chip);
    }
    strip.classList.remove("hidden");
  }

  function renderItems() {
    applyLayoutMode();
    updateCounters();
    renderFavoritesStrip();
    renderTagFilterBar();
    updateBackupReminderUI();
    updateHealthBadge();
    updateSortButtonUI();
    const list = $("items-list");
    list.textContent = "";

    const items = getFilteredItems();
    if (items.length === 0) {
      const empty = document.createElement("div");
      empty.className = "empty-state";
      const p = document.createElement("p");
      p.textContent =
        activeItems().length === 0
          ? t("emptyVault")
          : state.filter === "current"
            ? t("emptyCurrent")
            : state.selectedTag
              ? t("emptyTagFilter")
              : state.filter === "passkey"
                ? t("emptyPasskey")
                : t("emptySearch");
      empty.appendChild(p);
      list.appendChild(empty);

      if (isSplitLayout()) {
        renderDetailInto($("split-detail-body"), null, true);
      }
      return;
    }

    if (isSplitLayout()) {
      const stillVisible = items.some((i) => i.id === state.selectedItemId);
      if (!stillVisible) {
        state.selectedItemId = items[0].id;
      }
    }

    const canLinkOrigin = Boolean(!state.isTabMode && currentSiteOrigin() && state.currentHost);

    for (const item of items) {
      const isNote = item.type === "note";
      const isCard = item.type === "card";
      const isIdentity = item.type === "identity";
      const card = document.createElement("div");
      card.className = isSplitLayout() && item.id === state.selectedItemId ? "item-card selected" : "item-card";
      card.dataset.itemId = item.id;

      card.addEventListener("click", (e) => {
        if (e.target.closest("button, .totp-row")) return;
        openDetailView(item);
      });

      const top = document.createElement("div");
      top.className = "item-top";

      const avatar = createAvatarElement(item, false);

      const info = document.createElement("div");
      info.className = "item-info";

      const nameRow = document.createElement("div");
      nameRow.className = "item-name-row";

      const nameEl = document.createElement("div");
      nameEl.className = "item-name";
      nameEl.textContent = item.name || t("untitled");
      nameRow.appendChild(nameEl);

      if (item.favorite) {
        const star = document.createElement("span");
        star.className = "mini-star";
        star.textContent = "★";
        nameRow.appendChild(star);
      }
      if (isNote) {
        const nb = document.createElement("span");
        nb.className = "note-badge";
        nb.textContent = t("noteTag");
        nameRow.appendChild(nb);
      } else if (isCard) {
        const cb = document.createElement("span");
        cb.className = "card-badge";
        cb.textContent = item.card?.brand || window.VaultCrypto.detectCardBrand(item.card?.number) || t("cardTag");
        nameRow.appendChild(cb);
      } else if (isIdentity) {
        const ib = document.createElement("span");
        ib.className = "identity-badge";
        ib.textContent = t("identityTag");
        nameRow.appendChild(ib);
      } else {
        if (item.ssoProvider) {
          const sso = document.createElement("span");
          sso.className = `sso-pill sso-${item.ssoProvider}`;
          sso.textContent = getSsoProviderLabel(item.ssoProvider);
          nameRow.appendChild(sso);
        }
        if (hasPasskeys(item)) {
          const pk = document.createElement("span");
          pk.className = "mini-pk";
          pk.textContent = "PK";
          nameRow.appendChild(pk);
        }
      }
      if (Array.isArray(item.attachments) && item.attachments.length > 0) {
        const ab = document.createElement("span");
        ab.className = "mini-att";
        ab.textContent = `📎 ${item.attachments.length}`;
        nameRow.appendChild(ab);
      }

      const subEl = document.createElement("div");
      subEl.className = "item-sub";
      if (isCard) {
        const c = item.card || {};
        const last4 = c.number ? `•••• ${window.VaultCrypto.cleanCardNumber(c.number).slice(-4)}` : t("typeCard");
        const exp = c.expMonth && c.expYear ? ` · ${c.expMonth}/${c.expYear}` : "";
        subEl.textContent = `${last4}${exp}`;
      } else if (isIdentity) {
        const idObj = item.identity || {};
        subEl.textContent = [idObj.fullName, idObj.email || idObj.phone].filter(Boolean).join(" · ") || t("typeIdentity");
      } else {
        subEl.textContent = isNote
          ? (item.notes || "").split(/\r?\n/)[0] || t("typeNote")
          : item.username ||
            (item.ssoProvider ? t("ssoSignInWith", { provider: getSsoProviderLabel(item.ssoProvider) }) : "") ||
            extractHost(item.url) ||
            t("noLogin");
      }

      info.append(nameRow, subEl);
      const cardTags = normalizeTags(item.tags);
      if (cardTags.length > 0) {
        const tagRow = document.createElement("div");
        tagRow.className = "item-tags-row";
        for (const tg of cardTags.slice(0, 3)) {
          const pill = document.createElement("span");
          pill.className = "item-tag-pill";
          pill.textContent = `#${tg}`;
          tagRow.appendChild(pill);
        }
        if (cardTags.length > 3) {
          const more = document.createElement("span");
          more.className = "item-tag-pill";
          more.textContent = `+${cardTags.length - 3}`;
          tagRow.appendChild(more);
        }
        info.appendChild(tagRow);
      }

      // Чистый набор быстрых действий (2-3 кнопки вместо частокола из 6 иконок)
      const actions = document.createElement("div");
      actions.className = "item-actions";

      if (isCard) {
        if (!state.isTabMode && item.card?.number) {
          const btnFillCard = document.createElement("button");
          btnFillCard.className = "icon-btn accent";
          btnFillCard.title = t("fillCardBtn");
          btnFillCard.appendChild(
            createIconSvg('<path d="M15 4V2m0 14v-2M8 9h2m10 0h2M17.8 11.8L19 13M17.8 6.2L19 5M3 21l9-9M12.2 6.2L11 5"/>')
          );
          btnFillCard.addEventListener("click", () => autofillCardOnCurrentTab(item));
          actions.appendChild(btnFillCard);
        }
        if (item.card?.number) {
          const btnNum = document.createElement("button");
          btnNum.className = "icon-btn";
          btnNum.title = t("cardNumberLabel");
          btnNum.appendChild(
            createIconSvg('<rect x="2" y="5" width="20" height="14" rx="2"/><line x1="2" y1="10" x2="22" y2="10"/>')
          );
          btnNum.addEventListener("click", async () => {
            await copySensitiveText(window.VaultCrypto.cleanCardNumber(item.card.number), t("toastCardNumCopied"));
            flashCopiedButton(btnNum);
            await markItemUsed(item);
          });
          actions.appendChild(btnNum);
        }
        if (item.card?.cvv) {
          const btnCvv = document.createElement("button");
          btnCvv.className = "icon-btn";
          btnCvv.title = t("cardCvvLabel");
          btnCvv.appendChild(
            createIconSvg('<path d="M21 2l-2 2m-7.61 7.61a5.5 5.5 0 1 1-7.778 7.778 5.5 5.5 0 0 1 7.777-7.777zm0 0L15.5 7.5m0 0l3 3L22 7l-3-3m-3.5 3.5L19 4"/>')
          );
          btnCvv.addEventListener("click", async () => {
            await copySensitiveText(item.card.cvv, t("toastCardCvvCopied"));
            flashCopiedButton(btnCvv);
            await markItemUsed(item);
          });
          actions.appendChild(btnCvv);
        }
      } else if (isIdentity) {
        if (!state.isTabMode && item.identity) {
          const btnFillId = document.createElement("button");
          btnFillId.className = "icon-btn accent";
          btnFillId.title = t("fillIdentityBtn");
          btnFillId.appendChild(
            createIconSvg('<path d="M15 4V2m0 14v-2M8 9h2m10 0h2M17.8 11.8L19 13M17.8 6.2L19 5M3 21l9-9M12.2 6.2L11 5"/>')
          );
          btnFillId.addEventListener("click", () => autofillIdentityOnCurrentTab(item));
          actions.appendChild(btnFillId);
        }
        const quickVal = item.identity?.email || item.identity?.phone || item.identity?.fullName || "";
        const quickLbl = item.identity?.email ? t("idEmailLabel") : item.identity?.phone ? t("idPhoneLabel") : t("idFullNameLabel");
        if (quickVal) {
          const btnCopyId = document.createElement("button");
          btnCopyId.className = "icon-btn";
          btnCopyId.title = quickLbl;
          btnCopyId.appendChild(
            createIconSvg('<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>')
          );
          btnCopyId.addEventListener("click", async () => {
            await navigator.clipboard.writeText(quickVal);
            flashCopiedButton(btnCopyId);
            showToast(t("toastIdFieldCopied", { label: quickLbl }));
            await markItemUsed(item);
          });
          actions.appendChild(btnCopyId);
        }
      } else if (isNote) {
        if (item.notes) {
          const btnCopyNote = document.createElement("button");
          btnCopyNote.className = "icon-btn";
          btnCopyNote.title = t("tipCopyNote");
          btnCopyNote.appendChild(
            createIconSvg('<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>')
          );
          btnCopyNote.addEventListener("click", async () => {
            await copySensitiveText(item.notes, t("toastNoteCopied"));
            flashCopiedButton(btnCopyNote);
            await markItemUsed(item);
          });
          actions.appendChild(btnCopyNote);
        }
      } else {
        if (canLinkOrigin && !itemMatchesCurrentSite(item) && item.urlMatchMode !== "never") {
          const btnLink = document.createElement("button");
          btnLink.className = "icon-btn accent";
          btnLink.title = t("tipLinkSite", { host: state.currentHost });
          btnLink.appendChild(
            createIconSvg('<path d="M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71"/><path d="M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71"/>')
          );
          btnLink.addEventListener("click", () => linkCurrentSiteToItem(item));
          actions.appendChild(btnLink);
        } else if (!state.isTabMode && (item.username || item.password || item.totp)) {
          const btnFill = document.createElement("button");
          btnFill.className = "icon-btn accent";
          btnFill.title = t("tipFillPage");
          btnFill.appendChild(
            createIconSvg('<path d="M15 4V2m0 14v-2M8 9h2m10 0h2M17.8 11.8L19 13M17.8 6.2L19 5M3 21l9-9M12.2 6.2L11 5"/>')
          );
          btnFill.addEventListener("click", () => autofillOnCurrentTab(item));
          actions.appendChild(btnFill);
        }

        if (item.password) {
          const btnPass = document.createElement("button");
          btnPass.className = "icon-btn";
          btnPass.title = t("tipCopyPass");
          btnPass.appendChild(
            createIconSvg('<path d="M21 2l-2 2m-7.61 7.61a5.5 5.5 0 1 1-7.778 7.778 5.5 5.5 0 0 1 7.777-7.777zm0 0L15.5 7.5m0 0l3 3L22 7l-3-3m-3.5 3.5L19 4"/>')
          );
          btnPass.addEventListener("click", async () => {
            await copySensitiveText(item.password, t("toastPassCopied"));
            flashCopiedButton(btnPass);
            await markItemUsed(item);
          });
          actions.appendChild(btnPass);
        } else if (item.username) {
          const btnUser = document.createElement("button");
          btnUser.className = "icon-btn";
          btnUser.title = t("tipCopyUser");
          btnUser.appendChild(
            createIconSvg('<path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/>')
          );
          btnUser.addEventListener("click", async () => {
            await navigator.clipboard.writeText(item.username);
            flashCopiedButton(btnUser);
            showToast(t("toastLoginCopied"));
          });
          actions.appendChild(btnUser);
        }
      }

      top.append(avatar, info, actions);
      card.appendChild(top);

      if (item.totp && !isNote && !isCard && !isIdentity) {
        const isHotp = item.totp.type === "hotp";
        const totpRow = document.createElement("div");
        totpRow.className = "totp-row";
        totpRow.title = t("tipCopyTotp");
        totpRow.dataset.totpItemId = item.id;

        const left = document.createElement("div");
        left.className = "totp-left";
        const tag = document.createElement("span");
        tag.className = isHotp ? "totp-tag hotp-tag" : "totp-tag";
        tag.textContent = isHotp ? "HOTP" : "2FA";
        const codeEl = document.createElement("span");
        codeEl.className = "totp-code";
        codeEl.textContent = "--- ---";
        left.append(tag, codeEl);

        const right = document.createElement("div");
        right.className = "totp-right";
        if (isHotp) {
          const cntEl = document.createElement("span");
          cntEl.className = "totp-timer";
          cntEl.textContent = `#${Number(item.totp.counter) || 0}`;
          const nextBtn = document.createElement("button");
          nextBtn.type = "button";
          nextBtn.className = "hotp-next-btn";
          nextBtn.textContent = t("hotpNextBtn");
          nextBtn.addEventListener("click", async (ev) => {
            ev.stopPropagation();
            await advanceHotpCounter(item);
          });
          right.append(cntEl, nextBtn);
        } else {
          const barBg = document.createElement("div");
          barBg.className = "totp-bar-bg";
          const barFill = document.createElement("div");
          barFill.className = "totp-bar-fill";
          barBg.appendChild(barFill);
          const timerEl = document.createElement("span");
          timerEl.className = "totp-timer";
          timerEl.textContent = `--${t("secSuffix")}`;
          right.append(barBg, timerEl);
        }

        totpRow.append(left, right);
        totpRow.addEventListener("click", async (e) => {
          if (e.target.closest(".hotp-next-btn")) return;
          if (isTotpMasked(item.id)) {
            state.revealedTotpUntil.set(item.id, Date.now() + 10000);
            await updateAllTotpNodes();
            return;
          }
          const res = await window.VaultTotp.generateTotp(item.totp);
          await copySensitiveText(res.code, t("toastTotpCopied", { code: res.formatted }));
          await markItemUsed(item);
        });

        card.appendChild(totpRow);
      }

      list.appendChild(card);
    }

    if (isSplitLayout()) {
      const selected = items.find((i) => i.id === state.selectedItemId) || items[0];
      renderDetailInto($("split-detail-body"), selected, true);
    }

    updateAllTotpNodes();
    startTotpTicker();
  }

  function isTotpMasked(itemId, now = Date.now()) {
    if (!state.settings.hideTotpCodes) return false;
    const until = state.revealedTotpUntil.get(itemId) || 0;
    if (until > now) return false;
    if (until > 0) state.revealedTotpUntil.delete(itemId);
    return true;
  }

  function formatMaskedTotp(digits = 6) {
    const d = Number(digits) || 6;
    if (d === 6) return "••• •••";
    if (d === 8) return "•••• ••••";
    return "•".repeat(d);
  }

  async function updateAllTotpNodes() {
    const rows = document.querySelectorAll("[data-totp-item-id]");
    const now = Date.now();
    const sec = t("secSuffix");

    for (const row of rows) {
      const id = row.dataset.totpItemId;
      const item = activeItems().find((i) => i.id === id);
      if (!item || !item.totp) continue;

      try {
        const { type: otpType, formatted, remaining, period, counter } = await window.VaultTotp.generateTotp(item.totp, now);
        const isHotp = otpType === "hotp";
        const masked = isTotpMasked(id, now);
        const codeNode = row.querySelector(".totp-code");
        const labelNode = row.querySelector(".detail-label");
        const timerNode = row.querySelector(".totp-timer");
        const fill = row.querySelector(".totp-bar-fill");
        row.classList.toggle("is-masked", masked);
        row.title = masked ? t("tipRevealTotp") : t("tipCopyTotp");
        if (codeNode) {
          codeNode.textContent = masked ? formatMaskedTotp(item.totp.digits) : formatted;
          codeNode.classList.toggle("totp-masked", masked);
        }
        if (labelNode) {
          labelNode.textContent = masked
            ? t("detailTotpTapReveal")
            : isHotp
              ? `2FA (HOTP #${counter})`
              : "2FA (TOTP)";
        }
        if (timerNode) {
          timerNode.textContent = isHotp ? `#${counter}` : `${remaining}${sec}`;
        }
        if (fill && !isHotp && period > 0) {
          fill.style.width = `${(remaining / period) * 100}%`;
          fill.classList.toggle("expiring", remaining <= 5);
        }
      } catch (_) {
        const codeNode = row.querySelector(".totp-code");
        if (codeNode) codeNode.textContent = t("errorWord");
      }
    }
  }

  function startTotpTicker() {
    stopTotpTicker();
    state.totpInterval = setInterval(updateAllTotpNodes, 1000);
  }

  function stopTotpTicker() {
    if (state.totpInterval) {
      clearInterval(state.totpInterval);
      state.totpInterval = null;
    }
  }

  function updateCardBrandBadgeUI() {
    const badge = $("card-brand-badge");
    if (!badge) return;
    const raw = $("item-card-number").value;
    const digits = window.VaultCrypto.cleanCardNumber(raw);
    if (!digits) {
      badge.classList.add("hidden");
      badge.textContent = "";
      return;
    }
    const brand = window.VaultCrypto.detectCardBrand(digits);
    const luhnOk = digits.length >= 12 ? window.VaultCrypto.isValidLuhn(digits) : null;
    badge.textContent = luhnOk === true ? `${brand} ✓` : luhnOk === false ? `${brand} !` : brand;
    badge.className = `card-brand-badge${luhnOk === true ? " valid" : luhnOk === false ? " invalid" : ""}`;
  }

  function setEditorType(type) {
    state.editingType =
      type === "note" ? "note" : type === "card" ? "card" : type === "identity" ? "identity" : "login";
    document.querySelectorAll("[data-item-type]").forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.itemType === state.editingType);
    });
    const isNote = state.editingType === "note";
    const isCard = state.editingType === "card";
    const isIdentity = state.editingType === "identity";
    $("login-only-fields").classList.toggle("hidden", isNote || isCard || isIdentity);
    $("card-only-fields").classList.toggle("hidden", !isCard);
    $("identity-only-fields").classList.toggle("hidden", !isIdentity);
    $("item-notes").rows = isNote ? 7 : 2;
  }

  function renderEditorPasskeys() {
    const section = $("editor-passkeys-section");
    const list = $("editor-passkeys-list");
    list.textContent = "";

    if (!state.editingPasskeys || state.editingPasskeys.length === 0) {
      section.classList.add("hidden");
      return;
    }

    const loc = window.VaultI18n.getLocale().replace("_", "-");
    section.classList.remove("hidden");
    for (const pk of state.editingPasskeys) {
      const row = document.createElement("div");
      row.className = "pk-editor-item";

      const info = document.createElement("div");
      info.className = "pk-editor-info";

      const rp = document.createElement("div");
      rp.className = "pk-editor-rp";
      rp.textContent = pk.rpId || "Passkey";

      const dateStr = pk.createdAt ? new Date(pk.createdAt).toLocaleDateString(loc) : "";
      const sub = document.createElement("div");
      sub.className = "pk-editor-sub";
      sub.textContent = [pk.userName || pk.userDisplayName, dateStr].filter(Boolean).join(" • ");

      info.append(rp, sub);

      const delBtn = document.createElement("button");
      delBtn.type = "button";
      delBtn.className = "btn btn-danger btn-sm";
      delBtn.textContent = t("deleteBtn");
      delBtn.addEventListener("click", () => {
        if (!confirm(t("confirmDeletePasskey", { rpId: pk.rpId }))) return;
        if (pk.id) state.removedPasskeyIds.add(pk.id);
        state.editingPasskeys = state.editingPasskeys.filter((p) => p.id !== pk.id);
        renderEditorPasskeys();
      });

      row.append(info, delBtn);
      list.appendChild(row);
    }
  }

  function renderEditorPasswordHistory() {
    const sec = $("editor-pass-history-section");
    const toggleBtn = $("btn-toggle-pass-history");
    const list = $("editor-pass-history-list");
    list.textContent = "";

    const hist = state.editingPasswordHistory || [];
    if (hist.length === 0) {
      sec.classList.add("hidden");
      list.classList.add("hidden");
      return;
    }

    sec.classList.remove("hidden");
    toggleBtn.textContent = t("passHistoryTitle", { count: hist.length });
    const loc = window.VaultI18n.getLocale().replace("_", "-");

    for (const entry of hist) {
      const row = document.createElement("div");
      row.className = "pass-hist-row";

      const info = document.createElement("div");
      info.className = "pass-hist-info";

      const val = document.createElement("span");
      val.className = "pass-hist-val";
      val.textContent = "••••••••••••";
      let revealed = false;

      const dt = document.createElement("span");
      dt.className = "pass-hist-date";
      dt.textContent = entry.changedAt ? new Date(entry.changedAt).toLocaleString(loc) : "";

      info.append(val, dt);

      const acts = document.createElement("div");
      acts.className = "pass-hist-actions";

      const btnEye = document.createElement("button");
      btnEye.type = "button";
      btnEye.className = "link-btn";
      btnEye.textContent = t("showBtn");
      btnEye.addEventListener("click", () => {
        revealed = !revealed;
        val.textContent = revealed ? entry.value : "••••••••••••";
        btnEye.textContent = revealed ? t("hideBtn") : t("showBtn");
      });

      const btnCopy = document.createElement("button");
      btnCopy.type = "button";
      btnCopy.className = "link-btn";
      btnCopy.textContent = "📋";
      btnCopy.title = t("tipCopyPass");
      btnCopy.addEventListener("click", () => {
        copySensitiveText(entry.value, t("toastOldPassCopied"));
      });

      const btnUse = document.createElement("button");
      btnUse.type = "button";
      btnUse.className = "link-btn";
      btnUse.textContent = t("genUseBtn");
      btnUse.addEventListener("click", () => {
        $("item-password").value = entry.value;
        updatePasswordStrengthUI(entry.value);
        showToast(t("toastOldPassRestored"));
      });

      acts.append(btnEye, btnCopy, btnUse);
      row.append(info, acts);
      list.appendChild(row);
    }
  }


  function renderEditorAttachments() {
    const list = $("editor-attachments-list");
    const quotaEl = $("editor-attachments-quota");
    if (!list) return;
    list.textContent = "";

    const curId = $("item-id")?.value || null;
    const otherBytes = window.VaultCrypto.totalVaultAttachmentBytes(state.vault, curId);
    const localBytes = state.editingAttachments.reduce(
      (acc, a) => acc + window.VaultCrypto.estimateAttachmentStoredBytes(a),
      0
    );
    const totalBytes = otherBytes + localBytes;
    if (quotaEl) {
      quotaEl.textContent = `${window.VaultCrypto.formatFileSize(totalBytes)} / ${window.VaultCrypto.formatFileSize(window.VaultCrypto.MAX_VAULT_ATTACHMENTS_BYTES)}`;
    }

    state.editingAttachments.forEach((att, idx) => {
      const row = document.createElement("div");
      row.className = "att-row";

      const info = document.createElement("div");
      info.className = "att-row-info";
      const nm = document.createElement("span");
      nm.className = "att-row-name";
      nm.textContent = att.name || "file";
      const meta = document.createElement("span");
      meta.className = "att-row-meta";
      const storedBytes = window.VaultCrypto.estimateAttachmentStoredBytes(att);
      meta.textContent = att.gz
        ? `${window.VaultCrypto.formatFileSize(att.size)} → ${window.VaultCrypto.formatFileSize(storedBytes)} (gzip)`
        : window.VaultCrypto.formatFileSize(att.size);
      info.append(nm, meta);

      const rmBtn = document.createElement("button");
      rmBtn.type = "button";
      rmBtn.className = "icon-btn";
      rmBtn.title = t("deleteBtn");
      rmBtn.textContent = "✕";
      rmBtn.addEventListener("click", () => {
        state.editingAttachments.splice(idx, 1);
        renderEditorAttachments();
      });

      row.append(info, rmBtn);
      list.appendChild(row);
    });
  }

  async function handleAddAttachmentFile(file) {
    if (!file) return;
    if (file.size > window.VaultCrypto.MAX_ATTACHMENT_BYTES) {
      showToast(t("toastAttachmentTooLarge"));
      return;
    }
    try {
      const buf = await file.arrayBuffer();
      const encoded = await window.VaultCrypto.encodeAttachmentBytes(buf, file.name, file.type || "application/octet-stream");
      const curId = $("item-id")?.value || null;
      const otherBytes = window.VaultCrypto.totalVaultAttachmentBytes(state.vault, curId);
      const localBytes = state.editingAttachments.reduce(
        (acc, a) => acc + window.VaultCrypto.estimateAttachmentStoredBytes(a),
        0
      );
      const addedBytes = window.VaultCrypto.estimateAttachmentStoredBytes(encoded);
      if (otherBytes + localBytes + addedBytes > window.VaultCrypto.MAX_VAULT_ATTACHMENTS_BYTES) {
        showToast(t("toastAttachmentQuotaExceeded"));
        return;
      }
      state.editingAttachments.push(encoded);
      renderEditorAttachments();
      showToast(t("toastAttachmentAdded", { name: encoded.name }));
    } catch (err) {
      showToast(err?.message || t("errorWord"));
    }
  }

  function renderEditorCustomFields() {
    const list = $("editor-custom-fields-list");
    list.textContent = "";

    state.editingCustomFields.forEach((field, idx) => {
      const row = document.createElement("div");
      row.className = "cf-editor-row";

      const nameInput = document.createElement("input");
      nameInput.type = "text";
      nameInput.value = field.name || "";
      nameInput.placeholder = t("customFieldNamePh");
      nameInput.addEventListener("input", (e) => {
        state.editingCustomFields[idx].name = e.target.value;
      });

      const valInput = document.createElement("input");
      valInput.type = field.hidden ? "password" : "text";
      valInput.value = field.value || "";
      valInput.placeholder = t("customFieldValPh");
      valInput.addEventListener("input", (e) => {
        state.editingCustomFields[idx].value = e.target.value;
      });

      const btns = document.createElement("div");
      btns.className = "cf-row-btns";

      const btnMask = document.createElement("button");
      btnMask.type = "button";
      btnMask.className = field.hidden ? "icon-btn accent" : "icon-btn";
      btnMask.title = t("customFieldHiddenTip");
      btnMask.appendChild(
        createIconSvg(
          field.hidden
            ? '<path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94"/><path d="M1 1l22 22"/>'
            : '<path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/>'
        )
      );
      btnMask.addEventListener("click", () => {
        state.editingCustomFields[idx].hidden = !state.editingCustomFields[idx].hidden;
        renderEditorCustomFields();
      });

      const btnDel = document.createElement("button");
      btnDel.type = "button";
      btnDel.className = "icon-btn";
      btnDel.title = t("deleteBtn");
      btnDel.textContent = "×";
      btnDel.addEventListener("click", () => {
        state.editingCustomFields.splice(idx, 1);
        renderEditorCustomFields();
      });

      btns.append(btnMask, btnDel);
      row.append(nameInput, valInput, btns);
      list.appendChild(row);
    });
  }

  function openEditor(item = null) {
    $("item-id").value = item ? item.id : "";
    $("item-name").value = item ? item.name || "" : "";
    $("item-url").value = item ? item.url || "" : "";
    $("item-username").value = item ? item.username || "" : "";
    $("item-password").value = item ? item.password || "" : "";
    $("item-password").type = "password";
    $("btn-toggle-pass").textContent = t("showBtn");
    if (item?.totp?.secret) {
      const { type = "totp", secret, digits = 6, period = 30, counter = 0, algorithm = "SHA-1" } = item.totp;
      const otpType = type === "hotp" ? "hotp" : "totp";
      $("item-otp-type").value = otpType;
      $("item-hotp-counter").value = String(Number(counter) || 0);
      $("otp-counter-wrap").classList.toggle("hidden", otpType !== "hotp");
      const isNonDefault = otpType === "hotp" || Number(digits) !== 6 || Number(period) !== 30 || String(algorithm).toUpperCase() !== "SHA-1";
      if (isNonDefault) {
        const label = encodeURIComponent(item.name || "SovKey");
        const algParam = String(algorithm).toUpperCase().replace("-", "");
        $("item-totp").value = otpType === "hotp"
          ? `otpauth://hotp/${label}?secret=${encodeURIComponent(secret)}&digits=${digits}&counter=${Number(counter) || 0}&algorithm=${algParam}`
          : `otpauth://totp/${label}?secret=${encodeURIComponent(secret)}&digits=${digits}&period=${period}&algorithm=${algParam}`;
      } else {
        $("item-totp").value = secret;
      }
    } else {
      $("item-totp").value = "";
      $("item-otp-type").value = "totp";
      $("item-hotp-counter").value = "0";
      $("otp-counter-wrap").classList.add("hidden");
    }
    const cardData = item?.card || {};
    $("item-card-holder").value = cardData.holder || "";
    $("item-card-number").value = cardData.number ? window.VaultCrypto.formatCardNumber(cardData.number) : "";
    $("item-card-exp-month").value = cardData.expMonth || "";
    $("item-card-exp-year").value = cardData.expYear || "";
    $("item-card-cvv").value = cardData.cvv || "";
    $("item-card-pin").value = cardData.pin || "";
    updateCardBrandBadgeUI();
    const idData = item?.identity || {};
    $("item-id-fullname").value = idData.fullName || "";
    $("item-id-email").value = idData.email || "";
    $("item-id-phone").value = idData.phone || "";
    $("item-id-company").value = idData.company || "";
    $("item-id-address").value = idData.address || "";
    $("item-id-city").value = idData.city || "";
    $("item-id-postal").value = idData.postalCode || "";
    $("item-id-country").value = idData.country || "";
    $("item-id-number").value = idData.idNumber || "";
    $("item-tags").value = item ? normalizeTags(item.tags).join(", ") : "";
    renderEditorTagPresets();
    $("item-notes").value = item ? item.notes || "" : "";
    $("item-url-match").value = item?.urlMatchMode || "base";
    $("item-sso-provider").value = item?.ssoProvider || "";
    state.removedPasskeyIds = new Set();
    state.editingPasskeys = Array.isArray(item?.passkeys) ? [...item.passkeys] : [];
    state.editingPasswordHistory = Array.isArray(item?.passwordHistory) ? [...item.passwordHistory] : [];
    state.editingCustomFields = Array.isArray(item?.customFields)
      ? item.customFields.map((f) => ({ name: f.name || "", value: f.value || "", hidden: Boolean(f.hidden) }))
      : [];
    state.editingAttachments = Array.isArray(item?.attachments)
      ? item.attachments.map((a) => ({ ...a }))
      : [];
    state.editingFavorite = Boolean(item?.favorite);
    $("btn-editor-fav").classList.toggle("is-fav", state.editingFavorite);
    setEditorType(item?.type || "login");
    renderEditorAttachments();
    renderEditorPasskeys();
    $("editor-pass-history-list").classList.add("hidden");
    renderEditorPasswordHistory();
    renderEditorCustomFields();
    const aliasCfg = getAliasConfig();
    $("btn-gen-alias").classList.toggle("hidden", aliasCfg.provider === "off" || !aliasCfg.apiKey);
    $("gen-panel").classList.add("hidden");
    updatePasswordStrengthUI($("item-password").value);
    renderGenHistory();

    $("editor-title").textContent = item ? t("editItemTitle") : t("newItemTitle");
    $("btn-delete-item").classList.toggle("hidden", !item);
    $("btn-scan-tab-editor").classList.toggle("hidden", state.isTabMode);

    showView("view-editor");
    updateTotpPreview();
    startPreviewTicker();
  }

  function runGeneratorWithCurrentOpts() {
    const opts =
      state.genMode === "passphrase"
        ? {
            mode: "passphrase",
            words: Number($("gen-words").value) || 4,
            separator: $("gen-sep").value,
            capitalize: $("gen-cap").checked,
            includeNumber: $("gen-num").checked
          }
        : {
            mode: "password",
            length: Number($("gen-length").value) || 20,
            upper: $("gen-upper").checked,
            lower: $("gen-lower").checked,
            digits: $("gen-digits").checked,
            symbols: $("gen-symbols").checked,
            excludeAmbiguous: $("gen-no-amb").checked
          };

    const generated = window.VaultCrypto.generatePassword(opts);
    $("item-password").value = generated;
    $("item-password").type = "text";
    $("btn-toggle-pass").textContent = t("hideBtn");
    updatePasswordStrengthUI(generated);
    pushGenHistory(generated);
    showToast(t("toastPassGenerated"));
  }

  async function updateTotpPreview() {
    const raw = $("item-totp").value.trim();
    const preview = $("totp-preview");
    const parsed = window.VaultTotp.parseOtpInput(raw);

    if (!parsed) {
      preview.classList.add("hidden");
      return;
    }

    const isUri = raw.toLowerCase().startsWith("otpauth://");
    const cfg = isUri
      ? parsed
      : {
          ...parsed,
          type: $("item-otp-type").value === "hotp" ? "hotp" : "totp",
          counter: Math.max(0, parseInt($("item-hotp-counter").value || "0", 10) || 0)
        };

    try {
      const res = await window.VaultTotp.generateTotp(cfg);
      $("totp-preview-code").textContent = res.formatted;
      $("totp-preview-timer").textContent = res.type === "hotp" ? `HOTP #${res.counter}` : `${res.remaining}${t("secSuffix")}`;
      preview.classList.remove("hidden");
    } catch (_) {
      preview.classList.add("hidden");
    }
  }

  function startPreviewTicker() {
    stopPreviewTicker();
    state.previewInterval = setInterval(updateTotpPreview, 1000);
  }

  function stopPreviewTicker() {
    if (state.previewInterval) {
      clearInterval(state.previewInterval);
      state.previewInterval = null;
    }
  }

  async function handleImportFile(file) {
    if (!file) return;
    $("import-result").classList.add("hidden");

    try {
      const text = await file.text();
      const parsed = window.VaultImporter.parseImportFile(file.name, text);

      if (parsed.type === "backup") {
        await restoreEncryptedBundle(parsed.bundle);
        return;
      }

      await mergeImportedItems(parsed.items, parsed.formatName);
    } catch (err) {
      showToast(t("toastImportErr", { msg: err.message }));
    }
  }

  async function restoreEncryptedBundle(bundle) {
    if (!window.VaultCrypto.isValidBundle(bundle)) {
      showToast(t("toastNotBackup"));
      return;
    }
    if (!confirm(t("confirmRestoreBackup"))) return;

    await clearSession();
    await window.VaultBiometric.disable();
    await ext.storage.local.remove(STORAGE_PK_HINTS);
    await ext.storage.local.set({ [STORAGE_VAULT]: bundle });
    await updateUnlockBioUI();
    showView("view-unlock");
    $("unlock-pass").value = "";
    $("unlock-pass").focus();
    showToast(t("toastBackupLoaded"));
  }

  function triggerFileDownload(content, filename, mimeType) {
    const blob = new Blob([content], { type: mimeType });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = filename;
    a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  async function downloadEncryptedBackup() {
    const res = await ext.storage.local.get(STORAGE_VAULT);
    const bundle = res[STORAGE_VAULT];
    if (!bundle) {
      showToast(t("toastVaultEmpty"));
      return;
    }
    const date = new Date().toISOString().slice(0, 10);
    triggerFileDownload(JSON.stringify(bundle, null, 2), `sovkey-backup-${date}.skdb`, "application/json");
    state.settings.lastBackupAt = Date.now();
    await saveSettings();
    updateBackupReminderUI();
    showToast(t("toastBackupDownloaded"));
  }

  async function verifyCurrentMasterPassword(inputPass) {
    const res = await ext.storage.local.get(STORAGE_VAULT);
    const bundle = res[STORAGE_VAULT];
    if (!bundle || !inputPass) return false;
    try {
      await window.VaultCrypto.decryptBundleWithPassword(bundle, inputPass);
      return true;
    } catch (_) {
      return false;
    }
  }

  function csvEscape(val) {
    const str = String(val ?? "");
    if (/[",\r\n]/.test(str)) {
      return `"${str.replace(/"/g, '""')}"`;
    }
    return str;
  }

  async function exportPlaintext(format) {
    const pass = $("plain-export-pass").value;
    const valid = await verifyCurrentMasterPassword(pass);
    if (!valid) {
      showToast(t("toastWrongPass"));
      return;
    }

    const items = activeItems();
    const date = new Date().toISOString().slice(0, 10);

    if (format === "csv") {
      const header = ["name", "url", "username", "password", "totp", "note"];
      const rows = [header.join(",")];
      for (const item of items) {
        const isLogin = !item.type || item.type === "login";
        const firstUrl = isLogin ? (splitUrls(item.url)[0] || "") : "";
        let totpVal = "";
        if (isLogin && item.totp?.secret) {
          const isHotp = item.totp.type === "hotp";
          const lbl = encodeURIComponent(item.name || "SovKey");
          const alg = String(item.totp.algorithm || "SHA-1").toUpperCase().replace("-", "");
          const dig = Number(item.totp.digits) || 6;
          totpVal = isHotp
            ? `otpauth://hotp/${lbl}?secret=${encodeURIComponent(item.totp.secret)}&digits=${dig}&counter=${Number(item.totp.counter) || 0}&algorithm=${alg}`
            : `otpauth://totp/${lbl}?secret=${encodeURIComponent(item.totp.secret)}&digits=${dig}&period=${Number(item.totp.period) || 30}&algorithm=${alg}`;
        }
        rows.push(
          [
            csvEscape(item.name || ""),
            csvEscape(firstUrl),
            csvEscape(item.username || ""),
            csvEscape(item.password || ""),
            csvEscape(totpVal),
            csvEscape(item.notes || "")
          ].join(",")
        );
      }
      triggerFileDownload(rows.join("\r\n"), `sovkey-export-${date}.csv`, "text/csv;charset=utf-8");
      showToast(t("toastPlainExported", { format: "CSV" }));
    } else {
      const payload = {
        format: "sovkey-plaintext",
        exportedAt: new Date().toISOString(),
        items
      };
      triggerFileDownload(JSON.stringify(payload, null, 2), `sovkey-export-${date}.json`, "application/json");
      showToast(t("toastPlainExported", { format: "JSON" }));
    }

    $("plain-export-pass").value = "";
    $("plain-export-panel").classList.add("hidden");
    $("verify-backup-panel").classList.add("hidden");
    $("verify-backup-result").classList.add("hidden");
    $("verify-backup-pass").value = "";
    state.verifyBackupBundle = null;
  }

  // --- Защита от перебора мастер-пароля ---
  function startUnlockCooldown() {
    clearInterval(state.unlockCooldownTimer);
    const btn = $("btn-unlock-submit");
    const tick = () => {
      const rem = Math.ceil((state.unlockBlockedUntil - Date.now()) / 1000);
      if (rem <= 0) {
        clearInterval(state.unlockCooldownTimer);
        state.unlockCooldownTimer = null;
        btn.disabled = false;
        btn.textContent = t("unlockBtn");
      } else {
        btn.disabled = true;
        btn.textContent = t("unlockCooldownMsg", { sec: rem });
      }
    };
    tick();
    state.unlockCooldownTimer = setInterval(tick, 350);
  }

  // --- WebDAV Sync UI & Execution ---
  function getWebdavConfig() {
    const wd = state.vault?.meta?.webdav;
    if (!wd || !wd.preset || wd.preset === "off") {
      return { preset: "off", url: "", username: "", password: "", autoSync: false };
    }
    const normalizedPreset = wd.preset === "github_gist" ? "github_gist" : "custom";
    return {
      preset: normalizedPreset,
      url: wd.url || "",
      username: normalizedPreset === "github_gist" ? "" : (wd.username || ""),
      password: wd.password || "",
      autoSync: Boolean(wd.autoSync)
    };
  }

  function triggerBackgroundWebdavPull(force = false) {
    const wd = state.vault?.meta?.webdav;
    if (!window.VaultSync?.isSyncConfigured(wd) || !wd.autoSync) return;
    ext.runtime
      .sendMessage({ type: "TRIGGER_WEBDAV_PULL", force })
      .then((res) => {
        if (res?.ok && !res.skipped && res.stats && ((res.stats.added || 0) > 0 || (res.stats.updated || 0) > 0)) {
          showToast(t("toastSyncSuccess", { added: res.stats.added || 0, updated: res.stats.updated || 0 }));
        }
      })
      .catch(() => {});
  }

  function updateSyncStatusUI() {
    const line = $("sync-status-line");
    if (!line) return;
    if (!state.settings.lastSyncAt) {
      line.className = "health-summary";
      line.textContent = t("syncStatusNever");
      return;
    }
    const loc = window.VaultI18n.getLocale().replace("_", "-");
    const timeStr = new Date(state.settings.lastSyncAt).toLocaleTimeString(loc, { hour: "2-digit", minute: "2-digit" });
    const st = state.settings.lastSyncStats || { added: 0, updated: 0 };
    line.className = "health-summary good";
    line.textContent = t("syncStatusOk", { time: timeStr, added: st.added || 0, updated: st.updated || 0 });
  }

  function updateGistPairButtonVisibility() {
    const isGist = $("select-sync-preset").value === "github_gist";
    const hasToken = Boolean($("input-webdav-pass").value.trim());
    $("btn-gist-pair-open").classList.toggle("hidden", !(isGist && hasToken));
    if (!isGist || !hasToken) {
      $("gist-pair-box").classList.add("hidden");
    }
  }

  function applySyncPresetLayout(preset) {
    const isGist = preset === "github_gist";
    $("webdav-fields").classList.toggle("hidden", preset === "off");
    $("gist-helper-box").classList.toggle("hidden", !isGist);
    $("webdav-user-wrap").classList.toggle("hidden", isGist);
    $("label-webdav-url").textContent = isGist ? t("syncGistIdLabel") : t("syncUrlLabel");
    $("input-webdav-url").placeholder = isGist
      ? t("syncGistIdPlaceholder")
      : (window.VaultSync.PRESET_URLS[preset] || "https://webdav.example.com/SovKey/sovkey-vault.skdb");
    $("label-webdav-pass").textContent = isGist ? t("syncGistTokenLabel") : t("syncPassLabel");
    updateGistPairButtonVisibility();
  }

  function updateWebdavSettingsUI() {
    const cfg = getWebdavConfig();
    $("select-sync-preset").value = cfg.preset;
    $("input-webdav-url").value = cfg.url;
    $("input-webdav-user").value = cfg.username;
    $("input-webdav-pass").value = cfg.password;
    $("input-webdav-pass").type = "password";
    $("btn-toggle-webdav-pass").textContent = t("showBtn");
    $("opt-webdav-auto").checked = Boolean(cfg.autoSync);
    applySyncPresetLayout(cfg.preset);
    $("sync-remote-pass-wrap").classList.add("hidden");
    $("input-sync-master-pass").value = "";
    updateSyncStatusUI();
  }

  async function saveWebdavFromForm() {
    const preset = $("select-sync-preset").value;
    if (!state.vault.meta) state.vault.meta = {};
    if (preset === "off") {
      state.vault.meta.webdav = { preset: "off", url: "", username: "", password: "", autoSync: false };
    } else {
      state.vault.meta.webdav = {
        preset,
        url: $("input-webdav-url").value.trim(),
        username: preset === "github_gist" ? "" : $("input-webdav-user").value.trim(),
        password: $("input-webdav-pass").value.trim(),
        autoSync: $("opt-webdav-auto").checked
      };
    }
    await saveVault(true);
    showToast(t("toastSyncSaved"));
    if (window.VaultSync?.isSyncConfigured(state.vault.meta.webdav) && state.vault.meta.webdav.autoSync) {
      triggerBackgroundWebdavPull(true);
    }
  }

  async function runWebdavSyncNow() {
    const preset = $("select-sync-preset").value;
    if (preset === "off") return;
    const cfg = {
      preset,
      url: $("input-webdav-url").value.trim(),
      username: preset === "github_gist" ? "" : $("input-webdav-user").value.trim(),
      password: $("input-webdav-pass").value.trim(),
      autoSync: $("opt-webdav-auto").checked
    };
    if (!state.vault.meta) state.vault.meta = {};
    state.vault.meta.webdav = cfg;

    const btn = $("btn-sync-now");
    const line = $("sync-status-line");
    btn.disabled = true;
    line.className = "health-summary";
    line.textContent = t("syncStatusRunning");

    try {
      await saveVault(true, false);
      const remotePass = $("input-sync-master-pass").value;

      // Execute sync in background worker to avoid popup Basic Auth dialogs & window lifecycle issues
      let res = null;
      try {
        res = await ext.runtime.sendMessage({
          type: "RUN_WEBDAV_SYNC_NOW",
          config: cfg,
          masterPassword: remotePass
        });
      } catch (_) {
        res = null;
      }

      if (!res) {
        const direct = await window.VaultSync.webdavSync({
          config: cfg,
          localVault: state.vault,
          localAesKey: state.aesKey,
          localSaltBytes: state.saltBytes,
          localKdfParams: state.kdfParams,
          masterPassword: remotePass
        });
        if (direct?.ok) {
          let bioCleared = false;
          if (direct.saltAdopted && direct.adoptedAesKey && direct.adoptedSaltBytes) {
            state.aesKey = direct.adoptedAesKey;
            state.saltBytes = direct.adoptedSaltBytes;
            if (direct.adoptedKdfParams) state.kdfParams = direct.adoptedKdfParams;
            await saveSession();
            try {
              const bioRes = await ext.storage.local.get("vk_bio");
              if (bioRes?.vk_bio) {
                await ext.storage.local.remove("vk_bio");
                bioCleared = true;
              }
            } catch (_) {}
          }
          state.vault = direct.vault;
          if (!state.vault.meta) state.vault.meta = {};
          state.vault.meta.webdav = { ...cfg, url: direct.updatedUrl || cfg.url };
          await saveVault(true, true);
          state.settings.lastSyncAt = direct.syncedAt;
          state.settings.lastSyncStats = direct.stats;
          await saveSettings();
          res = { ...direct, bioCleared };
        } else {
          res = direct;
        }
      }

      if (res && !res.ok && res.needMasterPassword) {
        $("sync-remote-pass-wrap").classList.remove("hidden");
        $("input-sync-master-pass").focus();
        line.className = "health-summary warn";
        line.textContent = t("syncNeedMasterPass");
        return;
      }

      if (!res || !res.ok) {
        throw new Error(res?.error || "Sync failed");
      }

      if (res.saltAdopted && ext.storage.session) {
        try {
          const sRes = await ext.storage.session.get(SESSION_KEY);
          const sess = sRes[SESSION_KEY];
          if (sess?.keyB64 && sess?.saltB64) {
            state.aesKey = await window.VaultCrypto.importKeyBase64(sess.keyB64);
            state.saltBytes = window.VaultCrypto.base64ToBytes(sess.saltB64);
            if (sess.kdfParams) state.kdfParams = sess.kdfParams;
          }
        } catch (_) {}
      }
      await reloadVaultFromStorage(true);
      if (res.updatedUrl) {
        $("input-webdav-url").value = res.updatedUrl;
      }
      updateGistPairButtonVisibility();
      state.settings.lastSyncAt = res.syncedAt || Date.now();
      state.settings.lastSyncStats = res.stats || { added: 0, updated: 0 };
      $("sync-remote-pass-wrap").classList.add("hidden");
      $("input-sync-master-pass").value = "";
      updateSyncStatusUI();
      if (res.saltAdopted) {
        if (res.bioCleared) await updateSettingsBioUI();
        showToast(t(res.bioCleared ? "toastSaltAlignedBio" : "toastSaltAligned"));
      } else {
        showToast(t("toastSyncSuccess", { added: res.stats?.added || 0, updated: res.stats?.updated || 0 }));
      }
    } catch (err) {
      line.className = "health-summary warn";
      line.textContent = t("toastSyncErr", { msg: err.message });
      showToast(t("toastSyncErr", { msg: err.message }));
    } finally {
      btn.disabled = false;
    }
  }

  // --- P2P / Offline QR Transfer (Send & Receive + Smart File Merge) ---
  function renderCurrentP2pFrame() {
    if (!state.p2pChunks.length) return;
    const total = state.p2pChunks.length;
    const idx = ((state.p2pFrameIdx % total) + total) % total;
    state.p2pFrameIdx = idx;
    const canvas = $("p2p-qr-canvas");
    window.VaultQREncode.renderToCanvas(canvas, state.p2pChunks[idx], 310);
    $("p2p-frame-label").textContent = t("p2pFrameLabel", { cur: idx + 1, total });
  }

  function startP2pSendAnim() {
    stopP2pSendAnim();
    if (state.p2pChunks.length <= 1) return;
    state.p2pPlaying = true;
    $("btn-p2p-play").textContent = t("p2pPauseBtn");
    state.p2pTimer = setInterval(() => {
      state.p2pFrameIdx = (state.p2pFrameIdx + 1) % state.p2pChunks.length;
      renderCurrentP2pFrame();
    }, 450);
  }

  async function openP2pSendView() {
    if (!state.aesKey || !state.saltBytes || !state.vault) {
      showToast(t("toastVaultEmpty"));
      return;
    }
    try {
      await reloadVaultFromStorage(false);
      const pkg = await window.VaultSync.createCompactTransferChunks(
        state.vault,
        state.aesKey,
        state.saltBytes,
        340
      );
      state.p2pChunks = pkg.chunks;
      state.p2pFullText = pkg.fullText;
      state.p2pFrameIdx = 0;

      showView("view-p2p-send");
      renderCurrentP2pFrame();
      if (pkg.total > 1) startP2pSendAnim();
    } catch (err) {
      showToast(t("toastSyncErr", { msg: err?.message || "QR error" }));
    }
  }

  function resetP2pRecvState() {
    state.recvSid = "";
    state.recvTotal = 0;
    state.recvGz = true;
    state.recvMap = new Map();
    state.pendingFileMergeBundle = null;
    $("input-p2p-code").value = "";
    $("input-p2p-master").value = "";
    $("p2p-recv-progress").classList.add("hidden");
  }

  function ingestTransferText(rawText) {
    const tokens = String(rawText || "").match(/VK[12][GR]:[0-9a-f]{4}:\d+\/\d+:[A-Za-z0-9_-]+/g) || [];
    let accepted = 0;
    for (const tok of tokens) {
      const parsed = window.VaultSync.parseTransferChunk(tok);
      if (!parsed) continue;
      if (state.recvSid && state.recvSid !== parsed.sid) {
        state.recvMap.clear();
      }
      state.recvSid = parsed.sid;
      state.recvTotal = parsed.total;
      state.recvGz = parsed.gz;
      state.recvVersion = parsed.version;
      if (!state.recvMap.has(parsed.index)) {
        state.recvMap.set(parsed.index, parsed.data);
        accepted++;
      }
    }

    if (state.recvTotal > 0) {
      const prog = $("p2p-recv-progress");
      prog.classList.remove("hidden");
      prog.className = state.recvMap.size >= state.recvTotal ? "health-summary good" : "health-summary";
      prog.textContent = t("p2pProgress", { got: state.recvMap.size, total: state.recvTotal });
    }
    return accepted;
  }

  async function startP2pCameraScan() {
    if (!navigator.mediaDevices?.getUserMedia || typeof window.jsQR !== "function") {
      showToast(t("toastCameraErr"));
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: "environment" },
        audio: false
      });
      state.cameraStream = stream;
      const vid = $("p2p-camera-video");
      vid.srcObject = stream;
      $("p2p-camera-wrap").classList.remove("hidden");

      const offCanvas = document.createElement("canvas");
      const offCtx = offCanvas.getContext("2d", { willReadFrequently: true });

      state.cameraScanTimer = setInterval(() => {
        if (vid.readyState < 2 || vid.videoWidth === 0) return;
        offCanvas.width = vid.videoWidth;
        offCanvas.height = vid.videoHeight;
        offCtx.drawImage(vid, 0, 0, offCanvas.width, offCanvas.height);
        const imgData = offCtx.getImageData(0, 0, offCanvas.width, offCanvas.height);
        const qr = window.jsQR(imgData.data, offCanvas.width, offCanvas.height, { inversionAttempts: "dontInvert" });
        if (qr?.data) {
          ingestTransferText(qr.data);
          if (state.recvTotal > 0 && state.recvMap.size >= state.recvTotal) {
            stopP2pCamera();
            applyReceivedP2pMerge();
          }
        }
      }, 280);
    } catch (_) {
      showToast(t("toastCameraErr"));
    }
  }

  async function applyIncomingEncryptedBundleMerge(bundle, masterPass) {
    const dec = await window.VaultSync.decryptIncomingTransfer(
      bundle,
      state.aesKey,
      state.saltBytes,
      masterPass
    );
    if (!dec.ok && dec.needMasterPassword) {
      showToast(t("syncNeedMasterPass"));
      $("input-p2p-master")?.focus();
      return false;
    }
    const merged = window.VaultSync.mergeVaults(state.vault, dec.vault);
    state.vault = merged.vault;
    await saveVault(false, true);
    showToast(t("toastMergeDone", { added: merged.stats.added, updated: merged.stats.updated }));
    showView("view-main");
    renderItems();
    return true;
  }

  async function applyReceivedP2pMerge() {
    if (state.pendingFileMergeBundle) {
      try {
        const ok = await applyIncomingEncryptedBundleMerge(state.pendingFileMergeBundle, $("input-p2p-master").value);
        if (ok) resetP2pRecvState();
      } catch (err) {
        showToast(t("toastImportErr", { msg: err.message }));
      }
      return;
    }

    const pasted = $("input-p2p-code").value.trim();
    if (pasted) ingestTransferText(pasted);

    if (!state.recvTotal || state.recvMap.size < state.recvTotal) {
      showToast(t("toastInvalidTransfer"));
      return;
    }

    try {
      const bundle = await window.VaultSync.reassembleTransfer(state.recvMap, state.recvTotal, state.recvGz, state.recvVersion);
      const ok = await applyIncomingEncryptedBundleMerge(bundle, $("input-p2p-master").value);
      if (ok) resetP2pRecvState();
    } catch (err) {
      showToast(err.message || t("toastInvalidTransfer"));
    }
  }

  async function handleSmartMergeFile(file) {
    if (!file) return;
    try {
      const bundle = JSON.parse(await file.text());
      if (!window.VaultCrypto.isValidBundle(bundle)) {
        showToast(t("toastNotBackup"));
        return;
      }
      const dec = await window.VaultSync.decryptIncomingBundle(bundle, state.aesKey, state.saltBytes, "", state.kdfParams);
      if (!dec.ok && dec.needMasterPassword) {
        resetP2pRecvState();
        state.pendingFileMergeBundle = bundle;
        $("btn-p2p-scan-tab").classList.add("hidden");
        const prog = $("p2p-recv-progress");
        prog.className = "health-summary warn";
        prog.textContent = `${file.name} — ${t("syncNeedMasterPass")}`;
        prog.classList.remove("hidden");
        showView("view-p2p-recv");
        $("input-p2p-master").focus();
        return;
      }
      const merged = window.VaultSync.mergeVaults(state.vault, dec.vault);
      state.vault = merged.vault;
      await saveVault(false, true);
      showToast(t("toastMergeDone", { added: merged.stats.added, updated: merged.stats.updated }));
      showView("view-main");
      renderItems();
    } catch (err) {
      showToast(t("toastImportErr", { msg: err.message }));
    }
  }

  // --- Навигация с клавиатуры внутри popup (↑ / ↓ / Enter / Esc) ---
  function getShortcutTargetItem() {
    if (state.currentView === "view-detail") {
      return activeItems().find((i) => i.id === state.selectedItemId) || null;
    }
    if (state.currentView === "view-main") {
      const items = getFilteredItems();
      if (items.length === 0) return null;
      return items.find((i) => i.id === state.selectedItemId) || items[0];
    }
    return null;
  }

  function highlightCardById(itemId) {
    document.querySelectorAll("#items-list .item-card").forEach((el) => {
      const isSel = el.dataset.itemId === itemId;
      el.classList.toggle("kbd-focus", isSel);
      if (isSplitLayout()) el.classList.toggle("selected", isSel);
      if (isSel) el.scrollIntoView({ block: "nearest" });
    });
  }

  function handleGlobalKeydown(e) {
    if (e.key === "Escape") {
      if (state.currentView === "view-main" && $("search-input").value) {
        $("search-input").value = "";
        state.search = "";
        renderItems();
        return;
      }
      if (state.currentView === "view-detail" || state.currentView === "view-settings" || state.currentView === "view-editor") {
        showView("view-main");
        renderItems();
        return;
      }
      if (state.currentView === "view-trash" || state.currentView === "view-p2p-send" || state.currentView === "view-p2p-recv") {
        openSettingsView();
        return;
      }
    }

    if (!state.aesKey) return;
    if (state.currentView !== "view-main" && state.currentView !== "view-detail") return;

    const tag = e.target?.tagName;
    if (tag === "TEXTAREA" || tag === "SELECT") return;
    const isTypingInput = tag === "INPUT";
    const mod = e.ctrlKey || e.metaKey;

    // 1. Focus Search: Ctrl+K, Ctrl+F, or "/" (when not typing in an input)
    if (
      (mod && !e.altKey && !e.shiftKey && (e.code === "KeyK" || e.code === "KeyF")) ||
      (!mod && !e.altKey && !e.shiftKey && !isTypingInput && (e.code === "Slash" || e.key === "/"))
    ) {
      e.preventDefault();
      if (state.currentView !== "view-main") {
        showView("view-main");
        renderItems();
      }
      const searchEl = $("search-input");
      if (searchEl) {
        searchEl.focus();
        searchEl.select();
      }
      return;
    }

    // 2. New Entry: Alt+N
    if (e.altKey && !mod && !e.shiftKey && e.code === "KeyN") {
      e.preventDefault();
      openEditor(null);
      return;
    }

    // 3. Copy Login: Alt+1 or Ctrl+Shift+U (layout-independent via e.code)
    if (
      (e.altKey && !mod && !e.shiftKey && e.code === "Digit1") ||
      (mod && e.shiftKey && !e.altKey && e.code === "KeyU")
    ) {
      const target = getShortcutTargetItem();
      if (target && target.type === "card" && target.card?.number) {
        e.preventDefault();
        state.selectedItemId = target.id;
        if (state.currentView === "view-main") highlightCardById(target.id);
        copySensitiveText(window.VaultCrypto.cleanCardNumber(target.card.number), t("toastCardNumCopied")).then(() => markItemUsed(target));
        return;
      }
      if (target && target.type === "identity" && target.identity?.fullName) {
        e.preventDefault();
        state.selectedItemId = target.id;
        if (state.currentView === "view-main") highlightCardById(target.id);
        navigator.clipboard.writeText(target.identity.fullName).then(() => {
          showToast(t("toastIdFieldCopied", { label: t("idFullNameLabel") }));
          markItemUsed(target);
        });
        return;
      }
      if (target && target.type !== "note" && target.type !== "card" && target.type !== "identity" && target.username) {
        e.preventDefault();
        state.selectedItemId = target.id;
        if (state.currentView === "view-main") highlightCardById(target.id);
        copySensitiveText(target.username, t("toastLoginCopied")).then(() => markItemUsed(target));
      }
      return;
    }

    // 4. Copy Password (or Note): Alt+2 or Ctrl+Shift+C
    if (
      (e.altKey && !mod && !e.shiftKey && e.code === "Digit2") ||
      (mod && e.shiftKey && !e.altKey && e.code === "KeyC")
    ) {
      const target = getShortcutTargetItem();
      if (target) {
        if (target.type === "card" && target.card?.cvv) {
          e.preventDefault();
          state.selectedItemId = target.id;
          if (state.currentView === "view-main") highlightCardById(target.id);
          copySensitiveText(target.card.cvv, t("toastCardCvvCopied")).then(() => markItemUsed(target));
        } else if (target.type === "identity" && (target.identity?.email || target.identity?.phone)) {
          e.preventDefault();
          state.selectedItemId = target.id;
          if (state.currentView === "view-main") highlightCardById(target.id);
          const v = target.identity.email || target.identity.phone;
          const lbl = target.identity.email ? t("idEmailLabel") : t("idPhoneLabel");
          navigator.clipboard.writeText(v).then(() => {
            showToast(t("toastIdFieldCopied", { label: lbl }));
            markItemUsed(target);
          });
        } else if (target.type === "note" && target.notes) {
          e.preventDefault();
          state.selectedItemId = target.id;
          if (state.currentView === "view-main") highlightCardById(target.id);
          copySensitiveText(target.notes, t("toastNoteCopied")).then(() => markItemUsed(target));
        } else if (target.type !== "note" && target.password) {
          e.preventDefault();
          state.selectedItemId = target.id;
          if (state.currentView === "view-main") highlightCardById(target.id);
          copySensitiveText(target.password, t("toastPassCopied")).then(() => markItemUsed(target));
        }
      }
      return;
    }

    // 5. Copy 2FA (TOTP): Alt+3 or Ctrl+Shift+O (respects 2FA Privacy Mode!)
    if (
      (e.altKey && !mod && !e.shiftKey && e.code === "Digit3") ||
      (mod && e.shiftKey && !e.altKey && e.code === "KeyO")
    ) {
      const target = getShortcutTargetItem();
      if (target && target.type !== "note" && target.totp) {
        e.preventDefault();
        state.selectedItemId = target.id;
        if (state.currentView === "view-main") highlightCardById(target.id);
        const masked = isTotpMasked(target.id);
        window.VaultTotp.generateTotp(target.totp)
          .then((res) => {
            const msg = masked ? t("toastTotpCopiedHidden") : t("toastTotpCopied", { code: res.formatted });
            return copySensitiveText(res.code, msg);
          })
          .then(() => markItemUsed(target))
          .catch(() => {});
      }
      return;
    }

    if (state.currentView !== "view-main") return;

    // 6. Navigate list: ArrowDown / ArrowUp
    if (e.key === "ArrowDown" || e.key === "ArrowUp") {
      const items = getFilteredItems();
      if (items.length === 0) return;
      e.preventDefault();
      const curIdx = items.findIndex((i) => i.id === state.selectedItemId);
      let nextIdx;
      if (e.key === "ArrowDown") {
        nextIdx = curIdx < 0 ? 0 : Math.min(items.length - 1, curIdx + 1);
      } else {
        nextIdx = curIdx <= 0 ? 0 : curIdx - 1;
      }
      const nextItem = items[nextIdx];
      state.selectedItemId = nextItem.id;
      highlightCardById(nextItem.id);

      if (isSplitLayout()) {
        renderDetailInto($("split-detail-body"), nextItem, true);
        updateAllTotpNodes();
      }
      return;
    }

    // 7. Enter: Open or autofill selected item
    if (e.key === "Enter" && (document.activeElement === $("search-input") || tag !== "BUTTON")) {
      const items = getFilteredItems();
      if (items.length === 0) return;
      e.preventDefault();
      const target = items.find((i) => i.id === state.selectedItemId) || items[0];
      if (!state.isTabMode && target.type !== "note" && itemMatchesCurrentSite(target)) {
        autofillOnCurrentTab(target);
      } else {
        openDetailView(target);
      }
    }
  }

  function bindEvents() {
    if (lightMedia?.addEventListener) {
      lightMedia.addEventListener("change", () => {
        if (state.settings.theme === "auto") applyTheme("auto");
      });
    }

    if (ext.storage?.onChanged) {
      ext.storage.onChanged.addListener((changes, areaName) => {
        if (areaName !== "local") return;
        if (changes[STORAGE_SETTINGS]?.newValue) {
          const ns = changes[STORAGE_SETTINGS].newValue;
          state.settings.lastSyncAt = ns.lastSyncAt || state.settings.lastSyncAt;
          state.settings.lastSyncStats = ns.lastSyncStats || state.settings.lastSyncStats;
          if (state.currentView === "view-settings") updateSyncStatusUI();
        }
        if (changes[STORAGE_VAULT] && !state.isWritingVault) {
          reloadVaultFromStorage(true);
        }
      });
    }

    document.addEventListener("visibilitychange", () => {
      if (document.visibilityState === "visible" && state.aesKey) {
        triggerBackgroundWebdavPull(false);
      }
    });

    window.addEventListener("focus", () => {
      if (state.aesKey) {
        triggerBackgroundWebdavPull(false);
      }
    });

    window.addEventListener("resize", () => {
      const nextSplit = isSplitLayout();
      if (nextSplit !== document.body.classList.contains("is-split")) {
        applyLayoutMode();
        if (state.currentView === "view-main") {
          renderItems();
        }
      }
    });

    document.addEventListener("paste", async (e) => {
      if (state.currentView !== "view-editor" && state.currentView !== "view-settings") return;
      const items = e.clipboardData?.items;
      if (!items) return;

      for (const item of items) {
        if (item.type.startsWith("image/")) {
          e.preventDefault();
          const blob = item.getAsFile();
          if (!blob) return;
          try {
            const qrText = await window.VaultQR.decodeBlob(blob);
            await applyScannedQrText(qrText, state.currentView === "view-editor" ? "editor" : "settings");
          } catch (err) {
            showToast(err.message);
          }
          return;
        }
      }
    });

    $("form-setup").addEventListener("submit", async (e) => {
      e.preventDefault();
      const pass = $("setup-pass").value;
      const confirmPass = $("setup-pass-confirm").value;
      if (pass.length < 8) {
        showToast(t("toastMin8Chars"));
        return;
      }
      if (pass !== confirmPass) {
        showToast(t("toastPassMismatch"));
        return;
      }

      const saltBytes = window.VaultCrypto.randomBytes(window.VaultCrypto.SALT_LENGTH);
      const kdfParams = window.VaultCrypto.ARGON2ID_DEFAULTS;
      const aesKey = await window.VaultCrypto.deriveKey(pass, saltBytes, kdfParams);
      state.saltBytes = saltBytes;
      state.kdfParams = kdfParams;
      state.aesKey = aesKey;
      state.vault = { items: [] };
      state.lastVaultBundleHash = "";

      await saveVault(true, true);
      await saveSession();
      showView("view-main");
      renderItems();
      showToast(t("toastVaultCreated"));
    });

    // Generic Show/Hide toggle for all master password fields
    document.querySelectorAll("[data-toggle-pass]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const inp = $(btn.dataset.togglePass);
        if (!inp) return;
        const show = inp.type === "password";
        inp.type = show ? "text" : "password";
        btn.textContent = show ? t("hideBtn") : t("showBtn");
        inp.focus();
      });
    });

    // Quick Sign-In via GitHub Gist on Setup screen (inherits exact cloud salt -> zero ping-pong!)
    $("btn-setup-gist-open").addEventListener("click", () => {
      $("form-setup").classList.add("hidden");
      $("setup-alt-actions").classList.add("hidden");
      $("form-setup-gist").classList.remove("hidden");
      $("setup-gist-status").classList.add("hidden");
      $("setup-gist-token").focus();
    });

    $("btn-setup-gist-cancel").addEventListener("click", () => {
      $("form-setup-gist").classList.add("hidden");
      $("form-setup").classList.remove("hidden");
      $("setup-alt-actions").classList.remove("hidden");
    });

    $("setup-gist-token").addEventListener("input", () => {
      const parsed = window.VaultSync.parseGithubPairCode($("setup-gist-token").value);
      if (parsed) {
        $("setup-gist-token").value = parsed.token;
        if (parsed.gistId) $("setup-gist-id").value = parsed.gistId;
        showToast(t("toastPairCodeApplied"));
        $("setup-gist-pass").focus();
      }
    });

    $("form-setup-gist").addEventListener("submit", async (e) => {
      e.preventDefault();
      let rawToken = $("setup-gist-token").value.trim();
      let rawId = $("setup-gist-id").value.trim();
      const parsed = window.VaultSync.parseGithubPairCode(rawToken);
      if (parsed) {
        rawToken = parsed.token;
        if (!rawId && parsed.gistId) rawId = parsed.gistId;
      }
      const pass = $("setup-gist-pass").value;
      const btn = $("btn-setup-gist-submit");
      const stEl = $("setup-gist-status");
      btn.disabled = true;
      stEl.className = "health-summary";
      stEl.textContent = t("setupGistLoading");
      stEl.classList.remove("hidden");

      try {
        const res = await window.VaultSync.fetchGistVaultForSetup({
          token: rawToken,
          gistId: rawId,
          masterPassword: pass
        });
        state.aesKey = res.aesKey;
        state.saltBytes = res.saltBytes;
        state.kdfParams = res.kdfParams;
        state.vault = res.vault;
        state.lastVaultBundleHash = "";
        await saveVault(true, true);
        await saveSession();
        state.settings.lastSyncAt = res.syncedAt;
        state.settings.lastSyncStats = { added: res.vault.items.length, updated: 0 };
        await saveSettings();
        $("setup-gist-pass").value = "";
        $("form-setup-gist").classList.add("hidden");
        $("form-setup").classList.remove("hidden");
        $("setup-alt-actions").classList.remove("hidden");
        showView("view-main");
        renderItems();
        showToast(t("toastVaultOpened"));
      } catch (err) {
        stEl.className = "health-summary warn";
        stEl.textContent = err?.message || "Sync error";
      } finally {
        btn.disabled = false;
      }
    });

    $("btn-setup-restore").addEventListener("click", () => {
      if (!state.isTabMode) {
        ext.tabs.create({ url: ext.runtime.getURL("popup.html?tab=1") });
        window.close();
        return;
      }
      $("input-setup-restore").click();
    });

    $("input-setup-restore").addEventListener("change", async (e) => {
      const file = e.target.files?.[0];
      e.target.value = "";
      if (!file) return;
      try {
        const bundle = JSON.parse(await file.text());
        await restoreEncryptedBundle(bundle);
      } catch (_) {
        showToast(t("toastNotBackup"));
      }
    });

    $("form-unlock").addEventListener("submit", async (e) => {
      e.preventDefault();
      if (Date.now() < state.unlockBlockedUntil) {
        startUnlockCooldown();
        return;
      }
      const pass = $("unlock-pass").value;
      const res = await ext.storage.local.get(STORAGE_VAULT);
      const bundle = res[STORAGE_VAULT];
      if (!bundle) {
        showView("view-setup");
        return;
      }

      const unlockBtn = $("btn-unlock-submit");
      if (unlockBtn) unlockBtn.disabled = true;
      try {
        const { vault, aesKey, saltBytes, kdfParams, headerHealed } =
          await window.VaultCrypto.decryptBundleWithPassword(bundle, pass);

        state.saltBytes = saltBytes;
        state.kdfParams = kdfParams;
        state.aesKey = aesKey;
        state.vault = Array.isArray(vault.items) ? vault : { items: [] };
        state.lastVaultBundleHash = bundleSignature(bundle);
        if (headerHealed || purgeExpiredTrash()) {
          await saveVault(false, true);
        }
        await saveSession();
        await syncPasskeyHints();
        await loadGenHistory();
        triggerBackgroundWebdavPull(true);

        state.failedUnlockCount = 0;
        state.unlockBlockedUntil = 0;
        $("unlock-pass").value = "";
        if (state.bioAction === "unlock") {
          showToast(t("toastVaultOpened"));
          setTimeout(() => window.close(), 400);
          return;
        }
        const editParam = urlParams.get("edit");
        if (urlParams.get("view") === "settings" || state.bioAction === "register") {
          await openSettingsView(urlParams.get("stab") || null);
        } else if (editParam) {
          const found = activeItems().find((i) => i.id === editParam);
          if (found) {
            openEditor(found);
          } else {
            showView("view-main");
            renderItems();
          }
        } else if (urlParams.get("new") === "1") {
          openEditor(null);
        } else {
          showView("view-main");
          renderItems();
        }
      } catch (_) {
        state.failedUnlockCount++;
        if (state.failedUnlockCount >= 3) {
          const delays = [2, 5, 15, 30];
          const sec = delays[Math.min(delays.length - 1, state.failedUnlockCount - 3)];
          state.unlockBlockedUntil = Date.now() + sec * 1000;
          startUnlockCooldown();
        }
        showToast(t("toastWrongPass"));
      } finally {
        if (unlockBtn) unlockBtn.disabled = false;
      }
    });

    $("btn-unlock-bio").addEventListener("click", async () => {
      if (state.isFirefox && !state.isTabMode) {
        await openBioPopupWindow("unlock");
        return;
      }

      const res = await ext.storage.local.get(STORAGE_VAULT);
      const bundle = res[STORAGE_VAULT];
      if (!bundle) {
        showView("view-setup");
        return;
      }

      const btn = $("btn-unlock-bio");
      btn.disabled = true;
      try {
        const { aesKey, saltBytes } = await window.VaultBiometric.unlock();
        const vault = await window.VaultCrypto.decryptVault(bundle, aesKey);

        state.aesKey = aesKey;
        state.saltBytes = saltBytes;
        state.kdfParams = window.VaultCrypto.kdfParamsFromBundle(bundle);
        state.vault = Array.isArray(vault.items) ? vault : { items: [] };
        state.lastVaultBundleHash = bundleSignature(bundle);
        if (purgeExpiredTrash()) {
          await saveVault();
        }
        await saveSession();
        await syncPasskeyHints();
        await loadGenHistory();
        triggerBackgroundWebdavPull(true);

        if (state.bioAction === "unlock") {
          showToast(t("toastVaultOpened"));
          setTimeout(() => window.close(), 450);
          return;
        }

        showView("view-main");
        renderItems();
        showToast(t("toastBioOpened"));
      } catch (err) {
        showToast(err.message);
      } finally {
        btn.disabled = false;
      }
    });

    $("btn-bio-enable").addEventListener("click", async () => {
      if (state.isFirefox && !state.isTabMode) {
        await openBioPopupWindow("register");
        return;
      }
      if (!state.aesKey || !state.saltBytes) {
        showToast(t("toastWrongPass"));
        return;
      }

      const btn = $("btn-bio-enable");
      btn.disabled = true;
      try {
        await window.VaultBiometric.register(state.aesKey, state.saltBytes);
        await updateSettingsBioUI();
        showToast(t("toastBioLinked"));
        if (state.bioAction === "register") {
          setTimeout(() => window.close(), 700);
        }
      } catch (err) {
        btn.disabled = false;
        showToast(err.message);
      }
    });

    $("btn-bio-disable").addEventListener("click", async () => {
      await window.VaultBiometric.disable();
      await updateSettingsBioUI();
      showToast(t("toastBioDisabled"));
    });

    $("btn-open-tab").addEventListener("click", () => {
      ext.tabs.create({ url: ext.runtime.getURL("popup.html?tab=1") });
      window.close();
    });

    $("btn-health").addEventListener("click", () => openSettingsView("security", true));
    $("btn-settings").addEventListener("click", () => openSettingsView());
    $("btn-sort-order").addEventListener("click", async () => {
      const cur = getSortOrder();
      const next = cur === "recent" ? "name" : cur === "name" ? "updated" : "recent";
      state.settings.sortOrder = next;
      updateSortButtonUI();
      renderItems();
      await saveSettings();
    });

    $("btn-open-settings-tab").addEventListener("click", () => {
      ext.tabs.create({ url: ext.runtime.getURL("popup.html?tab=1&view=settings") });
      window.close();
    });

    $("btn-lock").addEventListener("click", async () => {
      await clearSession();
      await updateUnlockBioUI();
      showView("view-unlock");
      $("unlock-pass").focus();
      showToast(t("toastLocked"));
    });

    $("btn-add").addEventListener("click", () => openEditor(null));

    $("search-input").addEventListener("input", (e) => {
      state.search = e.target.value;
      renderItems();
    });

    $("item-tags").addEventListener("input", () => {
      renderEditorTagPresets();
    });

    document.querySelectorAll(".tab").forEach((tab) => {
      tab.addEventListener("click", () => {
        document.querySelectorAll(".tab").forEach((tEl) => tEl.classList.remove("active"));
        tab.classList.add("active");
        tab.scrollIntoView({ behavior: "smooth", block: "nearest", inline: "nearest" });
        state.filter = tab.dataset.filter;
        renderItems();
      });
    });

    // Horizontal mouse-wheel scrolling for desktop tab bar, favorites strip & tag bar
    document.querySelectorAll(".tabs, #favorites-strip, #tag-filter-bar").forEach((bar) => {
      bar.addEventListener(
        "wheel",
        (e) => {
          if (bar.scrollWidth <= bar.clientWidth) return;
          if (Math.abs(e.deltaY) > Math.abs(e.deltaX)) {
            e.preventDefault();
            bar.scrollLeft += e.deltaY;
          }
        },
        { passive: false }
      );
    });

    // --- Экран просмотра (Quick View) ---
    $("btn-detail-back").addEventListener("click", () => {
      showView("view-main");
      renderItems();
    });

    $("btn-detail-fav").addEventListener("click", async () => {
      const item = activeItems().find((i) => i.id === state.selectedItemId);
      if (!item) return;
      item.favorite = !item.favorite;
      item.updatedAt = Date.now();
      await saveVault();
      $("btn-detail-fav").classList.toggle("is-fav", Boolean(item.favorite));
      showToast(item.favorite ? t("toastFavAdded") : t("toastFavRemoved"));
    });

    $("btn-detail-dup").addEventListener("click", () => {
      const item = activeItems().find((i) => i.id === state.selectedItemId);
      if (item) duplicateItem(item);
    });

    $("btn-detail-edit").addEventListener("click", () => {
      const item = activeItems().find((i) => i.id === state.selectedItemId);
      if (item) openEditor(item);
    });

    // --- Вкладки Настроек ---
    document.querySelectorAll("[data-stab]").forEach((btn) => {
      btn.addEventListener("click", () => applySettingsTab(btn.dataset.stab));
    });

    $("opt-wide-layout").addEventListener("change", async (e) => {
      state.settings.widePopup = Boolean(e.target.checked);
      applyLayoutMode();
      await saveSettings();
      showToast(t("toastSettingSaved"));
    });

    $("opt-show-favicons").addEventListener("change", async (e) => {
      state.settings.showFavicons = Boolean(e.target.checked);
      await saveSettings();
      showToast(t("toastSettingSaved"));
    });

    $("opt-hide-totp").addEventListener("change", async (e) => {
      state.settings.hideTotpCodes = Boolean(e.target.checked);
      state.revealedTotpUntil.clear();
      await saveSettings();
      await updateAllTotpNodes();
      showToast(t("toastSettingSaved"));
    });

    $("opt-compact-cards").addEventListener("change", async (e) => {
      state.settings.compactCards = Boolean(e.target.checked);
      applyLayoutMode();
      await saveSettings();
      showToast(t("toastSettingSaved"));
    });

    $("opt-favorites-strip").addEventListener("change", async (e) => {
      state.settings.showFavoritesStrip = Boolean(e.target.checked);
      renderFavoritesStrip();
      await saveSettings();
      showToast(t("toastSettingSaved"));
    });

    // --- Редактор ---
    $("btn-editor-back").addEventListener("click", () => {
      const curItem = state.selectedItemId ? activeItems().find((i) => i.id === state.selectedItemId) : null;
      if (!isSplitLayout() && curItem && $("item-id").value === curItem.id) {
        openDetailView(curItem);
      } else {
        showView("view-main");
        renderItems();
      }
    });

    $("btn-editor-fav").addEventListener("click", () => {
      state.editingFavorite = !state.editingFavorite;
      $("btn-editor-fav").classList.toggle("is-fav", state.editingFavorite);
    });

    document.querySelectorAll("[data-item-type]").forEach((btn) => {
      btn.addEventListener("click", () => setEditorType(btn.dataset.itemType));
    });

    $("btn-use-current-url").addEventListener("click", () => {
      const origin = currentSiteOrigin();
      if (!origin || !state.currentHost) {
        showToast(t("toastOpenOnSite"));
        return;
      }
      const existing = splitUrls($("item-url").value);
      if (!existing.some((u) => extractHost(u) === state.currentHost)) {
        existing.push(origin);
        $("item-url").value = existing.join("\n");
        showToast(t("toastDomainAdded", { host: state.currentHost }));
      } else {
        showToast(t("toastDomainExists"));
      }
      if (!$("item-name").value.trim()) {
        $("item-name").value = state.currentHost || state.currentTab.title || "";
      }
    });

    $("btn-toggle-pass").addEventListener("click", () => {
      const input = $("item-password");
      const hidden = input.type === "password";
      input.type = hidden ? "text" : "password";
      $("btn-toggle-pass").textContent = hidden ? t("hideBtn") : t("showBtn");
    });

    $("item-password").addEventListener("input", (e) => {
      updatePasswordStrengthUI(e.target.value);
    });

    $("btn-gen-pass").addEventListener("click", runGeneratorWithCurrentOpts);

    $("btn-gen-opts").addEventListener("click", () => {
      $("gen-panel").classList.toggle("hidden");
      renderGenHistory();
    });

    document.querySelectorAll("[data-gen-mode]").forEach((btn) => {
      btn.addEventListener("click", () => {
        state.genMode = btn.dataset.genMode;
        document.querySelectorAll("[data-gen-mode]").forEach((b) => {
          b.classList.toggle("active", b.dataset.genMode === state.genMode);
        });
        $("gen-opts-password").classList.toggle("hidden", state.genMode !== "password");
        $("gen-opts-passphrase").classList.toggle("hidden", state.genMode !== "passphrase");
      });
    });

    $("gen-length").addEventListener("input", (e) => {
      $("gen-length-val").textContent = e.target.value;
    });

    $("gen-words").addEventListener("input", (e) => {
      $("gen-words-val").textContent = e.target.value;
    });

    $("btn-scan-tab-editor").addEventListener("click", async () => {
      try {
        const qrText = await scanQrFromCurrentTab();
        await applyScannedQrText(qrText, "editor");
      } catch (err) {
        showToast(err.message);
      }
    });

    $("btn-scan-img-editor").addEventListener("click", () => {
      if (!state.isTabMode) {
        const editId = $("item-id")?.value || "";
        const targetUrl = editId
          ? ext.runtime.getURL(`popup.html?tab=1&edit=${encodeURIComponent(editId)}`)
          : ext.runtime.getURL("popup.html?tab=1&new=1");
        ext.tabs.create({ url: targetUrl });
        window.close();
        return;
      }
      $("input-scan-img-editor").click();
    });
    $("input-scan-img-editor").addEventListener("change", async (e) => {
      const file = e.target.files?.[0];
      e.target.value = "";
      if (!file) return;
      try {
        const qrText = await window.VaultQR.decodeBlob(file);
        await applyScannedQrText(qrText, "editor");
      } catch (err) {
        showToast(err.message);
      }
    });

    $("item-totp").addEventListener("input", updateTotpPreview);

    $("item-otp-type").addEventListener("change", () => {
      const isHotp = $("item-otp-type").value === "hotp";
      $("otp-counter-wrap").classList.toggle("hidden", !isHotp);
      updateTotpPreview();
    });

    $("item-hotp-counter").addEventListener("input", updateTotpPreview);

    $("item-totp").addEventListener("change", () => {
      const parsed = window.VaultTotp.parseOtpInput($("item-totp").value.trim());
      if (parsed && $("item-totp").value.trim().toLowerCase().startsWith("otpauth://")) {
        $("item-otp-type").value = parsed.type === "hotp" ? "hotp" : "totp";
        $("item-hotp-counter").value = String(Number(parsed.counter) || 0);
        $("otp-counter-wrap").classList.toggle("hidden", parsed.type !== "hotp");
      }
    });

    $("item-card-number").addEventListener("input", (e) => {
      const formatted = window.VaultCrypto.formatCardNumber(e.target.value);
      if (e.target.value !== formatted) e.target.value = formatted;
      updateCardBrandBadgeUI();
    });

    $("form-item").addEventListener("submit", async (e) => {
      e.preventDefault();
      const id = $("item-id").value;
      const isNote = state.editingType === "note";
      const isCard = state.editingType === "card";
      const isIdentity = state.editingType === "identity";
      const isLogin = !isNote && !isCard && !isIdentity;
      let totp = null;
      let card = null;
      let identity = null;

      if (isLogin) {
        const totpRaw = $("item-totp").value.trim();
        if (totpRaw) {
          const parsed = window.VaultTotp.parseOtpInput(totpRaw);
          if (!parsed) {
            showToast(t("toastInvalidTotp"));
            return;
          }
          const selType = $("item-otp-type").value === "hotp" ? "hotp" : "totp";
          const finalType = totpRaw.toLowerCase().startsWith("otpauth://") ? parsed.type : selType;
          const cntInput = Math.max(0, parseInt($("item-hotp-counter").value || "0", 10) || 0);
          totp = {
            type: finalType,
            secret: parsed.secret,
            digits: parsed.digits,
            period: parsed.period,
            counter: finalType === "hotp" ? cntInput : 0,
            algorithm: parsed.algorithm
          };
        }
      } else if (isCard) {
        const cleanNum = window.VaultCrypto.cleanCardNumber($("item-card-number").value);
        const expM = $("item-card-exp-month").value.replace(/\D/g, "").slice(0, 2);
        const expY = $("item-card-exp-year").value.replace(/\D/g, "").slice(-2);
        card = {
          number: cleanNum,
          holder: $("item-card-holder").value.trim(),
          expMonth: expM ? expM.padStart(2, "0") : "",
          expYear: expY,
          cvv: $("item-card-cvv").value.replace(/\D/g, "").slice(0, 4),
          pin: $("item-card-pin").value.replace(/\D/g, "").slice(0, 8),
          brand: window.VaultCrypto.detectCardBrand(cleanNum)
        };
      } else if (isIdentity) {
        identity = {
          fullName: $("item-id-fullname").value.trim(),
          email: $("item-id-email").value.trim(),
          phone: $("item-id-phone").value.trim(),
          company: $("item-id-company").value.trim(),
          address: $("item-id-address").value.trim(),
          city: $("item-id-city").value.trim(),
          postalCode: $("item-id-postal").value.trim(),
          country: $("item-id-country").value.trim(),
          idNumber: $("item-id-number").value.trim()
        };
      }

      const cleanedUrls = !isLogin ? "" : splitUrls($("item-url").value).join("\n");

      const prevItem = id ? state.vault.items.find((i) => i.id === id) : null;
      const newPassword = !isLogin ? "" : $("item-password").value;
      const passHistory = !isLogin ? [] : [...state.editingPasswordHistory];
      if (isLogin && prevItem?.password && prevItem.password !== newPassword) {
        state.breachedItemIds.delete(id);
        if (passHistory[0]?.value !== prevItem.password) {
          passHistory.unshift({ value: prevItem.password, changedAt: Date.now() });
          if (passHistory.length > 5) passHistory.length = 5;
        }
      }

      const cleanedCustomFields = state.editingCustomFields
        .map((f) => ({
          name: String(f.name || "").trim(),
          value: String(f.value || "").trim(),
          hidden: Boolean(f.hidden)
        }))
        .filter((f) => f.name || f.value);

      const payload = {
        id: id || crypto.randomUUID(),
        type: state.editingType,
        name: $("item-name").value.trim(),
        url: cleanedUrls,
        urlMatchMode: !isLogin ? "base" : ($("item-url-match").value || "base"),
        ssoProvider: !isLogin ? "" : ($("item-sso-provider").value || ""),
        username: !isLogin ? "" : $("item-username").value.trim(),
        password: newPassword,
        hibpBreached: isLogin && prevItem && prevItem.password === newPassword ? Boolean(prevItem.hibpBreached) : false,
        passwordHistory: passHistory,
        customFields: cleanedCustomFields,
        totp,
        card,
        identity,
        attachments: state.editingAttachments.map((a) => ({ ...a })),
        passkeys: !isLogin ? [] : [...state.editingPasskeys],
        tags: normalizeTags($("item-tags").value),
        favorite: Boolean(state.editingFavorite),
        notes: $("item-notes").value.trim(),
        lastUsedAt: prevItem?.lastUsedAt || 0,
        updatedAt: Date.now()
      };

      if (id) {
        const idx = state.vault.items.findIndex((i) => i.id === id);
        if (idx >= 0) state.vault.items[idx] = payload;
      } else {
        state.vault.items.push(payload);
      }

      state.selectedItemId = payload.id;
      await saveVault();
      state.removedPasskeyIds = new Set();
      showView("view-main");
      renderItems();
      showToast(t("toastSaved"));
    });

    // Удаление переносит запись в корзину на 30 дней
    $("btn-delete-item").addEventListener("click", async () => {
      const id = $("item-id").value;
      if (!id) return;
      const item = state.vault.items.find((i) => i.id === id);
      if (!item) return;
      item.deletedAt = Date.now();
      item.updatedAt = Date.now();
      await saveVault();
      showView("view-main");
      renderItems();
      showToast(t("toastMovedToTrash"));
    });

    // --- Настройки ---
    $("btn-settings-back").addEventListener("click", () => {
      showView("view-main");
      renderItems();
    });

    $("select-theme").addEventListener("change", async (e) => {
      state.settings.theme = e.target.value;
      applyTheme(state.settings.theme);
      await saveSettings();
      showToast(t("toastSettingSaved"));
    });

    $("select-language").addEventListener("change", async (e) => {
      state.settings.language = e.target.value;
      await saveSettings();
      await applyLanguage(state.settings.language);
      await updateSettingsBioUI();
      renderPasswordHealth();
      updateTrashButton();
      try { await ext.runtime.sendMessage({ type: "REFRESH_CONTEXT_MENUS" }); } catch (_) {}
      showToast(t("toastSettingSaved"));
    });

    $("btn-toggle-pass-history").addEventListener("click", () => {
      $("editor-pass-history-list").classList.toggle("hidden");
    });

    $("btn-add-custom-field").addEventListener("click", () => {
      state.editingCustomFields.push({ name: "", value: "", hidden: false });
      renderEditorCustomFields();
    });

    $("btn-add-attachment").addEventListener("click", () => {
      if (!state.isTabMode) {
        const editId = $("item-id")?.value || "";
        const targetUrl = editId
          ? ext.runtime.getURL(`popup.html?tab=1&edit=${encodeURIComponent(editId)}`)
          : ext.runtime.getURL("popup.html?tab=1&new=1");
        ext.tabs.create({ url: targetUrl });
        window.close();
        return;
      }
      $("input-attach-file").click();
    });

    $("input-attach-file").addEventListener("change", async (e) => {
      const file = e.target.files?.[0];
      e.target.value = "";
      if (file) await handleAddAttachmentFile(file);
    });

    $("btn-gen-alias").addEventListener("click", generateEmailAlias);

    $("btn-hibp-check").addEventListener("click", runHibpBreachCheck);

    $("select-alias-provider").addEventListener("change", async (e) => {
      const prov = e.target.value;
      $("alias-key-wrap").classList.toggle("hidden", prov === "off");
      if (prov === "off") {
        if (!state.vault.meta) state.vault.meta = {};
        state.vault.meta.alias = { provider: "off", apiKey: "" };
        $("input-alias-key").value = "";
        await saveVault();
        showToast(t("toastAliasSaved"));
      }
    });

    $("btn-save-alias").addEventListener("click", async () => {
      const provider = $("select-alias-provider").value;
      const apiKey = $("input-alias-key").value.trim();
      if (!state.vault.meta) state.vault.meta = {};
      state.vault.meta.alias = { provider, apiKey };
      await saveVault();
      showToast(t("toastAliasSaved"));
    });

    $("btn-open-trash").addEventListener("click", () => {
      showView("view-trash");
      renderTrashList();
    });

    $("btn-trash-back").addEventListener("click", openSettingsView);

    $("btn-empty-trash").addEventListener("click", async () => {
      if (!confirm(t("confirmEmptyTrash"))) return;
      state.vault.items = state.vault.items.filter(isActiveItem);
      await saveVault(false, true);
      renderTrashList();
      showToast(t("toastTrashEmptied"));
    });

    $("btn-toggle-upgrade-kdf").addEventListener("click", () => {
      $("form-upgrade-kdf").classList.toggle("hidden");
      if (!$("form-upgrade-kdf").classList.contains("hidden")) {
        $("upgrade-kdf-pass").focus();
      }
    });

    $("form-upgrade-kdf").addEventListener("submit", async (e) => {
      e.preventDefault();
      const curPass = $("upgrade-kdf-pass").value;
      const btn = $("btn-upgrade-kdf-submit");
      btn.disabled = true;
      try {
        const valid = await verifyCurrentMasterPassword(curPass);
        if (!valid) {
          showToast(t("toastCurrentPassWrong"));
          return;
        }
        const newSalt = window.VaultCrypto.randomBytes(window.VaultCrypto.SALT_LENGTH);
        const newKdf = window.VaultCrypto.ARGON2ID_DEFAULTS;
        const newKey = await window.VaultCrypto.deriveKey(curPass, newSalt, newKdf);
        state.saltBytes = newSalt;
        state.kdfParams = newKdf;
        state.aesKey = newKey;
        await saveVault(false, true);
        await saveSession();
        const bioWasEnabled = await window.VaultBiometric.isEnabled();
        if (bioWasEnabled) {
          await window.VaultBiometric.disable();
          await updateSettingsBioUI();
        }
        $("upgrade-kdf-pass").value = "";
        $("form-upgrade-kdf").classList.add("hidden");
        updateKdfStatusUI();
        showToast(t(bioWasEnabled ? "toastKdfUpgradedBio" : "toastKdfUpgraded"));
      } finally {
        btn.disabled = false;
      }
    });

    $("btn-toggle-change-master").addEventListener("click", () => {
      $("form-change-master").classList.toggle("hidden");
    });

    $("form-change-master").addEventListener("submit", async (e) => {
      e.preventDefault();
      const oldPass = $("change-master-old").value;
      const newPass = $("change-master-new").value;
      const confirmPass = $("change-master-confirm").value;

      if (newPass.length < 8) {
        showToast(t("toastMin8Chars"));
        return;
      }
      if (newPass !== confirmPass) {
        showToast(t("toastPassMismatch"));
        return;
      }

      const valid = await verifyCurrentMasterPassword(oldPass);
      if (!valid) {
        showToast(t("toastCurrentPassWrong"));
        return;
      }

      const newSalt = window.VaultCrypto.randomBytes(window.VaultCrypto.SALT_LENGTH);
      const newKdf = window.VaultCrypto.ARGON2ID_DEFAULTS;
      const newKey = await window.VaultCrypto.deriveKey(newPass, newSalt, newKdf);
      state.saltBytes = newSalt;
      state.kdfParams = newKdf;
      state.aesKey = newKey;

      await saveVault(false, true);
      await saveSession();

      const bioWasEnabled = await window.VaultBiometric.isEnabled();
      if (bioWasEnabled) {
        await window.VaultBiometric.disable();
        await updateSettingsBioUI();
      }

      $("change-master-old").value = "";
      $("change-master-new").value = "";
      $("change-master-confirm").value = "";
      $("form-change-master").classList.add("hidden");
      updateKdfStatusUI();
      showToast(bioWasEnabled ? t("toastMasterChangedBio") : t("toastMasterChanged"));
    });

    $("btn-toggle-plain-export").addEventListener("click", () => {
      $("plain-export-panel").classList.toggle("hidden");
    });

    $("btn-export-csv").addEventListener("click", () => exportPlaintext("csv"));
    $("btn-export-json").addEventListener("click", () => exportPlaintext("json"));

    $("btn-import-qr-tab").addEventListener("click", async () => {
      try {
        const qrText = await scanQrFromCurrentTab();
        await applyScannedQrText(qrText, "settings");
      } catch (err) {
        showToast(err.message);
      }
    });

    $("btn-import-qr-img").addEventListener("click", () => {
      if (!state.isTabMode) {
        ext.tabs.create({ url: ext.runtime.getURL("popup.html?tab=1&view=settings&stab=data") });
        window.close();
        return;
      }
      $("input-import-qr-img").click();
    });
    $("input-import-qr-img").addEventListener("change", async (e) => {
      const file = e.target.files?.[0];
      e.target.value = "";
      if (!file) return;
      try {
        const qrText = await window.VaultQR.decodeBlob(file);
        await applyScannedQrText(qrText, "settings");
      } catch (err) {
        showToast(err.message);
      }
    });

    $("btn-import-uri").addEventListener("click", async () => {
      const text = $("input-otp-uri").value.trim();
      if (!text) {
        showToast(t("toastPasteOtpUri"));
        return;
      }
      try {
        const parsed = window.VaultImporter.parseOtpText(text);
        await mergeImportedItems(parsed.items, parsed.formatName);
        $("input-otp-uri").value = "";
      } catch (err) {
        showToast(err.message);
      }
    });

    $("btn-import-file").addEventListener("click", () => {
      if (!state.isTabMode) {
        ext.tabs.create({ url: ext.runtime.getURL("popup.html?tab=1&view=settings&stab=data") });
        window.close();
        return;
      }
      $("input-import-file").click();
    });
    $("input-import-file").addEventListener("change", async (e) => {
      const file = e.target.files?.[0];
      e.target.value = "";
      await handleImportFile(file);
    });

    $("btn-export-backup").addEventListener("click", downloadEncryptedBackup);

    $("btn-restore-backup").addEventListener("click", () => {
      if (!state.isTabMode) {
        ext.tabs.create({ url: ext.runtime.getURL("popup.html?tab=1&view=settings&stab=data") });
        window.close();
        return;
      }
      $("input-restore-backup").click();
    });

    $("btn-verify-backup").addEventListener("click", () => {
      if (!state.isTabMode) {
        ext.tabs.create({ url: ext.runtime.getURL("popup.html?tab=1&view=settings&stab=data") });
        window.close();
        return;
      }
      $("input-verify-backup").click();
    });

    $("input-verify-backup").addEventListener("change", async (e) => {
      const file = e.target.files?.[0];
      e.target.value = "";
      if (!file) return;
      const resBox = $("verify-backup-result");
      resBox.classList.add("hidden");
      resBox.className = "import-result hidden";
      try {
        const parsed = JSON.parse(await file.text());
        if (!window.VaultCrypto.isValidBundle(parsed)) {
          state.verifyBackupBundle = null;
          showToast(t("verifyBackupInvalidFile"));
          return;
        }
        state.verifyBackupBundle = parsed;
        $("verify-backup-filename").textContent = file.name;
        $("verify-backup-pass").value = "";
        $("verify-backup-panel").classList.remove("hidden");
        $("verify-backup-pass").focus();
      } catch (_) {
        state.verifyBackupBundle = null;
        showToast(t("verifyBackupInvalidFile"));
      }
    });

    $("btn-run-verify-backup").addEventListener("click", async () => {
      if (!state.verifyBackupBundle) return;
      const pass = $("verify-backup-pass").value;
      const resBox = $("verify-backup-result");
      const btn = $("btn-run-verify-backup");
      if (!pass) {
        $("verify-backup-pass").focus();
        return;
      }
      btn.disabled = true;
      resBox.classList.add("hidden");
      try {
        const unlocked = await window.VaultCrypto.decryptBundleWithPassword(state.verifyBackupBundle, pass);
        const items = Array.isArray(unlocked.vault?.items) ? unlocked.vault.items.filter((i) => i && !i.deletedAt) : [];
        const logins = items.filter((i) => !i.type || i.type === "login").length;
        const cards = items.filter((i) => i.type === "card").length;
        const identities = items.filter((i) => i.type === "identity").length;
        const notes = items.filter((i) => i.type === "note").length;
        const attachments = items.reduce((acc, i) => acc + (Array.isArray(i.attachments) ? i.attachments.length : 0), 0);
        const kdfLabel = unlocked.kdfParams.kdf === "Argon2id"
          ? `Argon2id (v2 · ${Math.round((Number(unlocked.kdfParams.memoryKiB) || 65536) / 1024)} MB)`
          : "PBKDF2-SHA256 (v1)";
        resBox.textContent = t("verifyBackupOk", {
          kdf: kdfLabel,
          total: items.length,
          logins,
          cards,
          identities,
          notes,
          attachments
        });
        resBox.className = "import-result ok";
        $("verify-backup-pass").value = "";
      } catch (_) {
        resBox.textContent = t("verifyBackupBadPass");
        resBox.className = "import-result err";
      } finally {
        btn.disabled = false;
      }
    });
    $("input-restore-backup").addEventListener("change", async (e) => {
      const file = e.target.files?.[0];
      e.target.value = "";
      if (!file) return;
      try {
        const bundle = JSON.parse(await file.text());
        await restoreEncryptedBundle(bundle);
      } catch (_) {
        showToast(t("toastNotBackup"));
      }
    });

    $("select-autolock").addEventListener("change", async (e) => {
      state.settings.autoLockMinutes = Number(e.target.value);
      await saveSettings();
      showToast(t("toastSettingSaved"));
    });

    $("select-clipboard").addEventListener("change", async (e) => {
      state.settings.clipboardClearSeconds = Number(e.target.value);
      await saveSettings();
      showToast(t("toastSettingSaved"));
    });

    const bindCheckbox = (id, key) => {
      $(id).addEventListener("change", async (e) => {
        state.settings[key] = Boolean(e.target.checked);
        await saveSettings();
        showToast(t("toastSettingSaved"));
      });
    };
    bindCheckbox("opt-autofill-login", "autoFillLogin");
    bindCheckbox("opt-prompt-save", "promptSavePasswords");
    bindCheckbox("opt-autofill-totp", "autoFillTotp");
    bindCheckbox("opt-inline-widget", "showInlineWidget");
    bindCheckbox("opt-equiv-domains", "matchEquivalentDomains");
    bindCheckbox("opt-enable-passkeys", "enablePasskeys");
    bindCheckbox("opt-lock-system", "lockOnSystemLock");

    document.addEventListener("keydown", handleGlobalKeydown);

    $("btn-reminder-backup").addEventListener("click", downloadEncryptedBackup);

    $("btn-emergency-sheet").addEventListener("click", () => {
      ext.tabs.create({ url: ext.runtime.getURL("recovery.html") });
    });

    // --- Cloud Sync события (GitHub Gist & WebDAV) ---
    $("select-sync-preset").addEventListener("change", (e) => {
      const preset = e.target.value;
      applySyncPresetLayout(preset);
      if (preset === "off") {
        saveWebdavFromForm();
      } else if (preset === "github_gist") {
        const curUrl = $("input-webdav-url").value.trim();
        if (/^https?:\/\//i.test(curUrl) && !curUrl.includes("gist.github.com")) {
          $("input-webdav-url").value = "";
        }
        if (getWebdavConfig().preset === "off") {
          $("opt-webdav-auto").checked = true;
        }
      } else if (preset === "custom") {
        const curUrl = $("input-webdav-url").value.trim();
        if (/^[a-f0-9]{10,64}$/i.test(curUrl) || curUrl.includes("gist.github.com")) {
          $("input-webdav-url").value = "";
        }
      }
    });

    $("btn-create-gh-token").addEventListener("click", () => {
      ext.tabs.create({ url: "https://github.com/settings/tokens/new?scopes=gist&description=SovKey+Sync" });
    });

    $("btn-toggle-webdav-pass").addEventListener("click", () => {
      const inp = $("input-webdav-pass");
      const show = inp.type === "password";
      inp.type = show ? "text" : "password";
      $("btn-toggle-webdav-pass").textContent = show ? t("hideBtn") : t("showBtn");
    });

    $("input-webdav-pass").addEventListener("input", () => {
      if ($("select-sync-preset").value === "github_gist") {
        const parsed = window.VaultSync.parseGithubPairCode($("input-webdav-pass").value);
        if (parsed) {
          $("input-webdav-pass").value = parsed.token;
          if (parsed.gistId) $("input-webdav-url").value = parsed.gistId;
          showToast(t("toastPairCodeApplied"));
        }
      }
      updateGistPairButtonVisibility();
    });

    $("btn-gist-pair-open").addEventListener("click", () => {
      const token = $("input-webdav-pass").value.trim();
      const gistId = $("input-webdav-url").value.trim();
      const code = window.VaultSync.buildGithubPairCode(gistId, token);
      if (!code) return;
      const box = $("gist-pair-box");
      const isHidden = box.classList.contains("hidden");
      box.classList.toggle("hidden", !isHidden);
      if (isHidden) {
        window.VaultQREncode.renderToCanvas($("gist-pair-qr"), code, 210);
      }
    });

    $("btn-gist-pair-copy").addEventListener("click", async () => {
      const code = window.VaultSync.buildGithubPairCode(
        $("input-webdav-url").value.trim(),
        $("input-webdav-pass").value.trim()
      );
      if (!code) return;
      await copySensitiveText(code, t("toastPairCodeCopied"));
    });

    $("btn-gist-pair-close").addEventListener("click", () => {
      $("gist-pair-box").classList.add("hidden");
    });

    $("btn-save-webdav").addEventListener("click", saveWebdavFromForm);
    $("btn-sync-now").addEventListener("click", runWebdavSyncNow);

    // --- P2P / Offline QR Transfer события ---
    $("btn-open-p2p-send").addEventListener("click", openP2pSendView);
    $("btn-p2p-send-back").addEventListener("click", openSettingsView);

    $("btn-p2p-prev").addEventListener("click", () => {
      stopP2pSendAnim();
      state.p2pPlaying = false;
      $("btn-p2p-play").textContent = t("p2pPlayBtn");
      state.p2pFrameIdx--;
      renderCurrentP2pFrame();
    });

    $("btn-p2p-next").addEventListener("click", () => {
      stopP2pSendAnim();
      state.p2pPlaying = false;
      $("btn-p2p-play").textContent = t("p2pPlayBtn");
      state.p2pFrameIdx++;
      renderCurrentP2pFrame();
    });

    $("btn-p2p-play").addEventListener("click", () => {
      if (state.p2pPlaying) {
        stopP2pSendAnim();
        state.p2pPlaying = false;
        $("btn-p2p-play").textContent = t("p2pPlayBtn");
      } else {
        startP2pSendAnim();
      }
    });

    $("btn-p2p-copy-code").addEventListener("click", async () => {
      if (!state.p2pFullText) return;
      await navigator.clipboard.writeText(state.p2pFullText);
      showToast(t("toastTransferCodeCopied"));
    });

    $("btn-open-p2p-recv").addEventListener("click", () => {
      resetP2pRecvState();
      $("btn-p2p-scan-tab").classList.toggle("hidden", state.isTabMode);
      showView("view-p2p-recv");
    });

    $("btn-p2p-recv-back").addEventListener("click", openSettingsView);
    $("btn-p2p-camera").addEventListener("click", startP2pCameraScan);
    $("btn-p2p-stop-cam").addEventListener("click", stopP2pCamera);

    $("btn-p2p-scan-tab").addEventListener("click", async () => {
      try {
        const qrText = await scanQrFromCurrentTab();
        const got = ingestTransferText(qrText);
        if (!got) showToast(t("toastInvalidTransfer"));
      } catch (err) {
        showToast(err.message);
      }
    });

    $("input-p2p-code").addEventListener("input", (e) => {
      ingestTransferText(e.target.value);
    });

    $("btn-p2p-apply").addEventListener("click", applyReceivedP2pMerge);

    $("btn-merge-file").addEventListener("click", () => {
      if (!state.isTabMode) {
        ext.tabs.create({ url: ext.runtime.getURL("popup.html?tab=1&view=settings&stab=sync") });
        window.close();
        return;
      }
      $("input-merge-file").click();
    });
    $("input-merge-file").addEventListener("change", async (e) => {
      const file = e.target.files?.[0];
      e.target.value = "";
      await handleSmartMergeFile(file);
    });

    $("btn-wipe-vault").addEventListener("click", async () => {
      if (!confirm(t("confirmWipeVault"))) return;
      await clearSession();
      await window.VaultBiometric.disable();
      await ext.storage.local.remove([STORAGE_VAULT, STORAGE_PK_HINTS]);
      showView("view-setup");
      showToast(t("toastWiped"));
    });
  }

  function updateKdfStatusUI() {
    const badge = $("kdf-badge");
    const btnUp = $("btn-toggle-upgrade-kdf");
    const formUp = $("form-upgrade-kdf");
    if (!badge || !btnUp) return;
    const isArgon2 = state.kdfParams?.kdf === "Argon2id";
    if (isArgon2) {
      const memMb = Math.round((Number(state.kdfParams.memoryKiB) || 65536) / 1024);
      badge.textContent = `Argon2id (v2 · ${memMb} MB)`;
      badge.classList.remove("legacy");
      btnUp.classList.add("hidden");
      if (formUp) formUp.classList.add("hidden");
    } else {
      badge.textContent = "PBKDF2-SHA256 (v1)";
      badge.classList.add("legacy");
      btnUp.classList.remove("hidden");
    }
  }

  function updateStorageUsageUI() {
    const txt = $("storage-usage-text");
    const bar = $("storage-usage-bar");
    if (!txt || !bar) return;
    let count = 0;
    let totalBytes = 0;
    for (const it of activeItems()) {
      if (Array.isArray(it.attachments)) {
        for (const att of it.attachments) {
          count++;
          totalBytes += window.VaultCrypto.estimateAttachmentStoredBytes(att);
        }
      }
    }
    const maxBytes = window.VaultCrypto.MAX_VAULT_ATTACHMENTS_BYTES;
    const pct = Math.min(100, Math.round((totalBytes / maxBytes) * 100));
    txt.textContent = t("storageUsageSummary", {
      count,
      used: window.VaultCrypto.formatFileSize(totalBytes),
      max: window.VaultCrypto.formatFileSize(maxBytes)
    });
    bar.style.width = `${pct}%`;
    bar.className = `storage-bar-fill${pct >= 90 ? " full" : pct >= 70 ? " warn" : ""}`;
  }

  async function openSettingsView(initialTab = null, focusHealth = false) {
    const targetTab = typeof initialTab === "string" && initialTab ? initialTab : state.settingsTab;
    $("btn-import-qr-tab").classList.toggle("hidden", state.isTabMode);
    $("import-result").classList.add("hidden");
    $("form-change-master").classList.add("hidden");
    $("form-upgrade-kdf").classList.add("hidden");
    $("plain-export-panel").classList.add("hidden");
    updateKdfStatusUI();
    updateStorageUsageUI();
    const verEl = $("app-version-footer");
    if (verEl) {
      const ver = ext.runtime.getManifest?.()?.version || "2.3.0";
      verEl.textContent = `SovKey v${ver} · Argon2id + AES-256-GCM · MIT`;
    }
    showView("view-settings");
    applySettingsTab(targetTab);
    await updateSettingsBioUI();
    renderPasswordHealth();
    updateTrashButton();
    updateAliasSettingsUI();
    updateWebdavSettingsUI();
    updateBackupReminderUI();
    $("hibp-status").classList.add("hidden");
    if (focusHealth === true) {
      const hc = $("health-card");
      if (hc) {
        hc.scrollIntoView({ behavior: "smooth", block: "start" });
        hc.classList.add("health-focus-ring");
        setTimeout(() => hc.classList.remove("health-focus-ring"), 1400);
      }
    }
  }

  async function init() {
    if (state.isTabMode) {
      document.body.classList.add("is-tab");
      $("btn-open-tab").classList.add("hidden");
    }

    bindEvents();
    await loadSettings();
    await refreshCurrentTab();

    const res = await ext.storage.local.get(STORAGE_VAULT);
    const bundle = res[STORAGE_VAULT];

    if (!bundle) {
      showView("view-setup");
      return;
    }

    const restored = await tryRestoreSession(bundle);
    if (restored) {
      triggerBackgroundWebdavPull(false);
      const editParam = urlParams.get("edit");
      if (urlParams.get("view") === "settings" || state.bioAction === "register") {
        await openSettingsView(urlParams.get("stab") || null);
      } else if (editParam) {
        const found = activeItems().find((i) => i.id === editParam);
        if (found) {
          openEditor(found);
        } else {
          showView("view-main");
          renderItems();
        }
      } else if (urlParams.get("new") === "1") {
        openEditor(null);
      } else {
        showView("view-main");
        renderItems();
      }
    } else {
      await updateUnlockBioUI();
      showView("view-unlock");
      if (state.bioAction === "unlock") {
        $("btn-unlock-bio").focus();
      } else {
        $("unlock-pass").focus();
      }
    }
  }

  init();
})();
