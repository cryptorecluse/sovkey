globalThis.VaultCrypto = (() => {
  const PBKDF2_ITERATIONS = 600000;
  const MAX_PBKDF2_ITERATIONS = 5000000;
  const MAX_ARGON2_MEMORY_KIB = 524288;
  const MAX_ARGON2_ITERATIONS = 20;
  const MAX_ARGON2_PARALLELISM = 16;
  const MAX_ARGON2_OUTLEN = 1024;
  const SALT_LENGTH = 16;
  const IV_LENGTH = 12;

  const ARGON2ID_DEFAULTS = Object.freeze({
    kdf: "Argon2id",
    version: 2,
    memoryKiB: 65536,
    iterations: 3,
    parallelism: 1
  });

  const PBKDF2_DEFAULTS = Object.freeze({
    kdf: "PBKDF2-SHA256",
    version: 1,
    iterations: PBKDF2_ITERATIONS
  });

  // 256 crisp, easy-to-type English words for memorable passphrases (~8 bits/word)
  const PASSPHRASE_WORDS = [
    "acorn","amber","anchor","apple","apron","arch","arrow","atlas","atom","autumn",
    "badge","baker","bamboo","banner","basil","beacon","berry","birch","blade","blaze",
    "bloom","board","boulder","branch","breeze","brick","bridge","brook","brush","cabin",
    "cactus","camel","candle","canyon","canvas","cargo","carol","castle","cedar","chalk",
    "charm","cherry","chime","cider","cipher","circle","citrus","cliff","cloak","clock",
    "cloud","clover","cobalt","coffee","comet","compass","copper","coral","cotton","crane",
    "crater","creek","crest","crown","crystal","cupola","current","cypress","dagger","daisy",
    "dawn","delta","desert","diamond","dolphin","dragon","drift","drum","dune","eagle",
    "earth","echo","eclipse","elder","elm","ember","emerald","engine","epoch","falcon",
    "feather","fennel","fern","field","fig","finch","fjord","flame","flint","flora",
    "flute","forest","forge","fossil","fountain","fox","frost","galaxy","garden","garnet",
    "gazelle","geyser","ginger","glacier","glade","gleam","globe","granite","grape","gravel",
    "griffin","grove","harbor","harvest","hawk","hazel","hearth","heather","helium","heron",
    "hill","hollow","honey","horizon","hunter","icicle","indigo","iris","iron","island",
    "ivory","ivy","jackal","jade","jaguar","jasper","juniper","kayak","kernel","kestrel",
    "kettle","kindle","kingdom","kite","knight","lagoon","lantern","larch","lark","laurel",
    "lava","lemon","leopard","lichen","light","lilac","linden","linen","lion","lizard",
    "lotus","lunar","lynx","magnet","magpie","mango","maple","marble","marina","meadow",
    "melon","mercury","mesa","meteor","mica","mint","mirror","mist","monarch","moon",
    "moss","muffin","mulberry","nebula","nectar","needle","nickel","nimbus","north","nutmeg",
    "oak","oasis","obsidian","ocean","ochre","olive","onyx","opal","orange","orbit",
    "orchid","oriole","osprey","otter","owl","oyster","paddle","palm","panda","panther",
    "papaya","parcel","parrot","pasture","pebble","pelican","pepper","petrel","pewter","phoenix",
    "piano","pillar","pine","pioneer","planet","plaza","plum","polar","poplar","portal",
    "prairie","prism","puffin","pulse","puma","quartz","quiver","rabbit","radar","radish",
    "rain","raven","reef","relic","ridge","river","robin","rocket"
  ];

  const COMMON_WEAK = new Set([
    "password","123456","12345678","123456789","1234567890","qwerty","qwerty123",
    "admin","admin123","welcome","letmein","iloveyou","abc123","monkey","dragon",
    "passw0rd","000000","111111","654321","master","football","baseball","shadow",
    "sunshine","trustno1","test1234","password1","qwertyuiop","zaq12wsx","1q2w3e4r"
  ]);

  // --- RFC 9106 Pure-JS Argon2id + BLAKE2b (zero WASM / strict CSP safe) ---
  const B2B_IV_LO = new Uint32Array([
    0xf3bcc908, 0x84caa73b, 0xfe94f82b, 0x5f1d36f1,
    0xade682d1, 0x2b3e6c1f, 0xfb41bd6b, 0x137e2179
  ]);
  const B2B_IV_HI = new Uint32Array([
    0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
    0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19
  ]);
  const B2B_SIGMA = [
    [0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15],
    [14,10,4,8,9,15,13,6,1,12,0,2,11,7,5,3],
    [11,8,12,0,5,2,15,13,10,14,3,6,7,1,9,4],
    [7,9,3,1,13,12,11,14,2,6,5,10,4,0,15,8],
    [9,0,5,7,2,4,10,15,14,1,11,12,6,8,3,13],
    [2,12,6,10,0,11,8,3,4,13,7,5,15,14,1,9],
    [12,5,1,15,14,13,4,10,0,7,6,3,9,2,8,11],
    [13,11,7,14,12,1,3,9,5,0,15,4,8,6,2,10],
    [6,15,14,9,11,3,0,8,12,2,13,7,1,4,10,5],
    [10,2,8,4,7,6,1,5,15,11,9,14,3,12,13,0],
    [0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15],
    [14,10,4,8,9,15,13,6,1,12,0,2,11,7,5,3]
  ];

  function blake2bG(vL, vH, a, b, c, d, xL, xH, yL, yH) {
    let aL = vL[a], aH = vH[a], bL = vL[b], bH = vH[b];
    let cL = vL[c], cH = vH[c], dL = vL[d], dH = vH[d];
    let s, tL, tH;

    s = aL + bL; aL = s >>> 0; aH = (aH + bH + (s > 0xffffffff ? 1 : 0)) >>> 0;
    s = aL + xL; aL = s >>> 0; aH = (aH + xH + (s > 0xffffffff ? 1 : 0)) >>> 0;
    tL = (dL ^ aL) >>> 0; tH = (dH ^ aH) >>> 0;
    dL = tH; dH = tL;

    s = cL + dL; cL = s >>> 0; cH = (cH + dH + (s > 0xffffffff ? 1 : 0)) >>> 0;
    tL = (bL ^ cL) >>> 0; tH = (bH ^ cH) >>> 0;
    bL = ((tL >>> 24) | (tH << 8)) >>> 0;
    bH = ((tH >>> 24) | (tL << 8)) >>> 0;

    s = aL + bL; aL = s >>> 0; aH = (aH + bH + (s > 0xffffffff ? 1 : 0)) >>> 0;
    s = aL + yL; aL = s >>> 0; aH = (aH + yH + (s > 0xffffffff ? 1 : 0)) >>> 0;
    tL = (dL ^ aL) >>> 0; tH = (dH ^ aH) >>> 0;
    dL = ((tL >>> 16) | (tH << 16)) >>> 0;
    dH = ((tH >>> 16) | (tL << 16)) >>> 0;

    s = cL + dL; cL = s >>> 0; cH = (cH + dH + (s > 0xffffffff ? 1 : 0)) >>> 0;
    tL = (bL ^ cL) >>> 0; tH = (bH ^ cH) >>> 0;
    bL = ((tL << 1) | (tH >>> 31)) >>> 0;
    bH = ((tH << 1) | (tL >>> 31)) >>> 0;

    vL[a] = aL; vH[a] = aH; vL[b] = bL; vH[b] = bH;
    vL[c] = cL; vH[c] = cH; vL[d] = dL; vH[d] = dH;
  }

  function blake2b(input, outLen) {
    const hL = new Uint32Array(B2B_IV_LO);
    const hH = new Uint32Array(B2B_IV_HI);
    hL[0] = (hL[0] ^ (0x01010000 ^ outLen)) >>> 0;

    let tL = 0, tH = 0, pos = 0;
    const inLen = input.length;
    const block = new Uint8Array(128);
    const mL = new Uint32Array(16), mH = new Uint32Array(16);
    const vL = new Uint32Array(16), vH = new Uint32Array(16);

    while (true) {
      const rem = inLen - pos;
      const isLast = rem <= 128;
      const take = isLast ? rem : 128;
      block.fill(0);
      if (take > 0) block.set(input.subarray(pos, pos + take), 0);
      pos += take;
      const ts = tL + take;
      tL = ts >>> 0;
      if (ts > 0xffffffff) tH = (tH + 1) >>> 0;

      for (let i = 0; i < 16; i++) {
        const j = i << 3;
        mL[i] = (block[j] | (block[j + 1] << 8) | (block[j + 2] << 16) | (block[j + 3] << 24)) >>> 0;
        mH[i] = (block[j + 4] | (block[j + 5] << 8) | (block[j + 6] << 16) | (block[j + 7] << 24)) >>> 0;
      }
      for (let i = 0; i < 8; i++) {
        vL[i] = hL[i]; vH[i] = hH[i];
        vL[i + 8] = B2B_IV_LO[i]; vH[i + 8] = B2B_IV_HI[i];
      }
      vL[12] = (vL[12] ^ tL) >>> 0;
      vH[12] = (vH[12] ^ tH) >>> 0;
      if (isLast) {
        vL[14] = (~vL[14]) >>> 0;
        vH[14] = (~vH[14]) >>> 0;
      }

      for (let r = 0; r < 12; r++) {
        const s = B2B_SIGMA[r];
        blake2bG(vL, vH, 0, 4,  8, 12, mL[s[0]],  mH[s[0]],  mL[s[1]],  mH[s[1]]);
        blake2bG(vL, vH, 1, 5,  9, 13, mL[s[2]],  mH[s[2]],  mL[s[3]],  mH[s[3]]);
        blake2bG(vL, vH, 2, 6, 10, 14, mL[s[4]],  mH[s[4]],  mL[s[5]],  mH[s[5]]);
        blake2bG(vL, vH, 3, 7, 11, 15, mL[s[6]],  mH[s[6]],  mL[s[7]],  mH[s[7]]);
        blake2bG(vL, vH, 0, 5, 10, 15, mL[s[8]],  mH[s[8]],  mL[s[9]],  mH[s[9]]);
        blake2bG(vL, vH, 1, 6, 11, 12, mL[s[10]], mH[s[10]], mL[s[11]], mH[s[11]]);
        blake2bG(vL, vH, 2, 7,  8, 13, mL[s[12]], mH[s[12]], mL[s[13]], mH[s[13]]);
        blake2bG(vL, vH, 3, 4,  9, 14, mL[s[14]], mH[s[14]], mL[s[15]], mH[s[15]]);
      }

      for (let i = 0; i < 8; i++) {
        hL[i] = (hL[i] ^ vL[i] ^ vL[i + 8]) >>> 0;
        hH[i] = (hH[i] ^ vH[i] ^ vH[i + 8]) >>> 0;
      }
      if (isLast) break;
    }

    const out = new Uint8Array(outLen);
    for (let i = 0; i < outLen; i++) {
      const w = i >>> 3;
      const sh = (i & 3) << 3;
      const word = (i & 7) < 4 ? hL[w] : hH[w];
      out[i] = (word >>> sh) & 0xff;
    }
    return out;
  }

  function writeLE32(arr, off, val) {
    arr[off] = val & 0xff;
    arr[off + 1] = (val >>> 8) & 0xff;
    arr[off + 2] = (val >>> 16) & 0xff;
    arr[off + 3] = (val >>> 24) & 0xff;
  }

  function blake2bLong(input, outLen) {
    const buf = new Uint8Array(4 + input.length);
    writeLE32(buf, 0, outLen);
    buf.set(input, 4);
    if (outLen <= 64) return blake2b(buf, outLen);

    const out = new Uint8Array(outLen);
    let v = blake2b(buf, 64);
    out.set(v.subarray(0, 32), 0);
    let outPos = 32;
    let toProduce = outLen - 32;
    while (toProduce > 64) {
      v = blake2b(v, 64);
      out.set(v.subarray(0, 32), outPos);
      outPos += 32;
      toProduce -= 32;
    }
    const last = blake2b(v, toProduce);
    out.set(last, outPos);
    return out;
  }

  function argonGB(B, ia, ib, ic, id) {
    const a = ia << 1, b = ib << 1, c = ic << 1, d = id << 1;
    let aL = B[a], aH = B[a + 1], bL = B[b], bH = B[b + 1];
    let cL = B[c], cH = B[c + 1], dL = B[d], dH = B[d + 1];
    let x0, x1, y0, y1, p00, p01, p10, p11, mid, mL, mH, m2L, m2H, s1, s2, tL, tH;

    // 1. a = fBlaMka(a, b); d = rotr64(d ^ a, 32)
    x0 = aL & 0xffff; x1 = aL >>> 16; y0 = bL & 0xffff; y1 = bL >>> 16;
    p00 = x0 * y0; p01 = x0 * y1; p10 = x1 * y0; p11 = x1 * y1;
    mid = (p00 >>> 16) + (p01 & 0xffff) + (p10 & 0xffff);
    mL = ((p00 & 0xffff) | ((mid & 0xffff) << 16)) >>> 0;
    mH = (p11 + (p01 >>> 16) + (p10 >>> 16) + (mid >>> 16)) >>> 0;
    m2H = ((mH << 1) | (mL >>> 31)) >>> 0; m2L = (mL << 1) >>> 0;
    s1 = aL + bL; aL = s1 >>> 0; aH = (aH + bH + (s1 > 0xffffffff ? 1 : 0)) >>> 0;
    s2 = aL + m2L; aL = s2 >>> 0; aH = (aH + m2H + (s2 > 0xffffffff ? 1 : 0)) >>> 0;
    tL = (dL ^ aL) >>> 0; tH = (dH ^ aH) >>> 0;
    dL = tH; dH = tL;

    // 2. c = fBlaMka(c, d); b = rotr64(b ^ c, 24)
    x0 = cL & 0xffff; x1 = cL >>> 16; y0 = dL & 0xffff; y1 = dL >>> 16;
    p00 = x0 * y0; p01 = x0 * y1; p10 = x1 * y0; p11 = x1 * y1;
    mid = (p00 >>> 16) + (p01 & 0xffff) + (p10 & 0xffff);
    mL = ((p00 & 0xffff) | ((mid & 0xffff) << 16)) >>> 0;
    mH = (p11 + (p01 >>> 16) + (p10 >>> 16) + (mid >>> 16)) >>> 0;
    m2H = ((mH << 1) | (mL >>> 31)) >>> 0; m2L = (mL << 1) >>> 0;
    s1 = cL + dL; cL = s1 >>> 0; cH = (cH + dH + (s1 > 0xffffffff ? 1 : 0)) >>> 0;
    s2 = cL + m2L; cL = s2 >>> 0; cH = (cH + m2H + (s2 > 0xffffffff ? 1 : 0)) >>> 0;
    tL = (bL ^ cL) >>> 0; tH = (bH ^ cH) >>> 0;
    bL = ((tL >>> 24) | (tH << 8)) >>> 0; bH = ((tH >>> 24) | (tL << 8)) >>> 0;

    // 3. a = fBlaMka(a, b); d = rotr64(d ^ a, 16)
    x0 = aL & 0xffff; x1 = aL >>> 16; y0 = bL & 0xffff; y1 = bL >>> 16;
    p00 = x0 * y0; p01 = x0 * y1; p10 = x1 * y0; p11 = x1 * y1;
    mid = (p00 >>> 16) + (p01 & 0xffff) + (p10 & 0xffff);
    mL = ((p00 & 0xffff) | ((mid & 0xffff) << 16)) >>> 0;
    mH = (p11 + (p01 >>> 16) + (p10 >>> 16) + (mid >>> 16)) >>> 0;
    m2H = ((mH << 1) | (mL >>> 31)) >>> 0; m2L = (mL << 1) >>> 0;
    s1 = aL + bL; aL = s1 >>> 0; aH = (aH + bH + (s1 > 0xffffffff ? 1 : 0)) >>> 0;
    s2 = aL + m2L; aL = s2 >>> 0; aH = (aH + m2H + (s2 > 0xffffffff ? 1 : 0)) >>> 0;
    tL = (dL ^ aL) >>> 0; tH = (dH ^ aH) >>> 0;
    dL = ((tL >>> 16) | (tH << 16)) >>> 0; dH = ((tH >>> 16) | (tL << 16)) >>> 0;

    // 4. c = fBlaMka(c, d); b = rotr64(b ^ c, 63)
    x0 = cL & 0xffff; x1 = cL >>> 16; y0 = dL & 0xffff; y1 = dL >>> 16;
    p00 = x0 * y0; p01 = x0 * y1; p10 = x1 * y0; p11 = x1 * y1;
    mid = (p00 >>> 16) + (p01 & 0xffff) + (p10 & 0xffff);
    mL = ((p00 & 0xffff) | ((mid & 0xffff) << 16)) >>> 0;
    mH = (p11 + (p01 >>> 16) + (p10 >>> 16) + (mid >>> 16)) >>> 0;
    m2H = ((mH << 1) | (mL >>> 31)) >>> 0; m2L = (mL << 1) >>> 0;
    s1 = cL + dL; cL = s1 >>> 0; cH = (cH + dH + (s1 > 0xffffffff ? 1 : 0)) >>> 0;
    s2 = cL + m2L; cL = s2 >>> 0; cH = (cH + m2H + (s2 > 0xffffffff ? 1 : 0)) >>> 0;
    tL = (bL ^ cL) >>> 0; tH = (bH ^ cH) >>> 0;
    bL = ((tL << 1) | (tH >>> 31)) >>> 0; bH = ((tH << 1) | (tL >>> 31)) >>> 0;

    B[a] = aL; B[a + 1] = aH; B[b] = bL; B[b + 1] = bH;
    B[c] = cL; B[c + 1] = cH; B[d] = dL; B[d + 1] = dH;
  }

  function argonP(B, v0, v1, v2, v3, v4, v5, v6, v7, v8, v9, v10, v11, v12, v13, v14, v15) {
    argonGB(B, v0, v4,  v8, v12);
    argonGB(B, v1, v5,  v9, v13);
    argonGB(B, v2, v6, v10, v14);
    argonGB(B, v3, v7, v11, v15);
    argonGB(B, v0, v5, v10, v15);
    argonGB(B, v1, v6, v11, v12);
    argonGB(B, v2, v7,  v8, v13);
    argonGB(B, v3, v4,  v9, v14);
  }

  function argonFillBlock(memA, offA, memB, offB, memOut, offOut, R, Z, withXor) {
    for (let i = 0; i < 256; i++) {
      const x = (memA[offA + i] ^ memB[offB + i]) >>> 0;
      R[i] = x;
      Z[i] = x;
    }
    for (let i = 0; i < 8; i++) {
      const b = i << 4;
      argonP(Z, b, b + 1, b + 2, b + 3, b + 4, b + 5, b + 6, b + 7, b + 8, b + 9, b + 10, b + 11, b + 12, b + 13, b + 14, b + 15);
    }
    for (let i = 0; i < 8; i++) {
      const b = i << 1;
      argonP(Z, b, b + 1, b + 16, b + 17, b + 32, b + 33, b + 48, b + 49, b + 64, b + 65, b + 80, b + 81, b + 96, b + 97, b + 112, b + 113);
    }
    if (withXor) {
      for (let i = 0; i < 256; i++) {
        memOut[offOut + i] = (memOut[offOut + i] ^ R[i] ^ Z[i]) >>> 0;
      }
    } else {
      for (let i = 0; i < 256; i++) {
        memOut[offOut + i] = (R[i] ^ Z[i]) >>> 0;
      }
    }
  }

  function mulHi32(x, y) {
    const x0 = x & 0xffff, x1 = x >>> 16;
    const y0 = y & 0xffff, y1 = y >>> 16;
    const p00 = x0 * y0, p01 = x0 * y1, p10 = x1 * y0, p11 = x1 * y1;
    const mid = (p00 >>> 16) + (p01 & 0xffff) + (p10 & 0xffff);
    return (p11 + (p01 >>> 16) + (p10 >>> 16) + (mid >>> 16)) >>> 0;
  }

  function argonIndexAlpha(pass, slice, index, laneLength, segmentLength, pseudoRand, sameLane) {
    let refAreaSize;
    if (pass === 0) {
      if (slice === 0) refAreaSize = index - 1;
      else if (sameLane) refAreaSize = slice * segmentLength + index - 1;
      else refAreaSize = slice * segmentLength + (index === 0 ? -1 : 0);
    } else {
      if (sameLane) refAreaSize = laneLength - segmentLength + index - 1;
      else refAreaSize = laneLength - segmentLength + (index === 0 ? -1 : 0);
    }
    let relPos = mulHi32(pseudoRand, pseudoRand);
    relPos = (refAreaSize - 1 - mulHi32(refAreaSize, relPos)) >>> 0;
    const startPos = pass === 0 ? 0 : (slice === 3 ? 0 : (slice + 1) * segmentLength);
    return (startPos + relPos) % laneLength;
  }

  function validateKdfParams(params) {
    if (!params || typeof params !== "object") {
      throw new Error("Missing KDF parameters");
    }
    if (String(params.kdf || "").toLowerCase() === "argon2id") {
      const m = Number(params.memoryKiB);
      const t = Number(params.iterations);
      const p = Number(params.parallelism);
      if (!Number.isInteger(t) || t < 1 || t > MAX_ARGON2_ITERATIONS) {
        throw new Error(`Invalid Argon2id iterations: ${params.iterations}`);
      }
      if (!Number.isInteger(p) || p < 1 || p > MAX_ARGON2_PARALLELISM) {
        throw new Error(`Invalid Argon2id parallelism: ${params.parallelism}`);
      }
      if (!Number.isInteger(m) || m < 8 * p || m > MAX_ARGON2_MEMORY_KIB) {
        throw new Error(`Invalid Argon2id memoryKiB: ${params.memoryKiB}`);
      }
      return;
    }
    const iters = Number(params.iterations);
    if (!Number.isInteger(iters) || iters < 1 || iters > MAX_PBKDF2_ITERATIONS) {
      throw new Error(`Invalid PBKDF2 iterations: ${params.iterations}`);
    }
  }

  function argon2idRaw(passwordBytes, saltBytes, opts = {}) {
    const tCost = Number(opts.iterations ?? opts.tCost ?? ARGON2ID_DEFAULTS.iterations);
    const mCost = Number(opts.memoryKiB ?? opts.mCost ?? ARGON2ID_DEFAULTS.memoryKiB);
    const lanes = Number(opts.parallelism ?? opts.lanes ?? ARGON2ID_DEFAULTS.parallelism);
    const outLen = Number(opts.outLen ?? 32);
    if (!Number.isInteger(tCost) || tCost < 1 || tCost > MAX_ARGON2_ITERATIONS) {
      throw new Error(`Invalid Argon2id iterations: ${tCost}`);
    }
    if (!Number.isInteger(lanes) || lanes < 1 || lanes > MAX_ARGON2_PARALLELISM) {
      throw new Error(`Invalid Argon2id parallelism: ${lanes}`);
    }
    if (!Number.isInteger(mCost) || mCost < 8 * lanes || mCost > MAX_ARGON2_MEMORY_KIB) {
      throw new Error(`Invalid Argon2id memoryKiB: ${mCost}`);
    }
    if (!Number.isInteger(outLen) || outLen < 4 || outLen > MAX_ARGON2_OUTLEN) {
      throw new Error(`Invalid Argon2id outLen: ${outLen}`);
    }

    const secret = opts.secret || new Uint8Array(0);
    const ad = opts.ad || new Uint8Array(0);

    const h0In = new Uint8Array(40 + passwordBytes.length + saltBytes.length + secret.length + ad.length);
    let H0 = null;
    const segmentLength = Math.floor(mCost / (lanes * 4));
    const laneLength = segmentLength * 4;
    const memBlocks = laneLength * lanes;
    const mem = new Uint32Array(memBlocks * 256);
    const seed = new Uint8Array(72);
    const zeroBlock = new Uint32Array(256);
    const inputBlock = new Uint32Array(256);
    const addrBlock = new Uint32Array(256);
    const R = new Uint32Array(256);
    const Z = new Uint32Array(256);
    const finalBlock = new Uint32Array(256);
    const finalBytes = new Uint8Array(1024);

    try {
      let off = 0;
      writeLE32(h0In, off, lanes); off += 4;
      writeLE32(h0In, off, outLen); off += 4;
      writeLE32(h0In, off, mCost); off += 4;
      writeLE32(h0In, off, tCost); off += 4;
      writeLE32(h0In, off, 0x13); off += 4; // Argon2 v1.3
      writeLE32(h0In, off, 2); off += 4;    // Argon2id = 2
      writeLE32(h0In, off, passwordBytes.length); off += 4;
      if (passwordBytes.length) { h0In.set(passwordBytes, off); off += passwordBytes.length; }
      writeLE32(h0In, off, saltBytes.length); off += 4;
      if (saltBytes.length) { h0In.set(saltBytes, off); off += saltBytes.length; }
      writeLE32(h0In, off, secret.length); off += 4;
      if (secret.length) { h0In.set(secret, off); off += secret.length; }
      writeLE32(h0In, off, ad.length); off += 4;
      if (ad.length) { h0In.set(ad, off); off += ad.length; }

      H0 = blake2b(h0In, 64);
      h0In.fill(0);
      seed.set(H0, 0);

      for (let l = 0; l < lanes; l++) {
        for (let idx = 0; idx < 2; idx++) {
          writeLE32(seed, 64, idx);
          writeLE32(seed, 68, l);
          const blk = blake2bLong(seed, 1024);
          const base = (l * laneLength + idx) * 256;
          for (let w = 0; w < 256; w++) {
            const j = w << 2;
            mem[base + w] = (blk[j] | (blk[j + 1] << 8) | (blk[j + 2] << 16) | (blk[j + 3] << 24)) >>> 0;
          }
          blk.fill(0);
        }
      }

      for (let pass = 0; pass < tCost; pass++) {
        for (let slice = 0; slice < 4; slice++) {
          const dataIndependent = pass === 0 && slice < 2;
          for (let lane = 0; lane < lanes; lane++) {
            if (dataIndependent) {
              inputBlock.fill(0);
              inputBlock[0] = pass;
              inputBlock[2] = lane;
              inputBlock[4] = slice;
              inputBlock[6] = memBlocks;
              inputBlock[8] = tCost;
              inputBlock[10] = 2; // Argon2id
            }
            const startIdx = pass === 0 && slice === 0 ? 2 : 0;
            for (let idx = startIdx; idx < segmentLength; idx++) {
              const curOffset = slice * segmentLength + idx;
              const prevOffset = curOffset === 0 ? laneLength - 1 : curOffset - 1;
              let J1, J2;
              if (dataIndependent) {
                const addrIdx = idx & 127;
                if (addrIdx === 0 || (pass === 0 && slice === 0 && idx === 2)) {
                  inputBlock[12] = (inputBlock[12] + 1) >>> 0;
                  if (inputBlock[12] === 0) inputBlock[13] = (inputBlock[13] + 1) >>> 0;
                  argonFillBlock(zeroBlock, 0, inputBlock, 0, addrBlock, 0, R, Z, false);
                  argonFillBlock(zeroBlock, 0, addrBlock, 0, addrBlock, 0, R, Z, false);
                }
                J1 = addrBlock[addrIdx << 1];
                J2 = addrBlock[(addrIdx << 1) + 1];
              } else {
                const prevBase = (lane * laneLength + prevOffset) * 256;
                J1 = mem[prevBase];
                J2 = mem[prevBase + 1];
              }
              const refLane = pass === 0 && slice === 0 ? lane : (J2 % lanes);
              const refIdx = argonIndexAlpha(pass, slice, idx, laneLength, segmentLength, J1, refLane === lane);
              argonFillBlock(
                mem, (lane * laneLength + prevOffset) * 256,
                mem, (refLane * laneLength + refIdx) * 256,
                mem, (lane * laneLength + curOffset) * 256,
                R, Z, pass !== 0
              );
            }
          }
        }
      }

      const firstEnd = (laneLength - 1) * 256;
      for (let i = 0; i < 256; i++) finalBlock[i] = mem[firstEnd + i];
      for (let l = 1; l < lanes; l++) {
        const lEnd = (l * laneLength + laneLength - 1) * 256;
        for (let i = 0; i < 256; i++) finalBlock[i] = (finalBlock[i] ^ mem[lEnd + i]) >>> 0;
      }

      for (let w = 0; w < 256; w++) writeLE32(finalBytes, w << 2, finalBlock[w]);
      return blake2bLong(finalBytes, outLen);
    } finally {
      // Wipe working memory best-effort
      h0In.fill(0);
      if (H0) H0.fill(0);
      seed.fill(0);
      mem.fill(0);
      zeroBlock.fill(0);
      inputBlock.fill(0);
      addrBlock.fill(0);
      finalBlock.fill(0);
      finalBytes.fill(0);
      R.fill(0);
      Z.fill(0);
    }
  }

  function randomBytes(length) {
    const arr = new Uint8Array(length);
    crypto.getRandomValues(arr);
    return arr;
  }

  function randomIndex(max) {
    if (max <= 1) return 0;
    const range = 0x100000000;
    const limit = range - (range % max);
    const buf = new Uint32Array(1);
    let val;
    do {
      crypto.getRandomValues(buf);
      val = buf[0];
    } while (val >= limit);
    return val % max;
  }

  function bytesToBase64(bytes) {
    let binary = "";
    const chunkSize = 0x8000;
    for (let i = 0; i < bytes.length; i += chunkSize) {
      binary += String.fromCharCode.apply(null, bytes.subarray(i, i + chunkSize));
    }
    return btoa(binary);
  }

  function base64ToBytes(b64) {
    const binary = atob(b64);
    const bytes = new Uint8Array(binary.length);
    for (let i = 0; i < binary.length; i++) {
      bytes[i] = binary.charCodeAt(i);
    }
    return bytes;
  }

  function isValidBundle(bundle) {
    return Boolean(
      bundle &&
      (bundle.format === "sovkey-encrypted" || bundle.format === "vaultkey-encrypted") &&
      bundle.salt &&
      bundle.iv &&
      bundle.data
    );
  }

  function kdfParamsFromBundle(bundle) {
    let params;
    if (bundle && String(bundle.kdf || "").toLowerCase() === "argon2id") {
      params = {
        kdf: "Argon2id",
        version: Number(bundle.version) >= 2 ? Number(bundle.version) : 2,
        memoryKiB: bundle.memoryKiB !== undefined && bundle.memoryKiB !== null ? Number(bundle.memoryKiB) : ARGON2ID_DEFAULTS.memoryKiB,
        iterations: bundle.iterations !== undefined && bundle.iterations !== null ? Number(bundle.iterations) : ARGON2ID_DEFAULTS.iterations,
        parallelism: bundle.parallelism !== undefined && bundle.parallelism !== null ? Number(bundle.parallelism) : ARGON2ID_DEFAULTS.parallelism
      };
    } else {
      params = {
        kdf: "PBKDF2-SHA256",
        version: 1,
        iterations: bundle?.iterations !== undefined && bundle?.iterations !== null ? Number(bundle.iterations) : PBKDF2_ITERATIONS
      };
    }
    validateKdfParams(params);
    return params;
  }

  function normalizeKdfParams(kdfParams) {
    let params;
    if (!kdfParams || String(kdfParams.kdf || "").toLowerCase() === "argon2id") {
      params = {
        kdf: "Argon2id",
        version: 2,
        memoryKiB: kdfParams?.memoryKiB !== undefined && kdfParams?.memoryKiB !== null ? Number(kdfParams.memoryKiB) : ARGON2ID_DEFAULTS.memoryKiB,
        iterations: kdfParams?.iterations !== undefined && kdfParams?.iterations !== null ? Number(kdfParams.iterations) : ARGON2ID_DEFAULTS.iterations,
        parallelism: kdfParams?.parallelism !== undefined && kdfParams?.parallelism !== null ? Number(kdfParams.parallelism) : ARGON2ID_DEFAULTS.parallelism
      };
    } else {
      params = {
        kdf: "PBKDF2-SHA256",
        version: 1,
        iterations: kdfParams.iterations !== undefined && kdfParams.iterations !== null ? Number(kdfParams.iterations) : PBKDF2_ITERATIONS
      };
    }
    validateKdfParams(params);
    return params;
  }

  async function deriveKeyPbkdf2(password, saltBytes, iterations = PBKDF2_ITERATIONS) {
    if (!Number.isInteger(iterations) || iterations < 1 || iterations > MAX_PBKDF2_ITERATIONS) {
      throw new Error(`Invalid PBKDF2 iterations: ${iterations}`);
    }
    const enc = new TextEncoder();
    const pwdBytes = enc.encode(password);
    try {
      const keyMaterial = await crypto.subtle.importKey(
        "raw",
        pwdBytes,
        { name: "PBKDF2" },
        false,
        ["deriveKey"]
      );
      return await crypto.subtle.deriveKey(
        {
          name: "PBKDF2",
          salt: saltBytes,
          iterations,
          hash: "SHA-256"
        },
        keyMaterial,
        { name: "AES-GCM", length: 256 },
        true,
        ["encrypt", "decrypt"]
      );
    } finally {
      pwdBytes.fill(0);
    }
  }

  function argon2idOffThread(pwdBytes, saltBytes, normParams) {
    return new Promise((resolve, reject) => {
      if (
        typeof window === "undefined" ||
        typeof Worker !== "function" ||
        typeof location === "undefined" ||
        location.protocol === "file:"
      ) {
        reject(new Error("worker-unavailable"));
        return;
      }
      let worker;
      try {
        const extApi = globalThis.browser || globalThis.chrome;
        const workerUrl = extApi?.runtime?.getURL ? extApi.runtime.getURL("kdf-worker.js") : "kdf-worker.js";
        worker = new Worker(workerUrl);
      } catch (err) {
        reject(err);
        return;
      }
      const reqId = Math.random().toString(36).slice(2);
      const cleanup = () => {
        try { worker.terminate(); } catch (_) {}
      };
      worker.onmessage = (ev) => {
        const msg = ev.data || {};
        if (msg.id !== reqId) return;
        cleanup();
        if (msg.ok && msg.keyBuf) {
          resolve(new Uint8Array(msg.keyBuf));
        } else {
          reject(new Error(msg.error || "Argon2id worker failed"));
        }
      };
      worker.onerror = (err) => {
        cleanup();
        reject(err instanceof Error ? err : new Error("Argon2id worker error"));
      };
      const pwdCopy = new Uint8Array(pwdBytes);
      const saltCopy = new Uint8Array(saltBytes);
      worker.postMessage(
        { id: reqId, passwordBytes: pwdCopy, saltBytes: saltCopy, params: normParams },
        [pwdCopy.buffer, saltCopy.buffer]
      );
    });
  }

  async function deriveKeyArgon2id(password, saltBytes, params = ARGON2ID_DEFAULTS) {
    const normParams = {
      kdf: "Argon2id",
      memoryKiB: params?.memoryKiB !== undefined && params?.memoryKiB !== null ? Number(params.memoryKiB) : ARGON2ID_DEFAULTS.memoryKiB,
      iterations: params?.iterations !== undefined && params?.iterations !== null ? Number(params.iterations) : ARGON2ID_DEFAULTS.iterations,
      parallelism: params?.parallelism !== undefined && params?.parallelism !== null ? Number(params.parallelism) : ARGON2ID_DEFAULTS.parallelism,
      outLen: 32
    };
    validateKdfParams(normParams);
    const pwdBytes = new TextEncoder().encode(password);
    let raw;
    try {
      raw = await argon2idOffThread(pwdBytes, saltBytes, normParams);
    } catch (_) {
      raw = argon2idRaw(pwdBytes, saltBytes, normParams);
    } finally {
      pwdBytes.fill(0);
    }
    try {
      return await crypto.subtle.importKey(
        "raw",
        raw,
        { name: "AES-GCM", length: 256 },
        true,
        ["encrypt", "decrypt"]
      );
    } finally {
      raw.fill(0);
    }
  }

  async function deriveKey(password, saltBytes, kdfParams = ARGON2ID_DEFAULTS) {
    const norm = normalizeKdfParams(kdfParams);
    if (norm.kdf === "Argon2id") {
      return deriveKeyArgon2id(password, saltBytes, norm);
    }
    return deriveKeyPbkdf2(password, saltBytes, norm.iterations);
  }


  async function decryptBundleWithPassword(bundle, password) {
    if (!isValidBundle(bundle)) {
      throw new Error("Invalid encrypted SovKey bundle");
    }
    const saltBytes = base64ToBytes(bundle.salt);
    const declaredKdf = kdfParamsFromBundle(bundle);
    try {
      const aesKey = await deriveKey(password, saltBytes, declaredKdf);
      const vault = await decryptVault(bundle, aesKey);
      return { vault, aesKey, saltBytes, kdfParams: declaredKdf, headerHealed: false };
    } catch (primaryErr) {
      // Self-healing fallback: if a v2.0.0/v2.1.0 background save mislabeled a PBKDF2 v1 vault header as Argon2id (or vice versa),
      // transparently test the alternate KDF with the same salt so the user is NEVER locked out!
      const altKdf = declaredKdf.kdf === "Argon2id" ? PBKDF2_DEFAULTS : ARGON2ID_DEFAULTS;
      try {
        const altKey = await deriveKey(password, saltBytes, altKdf);
        const vault = await decryptVault(bundle, altKey);
        return { vault, aesKey: altKey, saltBytes, kdfParams: altKdf, headerHealed: true };
      } catch (_) {
        throw primaryErr;
      }
    }
  }

  async function deriveKeyForBundle(password, bundle) {
    const saltBytes = base64ToBytes(bundle.salt);
    const kdfParams = kdfParamsFromBundle(bundle);
    const aesKey = await deriveKey(password, saltBytes, kdfParams);
    return { aesKey, saltBytes, kdfParams };
  }

  async function exportKeyBase64(aesKey) {
    const raw = await crypto.subtle.exportKey("raw", aesKey);
    return bytesToBase64(new Uint8Array(raw));
  }

  async function importKeyBase64(b64) {
    const raw = base64ToBytes(b64);
    return crypto.subtle.importKey(
      "raw",
      raw,
      { name: "AES-GCM", length: 256 },
      true,
      ["encrypt", "decrypt"]
    );
  }

  async function encryptVault(vaultObj, aesKey, saltBytes, kdfParams = ARGON2ID_DEFAULTS) {
    const iv = randomBytes(IV_LENGTH);
    const plaintext = new TextEncoder().encode(JSON.stringify(vaultObj));
    let ciphertext;
    try {
      ciphertext = await crypto.subtle.encrypt(
        { name: "AES-GCM", iv },
        aesKey,
        plaintext
      );
    } finally {
      plaintext.fill(0);
    }

    const norm = normalizeKdfParams(kdfParams);
    const out = {
      format: "sovkey-encrypted",
      version: norm.version,
      kdf: norm.kdf,
      iterations: norm.iterations,
      salt: bytesToBase64(saltBytes),
      iv: bytesToBase64(iv),
      data: bytesToBase64(new Uint8Array(ciphertext))
    };
    if (norm.kdf === "Argon2id") {
      out.memoryKiB = norm.memoryKiB;
      out.parallelism = norm.parallelism;
    }
    return out;
  }

  async function decryptVault(bundle, aesKey) {
    const iv = base64ToBytes(bundle.iv);
    const ciphertext = base64ToBytes(bundle.data);
    const decrypted = await crypto.subtle.decrypt(
      { name: "AES-GCM", iv },
      aesKey,
      ciphertext
    );
    const decBytes = new Uint8Array(decrypted);
    try {
      const jsonText = new TextDecoder().decode(decBytes);
      return JSON.parse(jsonText);
    } finally {
      decBytes.fill(0);
    }
  }

  function generatePassphrase(opts = {}) {
    const wordCount = Math.min(8, Math.max(3, Number(opts.words) || 4));
    const separator = typeof opts.separator === "string" ? opts.separator : "-";
    const capitalize = opts.capitalize !== false;
    const includeNumber = opts.includeNumber !== false;

    const chosen = [];
    for (let i = 0; i < wordCount; i++) {
      let w = PASSPHRASE_WORDS[randomIndex(PASSPHRASE_WORDS.length)];
      if (capitalize) w = w.charAt(0).toUpperCase() + w.slice(1);
      chosen.push(w);
    }

    if (includeNumber) {
      const idx = randomIndex(chosen.length);
      const num = randomIndex(90) + 10;
      chosen[idx] = `${chosen[idx]}${num}`;
    }

    return chosen.join(separator);
  }

  function generatePassword(lengthOrOpts = 20) {
    if (typeof lengthOrOpts === "object" && lengthOrOpts !== null) {
      if (lengthOrOpts.mode === "passphrase") {
        return generatePassphrase(lengthOrOpts);
      }
      const length = Math.min(64, Math.max(8, Number(lengthOrOpts.length) || 20));
      const noAmb = Boolean(lengthOrOpts.excludeAmbiguous);
      const pools = [];
      if (lengthOrOpts.lower !== false) {
        pools.push(noAmb ? "abcdefghjkmnpqrstuvwxyz" : "abcdefghijklmnopqrstuvwxyz");
      }
      if (lengthOrOpts.upper !== false) {
        pools.push(noAmb ? "ABCDEFGHJKLMNPQRSTUVWXYZ" : "ABCDEFGHIJKLMNOPQRSTUVWXYZ");
      }
      if (lengthOrOpts.digits !== false) {
        pools.push(noAmb ? "23456789" : "0123456789");
      }
      if (lengthOrOpts.symbols !== false) {
        pools.push("!@#$%^&*()-_=+[]{}");
      }
      if (pools.length === 0) {
        pools.push("abcdefghjkmnpqrstuvwxyz", "ABCDEFGHJKLMNPQRSTUVWXYZ", "23456789");
      }

      const all = pools.join("");
      const chars = pools.map((p) => p[randomIndex(p.length)]);
      while (chars.length < length) {
        chars.push(all[randomIndex(all.length)]);
      }
      for (let i = chars.length - 1; i > 0; i--) {
        const j = randomIndex(i + 1);
        [chars[i], chars[j]] = [chars[j], chars[i]];
      }
      return chars.join("");
    }

    return generatePassword({
      mode: "password",
      length: Number(lengthOrOpts) || 20,
      upper: true,
      lower: true,
      digits: true,
      symbols: true,
      excludeAmbiguous: true
    });
  }

  function evaluatePasswordStrength(password) {
    const pw = String(password || "");
    if (!pw) return { score: 0, level: "weak", isWeak: true };

    const lower = pw.toLowerCase();
    if (COMMON_WEAK.has(lower) || /^(.)\1+$/.test(pw)) {
      return { score: 1, level: "weak", isWeak: true };
    }

    let pool = 0;
    if (/[a-z]/.test(pw)) pool += 26;
    if (/[A-Z]/.test(pw)) pool += 26;
    if (/[0-9]/.test(pw)) pool += 10;
    if (/[^a-zA-Z0-9]/.test(pw)) pool += 32;

    const uniqueChars = new Set(pw).size;
    let entropy = pw.length * Math.log2(Math.max(2, pool));
    if (uniqueChars <= 4) entropy *= 0.45;
    if (/^(0123|1234|2345|3456|4567|5678|6789|abcd|qwer)/i.test(lower)) entropy *= 0.7;

    if (pw.length < 8 || entropy < 36) return { score: 1, level: "weak", isWeak: true };
    if (pw.length < 10 || entropy < 52) return { score: 2, level: "fair", isWeak: pw.length < 9 };
    if (entropy < 72) return { score: 3, level: "good", isWeak: false };
    return { score: 4, level: "strong", isWeak: false };
  }


  function cleanCardNumber(raw) {
    return String(raw || "").replace(/\D/g, "").slice(0, 19);
  }

  function detectCardBrand(raw) {
    const d = cleanCardNumber(raw);
    if (!d) return "";
    if (/^220[0-4]/.test(d)) return "Mir";
    if (/^4/.test(d)) return "Visa";
    if (/^(5[1-5]|222[1-9]|22[3-9]|2[3-6]|27[01]|2720)/.test(d)) return "Mastercard";
    if (/^3[47]/.test(d)) return "Amex";
    if (/^62/.test(d)) return "UnionPay";
    if (/^(6011|65|64[4-9])/.test(d)) return "Discover";
    if (/^35/.test(d)) return "JCB";
    return "Card";
  }

  function isValidLuhn(raw) {
    const d = cleanCardNumber(raw);
    if (d.length < 12 || d.length > 19) return false;
    let sum = 0;
    let alt = false;
    for (let i = d.length - 1; i >= 0; i--) {
      let n = d.charCodeAt(i) - 48;
      if (alt) {
        n *= 2;
        if (n > 9) n -= 9;
      }
      sum += n;
      alt = !alt;
    }
    return sum % 10 === 0;
  }

  function formatCardNumber(raw) {
    const d = cleanCardNumber(raw);
    if (!d) return "";
    if (/^3[47]/.test(d)) {
      return [d.slice(0, 4), d.slice(4, 10), d.slice(10, 15)].filter(Boolean).join(" ");
    }
    return d.replace(/(.{4})/g, "$1 ").trim();
  }

  function maskCardNumber(raw) {
    const d = cleanCardNumber(raw);
    if (!d) return "";
    if (d.length <= 4) return d;
    return `•••• •••• •••• ${d.slice(-4)}`;
  }


  const MAX_ATTACHMENT_BYTES = 1 * 1024 * 1024;       // 1 MB per file
  const MAX_VAULT_ATTACHMENTS_BYTES = 5 * 1024 * 1024; // 5 MB total vault attachments (~8.9 MB encrypted, fits 10 MB browser quota)

  function formatFileSize(bytes) {
    const b = Math.max(0, Number(bytes) || 0);
    if (b < 1024) return `${b} B`;
    if (b < 1024 * 1024) return `${(b / 1024).toFixed(1)} KB`;
    return `${(b / (1024 * 1024)).toFixed(2)} MB`;
  }

  function estimateAttachmentStoredBytes(att) {
    if (!att || typeof att.data !== "string") return 0;
    return Math.floor((att.data.length * 3) / 4);
  }

  function totalVaultAttachmentBytes(vaultObj, excludeItemId = null) {
    const items = Array.isArray(vaultObj?.items) ? vaultObj.items : [];
    let total = 0;
    for (const it of items) {
      if (!it || it.deletedAt) continue;
      if (excludeItemId && it.id === excludeItemId) continue;
      if (Array.isArray(it.attachments)) {
        for (const att of it.attachments) {
          total += estimateAttachmentStoredBytes(att);
        }
      }
    }
    return total;
  }

  async function encodeAttachmentBytes(rawBytes, name, mime = "application/octet-stream") {
    const bytes = rawBytes instanceof Uint8Array ? rawBytes : new Uint8Array(rawBytes);
    if (bytes.byteLength === 0) throw new Error("Empty file");
    if (bytes.byteLength > MAX_ATTACHMENT_BYTES) {
      throw new Error(`File exceeds 1 MB limit (${formatFileSize(bytes.byteLength)})`);
    }
    let payloadBytes = bytes;
    let gz = false;
    if (typeof CompressionStream === "function") {
      try {
        const stream = new Blob([bytes]).stream().pipeThrough(new CompressionStream("gzip"));
        const compressed = new Uint8Array(await new Response(stream).arrayBuffer());
        if (compressed.byteLength < bytes.byteLength) {
          payloadBytes = compressed;
          gz = true;
        }
      } catch (_) {}
    }
    return {
      id: crypto.randomUUID(),
      name: String(name || "file.bin").trim().slice(0, 140),
      mime: String(mime || "application/octet-stream").slice(0, 120),
      size: bytes.byteLength,
      gz,
      data: bytesToBase64(payloadBytes),
      addedAt: Date.now()
    };
  }

  async function decodeAttachmentBytes(att) {
    if (!att || typeof att.data !== "string") throw new Error("Invalid attachment");
    const raw = base64ToBytes(att.data);
    if (att.gz && typeof DecompressionStream === "function") {
      const stream = new Blob([raw]).stream().pipeThrough(new DecompressionStream("gzip"));
      return new Uint8Array(await new Response(stream).arrayBuffer());
    }
    return raw;
  }

  return {
    SALT_LENGTH,
    IV_LENGTH,
    PBKDF2_ITERATIONS,
    ARGON2ID_DEFAULTS,
    PBKDF2_DEFAULTS,
    argon2idRaw,
    randomBytes,
    bytesToBase64,
    base64ToBytes,
    isValidBundle,
    kdfParamsFromBundle,
    deriveKey,
    deriveKeyArgon2id,
    deriveKeyPbkdf2,
    deriveKeyForBundle,
    decryptBundleWithPassword,
    exportKeyBase64,
    importKeyBase64,
    encryptVault,
    decryptVault,
    generatePassword,
    evaluatePasswordStrength,
    cleanCardNumber,
    detectCardBrand,
    isValidLuhn,
    formatCardNumber,
    maskCardNumber,
    MAX_ATTACHMENT_BYTES,
    MAX_VAULT_ATTACHMENTS_BYTES,
    formatFileSize,
    estimateAttachmentStoredBytes,
    totalVaultAttachmentBytes,
    encodeAttachmentBytes,
    decodeAttachmentBytes
  };
})();
