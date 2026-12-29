(async () => {
  const ext = globalThis.browser ?? globalThis.chrome;
  try {
    const res = await ext.storage.local.get("vk_settings");
    const lang = res?.vk_settings?.language || "auto";
    await window.VaultI18n.loadLocale(lang);
    window.VaultI18n.applyDom(document);
    document.title = window.VaultI18n.t("emergencySheetTitle");
  } catch (_) {}

  document.getElementById("btn-print")?.addEventListener("click", () => window.print());
})();
