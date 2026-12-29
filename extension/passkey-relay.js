(() => {
  if (window.__vaultKeyPasskeyRelayLoaded) return;
  window.__vaultKeyPasskeyRelayLoaded = true;

  const ext = globalThis.browser ?? globalThis.chrome;
  const CHANNEL = "vaultkey-passkey-v1";

  let modalHost = null;
  let activeModalClose = null;

  function resolveTheme(pref) {
    if (pref === "light" || pref === "dark") return pref;
    return window.matchMedia?.("(prefers-color-scheme: light)")?.matches ? "light" : "dark";
  }

  function replyToBridge(requestId, data) {
    window.postMessage(
      {
        channel: CHANNEL,
        direction: "to-bridge",
        requestId,
        ...data
      },
      window.location.origin
    );
  }

  function closeModal() {
    if (activeModalClose) {
      const fn = activeModalClose;
      activeModalClose = null;
      fn();
    }
    if (modalHost) {
      modalHost.remove();
      modalHost = null;
    }
  }

  function openConfirmModal(ui, renderBody) {
    closeModal();
    const theme = resolveTheme(ui?.theme);
    const dir = ui?.dir || "ltr";

    return new Promise((resolve) => {
      let settled = false;
      const finish = (result) => {
        if (settled) return;
        settled = true;
        activeModalClose = null;
        if (modalHost) {
          modalHost.remove();
          modalHost = null;
        }
        resolve(result);
      };

      activeModalClose = () => finish({ action: "cancel" });

      modalHost = document.createElement("div");
      modalHost.id = "vaultkey-passkey-modal-host";
      modalHost.style.cssText = "position:fixed;inset:0;z-index:2147483647;";

      const shadow = modalHost.attachShadow({ mode: "closed" });
      const style = document.createElement("style");
      style.textContent = `
        * { box-sizing: border-box; margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; }
        .backdrop {
          position: fixed; inset: 0; background: rgba(6, 9, 15, 0.56);
          backdrop-filter: blur(3px); display: flex; align-items: flex-start;
          justify-content: center; padding-top: 72px;
          --m-bg: #141925; --m-head: #1a2132; --m-box: #0f131d;
          --m-border: #2e3850; --m-border-soft: #252e42;
          --m-text: #f1f5f9; --m-strong: #f8fafc; --m-muted: #94a3b8;
          --m-sec-bg: #222a3d; --m-sec-border: #323d57; --m-sec-text: #e2e8f0; --m-sec-hover: #2b354d;
          --m-pill-text: #d8b4fe; --m-warn-text: #fcd34d;
        }
        .backdrop[data-theme="light"] {
          background: rgba(15, 23, 42, 0.42);
          --m-bg: #ffffff; --m-head: #f3f6fb; --m-box: #f8fafd;
          --m-border: #cbd5e1; --m-border-soft: #dbe4f0;
          --m-text: #0f172a; --m-strong: #0f172a; --m-muted: #52627a;
          --m-sec-bg: #e7edf7; --m-sec-border: #cbd5e1; --m-sec-text: #0f172a; --m-sec-hover: #dae4f4;
          --m-pill-text: #7e22ce; --m-warn-text: #92400e;
        }
        .card {
          width: 390px; max-width: calc(100vw - 24px); background: var(--m-bg);
          color: var(--m-text); border: 1px solid var(--m-border); border-radius: 14px;
          box-shadow: 0 22px 60px rgba(0, 0, 0, 0.45); overflow: hidden;
        }
        .head {
          display: flex; align-items: center; justify-content: space-between;
          padding: 13px 16px; background: var(--m-head); border-bottom: 1px solid var(--m-border-soft);
        }
        .brand { display: flex; align-items: center; gap: 8px; font-weight: 700; font-size: 14px; }
        .pill {
          font-size: 10px; font-weight: 700; letter-spacing: 0.04em;
          padding: 2px 7px; border-radius: 99px;
          background: rgba(168, 85, 247, 0.16); color: var(--m-pill-text); border: 1px solid rgba(168, 85, 247, 0.35);
        }
        .body { padding: 15px 16px; display: flex; flex-direction: column; gap: 12px; font-size: 13px; }
        .title { font-size: 15px; font-weight: 700; }
        .meta {
          background: var(--m-box); border: 1px solid var(--m-border-soft); border-radius: 9px;
          padding: 9px 11px; display: flex; flex-direction: column; gap: 4px; font-size: 12px;
        }
        .meta-row { display: flex; justify-content: space-between; gap: 10px; }
        .meta-k { color: var(--m-muted); }
        .meta-v { color: var(--m-strong); font-weight: 600; text-align: end; word-break: break-all; }
        .warn {
          background: rgba(245, 158, 11, 0.13); border: 1px solid rgba(245, 158, 11, 0.38);
          color: var(--m-warn-text); padding: 8px 10px; border-radius: 8px; font-size: 12px;
        }
        .field { display: flex; flex-direction: column; gap: 5px; font-size: 12px; color: var(--m-muted); }
        select {
          width: 100%; padding: 8px 10px; border-radius: 8px; border: 1px solid var(--m-border);
          background: var(--m-box); color: var(--m-text); font-size: 12.5px; outline: none;
        }
        .pk-list { display: flex; flex-direction: column; gap: 6px; max-height: 180px; overflow-y: auto; }
        .pk-opt {
          display: flex; align-items: center; gap: 9px; padding: 9px 10px;
          border-radius: 9px; border: 1px solid var(--m-border-soft); background: var(--m-box);
          cursor: pointer; transition: border-color 0.15s;
        }
        .pk-opt:hover { border-color: #4f8cff; }
        .pk-opt input { accent-color: #4f8cff; cursor: pointer; }
        .pk-opt-info { display: flex; flex-direction: column; min-width: 0; }
        .pk-opt-name { font-size: 13px; font-weight: 600; color: var(--m-text); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
        .pk-opt-sub { font-size: 11.5px; color: var(--m-muted); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
        .actions { display: flex; flex-direction: column; gap: 7px; margin-top: 2px; }
        .btn-row { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; }
        .btn {
          border: 1px solid transparent; border-radius: 8px; padding: 9px 12px;
          font-size: 12.5px; font-weight: 600; cursor: pointer; transition: all 0.15s;
        }
        .btn-primary { background: #2563eb; color: #fff; }
        .btn-primary:hover { background: #1d4ed8; }
        .btn-secondary { background: var(--m-sec-bg); border-color: var(--m-sec-border); color: var(--m-sec-text); }
        .btn-secondary:hover { background: var(--m-sec-hover); }
        .btn-ghost { background: transparent; border-color: var(--m-border-soft); color: var(--m-muted); }
        .btn-ghost:hover { color: var(--m-text); background: rgba(128,128,128,0.1); }
      `;

      const backdrop = document.createElement("div");
      backdrop.className = "backdrop";
      backdrop.setAttribute("data-theme", theme);
      backdrop.dir = dir;

      const card = document.createElement("div");
      card.className = "card";

      const head = document.createElement("div");
      head.className = "head";
      const brand = document.createElement("div");
      brand.className = "brand";
      brand.textContent = "SovKey";
      const pill = document.createElement("span");
      pill.className = "pill";
      pill.textContent = "PASSKEY";
      head.append(brand, pill);

      const body = document.createElement("div");
      body.className = "body";

      renderBody(body, finish);

      card.append(head, body);
      backdrop.appendChild(card);
      shadow.append(style, backdrop);

      const onKey = (e) => {
        if (e.key === "Escape") {
          document.removeEventListener("keydown", onKey, true);
          finish({ action: "cancel" });
        }
      };
      document.addEventListener("keydown", onKey, true);

      (document.body || document.documentElement).appendChild(modalHost);
    });
  }

  function makeMetaBox(rows) {
    const box = document.createElement("div");
    box.className = "meta";
    for (const [k, v] of rows) {
      if (!v) continue;
      const row = document.createElement("div");
      row.className = "meta-row";
      const ks = document.createElement("span");
      ks.className = "meta-k";
      ks.textContent = k;
      const vs = document.createElement("span");
      vs.className = "meta-v";
      vs.textContent = v;
      row.append(ks, vs);
      box.appendChild(row);
    }
    return box;
  }

  function bindTrustedClick(btn, handler) {
    btn.addEventListener("click", (e) => {
      if (!e.isTrusted) return;
      e.preventDefault();
      e.stopPropagation();
      handler();
    });
  }

  async function handleLockedPrompt(ui, modeTitle, rpId) {
    return openConfirmModal(ui, (body, finish) => {
      const title = document.createElement("div");
      title.className = "title";
      title.textContent = modeTitle;

      const warn = document.createElement("div");
      warn.className = "warn";
      warn.textContent = ui?.pkLockedDesc || "SovKey is locked. Unlock it from the toolbar and click Continue.";

      const meta = makeMetaBox([[ui?.pkSite || "Site", rpId]]);

      const actions = document.createElement("div");
      actions.className = "actions";

      const btnRetry = document.createElement("button");
      btnRetry.type = "button";
      btnRetry.className = "btn btn-primary";
      btnRetry.textContent = ui?.pkContinueUnlocked || "Continue";
      bindTrustedClick(btnRetry, () => finish({ action: "retry" }));

      const row = document.createElement("div");
      row.className = "btn-row";

      const btnSys = document.createElement("button");
      btnSys.type = "button";
      btnSys.className = "btn btn-secondary";
      btnSys.textContent = "Windows Hello";
      bindTrustedClick(btnSys, () => finish({ action: "fallback" }));

      const btnCancel = document.createElement("button");
      btnCancel.type = "button";
      btnCancel.className = "btn btn-ghost";
      btnCancel.textContent = ui?.pkCancel || "Cancel";
      bindTrustedClick(btnCancel, () => finish({ action: "cancel" }));

      row.append(btnSys, btnCancel);
      actions.append(btnRetry, row);
      body.append(title, meta, warn, actions);
    });
  }

  async function handleCreateRequest(requestId, payload) {
    while (true) {
      let prep;
      try {
        prep = await ext.runtime.sendMessage({ type: "PASSKEY_PREPARE_CREATE", payload });
      } catch (_) {
        replyToBridge(requestId, { fallback: true });
        return;
      }

      if (!prep || prep.fallback) {
        replyToBridge(requestId, { fallback: true });
        return;
      }
      if (prep.error) {
        replyToBridge(requestId, { error: prep.error });
        return;
      }

      const ui = prep.ui || {};

      if (prep.locked) {
        const res = await handleLockedPrompt(ui, ui.pkSavePrompt || "Save Passkey in SovKey?", prep.rpId);
        if (res.action === "retry") continue;
        if (res.action === "fallback") {
          replyToBridge(requestId, { fallback: true });
        } else {
          replyToBridge(requestId, { error: { name: "NotAllowedError", message: "Cancelled" } });
        }
        return;
      }

      const choice = await openConfirmModal(ui, (body, finish) => {
        const title = document.createElement("div");
        title.className = "title";
        title.textContent = ui.pkCreateTitle || "Create Passkey in SovKey?";

        const meta = makeMetaBox([
          [ui.pkDomain || "Domain", prep.rpId],
          [ui.pkAccount || "Account", payload.userName || payload.userDisplayName || ui.pkUnnamed || "Unnamed"]
        ]);

        body.append(title, meta);

        if (prep.alreadyExcluded) {
          const warn = document.createElement("div");
          warn.className = "warn";
          warn.textContent = ui.pkAlreadyExistsWarn || "A Passkey for this account already exists in SovKey.";
          body.appendChild(warn);
        }

        const field = document.createElement("label");
        field.className = "field";
        const span = document.createElement("span");
        span.textContent = ui.pkWhereToSave || "Where to save this key";
        const select = document.createElement("select");
        const attachTpl = ui.pkAttachTo || "Attach to: {name}";

        for (const item of prep.siteItems || []) {
          const opt = document.createElement("option");
          opt.value = item.id;
          const labelUser = item.username ? ` (${item.username})` : "";
          opt.textContent = attachTpl.replace("{name}", `${item.name}${labelUser}`);
          if (item.id === prep.recommendedItemId) opt.selected = true;
          select.appendChild(opt);
        }

        const newOpt = document.createElement("option");
        newOpt.value = "__new__";
        newOpt.textContent = ui.pkCreateNewEntry || "+ Create new entry";
        if (!prep.recommendedItemId) newOpt.selected = true;
        select.appendChild(newOpt);

        field.append(span, select);
        body.appendChild(field);

        const actions = document.createElement("div");
        actions.className = "actions";

        const btnOk = document.createElement("button");
        btnOk.type = "button";
        btnOk.className = "btn btn-primary";
        btnOk.textContent = ui.pkSaveBtn || "Save Passkey in SovKey";
        bindTrustedClick(btnOk, () => finish({ action: "confirm", targetItemId: select.value }));

        const row = document.createElement("div");
        row.className = "btn-row";

        const btnSys = document.createElement("button");
        btnSys.type = "button";
        btnSys.className = "btn btn-secondary";
        btnSys.textContent = "Windows Hello";
        bindTrustedClick(btnSys, () => finish({ action: "fallback" }));

        const btnCancel = document.createElement("button");
        btnCancel.type = "button";
        btnCancel.className = "btn btn-ghost";
        btnCancel.textContent = ui.pkCancel || "Cancel";
        bindTrustedClick(btnCancel, () => finish({ action: "cancel" }));

        row.append(btnSys, btnCancel);
        actions.append(btnOk, row);
        body.appendChild(actions);
      });

      if (choice.action === "fallback") {
        replyToBridge(requestId, { fallback: true });
        return;
      }
      if (choice.action !== "confirm") {
        replyToBridge(requestId, { error: { name: "NotAllowedError", message: "Cancelled" } });
        return;
      }

      try {
        const res = await ext.runtime.sendMessage({
          type: "PASSKEY_COMPLETE_CREATE",
          payload,
          targetItemId: choice.targetItemId === "__new__" ? null : choice.targetItemId
        });
        if (res?.ok && res.credential) {
          replyToBridge(requestId, { credential: res.credential });
        } else {
          replyToBridge(requestId, { error: res?.error || { name: "NotAllowedError", message: "Passkey error" } });
        }
      } catch (_) {
        replyToBridge(requestId, { error: { name: "NotAllowedError", message: "Passkey error" } });
      }
      return;
    }
  }

  async function handleGetRequest(requestId, payload) {
    while (true) {
      let prep;
      try {
        prep = await ext.runtime.sendMessage({ type: "PASSKEY_PREPARE_GET", payload });
      } catch (_) {
        replyToBridge(requestId, { fallback: true });
        return;
      }

      if (!prep || prep.fallback) {
        replyToBridge(requestId, { fallback: true });
        return;
      }
      if (prep.error) {
        replyToBridge(requestId, { error: prep.error });
        return;
      }

      const ui = prep.ui || {};

      if (prep.locked) {
        const res = await handleLockedPrompt(ui, ui.pkLoginPrompt || "Sign in with Passkey from SovKey?", prep.rpId);
        if (res.action === "retry") continue;
        if (res.action === "fallback") {
          replyToBridge(requestId, { fallback: true });
        } else {
          replyToBridge(requestId, { error: { name: "NotAllowedError", message: "Cancelled" } });
        }
        return;
      }

      const candidates = prep.candidates || [];
      if (candidates.length === 0) {
        replyToBridge(requestId, { fallback: true });
        return;
      }

      const choice = await openConfirmModal(ui, (body, finish) => {
        const title = document.createElement("div");
        title.className = "title";
        title.textContent = ui.pkConfirmTitle || "Confirm Sign-in / Action (Passkey)";

        const meta = makeMetaBox([[ui.pkDomain || "Domain", prep.rpId]]);
        body.append(title, meta);

        let selectedKeyId = candidates[0].credentialId;
        const list = document.createElement("div");
        list.className = "pk-list";

        candidates.forEach((cand, idx) => {
          const label = document.createElement("label");
          label.className = "pk-opt";

          const radio = document.createElement("input");
          radio.type = "radio";
          radio.name = "vk-pk-select";
          radio.value = cand.credentialId;
          radio.checked = idx === 0;
          radio.addEventListener("change", () => {
            selectedKeyId = cand.credentialId;
          });

          const info = document.createElement("div");
          info.className = "pk-opt-info";

          const nm = document.createElement("div");
          nm.className = "pk-opt-name";
          nm.textContent = cand.itemName || cand.rpId;

          const sub = document.createElement("div");
          sub.className = "pk-opt-sub";
          sub.textContent = cand.userName || cand.userDisplayName || "Passkey";

          info.append(nm, sub);
          label.append(radio, info);
          list.appendChild(label);
        });

        body.appendChild(list);

        const actions = document.createElement("div");
        actions.className = "actions";

        const btnOk = document.createElement("button");
        btnOk.type = "button";
        btnOk.className = "btn btn-primary";
        btnOk.textContent = ui.pkConfirmBtn || "Confirm";
        bindTrustedClick(btnOk, () => finish({ action: "confirm", credentialId: selectedKeyId }));

        const row = document.createElement("div");
        row.className = "btn-row";

        const btnSys = document.createElement("button");
        btnSys.type = "button";
        btnSys.className = "btn btn-secondary";
        btnSys.textContent = "Windows Hello";
        bindTrustedClick(btnSys, () => finish({ action: "fallback" }));

        const btnCancel = document.createElement("button");
        btnCancel.type = "button";
        btnCancel.className = "btn btn-ghost";
        btnCancel.textContent = ui.pkCancel || "Cancel";
        bindTrustedClick(btnCancel, () => finish({ action: "cancel" }));

        row.append(btnSys, btnCancel);
        actions.append(btnOk, row);
        body.appendChild(actions);
      });

      if (choice.action === "fallback") {
        replyToBridge(requestId, { fallback: true });
        return;
      }
      if (choice.action !== "confirm") {
        replyToBridge(requestId, { error: { name: "NotAllowedError", message: "Cancelled" } });
        return;
      }

      try {
        const res = await ext.runtime.sendMessage({
          type: "PASSKEY_COMPLETE_GET",
          payload,
          credentialId: choice.credentialId
        });
        if (res?.ok && res.credential) {
          replyToBridge(requestId, { credential: res.credential });
        } else {
          replyToBridge(requestId, { error: res?.error || { name: "NotAllowedError", message: "Passkey error" } });
        }
      } catch (_) {
        replyToBridge(requestId, { error: { name: "NotAllowedError", message: "Passkey error" } });
      }
      return;
    }
  }

  window.addEventListener("message", (event) => {
    if (event.source !== window || event.origin !== window.location.origin) return;
    const msg = event.data;
    if (!msg || msg.channel !== CHANNEL || msg.direction !== "to-relay") return;

    if (msg.action === "abort") {
      closeModal();
      return;
    }
    if (msg.action === "create") {
      handleCreateRequest(msg.requestId, msg.payload);
    } else if (msg.action === "get") {
      handleGetRequest(msg.requestId, msg.payload);
    }
  });
})();
