window.VaultQR = (() => {
  const t = (k, fallback) => (globalThis.VaultI18n ? globalThis.VaultI18n.t(k) : fallback);

  function loadImage(src) {
    return new Promise((resolve, reject) => {
      const img = new Image();
      img.onload = () => resolve(img);
      img.onerror = () => reject(new Error(t("qrErrNotFound", "Failed to load image")));
      img.src = src;
    });
  }

  function runJsQrOnCanvas(img, scale = 1) {
    const w = Math.max(1, Math.round(img.naturalWidth * scale));
    const h = Math.max(1, Math.round(img.naturalHeight * scale));
    const canvas = document.createElement("canvas");
    canvas.width = w;
    canvas.height = h;
    const ctx = canvas.getContext("2d", { willReadFrequently: true });
    ctx.drawImage(img, 0, 0, w, h);
    const imageData = ctx.getImageData(0, 0, w, h);
    const result = window.jsQR(imageData.data, w, h, { inversionAttempts: "attemptBoth" });
    return result ? result.data : null;
  }

  async function decodeImageElement(img) {
    if (typeof window.jsQR === "function") {
      const maxDim = Math.max(img.naturalWidth, img.naturalHeight);
      const scales = [];

      if (maxDim > 1600) {
        scales.push(1400 / maxDim, 1, 900 / maxDim);
      } else if (maxDim < 220) {
        scales.push(2, 1);
      } else {
        scales.push(1, 0.75, 1.5);
      }

      for (const s of scales) {
        const text = runJsQrOnCanvas(img, s);
        if (text) return text;
      }
    }

    if ("BarcodeDetector" in window) {
      try {
        const detector = new window.BarcodeDetector({ formats: ["qr_code"] });
        const codes = await detector.detect(img);
        if (codes && codes[0]?.rawValue) {
          return codes[0].rawValue;
        }
      } catch (_) {}
    }

    if (typeof window.jsQR !== "function") {
      throw new Error("lib/jsQR.js missing — run setup-sovkey.ps1");
    }
    throw new Error(t("qrErrNotFound", "No QR code found"));
  }

  async function decodeDataUrl(dataUrl) {
    const img = await loadImage(dataUrl);
    return decodeImageElement(img);
  }

  async function decodeBlob(blob) {
    const url = URL.createObjectURL(blob);
    try {
      const img = await loadImage(url);
      return await decodeImageElement(img);
    } finally {
      URL.revokeObjectURL(url);
    }
  }

  return {
    decodeDataUrl,
    decodeBlob
  };
})();
