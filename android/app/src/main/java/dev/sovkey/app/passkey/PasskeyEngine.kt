package dev.sovkey.app.passkey

import android.util.Base64
import dev.sovkey.app.crypto.VaultCrypto
import dev.sovkey.app.model.DomainMatcher
import dev.sovkey.app.model.VaultData
import dev.sovkey.app.model.VaultItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPrivateKeySpec
import java.util.UUID

data class PasskeyRecord(
    val id: String,
    val rpId: String,
    val rpName: String,
    val userName: String,
    val userDisplayName: String,
    val userHandleB64: String,
    val alg: Int,
    val privateJwk: JSONObject,
    val createdAt: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("rpId", rpId)
        put("rpName", rpName)
        put("userName", userName)
        put("userDisplayName", userDisplayName)
        put("userHandleB64", userHandleB64)
        put("alg", alg)
        put("privateJwk", privateJwk)
        put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(obj: JSONObject?): PasskeyRecord? {
            if (obj == null) return null
            val id = obj.optString("id")
            val rpId = obj.optString("rpId")
            val jwk = obj.optJSONObject("privateJwk") ?: return null
            if (id.isEmpty() || rpId.isEmpty()) return null
            return PasskeyRecord(
                id = id,
                rpId = rpId,
                rpName = obj.optString("rpName", rpId),
                userName = obj.optString("userName", ""),
                userDisplayName = obj.optString("userDisplayName", ""),
                userHandleB64 = obj.optString("userHandleB64", ""),
                alg = obj.optInt("alg", -7),
                privateJwk = jwk,
                createdAt = obj.optLong("createdAt", 0L)
            )
        }
    }
}

data class FoundPasskey(
    val item: VaultItem,
    val record: PasskeyRecord
)

data class CreatedPasskeyResult(
    val record: PasskeyRecord,
    val responseJson: String
)

object PasskeyEngine {

