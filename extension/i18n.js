globalThis.VaultI18n = (() => {
  const ext = globalThis.browser ?? globalThis.chrome;

  const SUPPORTED_LOCALES = [
    { code: "en", label: "English" },
    { code: "ru", label: "Русский" },
    { code: "de", label: "Deutsch" },
    { code: "es", label: "Español" },
    { code: "fr", label: "Français" },
    { code: "it", label: "Italiano" },
    { code: "pt_BR", label: "Português (Brasil)" },
    { code: "pt_PT", label: "Português (Portugal)" },
    { code: "zh_CN", label: "简体中文" },
    { code: "zh_TW", label: "繁體中文" },
    { code: "ja", label: "日本語" },
    { code: "ko", label: "한국어" },
    { code: "tr", label: "Türkçe" },
    { code: "pl", label: "Polski" },
    { code: "uk", label: "Українська" },
    { code: "vi", label: "Tiếng Việt" },
    { code: "id", label: "Bahasa Indonesia" },
    { code: "nl", label: "Nederlands" },
    { code: "th", label: "ไทย" },
    { code: "hi", label: "हिन्दी" },
    { code: "ar", label: "العربية" },
    { code: "cs", label: "Čeština" },
    { code: "ro", label: "Română" },
    { code: "sv", label: "Svenska" }
  ];

  const RTL_LOCALES = new Set(["ar", "he", "fa", "ur"]);
  const cache = new Map();
  let currentLocale = "en";
  let currentDict = {};
  let fallbackDict = {};

  function getSupportedCodes() {
    return SUPPORTED_LOCALES.map((l) => l.code);
  }

  function matchLocaleCode(raw) {
    if (!raw) return null;
    const norm = String(raw).trim().replace(/-/g, "_");
    const lower = norm.toLowerCase();
    const codes = getSupportedCodes();

    const exact = codes.find((c) => c.toLowerCase() === lower);
    if (exact) return exact;

    if (lower.startsWith("zh")) {
      if (lower.includes("tw") || lower.includes("hk") || lower.includes("hant")) return "zh_TW";
      return "zh_CN";
    }
    if (lower.startsWith("pt")) {
      return lower.includes("pt_pt") ? "pt_PT" : "pt_BR";
    }

    const base = lower.split("_")[0];
    const byBase = codes.find((c) => c.toLowerCase() === base);
    return byBase || null;
  }

  function detectBrowserLocale() {
    let raw = "";
    try {
      raw = ext?.i18n?.getUILanguage?.() || "";
    } catch (_) {}
    if (!raw && typeof navigator !== "undefined") {
      raw = navigator.language || (navigator.languages && navigator.languages[0]) || "en";
    }
    return matchLocaleCode(raw) || "en";
  }

  function resolveLocale(pref) {
    if (!pref || pref === "auto") return detectBrowserLocale();
    return matchLocaleCode(pref) || detectBrowserLocale();
  }

  async function fetchLocaleDict(code) {
    if (cache.has(code)) return cache.get(code);
    try {
      const url = ext.runtime.getURL(`_locales/${code}/messages.json`);
      const resp = await fetch(url);
      if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
      const raw = await resp.json();
      const flat = {};
      for (const [k, v] of Object.entries(raw)) {
        if (v && typeof v.message === "string") {
          flat[k] = v.message;
        }
      }
      cache.set(code, flat);
      return flat;
    } catch (_) {
      return {};
    }
  }

  async function loadLocale(pref = "auto") {
    const code = resolveLocale(pref);
    if (Object.keys(fallbackDict).length === 0) {
      fallbackDict = await fetchLocaleDict("en");
    }
    currentDict = code === "en" ? fallbackDict : await fetchLocaleDict(code);
    currentLocale = code;
    return code;
  }

  function t(key, vars = null) {
    let str = currentDict[key] ?? fallbackDict[key] ?? key;
    if (vars && typeof vars === "object") {
      for (const [vk, vv] of Object.entries(vars)) {
        str = str.replaceAll(`{${vk}}`, String(vv ?? ""));
      }
    }
    return str;
  }

  function getDir(code = currentLocale) {
    return RTL_LOCALES.has(code) ? "rtl" : "ltr";
  }

  function getLocale() {
    return currentLocale;
  }

  function applyDom(root = document) {
    if (typeof document === "undefined" || !root) return;
    document.documentElement.lang = currentLocale.replace("_", "-");
    document.documentElement.dir = getDir(currentLocale);

    root.querySelectorAll("[data-i18n]").forEach((el) => {
      el.textContent = t(el.dataset.i18n);
    });
    root.querySelectorAll("[data-i18n-placeholder]").forEach((el) => {
      el.placeholder = t(el.dataset.i18nPlaceholder);
    });
    root.querySelectorAll("[data-i18n-title]").forEach((el) => {
      el.title = t(el.dataset.i18nTitle);
    });
  }

  return {
    SUPPORTED_LOCALES,
    resolveLocale,
    loadLocale,
    t,
    getDir,
    getLocale,
    applyDom
  };
})();
