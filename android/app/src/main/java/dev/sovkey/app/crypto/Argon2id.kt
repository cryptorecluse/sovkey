package dev.sovkey.app.crypto

/**
 * Pure 64-bit Kotlin implementation of RFC 9106 Argon2id (v1.3) and RFC 7693 BLAKE2b.
 * Verified bit-for-bit against OpenSSL/RFC 9106 Section 5.3 test vectors.
 * Zero JNI / native .so dependencies -> compatible with 16 KB page alignment on Android 15+.
 */
object Argon2id {
    private val B2B_IV = longArrayOf(
        0x6a09e667f3bcc908L, -0x4498517a7b3558c5L,
        0x3c6ef372fe94f82bL, -0x5ab00ac5a0e2c90fL,
        0x510e527fade682d1L, -0x64fa9773d4c193e1L,
        0x1f83d9abfb41bd6bL, 0x5be0cd19137e2179L
    )

    private val SIGMA = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
        intArrayOf(14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3),
        intArrayOf(11, 8, 12, 0, 5, 2, 15, 13, 10, 14, 3, 6, 7, 1, 9, 4),
        intArrayOf(7, 9, 3, 1, 13, 12, 11, 14, 2, 6, 5, 10, 4, 0, 15, 8),
        intArrayOf(9, 0, 5, 7, 2, 4, 10, 15, 14, 1, 11, 12, 6, 8, 3, 13),
        intArrayOf(2, 12, 6, 10, 0, 11, 8, 3, 4, 13, 7, 5, 15, 14, 1, 9),
        intArrayOf(12, 5, 1, 15, 14, 13, 4, 10, 0, 7, 6, 3, 9, 2, 8, 11),
        intArrayOf(13, 11, 7, 14, 12, 1, 3, 9, 5, 0, 15, 4, 8, 6, 2, 10),
        intArrayOf(6, 15, 14, 9, 11, 3, 0, 8, 12, 2, 13, 7, 1, 4, 10, 5),
        intArrayOf(10, 2, 8, 4, 7, 6, 1, 5, 15, 11, 9, 14, 3, 12, 13, 0),
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
        intArrayOf(14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3)
    )

    private fun rotr64(v: Long, s: Int): Long = (v ushr s) or (v shl (64 - s))

    private fun fBlaMka(x: Long, y: Long): Long {
        val xy = (x and 0xFFFFFFFFL) * (y and 0xFFFFFFFFL)
        return x + y + (xy shl 1)
    }

    private fun loadLE64(b: ByteArray, off: Int): Long {
        return (b[off].toLong() and 0xffL) or
            ((b[off + 1].toLong() and 0xffL) shl 8) or
            ((b[off + 2].toLong() and 0xffL) shl 16) or
            ((b[off + 3].toLong() and 0xffL) shl 24) or
            ((b[off + 4].toLong() and 0xffL) shl 32) or
            ((b[off + 5].toLong() and 0xffL) shl 40) or
            ((b[off + 6].toLong() and 0xffL) shl 48) or
            ((b[off + 7].toLong() and 0xffL) shl 56)
    }

    private fun storeLE64(b: ByteArray, off: Int, v: Long) {
        b[off] = (v and 0xffL).toByte()
        b[off + 1] = ((v ushr 8) and 0xffL).toByte()
        b[off + 2] = ((v ushr 16) and 0xffL).toByte()
        b[off + 3] = ((v ushr 24) and 0xffL).toByte()
        b[off + 4] = ((v ushr 32) and 0xffL).toByte()
        b[off + 5] = ((v ushr 40) and 0xffL).toByte()
        b[off + 6] = ((v ushr 48) and 0xffL).toByte()
        b[off + 7] = ((v ushr 56) and 0xffL).toByte()
    }

    private fun storeLE32(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xff).toByte()
        b[off + 1] = ((v ushr 8) and 0xff).toByte()
        b[off + 2] = ((v ushr 16) and 0xff).toByte()
        b[off + 3] = ((v ushr 24) and 0xff).toByte()
    }

    private fun b2bG(v: LongArray, a: Int, b: Int, c: Int, d: Int, x: Long, y: Long) {
        v[a] = v[a] + v[b] + x
        v[d] = rotr64(v[d] xor v[a], 32)
        v[c] = v[c] + v[d]
        v[b] = rotr64(v[b] xor v[c], 24)
        v[a] = v[a] + v[b] + y
        v[d] = rotr64(v[d] xor v[a], 16)
        v[c] = v[c] + v[d]
        v[b] = rotr64(v[b] xor v[c], 63)
    }

    private fun blake2b(input: ByteArray, outLen: Int): ByteArray {
        val h = B2B_IV.copyOf()
        h[0] = h[0] xor (0x01010000L xor outLen.toLong())
        val v = LongArray(16)
        val m = LongArray(16)
        val blk = ByteArray(128)
        var t = 0L
        var pos = 0
        val inLen = input.size

        while (true) {
            val rem = inLen - pos
            val isLast = rem <= 128
            val take = if (isLast) rem else 128
            blk.fill(0)
            if (take > 0) System.arraycopy(input, pos, blk, 0, take)
            pos += take
            t += take.toLong()

            for (i in 0 until 16) m[i] = loadLE64(blk, i shl 3)
            for (i in 0 until 8) {
                v[i] = h[i]
                v[i + 8] = B2B_IV[i]
            }
            v[12] = v[12] xor t
            if (isLast) v[14] = v[14] xor -1L

            for (r in 0 until 12) {
                val s = SIGMA[r]
                b2bG(v, 0, 4, 8, 12, m[s[0]], m[s[1]])
                b2bG(v, 1, 5, 9, 13, m[s[2]], m[s[3]])
                b2bG(v, 2, 6, 10, 14, m[s[4]], m[s[5]])
                b2bG(v, 3, 7, 11, 15, m[s[6]], m[s[7]])
                b2bG(v, 0, 5, 10, 15, m[s[8]], m[s[9]])
                b2bG(v, 1, 6, 11, 12, m[s[10]], m[s[11]])
                b2bG(v, 2, 7, 8, 13, m[s[12]], m[s[13]])
                b2bG(v, 3, 4, 9, 14, m[s[14]], m[s[15]])
            }
            for (i in 0 until 8) h[i] = h[i] xor v[i] xor v[i + 8]
            if (isLast) break
        }

        val full = ByteArray(64)
        for (i in 0 until 8) storeLE64(full, i shl 3, h[i])
        return full.copyOf(outLen)
    }

    private fun blake2bLong(input: ByteArray, outLen: Int): ByteArray {
        val buf = ByteArray(4 + input.size)
        storeLE32(buf, 0, outLen)
        System.arraycopy(input, 0, buf, 4, input.size)
        if (outLen <= 64) return blake2b(buf, outLen)

        val out = ByteArray(outLen)
        var v = blake2b(buf, 64)
        System.arraycopy(v, 0, out, 0, 32)
        var outPos = 32
        var toProduce = outLen - 32
        while (toProduce > 64) {
            v = blake2b(v, 64)
            System.arraycopy(v, 0, out, outPos, 32)
            outPos += 32
            toProduce -= 32
        }
        val last = blake2b(v, toProduce)
        System.arraycopy(last, 0, out, outPos, toProduce)
        return out
    }

    private fun gb(z: LongArray, a: Int, b: Int, c: Int, d: Int) {
        var za = fBlaMka(z[a], z[b])
        var zd = rotr64(z[d] xor za, 32)
        var zc = fBlaMka(z[c], zd)
        var zb = rotr64(z[b] xor zc, 24)
        za = fBlaMka(za, zb)
        zd = rotr64(zd xor za, 16)
        zc = fBlaMka(zc, zd)
        zb = rotr64(zb xor zc, 63)
        z[a] = za; z[b] = zb; z[c] = zc; z[d] = zd
    }

    private fun pRound(
        z: LongArray,
        v0: Int, v1: Int, v2: Int, v3: Int, v4: Int, v5: Int, v6: Int, v7: Int,
        v8: Int, v9: Int, v10: Int, v11: Int, v12: Int, v13: Int, v14: Int, v15: Int
    ) {
        gb(z, v0, v4, v8, v12)
        gb(z, v1, v5, v9, v13)
        gb(z, v2, v6, v10, v14)
        gb(z, v3, v7, v11, v15)
        gb(z, v0, v5, v10, v15)
        gb(z, v1, v6, v11, v12)
        gb(z, v2, v7, v8, v13)
        gb(z, v3, v4, v9, v14)
    }

    private fun fillBlock(
        memA: LongArray, offA: Int,
        memB: LongArray, offB: Int,
        memOut: LongArray, offOut: Int,
        rBuf: LongArray, zBuf: LongArray,
        withXor: Boolean
    ) {
        for (i in 0 until 128) {
            val x = memA[offA + i] xor memB[offB + i]
            rBuf[i] = x
            zBuf[i] = x
        }
        for (i in 0 until 8) {
            val b = i shl 4
            pRound(zBuf, b, b + 1, b + 2, b + 3, b + 4, b + 5, b + 6, b + 7, b + 8, b + 9, b + 10, b + 11, b + 12, b + 13, b + 14, b + 15)
        }
        for (i in 0 until 8) {
            val b = i shl 1
            pRound(zBuf, b, b + 1, b + 16, b + 17, b + 32, b + 33, b + 48, b + 49, b + 64, b + 65, b + 80, b + 81, b + 96, b + 97, b + 112, b + 113)
        }
        if (withXor) {
            for (i in 0 until 128) memOut[offOut + i] = memOut[offOut + i] xor rBuf[i] xor zBuf[i]
        } else {
            for (i in 0 until 128) memOut[offOut + i] = rBuf[i] xor zBuf[i]
        }
    }

    private fun indexAlpha(
        pass: Int,
        slice: Int,
        index: Int,
        laneLength: Int,
        segmentLength: Int,
        pseudoRand32: Long,
        sameLane: Boolean
    ): Int {
        val refAreaSize = if (pass == 0) {
            when {
                slice == 0 -> index - 1
                sameLane -> slice * segmentLength + index - 1
                else -> slice * segmentLength + if (index == 0) -1 else 0
            }
        } else {
            if (sameLane) laneLength - segmentLength + index - 1
            else laneLength - segmentLength + if (index == 0) -1 else 0
        }
        val p = pseudoRand32 and 0xFFFFFFFFL
        var relPos = (p * p) ushr 32
        relPos = refAreaSize.toLong() - 1L - ((refAreaSize.toLong() * relPos) ushr 32)
        val startPos = if (pass == 0) 0 else if (slice == 3) 0 else (slice + 1) * segmentLength
        return ((startPos.toLong() + relPos) % laneLength.toLong()).toInt()
    }

    const val MAX_MEMORY_KIB = 524_288
    const val MAX_ITERATIONS = 20
    const val MAX_PARALLELISM = 16
    const val MAX_OUTPUT_LENGTH = 1024

    fun hash(
        password: ByteArray,
        salt: ByteArray,
        iterations: Int = 3,
        memoryKiB: Int = 65536,
        parallelism: Int = 1,
        outputLength: Int = 32,
        secret: ByteArray = ByteArray(0),
        associatedData: ByteArray = ByteArray(0)
    ): ByteArray {
        require(iterations in 1..MAX_ITERATIONS) { "Unsupported Argon2id iterations: $iterations" }
        require(parallelism in 1..MAX_PARALLELISM) { "Unsupported Argon2id parallelism: $parallelism" }
        val minMem = 8 * parallelism
        require(memoryKiB in minMem..MAX_MEMORY_KIB) { "Unsupported Argon2id memoryKiB: $memoryKiB" }
        require(outputLength in 4..MAX_OUTPUT_LENGTH) { "Unsupported Argon2id outputLength: $outputLength" }

        val tCost = iterations
        val lanes = parallelism
        val mCost = memoryKiB
        val outLen = outputLength

        val h0Len = 40 + password.size + salt.size + secret.size + associatedData.size
        val h0In = ByteArray(h0Len)
        var h0 = ByteArray(0)
        val segmentLength = mCost / (lanes * 4)
        val laneLength = segmentLength * 4
        val memBlocksLong = laneLength.toLong() * lanes.toLong()
        require(memBlocksLong > 0L && memBlocksLong * 128L <= Int.MAX_VALUE.toLong()) {
            "Argon2id memory allocation overflow"
        }
        val memBlocks = memBlocksLong.toInt()
        val mem = LongArray(memBlocks * 128)
        val seed = ByteArray(72)
        val zero = LongArray(128)
        val inp = LongArray(128)
        val addr = LongArray(128)
        val rBuf = LongArray(128)
        val zBuf = LongArray(128)
        val finalBlk = LongArray(128)
        val finalBytes = ByteArray(1024)

        try {
            var off = 0
            storeLE32(h0In, off, lanes); off += 4
            storeLE32(h0In, off, outLen); off += 4
            storeLE32(h0In, off, mCost); off += 4
            storeLE32(h0In, off, tCost); off += 4
            storeLE32(h0In, off, 0x13); off += 4
            storeLE32(h0In, off, 2); off += 4
            storeLE32(h0In, off, password.size); off += 4
            if (password.isNotEmpty()) { System.arraycopy(password, 0, h0In, off, password.size); off += password.size }
            storeLE32(h0In, off, salt.size); off += 4
            if (salt.isNotEmpty()) { System.arraycopy(salt, 0, h0In, off, salt.size); off += salt.size }
            storeLE32(h0In, off, secret.size); off += 4
            if (secret.isNotEmpty()) { System.arraycopy(secret, 0, h0In, off, secret.size); off += secret.size }
            storeLE32(h0In, off, associatedData.size); off += 4
            if (associatedData.isNotEmpty()) { System.arraycopy(associatedData, 0, h0In, off, associatedData.size) }

            h0 = blake2b(h0In, 64)
            h0In.fill(0)
            System.arraycopy(h0, 0, seed, 0, 64)

            for (l in 0 until lanes) {
                for (idx in 0 until 2) {
                    storeLE32(seed, 64, idx)
                    storeLE32(seed, 68, l)
                    val blkBytes = blake2bLong(seed, 1024)
                    val base = (l * laneLength + idx) * 128
                    for (w in 0 until 128) mem[base + w] = loadLE64(blkBytes, w shl 3)
                    blkBytes.fill(0)
                }
            }

            for (pass in 0 until tCost) {
                for (slice in 0 until 4) {
                    val dataInd = pass == 0 && slice < 2
                    for (lane in 0 until lanes) {
                        if (dataInd) {
                            inp.fill(0L)
                            inp[0] = pass.toLong()
                            inp[1] = lane.toLong()
                            inp[2] = slice.toLong()
                            inp[3] = memBlocks.toLong()
                            inp[4] = tCost.toLong()
                            inp[5] = 2L
                        }
                        val startIdx = if (pass == 0 && slice == 0) 2 else 0
                        for (idx in startIdx until segmentLength) {
                            val curOff = slice * segmentLength + idx
                            val prevOff = if (curOff == 0) laneLength - 1 else curOff - 1
                            val pr: Long
                            if (dataInd) {
                                val ai = idx and 127
                                if (ai == 0 || (pass == 0 && slice == 0 && idx == 2)) {
                                    inp[6] = inp[6] + 1L
                                    fillBlock(zero, 0, inp, 0, addr, 0, rBuf, zBuf, false)
                                    fillBlock(zero, 0, addr, 0, addr, 0, rBuf, zBuf, false)
                                }
                                pr = addr[ai]
                            } else {
                                pr = mem[(lane * laneLength + prevOff) * 128]
                            }
                            val j1 = pr and 0xFFFFFFFFL
                            val j2 = pr ushr 32
                            val refLane = if (pass == 0 && slice == 0) lane else (j2 % lanes.toLong()).toInt()
                            val refIdx = indexAlpha(pass, slice, idx, laneLength, segmentLength, j1, refLane == lane)
                            fillBlock(
                                mem, (lane * laneLength + prevOff) * 128,
                                mem, (refLane * laneLength + refIdx) * 128,
                                mem, (lane * laneLength + curOff) * 128,
                                rBuf, zBuf, pass != 0
                            )
                        }
                    }
                }
            }

            val firstEnd = (laneLength - 1) * 128
            System.arraycopy(mem, firstEnd, finalBlk, 0, 128)
            for (l in 1 until lanes) {
                val lEnd = (l * laneLength + laneLength - 1) * 128
                for (i in 0 until 128) finalBlk[i] = finalBlk[i] xor mem[lEnd + i]
            }

            for (w in 0 until 128) storeLE64(finalBytes, w shl 3, finalBlk[w])
            return blake2bLong(finalBytes, outLen)
        } finally {
            h0In.fill(0)
            h0.fill(0)
            seed.fill(0)
            mem.fill(0L)
            zero.fill(0L)
            inp.fill(0L)
            addr.fill(0L)
            rBuf.fill(0L)
            zBuf.fill(0L)
            finalBlk.fill(0L)
            finalBytes.fill(0)
        }
    }
}