    fun toBase64Url(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    fun fromBase64Url(str: String): ByteArray {
        val clean = str.trim().replace('-', '+').replace('_', '/')
        val padded = when (clean.length % 4) {
            2 -> "$clean=="
            3 -> "$clean="
            else -> clean
        }
        return Base64.decode(padded, Base64.DEFAULT)
    }

    fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    fun sha256(text: String): ByteArray =
        sha256(text.toByteArray(Charsets.UTF_8))

    private fun toFixed32Bytes(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        val out = ByteArray(32)
        return when {
            raw.size == 32 -> raw
            raw.size > 32 -> {
                System.arraycopy(raw, raw.size - 32, out, 0, 32)
                out
            }
            else -> {
                System.arraycopy(raw, 0, out, 32 - raw.size, raw.size)
                out
            }
        }
    }

    // Minimal canonical CBOR encoder matching passkey.js byte-for-byte
    private fun cborHead(major: Int, n: Int): ByteArray {
        val m = major shl 5
        return when {
            n < 24 -> byteArrayOf((m or n).toByte())
            n < 0x100 -> byteArrayOf((m or 24).toByte(), n.toByte())
            n < 0x10000 -> byteArrayOf((m or 25).toByte(), ((n ushr 8) and 0xff).toByte(), (n and 0xff).toByte())
            else -> byteArrayOf(
                (m or 26).toByte(),
                ((n ushr 24) and 0xff).toByte(),
                ((n ushr 16) and 0xff).toByte(),
                ((n ushr 8) and 0xff).toByte(),
                (n and 0xff).toByte()
            )
        }
    }

    private fun cborInt(n: Int): ByteArray =
        if (n >= 0) cborHead(0, n) else cborHead(1, -1 - n)

    private fun cborBytes(bytes: ByteArray): ByteArray =
        concat(cborHead(2, bytes.size), bytes)

    private fun cborText(str: String): ByteArray {
        val b = str.toByteArray(Charsets.UTF_8)
        return concat(cborHead(3, b.size), b)
    }

    private fun cborMap(pairs: List<Pair<ByteArray, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(cborHead(5, pairs.size))
        for ((k, v) in pairs) {
            out.write(k)
            out.write(v)
        }
        return out.toByteArray()
    }

    private fun concat(vararg arrays: ByteArray): ByteArray {
        val total = arrays.sumOf { it.size }
        val out = ByteArray(total)
        var offset = 0
        for (a in arrays) {
            System.arraycopy(a, 0, out, offset, a.size)
            offset += a.size
        }
        return out
    }

    fun apkOriginFromCert(certBytes: ByteArray): String =
        "android:apk-key-hash:${toBase64Url(sha256(certBytes))}"

    private fun normalizeChallengeB64Url(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return try {
            toBase64Url(fromBase64Url(trimmed))
        } catch (_: Exception) {
            trimmed.replace('+', '-').replace('/', '_').trimEnd('=')
        }
    }

    private fun buildClientDataBytes(
        type: String,
        challengeB64: String,
        origin: String,
        androidPackageName: String?
    ): ByteArray {
        val obj = JSONObject().apply {
            put("type", type)
            put("challenge", normalizeChallengeB64Url(challengeB64))
            put("origin", origin)
            if (!androidPackageName.isNullOrBlank() && origin.startsWith("android:apk-key-hash:")) {
                put("androidPackageName", androidPackageName)
            } else {
                put("crossOrigin", false)
            }
        }
        return obj.toString().replace("\\/", "/").toByteArray(Charsets.UTF_8)
    }

    fun createPasskey(
        requestJson: String,
        origin: String,
        androidPackageName: String? = null,
        clientDataHash: ByteArray? = null
    ): CreatedPasskeyResult {
        val req = JSONObject(requestJson)
        val rpObj = req.optJSONObject("rp") ?: JSONObject()
        val userObj = req.optJSONObject("user") ?: JSONObject()

        val rawOriginHost = if (origin.startsWith("http://") || origin.startsWith("https://")) {
            origin.removePrefix("https://").removePrefix("http://").substringBefore("/").substringBefore(":")
        } else ""
        val rpId = rpObj.optString("id").trim().lowercase().ifEmpty { rawOriginHost }
        val rpName = rpObj.optString("name", rpId).ifBlank { rpId }
        val challengeB64 = req.optString("challenge", "")
        val userIdB64 = userObj.optString("id", "")
        val userName = userObj.optString("name", "")
        val userDisplayName = userObj.optString("displayName", userName).ifBlank { userName }

        // Generate ECDSA P-256 (secp256r1) key pair
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val kp = kpg.generateKeyPair()
        val pubKey = kp.public as ECPublicKey
        val privKey = kp.private as ECPrivateKey

        val xBytes = toFixed32Bytes(pubKey.w.affineX)
        val yBytes = toFixed32Bytes(pubKey.w.affineY)
        val dBytes = toFixed32Bytes(privKey.s)
        val spkiBytes = pubKey.encoded

        val privateJwk = JSONObject().apply {
            put("kty", "EC")
            put("crv", "P-256")
            put("x", toBase64Url(xBytes))
            put("y", toBase64Url(yBytes))
            put("d", toBase64Url(dBytes))
            put("ext", true)
            put("key_ops", JSONArray().put("sign"))
        }

        val cosePublicKey = cborMap(
            listOf(
                cborInt(1) to cborInt(2),   // kty: EC2
                cborInt(3) to cborInt(-7),  // alg: ES256
                cborInt(-1) to cborInt(1),  // crv: P-256
                cborInt(-2) to cborBytes(xBytes),
                cborInt(-3) to cborBytes(yBytes)
            )
        )

        val credentialId = VaultCrypto.randomBytes(32)
        val credentialIdB64 = toBase64Url(credentialId)

        val rpIdHash = sha256(rpId)
        val flags = byteArrayOf(0x5d) // UP | UV | BE | BS | AT
        val signCount = byteArrayOf(0, 0, 0, 0)
        val aaguid = ByteArray(16)
        val credIdLen = byteArrayOf(((credentialId.size ushr 8) and 0xff).toByte(), (credentialId.size and 0xff).toByte())

        val authData = concat(rpIdHash, flags, signCount, aaguid, credIdLen, credentialId, cosePublicKey)

        val attestationObject = cborMap(
            listOf(
                cborText("fmt") to cborText("none"),
                cborText("attStmt") to cborMap(emptyList()),
                cborText("authData") to cborBytes(authData)
            )
        )

        val clientDataBytes = buildClientDataBytes(
            type = "webauthn.create",
            challengeB64 = challengeB64,
            origin = origin,
            androidPackageName = androidPackageName
        )
        val clientDataB64 = toBase64Url(clientDataBytes)

        val credPropsRequested = req.optJSONObject("extensions")?.optBoolean("credProps", false) == true
        val extResults = JSONObject().apply {
            if (credPropsRequested) {
                put("credProps", JSONObject().apply { put("rk", true) })
            }
        }

        val record = PasskeyRecord(
            id = credentialIdB64,
            rpId = rpId,
            rpName = rpName,
            userName = userName,
            userDisplayName = userDisplayName,
            userHandleB64 = userIdB64,
            alg = -7,
            privateJwk = privateJwk,
            createdAt = System.currentTimeMillis()
        )

        val responseJson = JSONObject().apply {
            put("id", credentialIdB64)
            put("rawId", credentialIdB64)
            put("type", "public-key")
            put("authenticatorAttachment", "platform")
            put("clientExtensionResults", extResults)
            put("response", JSONObject().apply {
                put("clientDataJSON", clientDataB64)
                put("attestationObject", toBase64Url(attestationObject))
                put("authenticatorData", toBase64Url(authData))
                put("publicKey", toBase64Url(spkiBytes))
                put("publicKeyAlgorithm", -7)
                put("transports", JSONArray().put("internal").put("hybrid"))
            })
        }.toString()

        return CreatedPasskeyResult(record, responseJson)
    }

    fun signAssertion(
        record: PasskeyRecord,
        requestJson: String,
        origin: String,
        androidPackageName: String? = null,
        clientDataHash: ByteArray? = null
    ): String {
        val req = JSONObject(requestJson)
        val rpId = req.optString("rpId", record.rpId).trim().lowercase().ifEmpty { record.rpId.trim().lowercase() }
        require(rpId.equals(record.rpId, ignoreCase = true)) { "Passkey rpId mismatch" }
        val challengeB64 = req.optString("challenge", "")

        val dBytes = fromBase64Url(record.privateJwk.getString("d"))
        val dBigInt = BigInteger(1, dBytes)
        val params = AlgorithmParameters.getInstance("EC").apply {
            init(ECGenParameterSpec("secp256r1"))
        }.getParameterSpec(ECParameterSpec::class.java)
        val privateKey = KeyFactory.getInstance("EC").generatePrivate(ECPrivateKeySpec(dBigInt, params))

        val rpIdHash = sha256(record.rpId.trim().lowercase())
        val flags = byteArrayOf(0x1d) // UP | UV | BE | BS
        val signCount = byteArrayOf(0, 0, 0, 0)
        val authData = concat(rpIdHash, flags, signCount)

        val clientDataBytes = buildClientDataBytes(
            type = "webauthn.get",
            challengeB64 = challengeB64,
            origin = origin,
            androidPackageName = androidPackageName
        )
        val hashToSign = clientDataHash ?: sha256(clientDataBytes)

        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(privateKey)
        sig.update(authData)
        sig.update(hashToSign)
        val derSig = sig.sign()

        return JSONObject().apply {
            put("id", record.id)
            put("rawId", record.id)
            put("type", "public-key")
            put("authenticatorAttachment", "platform")
            put("clientExtensionResults", JSONObject())
            put("response", JSONObject().apply {
                put("clientDataJSON", toBase64Url(clientDataBytes))
                put("authenticatorData", toBase64Url(authData))
                put("signature", toBase64Url(derSig))
                if (record.userHandleB64.isNotEmpty()) {
                    put("userHandle", record.userHandleB64)
                }
            })
        }.toString()
    }

    fun findMatchingPasskeys(vault: VaultData, rpId: String, allowIds: Set<String> = emptySet()): List<FoundPasskey> {
        val targetRp = rpId.trim().lowercase()
        if (targetRp.isEmpty()) return emptyList()
        val found = mutableListOf<FoundPasskey>()
        for (item in vault.items) {
            if (!item.isActive || item.isNote) continue
            try {
                val arr = JSONArray(item.passkeysJson)
                for (i in 0 until arr.length()) {
                    val rec = PasskeyRecord.fromJson(arr.optJSONObject(i)) ?: continue
                    if (!rec.rpId.equals(targetRp, ignoreCase = true)) continue
                    if (allowIds.isNotEmpty() && !allowIds.contains(rec.id)) continue
                    found.add(FoundPasskey(item, rec))
                }
            } catch (_: Exception) {}
        }
        return found.sortedByDescending { it.item.lastUsedAt }
    }

    fun listPasskeys(item: VaultItem): List<PasskeyRecord> {
        val out = mutableListOf<PasskeyRecord>()
        try {
            val arr = JSONArray(item.passkeysJson)
            for (i in 0 until arr.length()) {
                PasskeyRecord.fromJson(arr.optJSONObject(i))?.let { out.add(it) }
            }
        } catch (_: Exception) {}
        return out
    }

    fun removePasskeyFromJson(passkeysJson: String, credId: String): String {
        val next = JSONArray()
        try {
            val arr = JSONArray(passkeysJson)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("id") != credId) next.put(obj)
            }
        } catch (_: Exception) {}
        return next.toString()
    }

    /**
     * Ranks existing login entries that match a Passkey rpId / rpName / calling Android package / username.
     * Prevents creating duplicate entries (like RedotPay password+2FA card + separate Passkey card).
     */
    fun findCandidateEntriesForPasskey(
        vault: VaultData,
        rpId: String,
        rpName: String = "",
        userName: String = "",
        callingPackage: String? = null
    ): List<VaultItem> {
        val cleanRp = rpId.trim().lowercase()
        val rpBase = DomainMatcher.getBaseDomain(cleanRp)
        val rpRoot = rpBase.substringBefore(".")
        val rpNameLower = rpName.trim().lowercase()
        val userLower = userName.trim().lowercase()

        data class Scored(val item: VaultItem, val score: Int)
        val scored = mutableListOf<Scored>()

        for (item in vault.items) {
            if (!item.isActive || item.isNote) continue
            var score = 0

            val urls = DomainMatcher.splitUrls(item.url)
            val hosts = urls.map { DomainMatcher.extractHost(it) }.filter { it.isNotEmpty() }
            val nameLower = item.name.trim().lowercase()

            // 1. Exact or equivalent domain match
            if (cleanRp.isNotEmpty() && hosts.any { DomainMatcher.domainsMatch(it, cleanRp) }) {
                score += 100
            }
            // 2. Android package match (e.g. com.redotpay -> RedotPay)
            if (!callingPackage.isNullOrBlank() && DomainMatcher.matchesWebOrPackage(item, null, callingPackage)) {
                score += 90
            }
            // 3. Brand root match in URL host or item Name (handles different TLD or empty URL)
            if (rpRoot.length >= 3) {
                if (hosts.any {
                        val b = DomainMatcher.getBaseDomain(it).substringBefore(".")
                        b == rpRoot || (b.length >= 4 && (b.startsWith(rpRoot) || rpRoot.startsWith(b)))
                    }
                ) {
                    score += 75
                }
                if (nameLower.contains(rpRoot) || (nameLower.length >= 4 && rpRoot.contains(nameLower))) {
                    score += 70
                }
            }
            if (rpNameLower.length >= 3 && (nameLower == rpNameLower || nameLower.contains(rpNameLower))) {
                score += 65
            }
            // 4. Same username bonus (only boosts entries that already share domain/brand)
            if (score > 0 && userLower.isNotEmpty() && item.username.trim().lowercase() == userLower) {
                score += 35
            }
            // Prefer entries that already hold a password or 2FA over empty stubs
            if (score > 0 && (item.password.isNotEmpty() || item.totp != null)) {
                score += 15
            }

            if (score > 0) scored.add(Scored(item, score))
        }

        return scored
            .sortedWith(compareByDescending<Scored> { it.score }.thenByDescending { it.item.lastUsedAt })
            .map { it.item }
    }

    fun attachPasskeyToVault(
        vault: VaultData,
        record: PasskeyRecord,
        explicitTargetItemId: String? = null,
        callingPackage: String? = null
    ): VaultData {
        val now = System.currentTimeMillis()
        val rpUrl = if (record.rpId.isNotBlank()) "https://${record.rpId}" else ""

        val target: VaultItem? = when (explicitTargetItemId) {
            "__new__" -> null
            null, "" -> findCandidateEntriesForPasskey(
                vault = vault,
                rpId = record.rpId,
                rpName = record.rpName,
                userName = record.userName,
                callingPackage = callingPackage
            ).firstOrNull()
            else -> vault.items.firstOrNull { it.id == explicitTargetItemId && it.isActive && !it.isNote }
        }

        if (target != null) {
            val arr = try { JSONArray(target.passkeysJson) } catch (_: Exception) { JSONArray() }
            arr.put(record.toJson())
            val urls = DomainMatcher.splitUrls(target.url).toMutableList()
            if (rpUrl.isNotEmpty() && urls.none { DomainMatcher.domainsMatch(DomainMatcher.extractHost(it), record.rpId) }) {
                urls.add(rpUrl)
            }
            val updated = target.copy(
                url = urls.joinToString("\n"),
                username = target.username.ifBlank { record.userName },
                passkeysJson = arr.toString(),
                lastUsedAt = now,
                updatedAt = now
            )
            return vault.copy(items = vault.items.map { if (it.id == target.id) updated else it })
        }

        val newItem = VaultItem(
            id = UUID.randomUUID().toString(),
            type = "login",
            name = record.rpName.ifBlank { record.rpId },
            url = rpUrl,
            urlMatchMode = "base",
            username = record.userName,
            password = "",
            passkeysJson = JSONArray().put(record.toJson()).toString(),
            lastUsedAt = now,
            updatedAt = now
        )
        return vault.copy(items = vault.items + newItem)
    }

    /**
     * Merges a duplicate entry (secondary) into primary without losing Passkeys, 2FA, Password, URLs, or Notes.
     * Soft-deletes secondary (sets deletedAt) so WebDAV sync propagates the cleanup cleanly to PC.
     */
    fun mergeTwoVaultItems(vault: VaultData, primaryId: String, secondaryId: String): VaultData {
        if (primaryId == secondaryId) return vault
        val primary = vault.items.firstOrNull { it.id == primaryId && it.isActive } ?: return vault
        val secondary = vault.items.firstOrNull { it.id == secondaryId && it.isActive } ?: return vault
        val now = System.currentTimeMillis()

        // Union passkeys by credential id
        val pkMap = LinkedHashMap<String, JSONObject>()
        for (raw in listOf(primary.passkeysJson, secondary.passkeysJson)) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    if (id.isNotEmpty() && !pkMap.containsKey(id)) pkMap[id] = obj
                }
            } catch (_: Exception) {}
        }
        val mergedPks = JSONArray().apply { pkMap.values.forEach { put(it) } }.toString()

        // Union URLs
        val urlSet = LinkedHashSet<String>()
        DomainMatcher.splitUrls(primary.url).forEach { urlSet.add(it) }
        DomainMatcher.splitUrls(secondary.url).forEach { u ->
            val h = DomainMatcher.extractHost(u)
            if (urlSet.none { DomainMatcher.extractHost(it).equals(h, ignoreCase = true) }) {
                urlSet.add(u)
            }
        }

        val mergedNotes = when {
            primary.notes.isBlank() -> secondary.notes
            secondary.notes.isBlank() || primary.notes.contains(secondary.notes) -> primary.notes
            else -> "${primary.notes}\n\n${secondary.notes}"
        }

        val mergedPrimary = primary.copy(
            url = urlSet.joinToString("\n"),
            username = primary.username.ifBlank { secondary.username },
            password = primary.password.ifBlank { secondary.password },
            totp = primary.totp ?: secondary.totp,
            ssoProvider = primary.ssoProvider.ifBlank { secondary.ssoProvider },
            passkeysJson = mergedPks,
            customFields = (primary.customFields + secondary.customFields).distinctBy { "${it.name}:${it.value}" },
            notes = mergedNotes,
            favorite = primary.favorite || secondary.favorite,
            lastUsedAt = maxOf(primary.lastUsedAt, secondary.lastUsedAt, now),
            updatedAt = now
        )
        val trashedSecondary = secondary.copy(deletedAt = now, updatedAt = now)

        return vault.copy(
            items = vault.items.map {
                when (it.id) {
                    primaryId -> mergedPrimary
                    secondaryId -> trashedSecondary
                    else -> it
                }
            }
        )
    }
}
