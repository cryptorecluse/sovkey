(() => {
  if (window.__vaultKeyContentLoaded) return;
  window.__vaultKeyContentLoaded = true;

  const ext = globalThis.browser ?? globalThis.chrome;
  const userEditedInputs = new WeakSet();
  const autoFilledOnce = new WeakSet();

  const LOGIN_AUTOFILL_DELAY_MS = 850;
  const TOTP_AUTOFILL_DELAY_MS = 1200;

  let pageState = {
    locked: true,
    settings: { autoFillLogin: true, autoFillTotp: false, showInlineWidget: true },
    matches: [],
    preferredItemId: null
  };

  let activeField = null;
  let activeFieldKind = null; // "login" | "password" | "otp"
  let activeOtpGroup = null;
  let widgetHost = null;
  let widgetShadow = null;
  let scanTimer = null;
  let totpDelayTimer = null;
  let isProgrammaticFill = false;
  let lastUrl = location.href;
  let totpAutoFilledOnUrl = "";
  let saveBarHost = null;
  let pageToastHost = null;
  let pageToastTimer = null;
  let saveReportTimer = null;
  let ssoReminderHost = null;
  let ssoReminderShownUrl = "";
  let ssoReminderDismissedUrl = "";

  const SSO_META = {
    google:    { label: "Google",    color: "#ea4335", bg: "rgba(234,67,53,0.16)" },
    microsoft: { label: "Microsoft", color: "#00a4ef", bg: "rgba(0,164,239,0.16)" },
    apple:     { label: "Apple",     color: "#a1a1aa", bg: "rgba(161,161,170,0.18)" },
    github:    { label: "GitHub",    color: "#8b949e", bg: "rgba(139,148,158,0.18)" },
    discord:   { label: "Discord",   color: "#5865f2", bg: "rgba(88,101,242,0.18)" },
    x:         { label: "X",         color: "#94a3b8", bg: "rgba(148,163,184,0.18)" },
    telegram:  { label: "Telegram",  color: "#26a5e4", bg: "rgba(38,165,228,0.18)" },
    yandex:    { label: "Yandex",    color: "#fc3f1d", bg: "rgba(252,63,29,0.16)" },
    vk:        { label: "VK",        color: "#0077ff", bg: "rgba(0,119,255,0.18)" },
    facebook:  { label: "Facebook",  color: "#1877f2", bg: "rgba(24,119,242,0.18)" },
    steam:     { label: "Steam",     color: "#66c0f4", bg: "rgba(102,192,244,0.18)" },
    wallet:    { label: "Web3",      color: "#f59e0b", bg: "rgba(245,158,11,0.18)" }
  };

  function getSsoLabel(code, ui = null) {
    if (code === "wallet") return ui?.ssoWallet || pageState.ui?.ssoWallet || "Web3 Wallet";
    return SSO_META[code]?.label || code || "";
  }

  const SSO_OAUTH_HREF_PATTERNS = [
    ["google", /(accounts\.google\.com\/o\/oauth2|\/auth\/google|\/oauth\/google|\/login\/google)/i],
    ["microsoft", /(login\.microsoftonline\.com|login\.live\.com\/oauth|\/auth\/microsoft|\/oauth\/microsoft)/i],
    ["apple", /(appleid\.apple\.com\/auth|\/auth\/apple|\/oauth\/apple)/i],
    ["github", /(github\.com\/login\/oauth|\/auth\/github|\/oauth\/github)/i],
    ["discord", /(discord\.com\/oauth2|discordapp\.com\/oauth2|\/auth\/discord)/i],
    ["telegram", /(oauth\.telegram\.org|\/auth\/telegram)/i],
    ["yandex", /(oauth\.yandex\.|\/auth\/yandex)/i],
    ["vk", /(oauth\.vk\.com|id\.vk\.com\/authorize|\/auth\/vk)/i],
    ["facebook", /(facebook\.com\/.*dialog\/oauth|\/auth\/facebook)/i],
    ["steam", /(steamcommunity\.com\/openid|\/auth\/steam)/i],
    ["x", /(api\.twitter\.com\/oauth|twitter\.com\/i\/oauth2|x\.com\/i\/oauth2|\/auth\/twitter)/i]
  ];

  const RE_AUTH_ACTION_WORD = /(sign.?in|log.?in|continue|connect|register|sign.?up|войти|войдите|вход|продолжить|подключ|авториз|anmelden|einloggen|fortfahren|weiter.?mit|iniciar|continuar|connexion|continuer|accedi|continua|entrar)/i;

  const SSO_TEXT_PATTERNS = [
    ["google", /(^|[^a-zа-я])google([^a-zа-я]|$)/i],
    ["microsoft", /(^|[^a-zа-я])(microsoft|outlook|office.?365|майкрософт)([^a-zа-я]|$)/i],
    ["apple", /(^|[^a-zа-я])apple([^a-zа-я]|$)/i],
    ["github", /(^|[^a-zа-я])github([^a-zа-я]|$)/i],
    ["discord", /(^|[^a-zа-я])discord([^a-zа-я]|$)/i],
    ["telegram", /(^|[^a-zа-я])(telegram|телеграм)([^a-zа-я]|$)/i],
    ["yandex", /(^|[^a-zа-я])(yandex|яндекс)([^a-zа-я]|$)/i],
    ["vk", /(^|[^a-zа-я])(vk\s*id|vkontakte|вконтакте)([^a-zа-я]|$)/i],
    ["facebook", /(^|[^a-zа-я])facebook([^a-zа-я]|$)/i],
    ["steam", /(^|[^a-zа-я])steam([^a-zа-я]|$)/i],
    ["x", /(twitter|continue with x|sign in with x|log in with x|войти через x|продолжить с x)/i]
  ];

  function detectSsoProviderFromElement(el) {
    if (!el) return null;
    const href = el.getAttribute?.("href") || "";
    if (href) {
      for (const [prov, rx] of SSO_OAUTH_HREF_PATTERNS) {
        if (rx.test(href)) return prov;
      }
    }

    const txt = (el.innerText || el.textContent || "").replace(/\s+/g, " ").trim();
    const aria = (el.getAttribute?.("aria-label") || "").trim();
    const title = (el.getAttribute?.("title") || "").trim();
    const combined = `${txt} ${aria} ${title}`.trim();
    if (!combined || combined.length > 90) return null;
    if (/(unlink|disconnect|remove|delete|revoke|отвязать|отключить|удалить|убрать|trennen|entfernen|desvincular|déconnecter)/i.test(combined)) {
      return null;
    }
    if (!RE_AUTH_ACTION_WORD.test(combined)) return null;

    for (const [prov, rx] of SSO_TEXT_PATTERNS) {
      if (rx.test(combined)) return prov;
    }
    return null;
  }

  function findSsoButtonOnPage(provider) {
    if (!provider) return null;
    const candidates = document.querySelectorAll("button, a, [role='button']");
    for (const el of candidates) {
      if (widgetHost && widgetHost.contains(el)) continue;
      if (ssoReminderHost && ssoReminderHost.contains(el)) continue;
      if (saveBarHost && saveBarHost.contains(el)) continue;
      const rect = el.getBoundingClientRect();
      if (rect.width < 24 || rect.height < 20) continue;
      const st = window.getComputedStyle(el);
      if (st.display === "none" || st.visibility === "hidden" || parseFloat(st.opacity) === 0) continue;
      if (detectSsoProviderFromElement(el) === provider) {
        return el;
      }
    }
    return null;
  }

  function highlightElementOnPage(el, color = "#2563eb") {
    if (!el) return;
    try {
      el.scrollIntoView({ behavior: "smooth", block: "center" });
      const prevOutline = el.style.outline;
      const prevOffset = el.style.outlineOffset;
      const prevShadow = el.style.boxShadow;
      el.style.outline = `3px solid ${color}`;
      el.style.outlineOffset = "2px";
      el.style.boxShadow = `0 0 0 6px ${color}33`;
      setTimeout(() => {
        el.style.outline = prevOutline;
        el.style.outlineOffset = prevOffset;
        el.style.boxShadow = prevShadow;
      }, 2800);
    } catch (_) {}
  }

  function closeSsoReminder() {
    if (ssoReminderHost) {
      ssoReminderHost.remove();
      ssoReminderHost = null;
    }
  }

  function showSsoReminder(match, ui = null) {
    if (!match?.ssoProvider || window !== window.top) return;
    if (saveBarHost) return;
    closeSsoReminder();

    const u = ui || pageState.ui || {};
    const theme = resolveTheme(u.theme || pageState.settings?.theme);
    const dir = u.dir || "ltr";
    const meta = SSO_META[match.ssoProvider] || { label: match.ssoProvider, color: "#4f8cff", bg: "rgba(79,140,255,0.16)" };
    const providerLabel = getSsoLabel(match.ssoProvider, u);
    const matchingBtn = findSsoButtonOnPage(match.ssoProvider);

    ssoReminderHost = document.createElement("div");
    ssoReminderHost.id = "vaultkey-sso-reminder-host";
    ssoReminderHost.style.cssText = "position:fixed;top:16px;right:16px;z-index:2147483646;";

    const shadow = ssoReminderHost.attachShadow({ mode: "closed" });
    const style = document.createElement("style");
    style.textContent = `
      * { box-sizing: border-box; margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; }
      .vk-sso {
        width: 310px; max-width: calc(100vw - 24px);
        background: ${theme === "light" ? "#ffffff" : "#141925"};
        color: ${theme === "light" ? "#0f172a" : "#f1f5f9"};
        border: 1px solid ${theme === "light" ? "#cbd5e1" : "#2e3850"};
        border-inline-start: 4px solid ${meta.color};
        border-radius: 11px;
        box-shadow: 0 14px 36px rgba(0,0,0,${theme === "light" ? "0.16" : "0.48"});
        padding: 10px 12px; display: flex; flex-direction: column; gap: 6px;
      }
      .vk-sso-top { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
      .vk-sso-head { display: flex; align-items: center; gap: 7px; font-size: 13px; font-weight: 700; min-width: 0; }
      .vk-sso-dot { width: 9px; height: 9px; border-radius: 50%; background: ${meta.color}; flex-shrink: 0; }
      .vk-sso-close {
        background: transparent; border: none; color: ${theme === "light" ? "#64748b" : "#94a3b8"};
        font-size: 16px; line-height: 1; cursor: pointer; padding: 1px 4px;
      }
      .vk-sso-sub { font-size: 11.5px; color: ${theme === "light" ? "#475569" : "#94a3b8"}; word-break: break-all; }
      .vk-sso-foot { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-top: 2px; }
      .vk-sso-brand { font-size: 10px; font-weight: 700; letter-spacing: 0.04em; color: #4f8cff; }
      .vk-sso-btn {
        border: 1px solid ${theme === "light" ? "#cbd5e1" : "#323d57"};
        background: ${theme === "light" ? "#eef3fa" : "#222a3d"};
        color: ${theme === "light" ? "#0f172a" : "#e2e8f0"};
        border-radius: 7px; padding: 4px 9px; font-size: 11.5px; font-weight: 600; cursor: pointer;
      }
      .vk-sso-btn:hover { border-color: ${meta.color}; }
    `;

    const card = document.createElement("div");
    card.className = "vk-sso";
    card.dir = dir;

    const top = document.createElement("div");
    top.className = "vk-sso-top";

    const head = document.createElement("div");
    head.className = "vk-sso-head";
    const dot = document.createElement("span");
    dot.className = "vk-sso-dot";
    const titleSpan = document.createElement("span");
    titleSpan.textContent = (u.ssoReminderTitle || "Sign in with {provider}").replace("{provider}", providerLabel);
    head.append(dot, titleSpan);

    const closeBtn = document.createElement("button");
    closeBtn.type = "button";
    closeBtn.className = "vk-sso-close";
    closeBtn.textContent = "×";
    closeBtn.addEventListener("click", (e) => {
      if (!e.isTrusted) return;
      ssoReminderDismissedUrl = location.href;
      closeSsoReminder();
    });
    top.append(head, closeBtn);

    const sub = document.createElement("div");
    sub.className = "vk-sso-sub";
    sub.textContent = match.username
      ? `${match.username} • ${(u.ssoReminderHint || "Use the {provider} button on this page").replace("{provider}", providerLabel)}`
      : (u.ssoReminderHint || "Use the {provider} button on this page").replace("{provider}", providerLabel);

    const foot = document.createElement("div");
    foot.className = "vk-sso-foot";
    const brand = document.createElement("span");
    brand.className = "vk-sso-brand";
    brand.textContent = "SOVKEY";
    foot.appendChild(brand);

    if (matchingBtn) {
      const findBtn = document.createElement("button");
      findBtn.type = "button";
      findBtn.className = "vk-sso-btn";
      findBtn.textContent = u.ssoHighlightBtn || "Find button";
      findBtn.addEventListener("click", (e) => {
        if (!e.isTrusted) return;
        highlightElementOnPage(matchingBtn, meta.color);
      });
      foot.appendChild(findBtn);
    }

    card.append(top, sub, foot);
    shadow.append(style, card);
    (document.body || document.documentElement).appendChild(ssoReminderHost);
  }
  const typedLogin = {
    username: "",
    password: "",
    hasTypedPassword: false,
    lastPasswordEl: null
  };

  function showPageToast(text, ui = null) {
    if (!text || window !== window.top) return;
    if (pageToastHost) {
      pageToastHost.remove();
      pageToastHost = null;
    }
    clearTimeout(pageToastTimer);

    const theme = resolveTheme(ui?.theme || pageState.ui?.theme || pageState.settings?.theme);
    const dir = ui?.dir || pageState.ui?.dir || "ltr";

    pageToastHost = document.createElement("div");
    pageToastHost.id = "vaultkey-page-toast-host";
    pageToastHost.style.cssText = "position:fixed;bottom:18px;right:18px;z-index:2147483647;pointer-events:none;";
    const shadow = pageToastHost.attachShadow({ mode: "closed" });
    const style = document.createElement("style");
    style.textContent = `
      .vk-pt {
        font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
        font-size: 12.5px; font-weight: 600; padding: 9px 14px; border-radius: 10px;
        background: ${theme === "light" ? "#1e293b" : "#182032"};
        color: #f8fafc; border: 1px solid ${theme === "light" ? "#334155" : "#334155"};
        box-shadow: 0 10px 26px rgba(0,0,0,0.35);
      }
    `;
    const pill = document.createElement("div");
    pill.className = "vk-pt";
    pill.dir = dir;
    pill.textContent = text;
    shadow.append(style, pill);
    (document.body || document.documentElement).appendChild(pageToastHost);

    pageToastTimer = setTimeout(() => {
      if (pageToastHost) {
        pageToastHost.remove();
        pageToastHost = null;
      }
    }, 2600);
  }

  function closeSaveBar() {
    if (saveBarHost) {
      saveBarHost.remove();
      saveBarHost = null;
    }
  }

  function showSaveBar(pending, ui = null) {
    if (!pending || window !== window.top) return;
    closeSaveBar();

    const u = ui || pageState.ui || {};
    const theme = resolveTheme(u.theme || pageState.settings?.theme);
    const dir = u.dir || "ltr";

    saveBarHost = document.createElement("div");
    saveBarHost.id = "vaultkey-savebar-host";
    saveBarHost.style.cssText = "position:fixed;top:16px;right:16px;z-index:2147483647;";

    const shadow = saveBarHost.attachShadow({ mode: "closed" });
    const style = document.createElement("style");
    style.textContent = `
      * { box-sizing: border-box; margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; }
      .vk-sb {
        width: 330px; max-width: calc(100vw - 24px);
        background: ${theme === "light" ? "#ffffff" : "#141925"};
        color: ${theme === "light" ? "#0f172a" : "#f1f5f9"};
        border: 1px solid ${theme === "light" ? "#cbd5e1" : "#2e3850"};
        border-radius: 12px;
        box-shadow: 0 16px 40px rgba(0,0,0,${theme === "light" ? "0.18" : "0.52"});
        padding: 12px 14px; display: flex; flex-direction: column; gap: 9px;
      }
      .vk-sb-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
      .vk-sb-title { font-size: 13px; font-weight: 700; display: flex; align-items: center; gap: 7px; }
      .vk-sb-dot { width: 8px; height: 8px; border-radius: 50%; background: #2563eb; flex-shrink: 0; }
      .vk-sb-close {
        background: transparent; border: none; color: ${theme === "light" ? "#64748b" : "#94a3b8"};
        font-size: 16px; line-height: 1; cursor: pointer; padding: 2px 4px;
      }
      .vk-sb-meta {
        background: ${theme === "light" ? "#f3f6fb" : "#0f131d"};
        border: 1px solid ${theme === "light" ? "#dbe4f0" : "#242c40"};
        border-radius: 8px; padding: 7px 10px; font-size: 12px;
        display: flex; flex-direction: column; gap: 2px;
      }
      .vk-sb-host { font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
      .vk-sb-user { color: ${theme === "light" ? "#52627a" : "#94a3b8"}; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
      .vk-sb-select {
        width: 100%; padding: 6px 8px; border-radius: 7px; font-size: 12px; outline: none;
        background: ${theme === "light" ? "#f8fafd" : "#0f131d"};
        color: ${theme === "light" ? "#0f172a" : "#f1f5f9"};
        border: 1px solid ${theme === "light" ? "#cbd5e1" : "#2d374e"};
      }
      .vk-sb-btns { display: flex; gap: 6px; }
      .vk-sb-btn {
        flex: 1; border-radius: 7px; padding: 7px 9px; font-size: 12px; font-weight: 600;
        cursor: pointer; border: 1px solid transparent; transition: all 0.15s;
      }
      .vk-sb-primary { background: #2563eb; color: #fff; }
      .vk-sb-primary:hover { background: #1d4ed8; }
      .vk-sb-sec {
        background: ${theme === "light" ? "#e7edf7" : "#222a3d"};
        border-color: ${theme === "light" ? "#cbd5e1" : "#323d57"};
        color: ${theme === "light" ? "#0f172a" : "#e2e8f0"};
      }
      .vk-sb-sec:hover { background: ${theme === "light" ? "#dae4f4" : "#2b354d"}; }
      .vk-sb-ghost {
        background: transparent;
        border-color: ${theme === "light" ? "#dbe4f0" : "#2a3347"};
        color: ${theme === "light" ? "#52627a" : "#94a3b8"};
      }
    `;

    const card = document.createElement("div");
    card.className = "vk-sb";
    card.dir = dir;

    const head = document.createElement("div");
    head.className = "vk-sb-head";
    const title = document.createElement("div");
    title.className = "vk-sb-title";
    const dot = document.createElement("span");
    dot.className = "vk-sb-dot";
    const titleText = document.createElement("span");
    const isSsoMode = pending.mode === "sso" || pending.mode === "sso_attach";
    const isAttachMode = pending.mode === "sso_attach";

    if (isSsoMode) {
      const pName = getSsoLabel(pending.ssoProvider, u);
      titleText.textContent = (u.ssoSaveBarTitle || "Remember sign-in with {provider}?").replace("{provider}", pName);
    } else if (pending.mode === "update") {
      titleText.textContent = u.saveBarUpdateTitle || "Update password in SovKey?";
    } else {
      titleText.textContent = u.saveBarCreateTitle || "Save login in SovKey?";
    }
    title.append(dot, titleText);

    const closeBtn = document.createElement("button");
    closeBtn.type = "button";
    closeBtn.className = "vk-sb-close";
    closeBtn.textContent = "×";
    closeBtn.addEventListener("click", async (e) => {
      if (!e.isTrusted) return;
      closeSaveBar();
      try { await ext.runtime.sendMessage({ type: "DISMISS_PENDING_SAVE" }); } catch (_) {}
    });
    head.append(title, closeBtn);

    const meta = document.createElement("div");
    meta.className = "vk-sb-meta";
    const hostEl = document.createElement("div");
    hostEl.className = "vk-sb-host";
    hostEl.textContent = pending.name || pending.host;
    const userEl = document.createElement("div");
    userEl.className = "vk-sb-user";
    if (isSsoMode) {
      const ssoTxt = (u.ssoReminderTitle || "Sign in with {provider}").replace("{provider}", getSsoLabel(pending.ssoProvider, u));
      userEl.textContent = pending.username ? `${pending.username} • ${ssoTxt}` : ssoTxt;
    } else {
      userEl.textContent = pending.username ? `${pending.username} • ••••••••` : "••••••••";
    }
    meta.append(hostEl, userEl);

    let targetSelect = null;
    if (isAttachMode && Array.isArray(pending.siteItems) && pending.siteItems.length > 1) {
      targetSelect = document.createElement("select");
      targetSelect.className = "vk-sb-select";
      const attachTpl = u.pkAttachTo || "Attach to: {name}";
      for (const si of pending.siteItems) {
        const opt = document.createElement("option");
        opt.value = si.id;
        const lbl = si.username ? `${si.name} (${si.username})` : si.name;
        opt.textContent = attachTpl.replace("{name}", lbl);
        if (si.id === pending.existingItemId) opt.selected = true;
        targetSelect.appendChild(opt);
      }
      const newOpt = document.createElement("option");
      newOpt.value = "__new__";
      newOpt.textContent = u.pkCreateNewEntry || "+ Create new entry";
      targetSelect.appendChild(newOpt);
      meta.appendChild(targetSelect);
    }

    const btns = document.createElement("div");
    btns.className = "vk-sb-btns";

    const primaryBtn = document.createElement("button");
    primaryBtn.type = "button";
    primaryBtn.className = "vk-sb-btn vk-sb-primary";
    primaryBtn.textContent =
      pending.mode === "update" || isAttachMode
        ? (u.saveBarUpdateBtn || "Update")
        : (u.saveBarSaveBtn || "Save");
    primaryBtn.addEventListener("click", async (e) => {
      if (!e.isTrusted) return;
      primaryBtn.disabled = true;
      try {
        const chosenId = targetSelect ? targetSelect.value : pending.existingItemId;
        const res = await ext.runtime.sendMessage({
          type: "ACCEPT_PENDING_SAVE",
          saveAsNew: chosenId === "__new__",
          targetItemId: chosenId || null
        });
        closeSaveBar();
        if (res?.ok) showPageToast(u.saveBarSavedMsg || "Saved to SovKey!", u);
      } catch (_) {
        closeSaveBar();
      }
    });
    btns.appendChild(primaryBtn);

    if (pending.mode === "update" || (isAttachMode && !targetSelect)) {
      const asNewBtn = document.createElement("button");
      asNewBtn.type = "button";
      asNewBtn.className = "vk-sb-btn vk-sb-sec";
      asNewBtn.textContent = u.saveBarSaveNewBtn || "Save as new";
      asNewBtn.addEventListener("click", async (e) => {
        if (!e.isTrusted) return;
        asNewBtn.disabled = true;
        try {
          const res = await ext.runtime.sendMessage({ type: "ACCEPT_PENDING_SAVE", saveAsNew: true });
          closeSaveBar();
          if (res?.ok) showPageToast(u.saveBarSavedMsg || "Saved to SovKey!", u);
        } catch (_) {
          closeSaveBar();
        }
      });
      btns.appendChild(asNewBtn);
    }

    const dismissBtn = document.createElement("button");
    dismissBtn.type = "button";
    dismissBtn.className = "vk-sb-btn vk-sb-ghost";
    dismissBtn.textContent = u.saveBarDismissBtn || "Not now";
    dismissBtn.addEventListener("click", async (e) => {
      if (!e.isTrusted) return;
      closeSaveBar();
      try { await ext.runtime.sendMessage({ type: "DISMISS_PENDING_SAVE" }); } catch (_) {}
    });
    btns.appendChild(dismissBtn);

    card.append(head, meta, btns);
    shadow.append(style, card);
    (document.body || document.documentElement).appendChild(saveBarHost);
  }

  function captureCredentialsSnapshot() {
    if (!typedLogin.hasTypedPassword) return null;
    const forms = detectForms(typedLogin.lastPasswordEl);

    let pw = typedLogin.lastPasswordEl?.value || typedLogin.password || "";

    if (forms.newPasswordInputs.length >= 1) {
      const newVals = forms.newPasswordInputs.map((i) => i.value).filter(Boolean);
      if (newVals.length === 0) return null;
      if (forms.newPasswordInputs.length >= 2 && newVals.length >= 2 && newVals[0] !== newVals[1]) {
        return null;
      }
      pw = newVals[0];
    }

    if (pw.length < 2) return null;

    const user =
      typedLogin.username ||
      (forms.usernameInput ? forms.usernameInput.value.trim() : "") ||
      "";
    return { username: user, password: pw };
  }

  function triggerLoginSubmitReport() {
    const snap = captureCredentialsSnapshot();
    if (!snap) return;
    typedLogin.hasTypedPassword = false;
    typedLogin.password = "";

    clearTimeout(saveReportTimer);
    ext.runtime
      .sendMessage({
        type: "REPORT_LOGIN_SUBMIT",
        username: snap.username,
        password: snap.password,
        title: document.title || ""
      })
      .then((res) => {
        if (res?.ok && res.pending && window === window.top) {
          saveReportTimer = setTimeout(() => {
            showSaveBar(res.pending, res.ui);
          }, 700);
        }
      })
      .catch(() => {});
  }

  async function checkPendingSaveOnLoad() {
    if (window !== window.top) return;
    try {
      const res = await ext.runtime.sendMessage({ type: "GET_PENDING_SAVE" });
      if (res?.ok && res.pending) {
        showSaveBar(res.pending, res.ui);
      }
    } catch (_) {}
  }

  // --- Регулярные выражения для точного разделения полей ---
  const RE_CODE_FIELD = /(totp|2fa|mfa|two.?factor|zwei.?faktor|one.?time|einmalcode|auth.?code|verif.*code|verification.?code|verifizierungs.?code|bestätigungs.?code|sicherheits.?code|prüfcode|security.?code|passcode|authenticator|authentifizier|app_?otp|otp_?code|otp_?input|otp_?token|ga.?code|google.?code|sms.?code|email.?code|mail.?code|phone.?code|двухфактор|однораз|аутентификатор|код.*подтвержд|код.*прилож|проверочн.*код|код.*почт|код.*смс|код.*телеф|код.*google|6.?digit|6.?stellig|6.?цифр|6.?знач|(^|[^a-zа-яäöüß])(otp|code|код)([^a-zа-яäöüß]|$))/i;

  const RE_EMAIL_OR_SMS = /(email|e-mail|mail|почт|письм|e-mail-adresse|sms|смс|phone|mobile|телефон|мобильн|звонок|voice.?call|text.?message|handy|telefon|whatsapp|telegram|номер.?тел)/i;

  const RE_TOTP_EXPLICIT = /(totp|google.?auth|google.?verif|google.?2fa|google.?code|authenticator|authentifizier|gauth|ga.?code|auth.?app|2fa.?app|app.?code|app.?otp|app_?totp|two.?factor.?app|аутентификатор|google.?аутент|код.?из.?приложен|приложен.*аутент|код.?приложен|код.?google|2fa.?код|2fa.?code|код.?2fa|двухфактор.*прилож)/i;

  const RE_SEND_CODE_BTN = /(send.?code|get.?code|resend|send.?sms|send.?email|request.?code|отправить.?код|получить.?код|выслать.?код|отправить.?снова|повторн.*отправ|код.?по.?смс|код.?на.?почту|code.?senden|erneut.?senden|code.?anfordern)/i;

  const RE_NON_OTP_CODE = /(country.?code|area.?code|dial.?code|qr.?code|promo.?code|referral.?code|invite.?code|zip.?code|postal.?code|код.?стран|промокод|реферальн)/i;

  const RE_CURRENT_PW = /(current|old|existing|prev|present|текущ|стар|действующ|прежн|aktuell|altes|bisherig|actual|actuel|attuale|atual)/i;
  const RE_NEW_OR_CONFIRM_PW = /(new|confirm|repeat|verify|retype|re.?enter|again|нов|повтор|подтверд|neu|bestätig|wiederhol|nuevo|nouveau|nuov|novo|match)/i;
  const RE_CONFIRM_ONLY = /(confirm|repeat|verify|retype|re.?enter|again|повтор|подтверд|bestätig|wiederhol|confirmar|confirmer|conferma)/i;
  const RE_CHANGE_PW_URL = /(change.?pass|update.?pass|password.?change|edit.?pass|passwort.?änder|смен.*парол)/i;

  function queryAllInputs(root = document, out = []) {
    if (!root) return out;
    const nodes = root.querySelectorAll ? root.querySelectorAll("*") : [];
    for (const el of nodes) {
      if (el === widgetHost) continue;
      if (el.tagName === "INPUT") {
        out.push(el);
      }
      if (el.shadowRoot) {
        queryAllInputs(el.shadowRoot, out);
      }
    }
    return out;
  }

  function isVisible(el, allowTransparentOverlay = false) {
    if (!el || el.disabled || el.readOnly) return false;
    const style = window.getComputedStyle(el);
    if (style.display === "none" || style.visibility === "hidden") return false;
    const opacity = parseFloat(style.opacity);
    const rect = el.getBoundingClientRect();

    if (!Number.isNaN(opacity) && opacity < 0.2) {
      if (!(allowTransparentOverlay && opacity === 0 && rect.width >= 40 && rect.height >= 20)) {
        return false;
      }
    }
    if (rect.width < 14 || rect.height < 14) return false;
    if (rect.right <= 0 || rect.left >= window.innerWidth) return false;
    if (rect.bottom <= 0 || rect.top >= window.innerHeight) return false;

    let parent = el.parentElement;
    for (let i = 0; i < 8 && parent && parent !== document.body; i++) {
      const ps = window.getComputedStyle(parent);
      if (ps.display === "none" || ps.visibility === "hidden") return false;
      const pop = parseFloat(ps.opacity);
      if (!Number.isNaN(pop) && pop < 0.2) return false;
      if (
        ps.display !== "contents" &&
        (ps.overflow === "hidden" || ps.overflowX === "hidden" || ps.overflowY === "hidden")
      ) {
        const pr = parent.getBoundingClientRect();
        if (pr.width < 10 || pr.height < 10) return false;
      }
      parent = parent.parentElement;
    }
    return true;
  }

  function isInViewport(el) {
    const rect = el.getBoundingClientRect();
    return (
      rect.bottom > 0 &&
      rect.top < window.innerHeight &&
      rect.right > 0 &&
      rect.left < window.innerWidth
    );
  }

  function isCrossOriginSubframe() {
    if (window === window.top) return false;
    try {
      return window.top.location.origin !== window.location.origin;
    } catch (_) {
      return true;
    }
  }

  // Защита от Clickjacking: проверяем, что поле не спрятано полупрозрачным слоем и не перекрыто чужим элементом
  function isInputSafeFromClickjacking(el) {
    if (!el || !isInViewport(el)) return false;

    // Проверяем прозрачность предков
    let cur = el;
    for (let i = 0; i < 10 && cur && cur !== document.documentElement; i++) {
      const st = window.getComputedStyle(cur);
      const op = parseFloat(st.opacity);
      if (!Number.isNaN(op) && op < 0.2) return false;
      cur = cur.parentElement;
    }

    const rect = el.getBoundingClientRect();
    if (rect.width < 14 || rect.height < 14) return false;

    const cx = Math.min(window.innerWidth - 1, Math.max(0, rect.left + rect.width / 2));
    const cy = Math.min(window.innerHeight - 1, Math.max(0, rect.top + rect.height / 2));

    try {
      const topEl = document.elementFromPoint(cx, cy);
      if (!topEl) return true;
      if (topEl === el || el.contains(topEl) || topEl.contains(el)) return true;
      if (widgetHost && (topEl === widgetHost || widgetHost.contains(topEl))) return true;
      // Допускаем декоративные иконки/лейблы внутри общей обёртки самого поля
      if (el.parentElement && el.parentElement.contains(topEl)) return true;
      if (el.parentElement?.parentElement && el.parentElement.parentElement.contains(topEl)) return true;
      return false;
    } catch (_) {
      return true;
    }
  }

  function isInsideModal(el) {
    let cur = el;
    for (let depth = 0; depth < 14 && cur && cur !== document.body && cur !== document.documentElement; depth++) {
      if (cur.tagName === "DIALOG" && cur.open) return true;
      const role = (cur.getAttribute?.("role") || "").toLowerCase();
      if (role === "dialog" || role === "alertdialog") return true;
      if (cur.getAttribute?.("aria-modal") === "true") return true;

      if (cur.nodeType === 1 && !["HEADER", "NAV", "FOOTER"].includes(cur.tagName)) {
        const st = window.getComputedStyle(cur);
        const z = parseInt(st.zIndex, 10);
        if (st.position === "fixed" && !Number.isNaN(z) && z >= 10) {
          const r = cur.getBoundingClientRect();
          if (r.height >= 160 && r.width >= 240) return true;
        }
      }
      cur = cur.parentElement || cur.getRootNode?.()?.host || null;
    }
    return false;
  }

  function setNativeValue(el, value, triggerBlur = false) {
    isProgrammaticFill = true;
    try {
      const prev = el.value;
      el.focus({ preventScroll: true });
      const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")?.set;
      if (setter) setter.call(el, value);
      else el.value = value;

      try {
        const tracker = el._valueTracker;
        if (tracker && typeof tracker.setValue === "function") {
          tracker.setValue(prev === value ? "" : prev);
        }
      } catch (_) {}

      try {
        el.dispatchEvent(new InputEvent("input", { bubbles: true, composed: true, data: value, inputType: "insertText" }));
      } catch (_) {
        el.dispatchEvent(new Event("input", { bubbles: true, composed: true }));
      }
      el.dispatchEvent(new Event("change", { bubbles: true, composed: true }));
      el.dispatchEvent(new KeyboardEvent("keyup", { bubbles: true, composed: true, key: "Unidentified" }));

      if (triggerBlur) {
        el.dispatchEvent(new Event("blur", { bubbles: true }));
      }
    } finally {
      isProgrammaticFill = false;
    }
  }

  function getLabelText(el) {
    const parts = [];
    if (el.labels && el.labels.length > 0) {
      for (const lbl of el.labels) parts.push(lbl.textContent || "");
    }
    const labelledBy = el.getAttribute("aria-labelledby");
    if (labelledBy) {
      for (const id of labelledBy.split(/\s+/)) {
        const node = document.getElementById(id);
        if (node) parts.push(node.textContent || "");
      }
    }
    const describedBy = el.getAttribute("aria-describedby");
    if (describedBy) {
      for (const id of describedBy.split(/\s+/)) {
        const node = document.getElementById(id);
        if (node) parts.push(node.textContent || "");
      }
    }

    if (parts.length === 0) {
      let wrap = el.parentElement;
      for (let depth = 0; depth < 3 && wrap; depth++) {
        // Не выходим за пределы обёртки конкретного поля, если в родителе уже несколько разных полей
        const visibleInputsInside = Array.from(wrap.querySelectorAll("input")).filter((i) => isVisible(i, true));
        if (visibleInputsInside.length > 1 && !visibleInputsInside.every((i) => i.maxLength === 1)) {
          break;
        }
        const siblingLabel = wrap.querySelector("label, [class*='label'], [class*='title']");
        if (siblingLabel && !siblingLabel.contains(el)) {
          const txt = (siblingLabel.textContent || "").trim();
          if (txt && txt.length <= 90) {
            parts.push(txt);
            break;
          }
        }
        const prev = wrap.previousElementSibling;
        if (prev && prev.tagName !== "INPUT" && !prev.querySelector("input")) {
          const txt = (prev.textContent || "").trim();
          if (txt && txt.length <= 90) {
            parts.push(txt);
            break;
          }
        }
        wrap = wrap.parentElement;
      }
    }

    return parts.join(" ").trim();
  }

  function getFieldMeta(el) {
    return [
      el.name || "",
      el.id || "",
      el.placeholder || "",
      el.getAttribute("aria-label") || "",
      el.getAttribute("data-testid") || "",
      el.getAttribute("data-test") || "",
      el.getAttribute("data-e2e") || "",
      el.getAttribute("data-bn-type") || "",
      getLabelText(el)
    ]
      .join(" ")
      .toLowerCase();
  }

  // Находим локальный контейнер ровно одного поля (или одной 6-клеточной группы),
  // не захватывая соседние поля (например, на KuCoin, где Телефон / Почта / Google 2FA идут друг под другом)
  function getOwnFieldBlock(el, group = null) {
    const groupSet = new Set(group || [el]);
    let cur = group ? group[0].parentElement : el.parentElement;
    let best = cur || el;

    for (let depth = 0; depth < 6 && cur && cur !== document.body && cur !== document.documentElement; depth++) {
      const inputsInside = Array.from(cur.querySelectorAll("input")).filter(
        (i) => i.type !== "hidden" && isVisible(i, true)
      );
      const hasForeignInput = inputsInside.some((i) => !groupSet.has(i));
      if (hasForeignInput) break;

      best = cur;
      const txtLen = (cur.innerText || cur.textContent || "").trim().length;
      if (txtLen >= 18 && txtLen <= 280) {
        // Уже захватили и подпись поля, и кнопку "Отправить код" (если она есть)
        if (cur.querySelector("label, button, [role='button'], h1, h2, h3, h4")) {
          break;
        }
      }
      cur = cur.parentElement;
    }

    return best;
  }

  function getOwnBlockText(el, group = null) {
    const block = getOwnFieldBlock(el, group);
    if (!block) return "";
    let text = (block.innerText || block.textContent || "").slice(0, 350);
    // Если заголовок поля лежит прямо перед обёрткой (как previousElementSibling)
    const prev = block.previousElementSibling;
    if (prev && !prev.querySelector("input")) {
      const prevTxt = (prev.innerText || prev.textContent || "").trim();
      if (prevTxt && prevTxt.length <= 120) {
        text = `${prevTxt} ${text}`;
      }
    }
    return text.toLowerCase();
  }

  function blockHasSendCodeButton(el, group = null) {
    const block = getOwnFieldBlock(el, group);
    if (!block) return false;
    const clickables = block.querySelectorAll("button, a, [role='button'], span, div");
    for (const node of clickables) {
      if (node.children.length > 2) continue;
      const txt = (node.textContent || "").trim();
      if (!txt || txt.length > 42) continue;
      if (RE_SEND_CODE_BTN.test(txt)) return true;
    }
    return false;
  }

  function getNearbyContainerText(el) {
    const container =
      el.form ||
      el.closest("dialog, [role='dialog'], [aria-modal='true'], section, main") ||
      el.parentElement?.parentElement;
    if (!container) return "";
    return (container.innerText || container.textContent || "").slice(0, 750).toLowerCase();
  }

  function isLoginUrl() {
    const path = `${location.pathname} ${location.hash}`.toLowerCase();
    return /(login|log-in|signin|sign-in|anmelden|einloggen|auth|passport|oauth|session|sso|account\/login)/i.test(path);
  }

  function isRegistrationUrl() {
    const path = `${location.pathname} ${location.hash}`.toLowerCase();
    return /(register|signup|sign-up|registrier|create.?account|konto.?erstell|registration|forgot|reset.?pass|passwort.?vergess|recover)/i.test(path);
  }

  function isSearchInput(el) {
    if (el.type === "search" || el.getAttribute("role") === "searchbox") return true;
    const meta = getFieldMeta(el);
    return /(^|[^a-zа-яäöüß])(search|query|find|filter|suche|suchen|поиск|найти|фильтр)([^a-zа-яäöüß]|$)/i.test(meta) || el.name === "q";
  }

  function hasLoginContext(el) {
    const ctx = getNearbyContainerText(el);
    return /(войти|войдите|вход|продолжить с email|продолжить|далее|log.?in|sign.?in|continue with email|next|anmelden|einloggen|weiter|password|пароль|passkey)/i.test(ctx);
  }

  function isNewsletterInput(el) {
    if (isInsideModal(el) && hasLoginContext(el)) return false;
    if (el.closest?.("footer")) return true;

    const meta = getFieldMeta(el);
    if (/(newsletter|subscribe|subscription|unsubscribe|рассылк|подпис|новинк|digest)/i.test(meta)) {
      return true;
    }

    const formOrBox = el.form || el.closest?.("section, aside") || el.parentElement?.parentElement;
    if (formOrBox) {
      const boxText = (formOrBox.innerText || formOrBox.textContent || "").slice(0, 450).toLowerCase();
      const looksLikeSub = /(newsletter|subscribe|stay up.?to.?date|get the latest|подпис|рассылк|будьте в курсе|получайте новости)/i.test(boxText);
      const looksLikeAuth = /(войти|войдите|вход|sign.?in|log.?in|anmelden|password|пароль|passkey|продолжить с email|continue with email)/i.test(boxText);
      if (looksLikeSub && !looksLikeAuth) return true;
    }

    return false;
  }

  // Проверяет, является ли поле ЛЮБЫМ полем ввода проверочного кода (SMS, Email-код или Google 2FA).
  // КРИТИЧНО: используется чтобы НИКОГДА не вставлять адрес почты/логин в поле "Код с почты"!
  function isAnyVerificationCodeField(el) {
    if (!el || el.type === "password" || el.type === "email" || el.type === "url") return false;
    const ac = (el.autocomplete || "").toLowerCase();
    if (ac === "one-time-code") return true;

    const meta = getFieldMeta(el);
    if (RE_NON_OTP_CODE.test(meta)) return false;

    if (RE_CODE_FIELD.test(meta)) return true;

    const ph = (el.placeholder || "").trim();
    if (/^[0-9xX•*]{3}[\s-]?[0-9xX•*]{3}$/.test(ph) || /(введите код|код из|enter.*code|code eingeben|6-digit|6-stellig)/i.test(ph)) {
      return true;
    }

    const numericLike =
      el.inputMode === "numeric" ||
      el.type === "number" ||
      /\[0-9\]|\\d/.test(el.pattern || "");
    if (numericLike && el.maxLength >= 4 && el.maxLength <= 8) {
      return true;
    }

    if (blockHasSendCodeButton(el)) {
      return true;
    }

    return false;
  }

  function isExplicitLoginField(el, meta) {
    if (isSearchInput(el)) return false;
    // Защита от KuCoin/OKX: поле "Код подтверждения по эл. почте" НЕ является полем логина!
    if (isAnyVerificationCodeField(el)) return false;

    if (el.type === "email") return true;
    const ac = (el.autocomplete || "").toLowerCase();
    if (ac === "username" || ac === "email") return true;
    const idName = `${el.name || ""} ${el.id || ""}`.toLowerCase();
    if (/(username|user_?name|login|email|e-mail|account|identifier)/i.test(idName)) return true;
    return /(email|e-mail|mailadresse|login|username|user.?name|benutzername|benutzer|konto|sub.?account|unterkonto|account|signin|sign.?in|anmelden|einloggen|identifier|почт|логин|электрон|субаккаунт|аккаунт|пользовател)/i.test(meta);
  }

  function isNonLoginTextInput(el, meta) {
    if (isSearchInput(el) || isNewsletterInput(el) || isAnyVerificationCodeField(el)) return true;
    if (isExplicitLoginField(el, meta)) return false;

    return /(captcha|капча|promo|промокод|gutschein|coupon|купон|refer|empfehl|реферал|invite|приглаш|amount|betrag|сумм|price|preis|цен|quantity|menge|кол-во|(wallet|crypto|deposit|withdraw|shipping|billing|street|home).?address|адрес.?(доставк|кошел|проживан|улиц)|memo|comment|kommentar|комментар|note|notiz|заметк|cvv|cvc|card.?number|kartennummer|postal|plz|zip.?code|индекс)/i.test(meta);
  }

  function isExcludedFromOtp(el, meta) {
    if (isSearchInput(el) || isNewsletterInput(el)) return true;
    if (el.type === "email" || el.type === "password" || el.type === "url") return true;
    if (RE_NON_OTP_CODE.test(meta)) return true;

    const ac = (el.autocomplete || "").toLowerCase();
    if (["username", "email", "current-password", "new-password", "postal-code", "cc-csc", "cc-number", "cc-exp"].includes(ac)) {
      return true;
    }
    if (/(captcha|капча|cvv|cvc|card.?number|kartennummer|postal|plz|zip.?code|индекс|сумма|amount|betrag|price)/i.test(meta)) {
      return true;
    }
    return false;
  }

  function isOtpSingleInput(el) {
    if (!["text", "tel", "number", ""].includes(el.type)) return false;
    const meta = getFieldMeta(el);
    if (isExcludedFromOtp(el, meta)) return false;
    return isAnyVerificationCodeField(el);
  }

  // Точная классификация OTP-поля:
  // "email_sms"     — код с почты или СМС (НИКОГДА не подставлять TOTP и не показывать кнопку 2FA)
  // "totp_explicit" — явно Google Authenticator / TOTP-приложение
  // "otp_generic"   — непонятный 6-значный код (показываем кнопку 2FA по клику, но НИКОГДА не автоподставляем)
  function classifyOtpTarget(el, splitGroup = null) {
    const anchor = splitGroup ? splitGroup[0] : el;
    if (!anchor) return "email_sms";

    // 1. Если рядом с полем есть кнопка "Отправить код / Получить код / Resend" — это 100% SMS или Email!
    if (blockHasSendCodeButton(anchor, splitGroup)) {
      return "email_sms";
    }

    // 2. Сначала проверяем собственные атрибуты и прямой label самого поля
    const meta = getFieldMeta(anchor);
    const metaEmailSms = RE_EMAIL_OR_SMS.test(meta);
    const metaTotp = RE_TOTP_EXPLICIT.test(meta);
    if (metaEmailSms && !metaTotp) return "email_sms";
    if (metaTotp && !metaEmailSms) return "totp_explicit";

    // 3. Проверяем локальный блок вокруг поля
    const localBlockText = getOwnBlockText(anchor, splitGroup);
    const blockEmailSms = RE_EMAIL_OR_SMS.test(localBlockText);
    const blockTotp = RE_TOTP_EXPLICIT.test(localBlockText);

    if (blockEmailSms && !blockTotp) return "email_sms";
    if (blockTotp && !blockEmailSms) return "totp_explicit";
    if (blockTotp && blockEmailSms) return "otp_generic";

    // 4. Если локальный блок пустой (только 6 квадратиков) — смотрим заголовок модалки/формы
    const formText = getNearbyContainerText(anchor);
    const formHasEmailSms = RE_EMAIL_OR_SMS.test(formText);
    const formHasTotp = RE_TOTP_EXPLICIT.test(formText);

    if (formHasEmailSms && !formHasTotp) return "email_sms";
    if (formHasTotp && !formHasEmailSms) return "totp_explicit";

    return "otp_generic";
  }

  function findSplitOtpGroups(inputs) {
    const groups = [];
    const seen = new Set();

    for (const el of inputs) {
      if (seen.has(el)) continue;
      if (!["text", "tel", "number", "password", ""].includes(el.type)) continue;
      const rect = el.getBoundingClientRect();
      const looksSingleChar =
        el.maxLength === 1 ||
        el.autocomplete === "one-time-code" ||
        (rect.width <= 85 && rect.height <= 85);
      if (!looksSingleChar) continue;

      let container = el.parentElement;
      for (let depth = 0; depth < 5 && container; depth++) {
        const candidates = Array.from(container.querySelectorAll("input")).filter((i) => {
          if (!isVisible(i) || !["text", "tel", "number", "password", ""].includes(i.type)) return false;
          const r = i.getBoundingClientRect();
          return i.maxLength === 1 || (r.width <= 85 && r.height <= 85);
        });

        if (candidates.length === 6 || candidates.length === 8) {
          candidates.forEach((c) => seen.add(c));
          groups.push(candidates);
          break;
        }
        container = container.parentElement;
      }
    }
    return groups;
  }

  function isPasswordLikeInput(el) {
    if (el.type === "password") return true;
    const ac = (el.autocomplete || "").toLowerCase();
    return ac === "current-password" || ac === "new-password";
  }

  function isChangePasswordUrl() {
    const path = `${location.pathname} ${location.hash}`.toLowerCase();
    return RE_CHANGE_PW_URL.test(path);
  }

  function classifyPasswordFields(passwordInputs) {
    const n = passwordInputs.length;
    if (n === 0) return { currentPasswordInput: null, newPasswordInputs: [] };
    if (n === 1) {
      const el = passwordInputs[0];
      const ac = (el.autocomplete || "").toLowerCase();
      const meta = getFieldMeta(el);
      if (ac === "new-password" || (RE_NEW_OR_CONFIRM_PW.test(meta) && !RE_CURRENT_PW.test(meta))) {
        return { currentPasswordInput: null, newPasswordInputs: [el] };
      }
      return { currentPasswordInput: el, newPasswordInputs: [] };
    }

    let currentIdx = null;
    const newIndices = [];
    const unclassified = [];

    for (let i = 0; i < n; i++) {
      const el = passwordInputs[i];
      const ac = (el.autocomplete || "").toLowerCase();
      const meta = getFieldMeta(el);
      if (ac === "current-password") {
        if (currentIdx === null) currentIdx = i;
        else unclassified.push(i);
      } else if (ac === "new-password") {
        newIndices.push(i);
      } else if (RE_CURRENT_PW.test(meta) && !RE_NEW_OR_CONFIRM_PW.test(meta)) {
        if (currentIdx === null) currentIdx = i;
        else unclassified.push(i);
      } else if (RE_NEW_OR_CONFIRM_PW.test(meta)) {
        newIndices.push(i);
      } else {
        unclassified.push(i);
      }
    }

    if (n >= 3) {
      if (currentIdx === null && unclassified.includes(0)) {
        currentIdx = 0;
        unclassified.splice(unclassified.indexOf(0), 1);
      }
      for (const idx of unclassified) newIndices.push(idx);
    } else if (n === 2) {
      if (currentIdx !== null) {
        for (const idx of unclassified) newIndices.push(idx);
      } else if (newIndices.length === 1 && unclassified.length === 1) {
        const uIdx = unclassified[0];
        const mIdx = newIndices[0];
        const markedMeta = getFieldMeta(passwordInputs[mIdx]);
        if (uIdx === 0 && RE_CONFIRM_ONLY.test(markedMeta)) {
          newIndices.push(0);
        } else if (uIdx === 0 && isChangePasswordUrl()) {
          currentIdx = 0;
        } else {
          newIndices.push(uIdx);
        }
      } else if (unclassified.length === 2) {
        if (isChangePasswordUrl()) {
          currentIdx = 0;
          newIndices.push(1);
        } else {
          newIndices.push(0, 1);
        }
      }
    }

    const sortedNew = Array.from(new Set(newIndices))
      .filter((i) => i !== currentIdx)
      .sort((a, b) => a - b);

    return {
      currentPasswordInput: currentIdx !== null ? passwordInputs[currentIdx] : null,
      newPasswordInputs: sortedNew.map((i) => passwordInputs[i])
    };
  }

  function findUsernameForPassword(passInput, allInputs, excludedSet) {
    const form = passInput.form;
    const pool = form ? Array.from(form.querySelectorAll("input")).filter((i) => isVisible(i)) : allInputs;
    const idx = pool.indexOf(passInput);
    for (let i = idx - 1; i >= 0; i--) {
      const cand = pool[i];
      if (excludedSet.has(cand) || isPasswordLikeInput(cand)) continue;
      const meta = getFieldMeta(cand);
      if (["email", "text", "tel", ""].includes(cand.type) && !isNonLoginTextInput(cand, meta)) {
        return cand;
      }
    }
    return null;
  }

  function findStandaloneUsernameInput(allInputs, excludedSet, preferredEl = null) {
    const eligible = allInputs.filter((i) => {
      if (excludedSet.has(i) || isPasswordLikeInput(i)) return false;
      if (!["email", "text", "tel", ""].includes(i.type)) return false;
      const meta = getFieldMeta(i);
      return !isNonLoginTextInput(i, meta);
    });

    if (eligible.length === 0) return null;

    const scored = [];
    for (let idx = 0; idx < eligible.length; idx++) {
      const el = eligible[idx];
      const meta = getFieldMeta(el);
      const explicit = isExplicitLoginField(el, meta);
      const inModal = isInsideModal(el);
      const loginCtx = hasLoginContext(el);

      if (!explicit && !(inModal && loginCtx) && !(isLoginUrl() && !isRegistrationUrl() && eligible.length === 1 && loginCtx)) {
        continue;
      }

      let score = 0;
      if (el === preferredEl) score += 200;
      if (inModal) score += 100;
      if (loginCtx) score += 50;
      if (explicit) score += 40;
      if (isInViewport(el)) score += 30;
      if (el.type === "email") score += 15;
      scored.push({ el, score, idx });
    }

    if (scored.length === 0) return null;

    scored.sort((a, b) => (b.score !== a.score ? b.score - a.score : b.idx - a.idx));
    return scored[0].el;
  }

  function isPhoneOnlyField(el) {
    const meta = getFieldMeta(el);
    const hasPhoneHint = el.type === "tel" || /(phone|mobile|telefon|handy|mobilnummer|телефон|мобильн)/i.test(meta);
    const hasEmailOrLoginHint = /(email|e-mail|mail|почт|login|логин|username|benutzer|account|konto|аккаунт|субаккаунт)/i.test(meta);
    return hasPhoneHint && !hasEmailOrLoginHint;
  }

  function detectForms(preferredEl = null) {
    const allDomInputs = queryAllInputs(document);
    const allVisible = allDomInputs.filter((i) => isVisible(i, false));

    const modalInputs = allVisible.filter(isInsideModal);
    const modalHasAuthInput = modalInputs.some(
      (i) => isPasswordLikeInput(i) || isOtpSingleInput(i) || !isNonLoginTextInput(i, getFieldMeta(i))
    );
    const inputs = modalHasAuthInput && (!preferredEl || isInsideModal(preferredEl))
      ? modalInputs
      : allVisible;

    // Собираем ВСЕ OTP-группы и одиночные кодовые поля (включая SMS, Email и Google 2FA)
    const splitOtpGroups = findSplitOtpGroups(inputs);
    const splitSet = new Set(splitOtpGroups.flat());

    const otpTargets = [];
    for (const grp of splitOtpGroups) {
      otpTargets.push({
        kind: classifyOtpTarget(grp[0], grp),
        singleInput: null,
        splitGroup: grp
      });
    }

    for (const el of inputs) {
      if (splitSet.has(el) || isPasswordLikeInput(el)) continue;
      if (isOtpSingleInput(el)) {
        otpTargets.push({
          kind: classifyOtpTarget(el, null),
          singleInput: el,
          splitGroup: null
        });
      }
    }

    if (otpTargets.length === 0) {
      const overlayOtp = allDomInputs.find(
        (i) => !allVisible.includes(i) && isVisible(i, true) && !isPasswordLikeInput(i) && isOtpSingleInput(i)
      );
      if (overlayOtp) {
        otpTargets.push({
          kind: classifyOtpTarget(overlayOtp, null),
          singleInput: overlayOtp,
          splitGroup: null
        });
      }
    }

    // Исключаем ВСЕ кодовые поля (включая Email/SMS коды) из поиска полей логина/пароля
    const otpExcluded = new Set();
    for (const t of otpTargets) {
      if (t.singleInput) otpExcluded.add(t.singleInput);
      if (t.splitGroup) t.splitGroup.forEach((b) => otpExcluded.add(b));
    }

    // Для автоподстановки TOTP подходят ТОЛЬКО поля с явным признаком Authenticator / Google 2FA
    const explicitTotpTargets = otpTargets.filter((t) => t.kind === "totp_explicit");
    const autoTotpTarget = explicitTotpTargets.length === 1 ? explicitTotpTargets[0] : null;

    // Для ручной подстановки из popup — явный TOTP или единственный не-SMS/не-Email OTP
    const manualTotpCandidates = otpTargets.filter((t) => t.kind !== "email_sms");
    let manualTotpTarget = null;
    if (preferredEl) {
      manualTotpTarget = manualTotpCandidates.find(
        (t) => t.singleInput === preferredEl || (t.splitGroup && t.splitGroup.includes(preferredEl))
      ) || null;
    }
    if (!manualTotpTarget) {
      manualTotpTarget = autoTotpTarget || (manualTotpCandidates.length === 1 ? manualTotpCandidates[0] : null);
    }

    const passwordInputs = inputs.filter((i) => isPasswordLikeInput(i) && !otpExcluded.has(i));
    const { currentPasswordInput, newPasswordInputs } = classifyPasswordFields(passwordInputs);
    const isChangePasswordForm = Boolean(currentPasswordInput && newPasswordInputs.length > 0);
    const isNewPasswordOnlyForm = Boolean(!currentPasswordInput && newPasswordInputs.length > 0);
    const isRegistrationLike = !isChangePasswordForm && (isNewPasswordOnlyForm || (!modalHasAuthInput && isRegistrationUrl()));

    const primaryPassword =
      (preferredEl && passwordInputs.includes(preferredEl)
        ? preferredEl
        : currentPasswordInput || passwordInputs[0]) || null;

    const usernameInput = isChangePasswordForm
      ? null
      : primaryPassword
        ? findUsernameForPassword(primaryPassword, inputs, otpExcluded)
        : findStandaloneUsernameInput(inputs, otpExcluded, preferredEl);

    return {
      inputs,
      passwordInputs,
      currentPasswordInput,
      newPasswordInputs,
      isChangePasswordForm,
      isNewPasswordOnlyForm,
      isRegistrationLike,
      primaryPassword,
      usernameInput,
      otpTargets,
      autoTotpTarget,
      manualTotpTarget
    };
  }

  // Строго 1 автоматическая попытка на каждое поле — если сайт очистил поле, НЕ спамим повторно!
  function canAutoFillInput(el) {
    if (!el || userEditedInputs.has(el) || autoFilledOnce.has(el)) return false;
    return el.value.trim() === "";
  }

  function fillOtpTarget(code, target, force = false) {
    if (!code || !target) return 0;
    const { singleInput, splitGroup } = target;
    let filled = 0;

    if (splitGroup && splitGroup.length >= 6) {
      const anyEdited = splitGroup.some((box) => userEditedInputs.has(box));
      const anyHasText = splitGroup.some((box) => box.value.trim() !== "");
      const alreadyDone = splitGroup.some((box) => autoFilledOnce.has(box));
      if (!force && (anyEdited || anyHasText || alreadyDone)) return 0;

      splitGroup.forEach((box) => autoFilledOnce.add(box));

      try {
        const dt = new DataTransfer();
        dt.setData("text/plain", code);
        splitGroup[0].focus({ preventScroll: true });
        splitGroup[0].dispatchEvent(new ClipboardEvent("paste", { bubbles: true, cancelable: true, clipboardData: dt }));
      } catch (_) {}

      const pasteWorked = splitGroup.every((box, idx) => idx >= code.length || box.value === code[idx]);
      if (pasteWorked) {
        return splitGroup.length;
      }

      for (let i = 0; i < splitGroup.length && i < code.length; i++) {
        setNativeValue(splitGroup[i], code[i], false);
        filled++;
      }
      return filled;
    }

    if (singleInput) {
      if (!force && !canAutoFillInput(singleInput)) return 0;
      autoFilledOnce.add(singleInput);
      setNativeValue(singleInput, code, false);
      return 1;
    }

    return 0;
  }

  function fillNewPasswordFields(fields, value, force = false) {
    let count = 0;
    for (const el of fields) {
      if (!el) continue;
      if (force || (canAutoFillInput(el) && isInputSafeFromClickjacking(el))) {
        autoFilledOnce.add(el);
        setNativeValue(el, value, true);
        count++;
      }
    }
    return count;
  }

  function fillLoginTargets(username, password, forms, force = false, previousPassword = "", focusedEl = null) {
    let filled = 0;

    // 1. Форма смены пароля (Текущий пароль + Новый пароль [+ Повтор нового пароля])
    if (forms.isChangePasswordForm && password) {
      const curEl = forms.currentPasswordInput;
      const newEls = forms.newPasswordInputs;

      if (force && focusedEl && newEls.includes(focusedEl)) {
        return fillNewPasswordFields(newEls, password, true);
      }
      if (force && focusedEl && focusedEl === curEl) {
        const valToUse = previousPassword || password;
        autoFilledOnce.add(curEl);
        setNativeValue(curEl, valToUse, true);
        return 1;
      }

      const curVal = curEl ? curEl.value : "";

      if (!curVal) {
        // Текущий пароль пуст
        const oldVal = previousPassword || password;
        if (force || (canAutoFillInput(curEl) && isInputSafeFromClickjacking(curEl))) {
          autoFilledOnce.add(curEl);
          setNativeValue(curEl, oldVal, true);
          filled++;
        }
        // Если пользователь только что сохранил новый пароль в SovKey (< 30 мин), заполняем и новые поля!
        if (previousPassword && previousPassword !== password) {
          filled += fillNewPasswordFields(newEls, password, force);
        }
      } else if (curVal !== password) {
        // В поле «Текущий пароль» уже введён старый пароль, а в SovKey уже сохранён НОВЫЙ — заполняем оба новых поля!
        filled += fillNewPasswordFields(newEls, password, force);
      }

      return filled;
    }

    // 2. Форма регистрации / сброса пароля (только Новый + Повтор, без текущего)
    if (forms.isNewPasswordOnlyForm && password) {
      if (forms.usernameInput && username && force) {
        autoFilledOnce.add(forms.usernameInput);
        setNativeValue(forms.usernameInput, username, false);
        filled++;
      }
      if (force) {
        filled += fillNewPasswordFields(forms.newPasswordInputs, password, true);
      }
      return filled;
    }

    // 3. Обычная форма входа
    if (forms.usernameInput && username) {
      const skipPhoneMismatch = !force && username.includes("@") && isPhoneOnlyField(forms.usernameInput);
      if (!skipPhoneMismatch && (force || canAutoFillInput(forms.usernameInput))) {
        autoFilledOnce.add(forms.usernameInput);
        setNativeValue(forms.usernameInput, username, false);
        filled++;
      }
    }

    if (forms.primaryPassword && password && (force || !forms.isRegistrationLike)) {
      if (force || canAutoFillInput(forms.primaryPassword)) {
        autoFilledOnce.add(forms.primaryPassword);
        setNativeValue(forms.primaryPassword, password, false);
        filled++;
      }
    }

    return filled;
  }

  function pickLoginCandidate(matches, needPassword) {
    if (matches.length === 0) return null;
    const pool = needPassword
      ? matches.filter((m) => m.hasPassword)
      : matches.filter((m) => (m.username || m.hasPassword) && !(m.ssoProvider && !m.hasPassword));
    if (pool.length === 0) return null;

    if (pageState.preferredItemId) {
      const preferred = pool.find((m) => m.id === pageState.preferredItemId);
      if (preferred) return preferred;
    }

    if (pool.length === 1) return pool[0];

    const withPass = pool.filter((m) => m.hasPassword);
    if (withPass.length === 1) return withPass[0];

    if (!needPassword) {
      const uniqueUsers = new Set(pool.map((m) => (m.username || "").toLowerCase()).filter(Boolean));
      if (uniqueUsers.size === 1) return withPass[0] || pool[0];
    }

    return null;
  }

  function pickTotpCandidate(matches) {
    const pool = matches.filter((m) => m.hasTotp);
    if (pool.length === 0) return null;
    if (pageState.preferredItemId) {
      const preferred = pool.find((m) => m.id === pageState.preferredItemId);
      if (preferred) return preferred;
    }
    return pool.length === 1 ? pool[0] : null;
  }

  function isOtpTargetSafe(otpTarget) {
    if (!otpTarget) return false;
    if (otpTarget.splitGroup) {
      return otpTarget.splitGroup.length > 0 && otpTarget.splitGroup.every((b) => isInputSafeFromClickjacking(b));
    }
    return isInputSafeFromClickjacking(otpTarget.singleInput);
  }

  async function runAutoFill() {
    if (pageState.locked || pageState.matches.length === 0) return;
    if (isCrossOriginSubframe()) return;

    const forms = detectForms();

    // Напоминание о способе входа через Google / Microsoft / Apple и др. на странице входа
    if (window === window.top && ssoReminderDismissedUrl !== location.href && ssoReminderShownUrl !== location.href) {
      const ssoMatch = pageState.matches.find((m) => m.ssoProvider);
      if (ssoMatch) {
        const hasAuthSurface =
          Boolean(forms.usernameInput || forms.primaryPassword) ||
          isLoginUrl() ||
          Boolean(findSsoButtonOnPage(ssoMatch.ssoProvider));
        if (hasAuthSurface) {
          ssoReminderShownUrl = location.href;
          showSsoReminder(ssoMatch, pageState.ui);
        }
      }
    }
    const loginItem = pickLoginCandidate(pageState.matches, Boolean(forms.primaryPassword));

    // 1. Автоподстановка логина и пароля (включая старый/новый пароль на форме смены пароля)
    if (pageState.settings.autoFillLogin && !forms.isRegistrationLike && loginItem) {
      const wantUser =
        Boolean(forms.usernameInput && loginItem.username) &&
        !(loginItem.username.includes("@") && isPhoneOnlyField(forms.usernameInput)) &&
        canAutoFillInput(forms.usernameInput) &&
        isInputSafeFromClickjacking(forms.usernameInput);

      const wantPass = forms.isChangePasswordForm
        ? Boolean(loginItem.hasPassword) &&
          ((canAutoFillInput(forms.currentPasswordInput) && isInputSafeFromClickjacking(forms.currentPasswordInput)) ||
            (Boolean(forms.currentPasswordInput?.value) &&
              forms.newPasswordInputs.some((el) => canAutoFillInput(el) && isInputSafeFromClickjacking(el))))
        : Boolean(forms.primaryPassword && loginItem.hasPassword) &&
          canAutoFillInput(forms.primaryPassword) &&
          isInputSafeFromClickjacking(forms.primaryPassword);

      if (wantUser || wantPass) {
        try {
          const creds = await ext.runtime.sendMessage({
            type: "GET_CREDENTIALS",
            itemId: loginItem.id,
            wantPassword: wantPass,
            wantTotp: false
          });
          if (creds?.ok) {
            fillLoginTargets(
              wantUser ? creds.username : "",
              wantPass ? creds.password : "",
              forms,
              false,
              creds.previousPassword || ""
            );
          }
        } catch (_) {}
      }
    }

    // 2. Автоподстановка 2FA (выключена по умолчанию; если включена вручную — только в явный Authenticator,
    //    с человеческой паузой и строго 1 раз на страницу, без циклов при отказе)
    const totpItem = pickTotpCandidate(pageState.matches);
    const target = forms.autoTotpTarget;
    if (pageState.settings.autoFillTotp && target && totpItem && totpAutoFilledOnUrl !== location.href) {
      const otpReady =
        isOtpTargetSafe(target) &&
        (target.splitGroup
          ? !target.splitGroup.some((b) => userEditedInputs.has(b) || autoFilledOnce.has(b) || b.value.trim() !== "")
          : canAutoFillInput(target.singleInput));

      if (otpReady && !totpDelayTimer) {
        const scheduledUrl = location.href;
        totpDelayTimer = setTimeout(async () => {
          totpDelayTimer = null;
          if (location.href !== scheduledUrl || totpAutoFilledOnUrl === scheduledUrl) return;
          const freshForms = detectForms();
          const freshTarget = freshForms.autoTotpTarget;
          if (!freshTarget || !isOtpTargetSafe(freshTarget)) return;

          const stillReady = freshTarget.splitGroup
            ? !freshTarget.splitGroup.some((b) => userEditedInputs.has(b) || autoFilledOnce.has(b) || b.value.trim() !== "")
            : canAutoFillInput(freshTarget.singleInput);
          if (!stillReady) return;

          try {
            const creds = await ext.runtime.sendMessage({
              type: "GET_CREDENTIALS",
              itemId: totpItem.id,
              wantPassword: false,
              wantTotp: true
            });
            if (creds?.ok && creds.totpCode) {
              totpAutoFilledOnUrl = scheduledUrl;
              fillOtpTarget(creds.totpCode, freshTarget, false);
            }
          } catch (_) {}
        }, TOTP_AUTOFILL_DELAY_MS);
      }
    }
  }

  function resolveTheme(pref) {
    if (pref === "light" || pref === "dark") return pref;
    return window.matchMedia?.("(prefers-color-scheme: light)")?.matches ? "light" : "dark";
  }

  function ensureWidget() {
    if (widgetHost) return;
    widgetHost = document.createElement("div");
    widgetHost.id = "vaultkey-inline-host";
    widgetHost.style.cssText = "position:fixed;top:0;left:0;z-index:2147483647;pointer-events:none;";
    widgetShadow = widgetHost.attachShadow({ mode: "closed" });

    const style = document.createElement("style");
    style.textContent = `
      * { box-sizing: border-box; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; }
      .vk-wrap {
        position: fixed; pointer-events: auto;
        --w-bg: #141925; --w-hover: #1f2739; --w-btn-hover: #1e2940;
        --w-border: #2e3850; --w-btn-border: #354159; --w-sep: #222a3c;
        --w-text: #f1f5f9; --w-btn-text: #dbeafe; --w-sub: #94a3b8;
        --w-info: #cbd5e1; --w-tag-text: #4ade80;
      }
      .vk-wrap[data-theme="light"] {
        --w-bg: #ffffff; --w-hover: #eef3fa; --w-btn-hover: #e5eefc;
        --w-border: #cbd5e1; --w-btn-border: #94a3b8; --w-sep: #e2e8f0;
        --w-text: #0f172a; --w-btn-text: #1e3a8a; --w-sub: #475569;
        --w-info: #334155; --w-tag-text: #15803d;
      }
      .vk-btn {
        display: inline-flex; align-items: center; gap: 5px;
        height: 24px; padding: 0 8px; border-radius: 6px;
        border: 1px solid var(--w-btn-border); background: var(--w-bg); color: var(--w-btn-text);
        font-size: 11px; font-weight: 600; cursor: pointer;
        box-shadow: 0 4px 14px rgba(0,0,0,0.22);
      }
      .vk-btn:hover { background: var(--w-btn-hover); border-color: #4f8cff; }
      .vk-dot { width: 7px; height: 7px; border-radius: 50%; background: #4f8cff; }
      .vk-dot.locked { background: #f59e0b; }
      .vk-menu {
        margin-top: 4px; min-width: 220px; max-width: 280px;
        background: var(--w-bg); border: 1px solid var(--w-border); border-radius: 9px;
        box-shadow: 0 12px 28px rgba(0,0,0,0.32); overflow: hidden;
      }
      .vk-item {
        width: 100%; text-align: start; background: transparent; border: none;
        border-bottom: 1px solid var(--w-sep); padding: 8px 10px; cursor: pointer;
        display: flex; flex-direction: column; gap: 2px; color: var(--w-text);
      }
      .vk-item:last-child { border-bottom: none; }
      .vk-item:hover { background: var(--w-hover); }
      .vk-title { font-size: 12px; font-weight: 600; display: flex; align-items: center; justify-content: space-between; gap: 6px; }
      .vk-sub { font-size: 11px; color: var(--w-sub); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
      .vk-tag { font-size: 9px; padding: 1px 4px; border-radius: 4px; background: rgba(34,197,94,0.16); color: var(--w-tag-text); }
      .vk-info { padding: 8px 10px; font-size: 11.5px; color: var(--w-info); }
    `;

    const container = document.createElement("div");
    container.className = "vk-wrap";
    container.style.display = "none";
    widgetShadow.append(style, container);
    document.documentElement.appendChild(widgetHost);
  }

  function hideWidget() {
    if (!widgetShadow) return;
    const wrap = widgetShadow.querySelector(".vk-wrap");
    if (wrap) wrap.style.display = "none";
  }

  function positionWidget(anchorEl) {
    if (!widgetShadow || !anchorEl) return;
    const wrap = widgetShadow.querySelector(".vk-wrap");
    if (!wrap) return;

    const rect = anchorEl.getBoundingClientRect();
    if (rect.width === 0 || rect.height === 0) {
      hideWidget();
      return;
    }

    const top = Math.max(4, rect.top + (rect.height - 24) / 2);
    const left = Math.min(window.innerWidth - 96, Math.max(4, rect.right - 88));
    wrap.style.top = `${top}px`;
    wrap.style.left = `${left}px`;
    wrap.style.display = "block";
  }

  async function fillFromMenu(item) {
    if (item.ssoProvider && !item.hasPassword && activeFieldKind !== "otp") {
      hideWidget();
      showSsoReminder(item, pageState.ui);
      const btn = findSsoButtonOnPage(item.ssoProvider);
      if (btn) highlightElementOnPage(btn, SSO_META[item.ssoProvider]?.color || "#2563eb");
      return;
    }

    const forms = detectForms(activeField);
    const wantOtp = activeFieldKind === "otp";
    const wantPass = activeFieldKind === "password" || Boolean(forms.primaryPassword);

    try {
      const creds = await ext.runtime.sendMessage({
        type: "GET_CREDENTIALS",
        itemId: item.id,
        wantPassword: wantPass,
        wantTotp: wantOtp
      });
      if (!creds?.ok) return;

      pageState.preferredItemId = item.id;

      if (activeFieldKind === "otp") {
        const target = activeOtpGroup
          ? { singleInput: null, splitGroup: activeOtpGroup }
          : { singleInput: activeField, splitGroup: null };
        fillOtpTarget(creds.totpCode, target, true);
      } else if (activeFieldKind === "password" && forms.newPasswordInputs.includes(activeField)) {
        fillNewPasswordFields(forms.newPasswordInputs, creds.password, true);
      } else if (activeFieldKind === "password" && forms.isChangePasswordForm && activeField === forms.currentPasswordInput) {
        setNativeValue(activeField, creds.previousPassword || creds.password, true);
      } else if (activeFieldKind === "login" && !forms.primaryPassword) {
        setNativeValue(activeField, creds.username, true);
      } else if (activeFieldKind === "password" && !forms.usernameInput) {
        setNativeValue(activeField, creds.password, true);
      } else {
        fillLoginTargets(creds.username, creds.password, forms, true, creds.previousPassword || "", activeField);
      }
      hideWidget();
    } catch (_) {}
  }

  function showWidgetForField(el, kind, otpGroup = null) {
    if (!pageState.settings.showInlineWidget) return;
    if (!pageState.locked && pageState.matches.length === 0) return;
    if (!isInputSafeFromClickjacking(el)) {
      hideWidget();
      return;
    }

    activeField = el;
    activeFieldKind = kind;
    activeOtpGroup = otpGroup;
    ensureWidget();

    const wrap = widgetShadow.querySelector(".vk-wrap");
    wrap.setAttribute("data-theme", resolveTheme(pageState.ui?.theme || pageState.settings?.theme));
    wrap.dir = pageState.ui?.dir || "ltr";
    wrap.textContent = "";

    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = "vk-btn";

    const dot = document.createElement("span");
    dot.className = pageState.locked ? "vk-dot locked" : "vk-dot";
    const label = document.createElement("span");
    label.textContent = kind === "otp" ? "2FA" : kind === "password" ? (pageState.ui?.widgetPassword || "Password") : "SovKey";
    btn.append(dot, label);

    const menu = document.createElement("div");
    menu.className = "vk-menu";
    menu.style.display = "none";

    const list = pageState.locked
      ? []
      : kind === "otp"
        ? pageState.matches.filter((m) => m.hasTotp)
        : kind === "password"
          ? pageState.matches.filter((m) => m.hasPassword)
          : pageState.matches;

    if (pageState.locked) {
      const info = document.createElement("div");
      info.className = "vk-info";
      info.textContent = pageState.ui?.widgetLockedInfo || "Vault is locked. Click the SovKey icon on the toolbar.";
      menu.appendChild(info);
    } else {
      if (list.length === 0) {
        hideWidget();
        return;
      }

      for (const item of list) {
        const row = document.createElement("button");
        row.type = "button";
        row.className = "vk-item";

        const title = document.createElement("div");
        title.className = "vk-title";
        const nameSpan = document.createElement("span");
        nameSpan.textContent = item.name;
        title.appendChild(nameSpan);
        if (item.ssoProvider) {
          const ssoTag = document.createElement("span");
          ssoTag.className = "vk-tag";
          const sm = SSO_META[item.ssoProvider];
          if (sm) {
            ssoTag.style.background = sm.bg;
            ssoTag.style.color = sm.color;
          }
          ssoTag.textContent = getSsoLabel(item.ssoProvider, pageState.ui);
          title.appendChild(ssoTag);
        }
        if (item.hasTotp) {
          const tag = document.createElement("span");
          tag.className = "vk-tag";
          tag.textContent = "2FA";
          title.appendChild(tag);
        }

        const sub = document.createElement("div");
        sub.className = "vk-sub";
        sub.textContent = item.username || pageState.ui?.noLogin || "No login";

        row.append(title, sub);
        row.addEventListener("mousedown", (e) => {
          if (!e.isTrusted) return;
          e.preventDefault();
          if (activeField && !isInputSafeFromClickjacking(activeField)) {
            hideWidget();
            return;
          }
          fillFromMenu(item);
        });
        menu.appendChild(row);
      }
    }

    btn.addEventListener("mousedown", (e) => {
      if (!e.isTrusted) return;
      e.preventDefault();
      if (activeField && !isInputSafeFromClickjacking(activeField)) {
        hideWidget();
        return;
      }
      if (!pageState.locked && list.length === 1) {
        fillFromMenu(list[0]);
      } else {
        menu.style.display = menu.style.display === "none" ? "block" : "none";
      }
    });

    wrap.append(btn, menu);
    positionWidget(otpGroup ? otpGroup[otpGroup.length - 1] : el);
  }

  async function refreshAndFill() {
    try {
      const res = await ext.runtime.sendMessage({ type: "GET_PAGE_STATUS" });
      if (!res?.ok) return;
      pageState = res;
      await runAutoFill();
    } catch (_) {}
  }

  function scheduleScan(delay = LOGIN_AUTOFILL_DELAY_MS) {
    clearTimeout(scanTimer);
    scanTimer = setTimeout(refreshAndFill, delay);
  }

  document.addEventListener(
    "input",
    (e) => {
      if (e.isTrusted && !isProgrammaticFill && e.target instanceof HTMLInputElement) {
        const el = e.target;
        userEditedInputs.add(el);
        if (isPasswordLikeInput(el)) {
          typedLogin.password = el.value;
          typedLogin.hasTypedPassword = el.value.length >= 2;
          typedLogin.lastPasswordEl = el;
        } else if (!isAnyVerificationCodeField(el) && !isSearchInput(el) && isExplicitLoginField(el, getFieldMeta(el))) {
          const val = el.value.trim();
          if (val) typedLogin.username = val;
        }
      }
    },
    true
  );

  // Спокойная перепроверка после перехода между шагами входа (без шквала повторных вставок)
  document.addEventListener(
    "click",
    (e) => {
      const btn = e.target?.closest?.("button, a, [role='button'], input[type='submit']");
      if (
        btn &&
        !(widgetHost && widgetHost.contains(btn)) &&
        !(saveBarHost && saveBarHost.contains(btn)) &&
        !(ssoReminderHost && ssoReminderHost.contains(btn))
      ) {
        if (e.isTrusted) {
          const ssoProv = detectSsoProviderFromElement(btn);
          if (ssoProv) {
            ext.runtime
              .sendMessage({
                type: "REPORT_SSO_CLICK",
                provider: ssoProv,
                title: document.title || ""
              })
              .then((res) => {
                if (res?.ok && res.pending && window === window.top) {
                  setTimeout(() => showSaveBar(res.pending, res.ui), 1800);
                }
              })
              .catch(() => {});
          }
        }
        if (typedLogin.hasTypedPassword) {
          triggerLoginSubmitReport();
        }
        scheduleScan(1100);
      }
    },
    true
  );

  document.addEventListener(
    "submit",
    () => {
      if (typedLogin.hasTypedPassword) {
        triggerLoginSubmitReport();
      }
      scheduleScan(1100);
    },
    true
  );

  document.addEventListener(
    "keydown",
    (e) => {
      if (e.key === "Escape") {
        hideWidget();
        closeSaveBar();
        closeSsoReminder();
      } else if (e.key === "Enter" && e.target instanceof HTMLInputElement) {
        if (typedLogin.hasTypedPassword && isPasswordLikeInput(e.target)) {
          triggerLoginSubmitReport();
        }
        scheduleScan(1100);
      }
    },
    true
  );

  window.addEventListener("popstate", () => scheduleScan(900));
  window.addEventListener("hashchange", () => scheduleScan(900));

  // При клике / фокусе в поле — ТОЛЬКО показываем кнопку SovKey / 2FA, НИКОГДА не вбиваем код мгновенно
  document.addEventListener("focusin", async (e) => {
    if (isProgrammaticFill) return;
    const el = e.target;
    if (!(el instanceof HTMLInputElement) || !isVisible(el, true)) return;

    const forms = detectForms(el);
    let kind = null;
    let otpGroup = null;

    const matchedOtp = forms.otpTargets.find(
      (t) => t.singleInput === el || (t.splitGroup && t.splitGroup.includes(el))
    );

    if (matchedOtp) {
      // На полях SMS / Email-кода кнопку 2FA вообще не показываем, чтобы случайно не воткнуть туда TOTP
      if (matchedOtp.kind === "email_sms") {
        hideWidget();
        return;
      }
      kind = "otp";
      otpGroup = matchedOtp.splitGroup;
    } else if (isPasswordLikeInput(el)) {
      kind = "password";
    } else if (
      el === forms.usernameInput ||
      (!isNewsletterInput(el) && isExplicitLoginField(el, getFieldMeta(el)))
    ) {
      kind = "login";
    }

    if (!kind) {
      hideWidget();
      return;
    }

    try {
      const res = await ext.runtime.sendMessage({ type: "GET_PAGE_STATUS" });
      if (res?.ok) pageState = res;
    } catch (_) {}

    showWidgetForField(el, kind, otpGroup);
  });

  document.addEventListener("mousedown", (e) => {
    if (widgetHost && !widgetHost.contains(e.target) && e.target !== activeField) {
      hideWidget();
    }
  });

  window.addEventListener(
    "scroll",
    () => {
      if (activeField) positionWidget(activeOtpGroup ? activeOtpGroup[activeOtpGroup.length - 1] : activeField);
    },
    true
  );

  window.addEventListener("resize", hideWidget);
  window.addEventListener("focus", () => scheduleScan(450));

  // Ручная подстановка из popup (кнопка волшебной палочки)

  // --- Explicit Click-to-Autofill for Payment Cards (SovKey v2.1.0) ---
  // Security: NEVER auto-fills silently on page load; ONLY runs on explicit user action (FILL_CARD).
  function setNativeSelectValue(sel, targetMonthOrYear, isMonth) {
    if (!sel || !sel.options) return false;
    const raw = String(targetMonthOrYear || "").trim();
    if (!raw) return false;
    const num = parseInt(raw, 10);
    const pad2 = String(num).padStart(2, "0");
    const full4 = !isMonth && raw.length === 2 ? `20${raw}` : raw;

    for (const opt of sel.options) {
      const ov = String(opt.value || "").trim();
      const ot = String(opt.textContent || "").trim();
      if (isMonth) {
        if (ov === pad2 || ov === String(num) || ot === pad2 || ot === String(num) || ot.startsWith(`${pad2} `) || ot.startsWith(`${pad2}-`)) {
          sel.value = opt.value;
          sel.dispatchEvent(new Event("input", { bubbles: true }));
          sel.dispatchEvent(new Event("change", { bubbles: true }));
          return true;
        }
      } else {
        if (ov === full4 || ov === pad2 || ot === full4 || ot === pad2) {
          sel.value = opt.value;
          sel.dispatchEvent(new Event("input", { bubbles: true }));
          sel.dispatchEvent(new Event("change", { bubbles: true }));
          return true;
        }
      }
    }
    return false;
  }

  function fillPaymentCardOnPage(card) {
    if (!card) return 0;
    const number = String(card.number || "").replace(/\D/g, "");
    const holder = String(card.holder || "").trim();
    const expMonth = String(card.expMonth || "").replace(/\D/g, "").padStart(2, "0").slice(-2);
    const expYear2 = String(card.expYear || "").replace(/\D/g, "").slice(-2);
    const expYear4 = expYear2 ? `20${expYear2}` : "";
    const cvv = String(card.cvv || "").replace(/\D/g, "");

    const els = Array.from(document.querySelectorAll("input, select")).filter((el) => {
      if (el.disabled || el.readOnly) return false;
      const t = (el.type || "").toLowerCase();
      if (el.tagName === "INPUT" && ["hidden", "submit", "button", "checkbox", "radio", "file", "image", "reset"].includes(t)) {
        return false;
      }
      return isVisible(el, true);
    });

    const metaOf = (el) =>
      [
        el.getAttribute("autocomplete") || "",
        el.name || "",
        el.id || "",
        el.placeholder || "",
        el.getAttribute("aria-label") || "",
        el.getAttribute("data-elements-stable-field-name") || ""
      ]
        .join(" ")
        .toLowerCase();

    let filled = 0;
    let filledNum = false, filledHolder = false, filledExp = false, filledExpM = false, filledExpY = false, filledCvv = false;

    for (const el of els) {
      const ac = (el.getAttribute("autocomplete") || "").toLowerCase();
      const meta = metaOf(el);

      if (!filledNum && number && el.tagName === "INPUT" && (ac.includes("cc-number") || /(card.?num|cc.?num|pan\b|номер.?карт|карт[аы])/.test(meta)) && !/(cvv|cvc|csc|exp|month|year|holder|name|срок)/.test(meta)) {
        setNativeValue(el, number, true);
        filledNum = true;
        filled++;
        continue;
      }
      if (!filledCvv && cvv && el.tagName === "INPUT" && (ac.includes("cc-csc") || /(cvv|cvc|csc|security.?code|код.?безопасн)/.test(meta))) {
        setNativeValue(el, cvv, true);
        filledCvv = true;
        filled++;
        continue;
      }
      if (!filledExpM && expMonth && (ac.includes("cc-exp-month") || /(exp.?month|card.?month|cc.?month|месяц)/.test(meta))) {
        if (el.tagName === "SELECT") {
          if (setNativeSelectValue(el, expMonth, true)) { filledExpM = true; filled++; }
        } else {
          setNativeValue(el, expMonth, true);
          filledExpM = true;
          filled++;
        }
        continue;
      }
      if (!filledExpY && expYear2 && (ac.includes("cc-exp-year") || /(exp.?year|card.?year|cc.?year|год)/.test(meta))) {
        if (el.tagName === "SELECT") {
          if (setNativeSelectValue(el, expYear2, false)) { filledExpY = true; filled++; }
        } else {
          const maxLen = Number(el.maxLength) || 0;
          setNativeValue(el, maxLen === 4 ? expYear4 : expYear2, true);
          filledExpY = true;
          filled++;
        }
        continue;
      }
      if (!filledExp && expMonth && expYear2 && el.tagName === "INPUT" && (ac === "cc-exp" || /(expir|mm\s*\/\s*yy|mm\s*\/\s*aa|мм\s*\/\s*гг|срок.?действ|valid.?thru)/.test(meta))) {
        setNativeValue(el, `${expMonth}/${expYear2}`, true);
        filledExp = true;
        filled++;
        continue;
      }
      if (!filledHolder && holder && el.tagName === "INPUT" && (ac.includes("cc-name") || /(card.?holder|cc.?name|name.?on.?card|владел|держател|имя.?на.?карт)/.test(meta))) {
        setNativeValue(el, holder, true);
        filledHolder = true;
        filled++;
      }
    }

    if (filled === 0 && number && document.activeElement instanceof HTMLInputElement && isVisible(document.activeElement, true)) {
      setNativeValue(document.activeElement, number, true);
      filled = 1;
    }
    return filled;
  }


  // --- Explicit Click-to-Autofill for Identity / Address (SovKey v2.3.0) ---
  // Security: NEVER auto-fills silently on page load; ONLY runs on explicit user action (FILL_IDENTITY).
  function fillIdentityOnPage(idObj) {
    if (!idObj) return 0;
    const fullName = String(idObj.fullName || "").trim();
    const nameParts = fullName.split(/\s+/).filter(Boolean);
    const firstName = nameParts[0] || "";
    const lastName = nameParts.length > 1 ? nameParts.slice(1).join(" ") : "";
    const email = String(idObj.email || "").trim();
    const phone = String(idObj.phone || "").trim();
    const company = String(idObj.company || "").trim();
    const address = String(idObj.address || "").trim();
    const city = String(idObj.city || "").trim();
    const postalCode = String(idObj.postalCode || "").trim();
    const country = String(idObj.country || "").trim();

    const els = Array.from(document.querySelectorAll("input, textarea")).filter((el) => {
      if (el.disabled || el.readOnly) return false;
      const t = (el.type || "").toLowerCase();
      if (el.tagName === "INPUT" && ["hidden", "submit", "button", "checkbox", "radio", "file", "image", "reset", "password"].includes(t)) {
        return false;
      }
      return isVisible(el, true);
    });

    const metaOf = (el) =>
      [
        el.getAttribute("autocomplete") || "",
        el.name || "",
        el.id || "",
        el.placeholder || "",
        el.getAttribute("aria-label") || ""
      ]
        .join(" ")
        .toLowerCase();

    let filled = 0;
    const used = new Set();

    for (const el of els) {
      const ac = (el.getAttribute("autocomplete") || "").toLowerCase();
      const meta = metaOf(el);
      const t = (el.type || "").toLowerCase();

      if (!used.has("email") && email && (t === "email" || ac === "email" || /(^|[^a-z])(e-?mail|почт)([^a-z]|$)/.test(meta))) {
        setNativeValue(el, email, true);
        used.add("email");
        filled++;
        continue;
      }
      if (!used.has("phone") && phone && (t === "tel" || ac.includes("tel") || /(phone|mobile|телефон|тел\b)/.test(meta))) {
        setNativeValue(el, phone, true);
        used.add("phone");
        filled++;
        continue;
      }
      if (!used.has("given") && firstName && (ac === "given-name" || /(first.?name|given.?name|fname|имя\b)/.test(meta)) && !/(last|surname|family|фамил|card|карт)/.test(meta)) {
        setNativeValue(el, firstName, true);
        used.add("given");
        filled++;
        continue;
      }
      if (!used.has("family") && lastName && (ac === "family-name" || /(last.?name|family.?name|surname|lname|фамил)/.test(meta))) {
        setNativeValue(el, lastName, true);
        used.add("family");
        filled++;
        continue;
      }
      if (!used.has("name") && !used.has("given") && fullName && (ac === "name" || /(full.?name|your.?name|фио)/.test(meta)) && !/(user|login|card|карт|comp|org)/.test(meta)) {
        setNativeValue(el, fullName, true);
        used.add("name");
        filled++;
        continue;
      }
      if (!used.has("company") && company && (ac === "organization" || /(company|organization|org.?name|компан|организац)/.test(meta))) {
        setNativeValue(el, company, true);
        used.add("company");
        filled++;
        continue;
      }
      if (!used.has("postal") && postalCode && (ac === "postal-code" || /(postal|zip.?code|\bzip\b|индекс)/.test(meta))) {
        setNativeValue(el, postalCode, true);
        used.add("postal");
        filled++;
        continue;
      }
      if (!used.has("city") && city && (ac === "address-level2" || /(city|town|locality|город)/.test(meta))) {
        setNativeValue(el, city, true);
        used.add("city");
        filled++;
        continue;
      }
      if (!used.has("country") && country && (ac === "country-name" || ac === "country" || /(country|страна)/.test(meta))) {
        setNativeValue(el, country, true);
        used.add("country");
        filled++;
        continue;
      }
      if (!used.has("address") && address && (ac === "street-address" || ac === "address-line1" || /(street|address|адрес|улиц)/.test(meta)) && !/(email|почт|city|город|zip|postal|индекс|country|стран)/.test(meta)) {
        setNativeValue(el, address, true);
        used.add("address");
        filled++;
      }
    }

    if (filled === 0 && (fullName || email) && document.activeElement instanceof HTMLInputElement && isVisible(document.activeElement, true)) {
      setNativeValue(document.activeElement, fullName || email, true);
      filled = 1;
    }
    return filled;
  }

  const onManualMessage = (msg) => {
    if (msg?.type === "INSERT_GENERATED_PASSWORD" && msg.password) {
      const target = document.activeElement;
      if (target instanceof HTMLInputElement && isVisible(target, true) && !isSearchInput(target)) {
        setNativeValue(target, msg.password, false);
        typedLogin.password = msg.password;
        typedLogin.hasTypedPassword = true;
        typedLogin.lastPasswordEl = target;
      } else if (target instanceof HTMLTextAreaElement) {
        target.value = msg.password;
        target.dispatchEvent(new Event("input", { bubbles: true }));
      }
      if (navigator.clipboard?.writeText) {
        navigator.clipboard.writeText(msg.password).catch(() => {});
      }
      showPageToast(msg.ui?.pageToastPassGen || "Strong password inserted & copied", msg.ui);
      return { ok: true, filled: 1 };
    }

    if (msg?.type === "CLEAR_CLIPBOARD") {
      if (document.hasFocus() && navigator.clipboard?.writeText) {
        navigator.clipboard.writeText("").catch(() => {});
      }
      return { ok: true, filled: 1 };
    }

    if (msg?.type === "SHOW_SSO_REMINDER" && msg.match) {
      if (window === window.top) showSsoReminder(msg.match, msg.ui);
      return { ok: true, filled: 1 };
    }

    if (msg?.type === "SHOW_PAGE_TOAST") {
      if (window === window.top) showPageToast(msg.text, msg.ui);
      return { ok: true, filled: 1 };
    }

    if (msg?.type === "HOTKEY_PICKER") {
      const focused = document.activeElement instanceof HTMLInputElement ? document.activeElement : null;
      const forms = detectForms(focused);
      const target =
        focused ||
        forms.primaryPassword ||
        forms.usernameInput ||
        forms.manualTotpTarget?.singleInput ||
        forms.manualTotpTarget?.splitGroup?.[0] ||
        null;
      if (!target) return { ok: true, filled: 0 };

      let kind = "login";
      let otpGroup = null;
      const matchedOtp = forms.otpTargets.find(
        (t) => t.singleInput === target || (t.splitGroup && t.splitGroup.includes(target))
      );
      if (matchedOtp && matchedOtp.kind !== "email_sms") {
        kind = "otp";
        otpGroup = matchedOtp.splitGroup;
      } else if (isPasswordLikeInput(target)) {
        kind = "password";
      }

      ext.runtime
        .sendMessage({ type: "GET_PAGE_STATUS" })
        .then((res) => {
          if (res?.ok) {
            pageState = res;
            showWidgetForField(target, kind, otpGroup);
            const menu = widgetShadow?.querySelector(".vk-menu");
            if (menu) menu.style.display = "block";
          }
        })
        .catch(() => {});
      return { ok: true, filled: 1 };
    }

    if (msg?.type === "FILL_CARD" && msg.card) {
      const filled = fillPaymentCardOnPage(msg.card);
      if (filled > 0) {
        showPageToast(msg.ui?.pageToastFilled || "Filled by SovKey", msg.ui);
      }
      return { ok: true, filled };
    }

    if (msg?.type === "FILL_IDENTITY" && msg.identity) {
      if (isCrossOriginSubframe()) return null;
      const filled = fillIdentityOnPage(msg.identity);
      if (filled > 0) {
        showPageToast(msg.ui?.pageToastFilled || "Filled by SovKey", msg.ui);
      }
      return { ok: true, filled };
    }

    if (msg?.type !== "MANUAL_FILL" && msg?.type !== "HOTKEY_FILL") return null;
    if (isCrossOriginSubframe()) return null;
    const focused = document.activeElement instanceof HTMLInputElement ? document.activeElement : null;
    const forms = detectForms(focused);
    let filled = 0;

    if (msg.totpCode && forms.manualTotpTarget) {
      filled += fillOtpTarget(msg.totpCode, forms.manualTotpTarget, true);
    }

    if (msg.username || msg.password) {
      filled += fillLoginTargets(msg.username, msg.password, forms, true, msg.previousPassword || "", focused);
    }

    if (filled === 0 && focused && isVisible(focused, true) && !isSearchInput(focused)) {
      const focusedOtp = forms.otpTargets.find(
        (t) => t.singleInput === focused || (t.splitGroup && t.splitGroup.includes(focused))
      );
      if (focusedOtp && focusedOtp.kind !== "email_sms" && msg.totpCode) {
        filled += fillOtpTarget(msg.totpCode, focusedOtp, true);
      } else if (isPasswordLikeInput(focused) && msg.password) {
        setNativeValue(focused, msg.password, true);
        filled = 1;
      } else if (msg.username && !isPasswordLikeInput(focused) && !isAnyVerificationCodeField(focused)) {
        setNativeValue(focused, msg.username, true);
        filled = 1;
      }
    }

    if (msg.type === "HOTKEY_FILL" && filled > 0) {
      showPageToast(msg.ui?.pageToastFilled || "Filled by SovKey", msg.ui);
    }
    return { ok: true, filled };
  };

  if (globalThis.browser?.runtime?.onMessage) {
    globalThis.browser.runtime.onMessage.addListener((msg) => {
      const res = onManualMessage(msg);
      if (!res) return undefined;
      if (res.filled > 0) return Promise.resolve(res);
      if (window !== window.top) return undefined;
      if (document.querySelector("iframe")) {
        return new Promise((resolve) => setTimeout(() => resolve(res), 150));
      }
      return Promise.resolve(res);
    });
  } else {
    globalThis.chrome.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
      const res = onManualMessage(msg);
      if (!res) return false;
      if (res.filled > 0) {
        sendResponse(res);
        return false;
      }
      if (window !== window.top) return false;
      if (document.querySelector("iframe")) {
        setTimeout(() => sendResponse(res), 150);
        return true;
      }
      sendResponse(res);
      return false;
    });
  }

  const observer = new MutationObserver((mutations) => {
    if (location.href !== lastUrl) {
      lastUrl = location.href;
      totpAutoFilledOnUrl = "";
      ssoReminderShownUrl = "";
      closeSsoReminder();
      clearTimeout(totpDelayTimer);
      totpDelayTimer = null;
      scheduleScan(900);
      return;
    }
    for (const m of mutations) {
      if (widgetHost && (m.target === widgetHost || widgetHost.contains(m.target))) continue;
      if (m.type === "childList" && m.addedNodes.length > 0) {
        scheduleScan(LOGIN_AUTOFILL_DELAY_MS);
        break;
      }
      if (m.type === "attributes") {
        scheduleScan(LOGIN_AUTOFILL_DELAY_MS);
        break;
      }
    }
  });

  observer.observe(document.documentElement, {
    childList: true,
    subtree: true,
    attributes: true,
    attributeFilter: ["class", "style", "hidden", "aria-hidden", "disabled", "readonly", "type"]
  });

  scheduleScan(LOGIN_AUTOFILL_DELAY_MS);
  setTimeout(checkPendingSaveOnLoad, 500);
})();
