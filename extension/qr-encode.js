globalThis.VaultQREncode = (() => {
  const EC_L_TABLE = {
    1:  [26,  7,  1, 19,  0, 0],
    2:  [44,  10, 1, 34,  0, 0],
    3:  [70,  15, 1, 55,  0, 0],
    4:  [100, 20, 1, 80,  0, 0],
    5:  [134, 26, 1, 108, 0, 0],
    6:  [172, 18, 2, 68,  0, 0],
    7:  [196, 20, 2, 78,  0, 0],
    8:  [242, 24, 2, 97,  0, 0],
    9:  [292, 30, 2, 116, 0, 0],
    10: [346, 18, 2, 68,  2, 69],
    11: [404, 20, 4, 81,  0, 0],
    12: [466, 24, 2, 92,  2, 93],
    13: [532, 26, 4, 107, 0, 0],
    14: [581, 30, 3, 115, 1, 116]
  };

  const ALIGN_POS = {
    1: [],
    2: [6, 18],
    3: [6, 22],
    4: [6, 26],
    5: [6, 30],
    6: [6, 34],
    7: [6, 22, 38],
    8: [6, 24, 42],
    9: [6, 26, 46],
    10: [6, 28, 50],
    11: [6, 30, 54],
    12: [6, 32, 58],
    13: [6, 34, 62],
    14: [6, 26, 46, 66]
  };

  const EXP = new Uint8Array(512);
  const LOG = new Uint8Array(256);
  let x = 1;
  for (let i = 0; i < 255; i++) {
    EXP[i] = x;
    LOG[x] = i;
    x <<= 1;
    if (x & 0x100) x ^= 0x11d;
  }
  for (let i = 255; i < 512; i++) {
    EXP[i] = EXP[i - 255];
  }

  function gfMul(a, b) {
    if (a === 0 || b === 0) return 0;
    return EXP[LOG[a] + LOG[b]];
  }

  function rsGenerator(deg) {
    let poly = [1];
    for (let i = 0; i < deg; i++) {
      const next = new Array(poly.length + 1).fill(0);
      const a = EXP[i];
      for (let j = 0; j < poly.length; j++) {
        next[j] ^= poly[j];
        next[j + 1] ^= gfMul(poly[j], a);
      }
      poly = next;
    }
    return poly;
  }

  function rsEncode(data, ecLen) {
    const gen = rsGenerator(ecLen);
    const rem = data.concat(new Array(ecLen).fill(0));
    for (let i = 0; i < data.length; i++) {
      const coef = rem[i];
      if (coef !== 0) {
        for (let j = 1; j < gen.length; j++) {
          rem[i + j] ^= gfMul(gen[j], coef);
        }
      }
    }
    return rem.slice(data.length);
  }

  function encodeMatrix(text) {
    const raw = new TextEncoder().encode(String(text || ""));
    let ver = 0;
    for (let v = 1; v <= 14; v++) {
      const [, , g1b, g1d, g2b, g2d] = EC_L_TABLE[v];
      const dataCap = g1b * g1d + g2b * g2d;
      const hdrBits = 4 + (v <= 9 ? 8 : 16);
      if (hdrBits + raw.length * 8 <= dataCap * 8) {
        ver = v;
        break;
      }
    }
    if (!ver) throw new Error("QR payload exceeds version 14 capacity");

    const [, ecPer, g1b, g1d, g2b, g2d] = EC_L_TABLE[ver];
    const dataCap = g1b * g1d + g2b * g2d;

    const bits = [];
    const pushBits = (val, n) => {
      for (let i = n - 1; i >= 0; i--) bits.push((val >>> i) & 1);
    };

    pushBits(0b0100, 4);
    pushBits(raw.length, ver <= 9 ? 8 : 16);
    for (let i = 0; i < raw.length; i++) pushBits(raw[i], 8);

    const termLen = Math.min(4, dataCap * 8 - bits.length);
    for (let i = 0; i < termLen; i++) bits.push(0);
    while (bits.length % 8 !== 0) bits.push(0);

    const cw = [];
    for (let i = 0; i < bits.length; i += 8) {
      let val = 0;
      for (let j = 0; j < 8; j++) val = (val << 1) | bits[i + j];
      cw.push(val);
    }

    const pads = [0xec, 0x11];
    let pi = 0;
    while (cw.length < dataCap) {
      cw.push(pads[pi & 1]);
      pi++;
    }

    const blocksData = [];
    const blocksEc = [];
    let offset = 0;
    for (let i = 0; i < g1b; i++) {
      const blk = cw.slice(offset, offset + g1d);
      offset += g1d;
      blocksData.push(blk);
      blocksEc.push(rsEncode(blk, ecPer));
    }
    for (let i = 0; i < g2b; i++) {
      const blk = cw.slice(offset, offset + g2d);
      offset += g2d;
      blocksData.push(blk);
      blocksEc.push(rsEncode(blk, ecPer));
    }

    const interleaved = [];
    const maxData = Math.max(...blocksData.map((b) => b.length));
    for (let i = 0; i < maxData; i++) {
      for (const b of blocksData) {
        if (i < b.length) interleaved.push(b[i]);
      }
    }
    for (let i = 0; i < ecPer; i++) {
      for (const b of blocksEc) interleaved.push(b[i]);
    }

    const size = 17 + 4 * ver;
    const grid = Array.from({ length: size }, () => new Uint8Array(size));
    const isFunc = Array.from({ length: size }, () => new Uint8Array(size));

    const setFn = (r, c, val) => {
      grid[r][c] = val ? 1 : 0;
      isFunc[r][c] = 1;
    };

    const drawFinder = (r0, c0) => {
      for (let dr = -1; dr <= 7; dr++) {
        for (let dc = -1; dc <= 7; dc++) {
          const r = r0 + dr;
          const c = c0 + dc;
          if (r >= 0 && r < size && c >= 0 && c < size) {
            const val =
              dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6 &&
              (dr === 0 || dr === 6 || dc === 0 || dc === 6 || (dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4));
            setFn(r, c, val);
          }
        }
      }
    };

    drawFinder(0, 0);
    drawFinder(0, size - 7);
    drawFinder(size - 7, 0);

    const pos = ALIGN_POS[ver];
    for (const r of pos) {
      for (const c of pos) {
        if (isFunc[r][c]) continue;
        for (let dr = -2; dr <= 2; dr++) {
          for (let dc = -2; dc <= 2; dc++) {
            setFn(r + dr, c + dc, Math.max(Math.abs(dr), Math.abs(dc)) !== 1);
          }
        }
      }
    }

    for (let i = 8; i < size - 8; i++) {
      setFn(6, i, i % 2 === 0);
      setFn(i, 6, i % 2 === 0);
    }

    setFn(size - 8, 8, 1);

    for (let i = 0; i < 9; i++) {
      if (i !== 6) {
        setFn(8, i, 0);
        setFn(i, 8, 0);
      }
    }
    for (let i = 0; i < 8; i++) {
      setFn(8, size - 1 - i, 0);
      setFn(size - 1 - i, 8, 0);
    }

    if (ver >= 7) {
      let vrem = ver;
      for (let i = 0; i < 12; i++) {
        vrem = (vrem << 1) ^ ((vrem >> 11) & 1 ? 0x1f25 : 0);
      }
      const vbits = (ver << 12) | vrem;
      for (let i = 0; i < 18; i++) {
        const bit = (vbits >> i) & 1;
        const a = size - 11 + (i % 3);
        const b = Math.floor(i / 3);
        setFn(a, b, bit);
        setFn(b, a, bit);
      }
    }

    const dataBits = [];
    for (const byte of interleaved) {
      for (let i = 7; i >= 0; i--) dataBits.push((byte >> i) & 1);
    }

    let bi = 0;
    let upward = true;
    for (let col = size - 1; col > 0; col -= 2) {
      if (col === 6) col--;
      for (let step = 0; step < size; step++) {
        const r = upward ? size - 1 - step : step;
        for (let dc = 0; dc >= -1; dc--) {
          const c = col + dc;
          if (!isFunc[r][c]) {
            grid[r][c] = bi < dataBits.length ? dataBits[bi++] : 0;
          }
        }
      }
      upward = !upward;
    }

    const maskCond = (m, r, c) => {
      switch (m) {
        case 0: return (r + c) % 2 === 0;
        case 1: return r % 2 === 0;
        case 2: return c % 3 === 0;
        case 3: return (r + c) % 3 === 0;
        case 4: return (Math.floor(r / 2) + Math.floor(c / 3)) % 2 === 0;
        case 5: return ((r * c) % 2) + ((r * c) % 3) === 0;
        case 6: return (((r * c) % 2) + ((r * c) % 3)) % 2 === 0;
        default: return (((r + c) % 2) + ((r * c) % 3)) % 2 === 0;
      }
    };

    const applyFormat = (mat, m) => {
      const data = (0b01 << 3) | m;
      let rem = data;
      for (let i = 0; i < 10; i++) {
        rem = (rem << 1) ^ ((rem >> 9) & 1 ? 0x537 : 0);
      }
      const fbits = ((data << 10) | rem) ^ 0x5412;
      for (let i = 0; i < 6; i++) mat[8][i] = (fbits >> (14 - i)) & 1;
      mat[8][7] = (fbits >> 8) & 1;
      mat[8][8] = (fbits >> 7) & 1;
      mat[7][8] = (fbits >> 6) & 1;
      for (let i = 0; i < 6; i++) mat[5 - i][8] = (fbits >> (5 - i)) & 1;
      for (let i = 0; i < 7; i++) mat[size - 1 - i][8] = (fbits >> (14 - i)) & 1;
      for (let i = 0; i < 8; i++) mat[8][size - 8 + i] = (fbits >> (7 - i)) & 1;
    };

    const scoreMat = (mat) => {
      let pen = 0;
      let dark = 0;
      for (let r = 0; r < size; r++) {
        let run = 1;
        dark += mat[r][0];
        for (let c = 1; c < size; c++) {
          dark += mat[r][c];
          if (mat[r][c] === mat[r][c - 1]) {
            run++;
            if (run === 5) pen += 3;
            else if (run > 5) pen += 1;
          } else {
            run = 1;
          }
        }
      }
      for (let c = 0; c < size; c++) {
        let run = 1;
        for (let r = 1; r < size; r++) {
          if (mat[r][c] === mat[r - 1][c]) {
            run++;
            if (run === 5) pen += 3;
            else if (run > 5) pen += 1;
          } else {
            run = 1;
          }
        }
      }
      for (let r = 0; r < size - 1; r++) {
        for (let c = 0; c < size - 1; c++) {
          const v = mat[r][c];
          if (v === mat[r][c + 1] && v === mat[r + 1][c] && v === mat[r + 1][c + 1]) {
            pen += 3;
          }
        }
      }
      const k = Math.floor(Math.abs(dark * 20 - size * size * 10) / (size * size));
      return pen + k * 10;
    };

    let bestMat = null;
    let bestScore = Infinity;
    for (let m = 0; m < 8; m++) {
      const cand = grid.map((row) => Uint8Array.from(row));
      for (let r = 0; r < size; r++) {
        for (let c = 0; c < size; c++) {
          if (!isFunc[r][c] && maskCond(m, r, c)) cand[r][c] ^= 1;
        }
      }
      applyFormat(cand, m);
      const sc = scoreMat(cand);
      if (sc < bestScore) {
        bestScore = sc;
        bestMat = cand;
      }
    }

    return { version: ver, size, matrix: bestMat };
  }

  function renderToCanvas(canvas, text, targetPx = 310) {
    const { size, matrix } = encodeMatrix(text);
    const quiet = 4;
    const totalMods = size + quiet * 2;
    const scale = Math.max(3, Math.floor(targetPx / totalMods));
    const px = totalMods * scale;
    canvas.width = px;
    canvas.height = px;
    const ctx = canvas.getContext("2d");
    ctx.fillStyle = "#ffffff";
    ctx.fillRect(0, 0, px, px);
    ctx.fillStyle = "#000000";
    for (let r = 0; r < size; r++) {
      for (let c = 0; c < size; c++) {
        if (matrix[r][c]) {
          ctx.fillRect((c + quiet) * scale, (r + quiet) * scale, scale, scale);
        }
      }
    }
    return { size, px };
  }

  return {
    encodeMatrix,
    renderToCanvas
  };
})();
