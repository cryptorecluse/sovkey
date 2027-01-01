package dev.sovkey.app.sync

import dev.sovkey.app.BuildConfig

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import dev.sovkey.app.crypto.EncryptedBundle
import dev.sovkey.app.crypto.KdfParams
import dev.sovkey.app.crypto.VaultCrypto
import dev.sovkey.app.model.PasswordHistoryEntry
import dev.sovkey.app.model.VaultData
import dev.sovkey.app.model.VaultItem
import dev.sovkey.app.model.WebdavConfig
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class MergeStats(val added: Int, val updated: Int, val kept: Int)
data class MergeResult(val vault: VaultData, val stats: MergeStats)

sealed class DecryptOutcome {
    data class Success(val vault: VaultData, val remoteKdf: KdfParams = VaultCrypto.PBKDF2_DEFAULTS, val adoptedKey: SecretKey? = null, val adoptedSalt: ByteArray? = null, val adoptedKdf: KdfParams? = null, val headerHealed: Boolean = false) : DecryptOutcome()
    object NeedMasterPassword : DecryptOutcome()
    data class Error(val message: String) : DecryptOutcome()
}

sealed class SetupGistOutcome {
    data class Success(val vault: VaultData, val key: SecretKey, val salt: ByteArray, val kdfParams: KdfParams, val gistId: String, val syncedAt: Long) : SetupGistOutcome()
    data class Error(val message: String) : SetupGistOutcome()
}

sealed class SyncOutcome {
    data class Success(val vault: VaultData, val bundle: EncryptedBundle?, val stats: MergeStats, val syncedAt: Long, val updatedUrl: String = "", val changedLocal: Boolean = true, val uploaded: Boolean = true, val adoptedKey: SecretKey? = null, val adoptedSalt: ByteArray? = null, val adoptedKdf: KdfParams? = null) : SyncOutcome()
    object NeedMasterPassword : SyncOutcome()
    data class Error(val message: String) : SyncOutcome()
}

data class TransferChunk(
    val version: Int,
    val gz: Boolean,
    val sid: String,
    val index: Int,
    val total: Int,
    val data: String
)

data class TransferPackage(
    val sid: String,
    val total: Int,
    val chunks: List<String>,
    val fullText: String
)

object VaultSync {
    val PRESET_URLS = mapOf(
        "github_gist" to "",
        "custom" to ""
    )

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private const val MAX_TRANSFER_DECOMPRESSED_BYTES = 32L * 1024L * 1024L
    private val CHUNK_REGEX = Regex("^([SV]K[12][GR]):([0-9a-f]{4}):(\\d+)/(\\d+):([A-Za-z0-9_-]+)$")

    private fun gunzipBounded(compressed: ByteArray, maxBytes: Long = MAX_TRANSFER_DECOMPRESSED_BYTES): ByteArray {
        return GZIPInputStream(ByteArrayInputStream(compressed)).use { gz ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val n = gz.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) {
                    throw IllegalArgumentException("Transfer payload exceeds maximum allowed decompressed size (32 MB)")
                }
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    }

    private fun itemTimestamp(item: VaultItem): Long =
        maxOf(item.updatedAt, item.deletedAt ?: 0L)

    private fun mergePasskeysJson(jsonA: String, jsonB: String): String {
        val map = LinkedHashMap<String, JSONObject>()
        for (raw in listOf(jsonA, jsonB)) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    if (id.isNotEmpty() && !map.containsKey(id)) map[id] = obj
                }
            } catch (_: Exception) {}
        }
        return JSONArray().apply { map.values.forEach { put(it) } }.toString()
    }

    private fun mergePassHistory(a: List<PasswordHistoryEntry>, b: List<PasswordHistoryEntry>): List<PasswordHistoryEntry> {
        val map = LinkedHashMap<String, PasswordHistoryEntry>()
        for (h in a + b) {
            val prev = map[h.value]
            if (prev == null || h.changedAt > prev.changedAt) {
                map[h.value] = h
            }
        }
        return map.values.sortedByDescending { it.changedAt }.take(5)
    }

    private fun newestPasskeyCreatedAt(passkeysJson: String): Long {
        var maxTs = 0L
        try {
            val arr = JSONArray(passkeysJson)
            for (i in 0 until arr.length()) {
                val ts = arr.optJSONObject(i)?.optLong("createdAt", 0L) ?: 0L
                if (ts > maxTs) maxTs = ts
            }
        } catch (_: Exception) {}
        return maxTs
    }

    fun mergeVaults(local: VaultData, remote: VaultData): MergeResult {
        val byId = LinkedHashMap<String, VaultItem>()
        for (item in local.items) byId[item.id] = item

        var added = 0
        var updated = 0
        var kept = 0

        for (rItem in remote.items) {
            val lItem = byId[rItem.id]
            if (lItem == null) {
                byId[rItem.id] = rItem
                if (rItem.isActive) added++
            } else {
                val lTs = itemTimestamp(lItem)
                val rTs = itemTimestamp(rItem)
                val remoteWins = rTs > lTs
                var base = if (remoteWins) rItem else lItem
                val other = if (remoteWins) lItem else rItem

                if (base.deletedAt != null && other.isActive) {
                    val otherNewestPk = newestPasskeyCreatedAt(other.passkeysJson)
                    if (otherNewestPk > (base.deletedAt ?: 0L)) {
                        base = other.copy(deletedAt = null, updatedAt = maxOf(lTs, rTs, otherNewestPk))
                    }
                }

                val mergedPasskeys = if (base.deletedAt == null) {
                    mergePasskeysJson(base.passkeysJson, other.passkeysJson)
                } else {
                    base.passkeysJson
                }
                val mergedHistory = if (base.deletedAt == null) {
                    mergePassHistory(base.passwordHistory, other.passwordHistory)
                } else {
                    base.passwordHistory
                }

                val mergedTotp = if (
                    base.deletedAt == null &&
                    base.totp?.isHotp == true &&
                    other.totp?.isHotp == true &&
                    base.totp.secret == other.totp.secret
                ) {
                    base.totp.copy(counter = maxOf(base.totp.counter, other.totp.counter))
                } else {
                    base.totp
                }
                val mergedItem = base.copy(
                    totp = mergedTotp,
                    passkeysJson = mergedPasskeys,
                    passwordHistory = mergedHistory,
                    lastUsedAt = maxOf(lItem.lastUsedAt, rItem.lastUsedAt)
                )
                byId[rItem.id] = mergedItem

                val actuallyChanged =
                    remoteWins ||
                        mergedItem.passkeysJson != lItem.passkeysJson ||
                        mergedItem.passwordHistory != lItem.passwordHistory ||
                        mergedItem.totp != lItem.totp ||
                        mergedItem.deletedAt != lItem.deletedAt
                if (actuallyChanged) updated++ else kept++
            }
        }

        // Preserve meta fields (webdav, alias) from both sides
        val lMeta = local.getMetaObject()
        val rMeta = remote.getMetaObject()
        val mergedMeta = JSONObject(rMeta.toString())
        val lKeys = lMeta.keys()
        while (lKeys.hasNext()) {
            val k = lKeys.next()
            mergedMeta.put(k, lMeta.get(k))
        }
        if (rMeta.optJSONObject("alias")?.optString("apiKey").orEmpty().isNotEmpty() &&
            lMeta.optJSONObject("alias")?.optString("apiKey").orEmpty().isEmpty()
        ) {
            mergedMeta.put("alias", rMeta.optJSONObject("alias"))
        }
        if (rMeta.optJSONObject("webdav")?.optString("url").orEmpty().isNotEmpty() &&
            lMeta.optJSONObject("webdav")?.optString("url").orEmpty().isEmpty()
        ) {
            mergedMeta.put("webdav", rMeta.optJSONObject("webdav"))
        }

        return MergeResult(
            vault = VaultData(items = byId.values.toList(), metaJson = mergedMeta.toString()),
            stats = MergeStats(added, updated, kept)
        )
    }

    fun decryptIncomingBundle(
        bundle: EncryptedBundle,
        localKey: SecretKey?,
        localSalt: ByteArray?,
        masterPassword: String = "",
        localKdf: KdfParams? = null
    ): DecryptOutcome {
        val remoteKdf = bundle.kdfParams()
        val kdfMatches = localKdf == null || localKdf.kdf.equals(remoteKdf.kdf, ignoreCase = true)
        if (localKey != null && localSalt != null && kdfMatches && bundle.salt == VaultCrypto.toBase64(localSalt)) {
            try {
                val json = VaultCrypto.decryptJson(bundle, localKey)
                return DecryptOutcome.Success(VaultData.fromJson(json), remoteKdf = remoteKdf)
            } catch (_: Exception) {
                // Fall through if master password changed
            }
        }

        if (masterPassword.isEmpty()) {
            return DecryptOutcome.NeedMasterPassword
        }

        return try {
            val unlocked = VaultCrypto.decryptBundleWithPassword(bundle, masterPassword)
            val actualKdf = unlocked.kdfParams
            val actualKdfMatches = localKdf == null || localKdf.kdf.equals(actualKdf.kdf, ignoreCase = true)
            val diff = localSalt == null || bundle.salt != VaultCrypto.toBase64(localSalt) || !actualKdfMatches || unlocked.headerHealed
            DecryptOutcome.Success(
                vault = VaultData.fromJson(unlocked.json),
                remoteKdf = actualKdf,
                adoptedKey = if (diff) unlocked.key else null,
                adoptedSalt = if (diff) unlocked.salt else null,
                adoptedKdf = if (diff) actualKdf else null,
                headerHealed = unlocked.headerHealed
            )
        } catch (_: Exception) {
            DecryptOutcome.Error("Incorrect master password")
        }
    }

    private fun vaultContentSignature(vault: VaultData): String {
        val sortedItems = JSONArray()
        vault.items.sortedBy { it.id }.forEach { it ->
            val obj = JSONObject().apply {
                put("id", it.id)
                put("type", it.type)
                put("name", it.name)
                put("url", it.url)
                put("urlMatchMode", it.urlMatchMode)
                put("ssoProvider", it.ssoProvider)
                put("username", it.username)
                put("password", it.password)
                put("hibpBreached", it.hibpBreached)
                put("passwordHistory", JSONArray().apply { it.passwordHistory.forEach { h -> put(h.toJson()) } })
                put("customFields", JSONArray().apply { it.customFields.forEach { cf -> put(cf.toJson()) } })
                if (it.totp != null) put("totp", it.totp.toJson()) else put("totp", JSONObject.NULL)
                if (it.card != null) put("card", it.card.toJson()) else put("card", JSONObject.NULL)
                if (it.identity != null) put("identity", it.identity.toJson()) else put("identity", JSONObject.NULL)
                put("attachments", JSONArray().apply {
                    it.attachments.forEach { a ->
                        put(JSONObject().apply {
                            put("id", a.id)
                            put("name", a.name)
                            put("size", a.size)
                            put("gz", a.gz)
                            put("len", a.data.length)
                        })
                    }
                })
                put("passkeys", try { JSONArray(it.passkeysJson) } catch (_: Exception) { JSONArray() })
                put("tags", JSONArray().apply { it.tags.forEach { t -> put(t) } })
                put("favorite", it.favorite)
                put("notes", it.notes)
                put("updatedAt", it.updatedAt)
                if (it.deletedAt != null) put("deletedAt", it.deletedAt) else put("deletedAt", JSONObject.NULL)
            }
            sortedItems.put(obj)
        }
        val aliasObj = vault.getAliasConfig().toJson()
        return JSONObject().apply {
            put("items", sortedItems)
            put("alias", aliasObj)
        }.toString()
    }

    private const val GIST_FILENAME = "sovkey-vault.skdb"
    private const val LEGACY_GIST_FILENAME = "vaultkey-vault.vkdb"
    private const val GIST_DESCRIPTION = "SovKey Encrypted Vault (Argon2id + AES-256-GCM)"
    private val GIST_ID_URL_REGEX = Regex("/([a-fA-F0-9]{10,64})(?:/|$|\\?|#)")
    private val GIST_ID_RAW_REGEX = Regex("^[a-fA-F0-9]{10,64}$")

    private fun extractGistId(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        GIST_ID_URL_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        if (GIST_ID_RAW_REGEX.matches(trimmed)) return trimmed
        return ""
    }

    private fun parseGhError(code: Int, body: String): String {
        val msg = try {
            JSONObject(body).optString("message", "").trim()
        } catch (_: Exception) {
            ""
        }
        return if (msg.isNotEmpty()) "HTTP $code: $msg" else "HTTP $code"
    }

    private val GITHUB_PAIR_REGEX = Regex("^(?:SKGH|VKGH):([a-fA-F0-9]{0,64}):(\\S+)$", RegexOption.IGNORE_CASE)

    fun buildGithubPairCode(gistId: String, token: String): String {
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) return ""
        val cleanId = extractGistId(gistId)
        return "SKGH:$cleanId:$cleanToken"
    }

    fun parseGithubPairCode(raw: String): Pair<String, String>? {
        val m = GITHUB_PAIR_REGEX.matchEntire(raw.trim()) ?: return null
        return Pair(m.groupValues[1], m.groupValues[2])
    }

    fun fetchGistVaultForSetup(token: String, rawGistId: String, masterPassword: String): SetupGistOutcome {
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) return SetupGistOutcome.Error("GitHub token is required")
        if (masterPassword.isEmpty()) return SetupGistOutcome.Error("Master password is required")

        fun Request.Builder.withGhHeaders(): Request.Builder = this
            .header("Authorization", "Bearer $cleanToken")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "SovKey-Android/${BuildConfig.VERSION_NAME}")

        return try {
            var gistId = extractGistId(rawGistId)
            if (gistId.isEmpty()) {
                val listReq = Request.Builder()
                    .url("https://api.github.com/gists?per_page=100")
                    .withGhHeaders()
                    .get()
                    .build()
                httpClient.newCall(listReq).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.code == 401 || resp.code == 403) {
                        return SetupGistOutcome.Error("GitHub auth failed (${parseGhError(resp.code, body)})")
                    }
                    if (!resp.isSuccessful) {
                        return SetupGistOutcome.Error("GitHub list failed (${parseGhError(resp.code, body)})")
                    }
                    val arr = try { JSONArray(body) } catch (_: Exception) { JSONArray() }
                    var fallbackId = ""
                    for (i in 0 until arr.length()) {
                        val g = arr.optJSONObject(i) ?: continue
                        val filesObj = g.optJSONObject("files") ?: continue
                        if (filesObj.has(GIST_FILENAME) || filesObj.has(LEGACY_GIST_FILENAME)) {
                            val id = g.optString("id", "").trim()
                            if (id.isNotEmpty()) {
                                if (!g.optBoolean("public", true)) {
                                    gistId = id
                                    break
                                } else if (fallbackId.isEmpty()) {
                                    fallbackId = id
                                }
                            }
                        }
                    }
                    if (gistId.isEmpty() && fallbackId.isNotEmpty()) gistId = fallbackId
                }
            }
            if (gistId.isEmpty()) {
                return SetupGistOutcome.Error("SovKey Gist (sovkey-vault.skdb) not found")
            }

            val getReq = Request.Builder()
                .url("https://api.github.com/gists/$gistId")
                .withGhHeaders()
                .get()
                .build()
            var content = ""
            httpClient.newCall(getReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401 || resp.code == 403) {
                    return SetupGistOutcome.Error("GitHub auth failed (${parseGhError(resp.code, body)})")
                }
                if (!resp.isSuccessful) {
                    return SetupGistOutcome.Error("GitHub download failed (${parseGhError(resp.code, body)})")
                }
                val gistObj = JSONObject(body)
                val filesMap = gistObj.optJSONObject("files")
                val fileObj = filesMap?.optJSONObject(GIST_FILENAME) ?: filesMap?.optJSONObject(LEGACY_GIST_FILENAME)
                content = fileObj?.optString("content", "").orEmpty()
                val truncated = fileObj?.optBoolean("truncated", false) == true
                val rawUrl = fileObj?.optString("raw_url", "").orEmpty()
                if (truncated && rawUrl.isNotEmpty()) {
                    val rawReq = Request.Builder().url(rawUrl).get().build()
                    httpClient.newCall(rawReq).execute().use { rawResp ->
                        if (rawResp.isSuccessful) content = rawResp.body?.string().orEmpty()
                    }
                }
            }
            if (content.trim().isEmpty()) {
                return SetupGistOutcome.Error("Remote Gist file is empty")
            }

            val remoteBundle = EncryptedBundle.fromJson(JSONObject(content))
                ?: return SetupGistOutcome.Error("Remote Gist file is not a valid SovKey backup")
            val unlocked = try {
                VaultCrypto.decryptBundleWithPassword(remoteBundle, masterPassword)
            } catch (_: Exception) {
                return SetupGistOutcome.Error("Incorrect master password")
            }
            val remoteSalt = unlocked.salt
            val remoteKdf = unlocked.kdfParams
            val derivedKey = unlocked.key
            val decrypted = VaultData.fromJson(unlocked.json)

            val readyVault = decrypted.withWebdavConfig(
                WebdavConfig(
                    preset = "github_gist",
                    url = gistId,
                    username = "",
                    password = cleanToken,
                    autoSync = true
                )
            )
            SetupGistOutcome.Success(readyVault, derivedKey, remoteSalt, remoteKdf, gistId, System.currentTimeMillis())
        } catch (e: Exception) {
            SetupGistOutcome.Error(e.message ?: "GitHub Gist network error")
        }
    }

    private fun githubGistSync(
        config: WebdavConfig,
        localVault: VaultData,
        localKey: SecretKey,
        localSalt: ByteArray,
        masterPassword: String = "",
        localKdfParams: KdfParams = VaultCrypto.ARGON2ID_DEFAULTS
    ): SyncOutcome {
        val token = config.password.trim()
        if (token.isEmpty()) return SyncOutcome.Error("GitHub token is required")

        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        fun Request.Builder.withGhHeaders(): Request.Builder = this
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "SovKey-Android/${BuildConfig.VERSION_NAME}")

        val localSig = vaultContentSignature(localVault)
        val localSaltB64 = VaultCrypto.toBase64(localSalt)
        var gistId = extractGistId(config.url)
        var mergedVault = localVault
        var remoteVault: VaultData? = null
        var remoteSaltMatches = false
        var remoteHasPrimaryFile = true
        var activeKey = localKey
        var activeSalt = localSalt
        var activeKdf = localKdfParams
        var saltAdopted = false
        var stats = MergeStats(0, 0, localVault.items.size)

        try {
            // 1. Auto-discover existing secret VaultKey gist if Gist ID is blank
            if (gistId.isEmpty()) {
                val listReq = Request.Builder()
                    .url("https://api.github.com/gists?per_page=100")
                    .withGhHeaders()
                    .get()
                    .build()
                httpClient.newCall(listReq).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.code == 401 || resp.code == 403) {
                        return SyncOutcome.Error("GitHub auth failed (${parseGhError(resp.code, body)})")
                    }
                    if (!resp.isSuccessful) {
                        return SyncOutcome.Error("GitHub list failed (${parseGhError(resp.code, body)})")
                    }
                    val arr = try { JSONArray(body) } catch (_: Exception) { JSONArray() }
                    var fallbackId = ""
                    for (i in 0 until arr.length()) {
                        val g = arr.optJSONObject(i) ?: continue
                        val filesObj = g.optJSONObject("files") ?: continue
                        if (filesObj.has(GIST_FILENAME) || filesObj.has(LEGACY_GIST_FILENAME)) {
                            val id = g.optString("id", "").trim()
                            if (id.isNotEmpty()) {
                                if (!g.optBoolean("public", true)) {
                                    gistId = id
                                    break
                                } else if (fallbackId.isEmpty()) {
                                    fallbackId = id
                                }
                            }
                        }
                    }
                    if (gistId.isEmpty() && fallbackId.isNotEmpty()) gistId = fallbackId
                }
            }

            // 2. Download & merge existing gist content
            if (gistId.isNotEmpty()) {
                val getReq = Request.Builder()
                    .url("https://api.github.com/gists/$gistId")
                    .withGhHeaders()
                    .get()
                    .build()
                httpClient.newCall(getReq).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    when (resp.code) {
                        404 -> gistId = ""
                        401, 403 -> return SyncOutcome.Error("GitHub auth failed (${parseGhError(resp.code, body)})")
                        in 200..299 -> {
                            val gistObj = JSONObject(body)
                            val filesMap = gistObj.optJSONObject("files")
                            remoteHasPrimaryFile = filesMap?.has(GIST_FILENAME) == true
                            val fileObj = filesMap?.optJSONObject(GIST_FILENAME) ?: filesMap?.optJSONObject(LEGACY_GIST_FILENAME)
                            var content = fileObj?.optString("content", "").orEmpty()
                            val truncated = fileObj?.optBoolean("truncated", false) == true
                            val rawUrl = fileObj?.optString("raw_url", "").orEmpty()
                            if (truncated && rawUrl.isNotEmpty()) {
                                val rawReq = Request.Builder().url(rawUrl).get().build()
                                httpClient.newCall(rawReq).execute().use { rawResp ->
                                    if (rawResp.isSuccessful) {
                                        content = rawResp.body?.string().orEmpty()
                                    }
                                }
                            }
                            if (content.trim().isNotEmpty()) {
                                val remoteBundle = EncryptedBundle.fromJson(JSONObject(content))
                                    ?: return SyncOutcome.Error("Remote Gist file is not a valid SovKey backup")
                                remoteSaltMatches = remoteBundle.salt == localSaltB64
                                when (val dec = decryptIncomingBundle(remoteBundle, localKey, localSalt, masterPassword, localKdfParams)) {
                                    is DecryptOutcome.NeedMasterPassword -> return SyncOutcome.NeedMasterPassword
                                    is DecryptOutcome.Error -> return SyncOutcome.Error(dec.message)
                                    is DecryptOutcome.Success -> {
                                        if (dec.adoptedKey != null && dec.adoptedSalt != null) {
                                            activeKey = dec.adoptedKey
                                            activeSalt = dec.adoptedSalt
                                            if (dec.adoptedKdf != null) activeKdf = dec.adoptedKdf
                                            saltAdopted = true
                                            remoteSaltMatches = !dec.headerHealed
                                        }
                                        remoteVault = dec.vault
                                        val m = mergeVaults(localVault, dec.vault)
                                        mergedVault = m.vault
                                        stats = m.stats
                                    }
                                }
                            }
                        }
                        else -> return SyncOutcome.Error("GitHub download failed (${parseGhError(resp.code, body)})")
                    }
                }
            }

            val cfgWithId = WebdavConfig(
                preset = "github_gist",
                url = gistId,
                username = "",
                password = token,
                autoSync = config.autoSync
            )
            mergedVault = mergedVault.withWebdavConfig(cfgWithId)

            val mergedSig = vaultContentSignature(mergedVault)
            val changedLocal = mergedSig != localSig
            val remoteSig = remoteVault?.let { vaultContentSignature(it) }.orEmpty()
            val needUpload = gistId.isEmpty() || remoteVault == null || !remoteSaltMatches || !remoteHasPrimaryFile || mergedSig != remoteSig

            if (!needUpload) {
                return SyncOutcome.Success(
                    vault = mergedVault,
                    bundle = null,
                    stats = stats,
                    syncedAt = System.currentTimeMillis(),
                    updatedUrl = gistId,
                    changedLocal = changedLocal || saltAdopted,
                    uploaded = false,
                    adoptedKey = if (saltAdopted) activeKey else null,
                    adoptedSalt = if (saltAdopted) activeSalt else null,
                    adoptedKdf = if (saltAdopted) activeKdf else null
                )
            }

            // 3. Encrypt merged vault and PATCH/POST to secret Gist
            val uploadBundle = VaultCrypto.encryptJson(mergedVault.toJson(), activeKey, activeSalt, activeKdf)
            val bundleStr = uploadBundle.toJson().toString(2)

            val filePayload = JSONObject().put("content", bundleStr)
            val filesPayload = JSONObject().put(GIST_FILENAME, filePayload)
            val reqJson = JSONObject().apply {
                put("description", GIST_DESCRIPTION)
                if (gistId.isEmpty()) put("public", false)
                put("files", filesPayload)
            }

            val upReqBuilder = Request.Builder()
                .url(if (gistId.isNotEmpty()) "https://api.github.com/gists/$gistId" else "https://api.github.com/gists")
                .withGhHeaders()
            val reqBody = reqJson.toString().toRequestBody(jsonMedia)
            val upReq = if (gistId.isNotEmpty()) upReqBuilder.patch(reqBody).build() else upReqBuilder.post(reqBody).build()

            var finalGistId = gistId
            httpClient.newCall(upReq).execute().use { resp ->
                val respBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return SyncOutcome.Error("GitHub upload failed (${parseGhError(resp.code, respBody)})")
                }
                try {
                    val createdId = JSONObject(respBody).optString("id", "").trim()
                    if (createdId.isNotEmpty()) finalGistId = createdId
                } catch (_: Exception) {}
            }

            if (finalGistId.isNotEmpty()) {
                mergedVault = mergedVault.withWebdavConfig(cfgWithId.copy(url = finalGistId))
            }

            return SyncOutcome.Success(
                vault = mergedVault,
                bundle = uploadBundle,
                stats = stats,
                syncedAt = System.currentTimeMillis(),
                updatedUrl = finalGistId,
                changedLocal = changedLocal || saltAdopted,
                uploaded = true,
                adoptedKey = if (saltAdopted) activeKey else null,
                adoptedSalt = if (saltAdopted) activeSalt else null,
                adoptedKdf = if (saltAdopted) activeKdf else null
            )
        } catch (e: Exception) {
            return SyncOutcome.Error(e.message ?: "GitHub Gist network error")
        }
    }

    fun webdavSync(
        config: WebdavConfig,
        localVault: VaultData,
        localKey: SecretKey,
        localSalt: ByteArray,
        masterPassword: String = "",
        localKdfParams: KdfParams = VaultCrypto.ARGON2ID_DEFAULTS
    ): SyncOutcome {
        if (config.preset == "github_gist") {
            return githubGistSync(config, localVault, localKey, localSalt, masterPassword, localKdfParams)
        }
        val urlStr = config.url.trim()
        val uri = try {
            URI(urlStr)
        } catch (_: Exception) {
            return SyncOutcome.Error("Invalid WebDAV URL")
        }
        val host = (uri.host ?: "").lowercase()
        val isLocal = host == "localhost" || host == "127.0.0.1"
        if (!uri.scheme.equals("https", true) && !(uri.scheme.equals("http", true) && isLocal)) {
            return SyncOutcome.Error("WebDAV URL must use HTTPS")
        }

        val authHeader = if (config.username.isNotEmpty() || config.password.isNotEmpty()) {
            Credentials.basic(config.username.trim(), config.password.trim(), Charsets.UTF_8)
        } else null

        val localSig = vaultContentSignature(localVault)
        val localSaltB64 = VaultCrypto.toBase64(localSalt)
        var mergedVault = localVault
        var remoteVault: VaultData? = null
        var remoteSaltMatches = false
        var remoteHasPrimaryFile = true
        var activeKey = localKey
        var activeSalt = localSalt
        var activeKdf = localKdfParams
        var saltAdopted = false
        var stats = MergeStats(0, 0, localVault.items.size)

        try {
            // 1. GET remote file
            val getReq = Request.Builder()
                .url(urlStr)
                .header("Cache-Control", "no-cache")
                .apply { if (authHeader != null) header("Authorization", authHeader) }
                .get()
                .build()

            httpClient.newCall(getReq).execute().use { resp ->
                when (resp.code) {
                    200 -> {
                        val bodyStr = resp.body?.string()?.trim().orEmpty()
                        if (bodyStr.isNotEmpty()) {
                            val remoteBundle = EncryptedBundle.fromJson(JSONObject(bodyStr))
                                ?: return SyncOutcome.Error("Remote file is not a valid SovKey backup")
                            remoteSaltMatches = remoteBundle.salt == localSaltB64
                            when (val dec = decryptIncomingBundle(remoteBundle, localKey, localSalt, masterPassword, localKdfParams)) {
                                is DecryptOutcome.NeedMasterPassword -> return SyncOutcome.NeedMasterPassword
                                is DecryptOutcome.Error -> return SyncOutcome.Error(dec.message)
                                is DecryptOutcome.Success -> {
                                    if (dec.adoptedKey != null && dec.adoptedSalt != null) {
                                        activeKey = dec.adoptedKey
                                        activeSalt = dec.adoptedSalt
                                        if (dec.adoptedKdf != null) activeKdf = dec.adoptedKdf
                                        saltAdopted = true
                                        remoteSaltMatches = true
                                    }
                                    remoteVault = dec.vault
                                    val m = mergeVaults(localVault, dec.vault)
                                    mergedVault = m.vault
                                    stats = m.stats
                                }
                            }
                        }
                    }
                    401, 403 -> return SyncOutcome.Error("Auth failed (HTTP ${resp.code})")
                    404 -> { /* First upload */ }
                    else -> return SyncOutcome.Error("Download failed (HTTP ${resp.code})")
                }
            }

            val mergedSig = vaultContentSignature(mergedVault)
            val changedLocal = mergedSig != localSig
            val remoteSig = remoteVault?.let { vaultContentSignature(it) }.orEmpty()
            val needUpload = remoteVault == null || !remoteSaltMatches || mergedSig != remoteSig

            if (!needUpload) {
                return SyncOutcome.Success(
                    vault = mergedVault,
                    bundle = null,
                    stats = stats,
                    syncedAt = System.currentTimeMillis(),
                    changedLocal = changedLocal || saltAdopted,
                    uploaded = false,
                    adoptedKey = if (saltAdopted) activeKey else null,
                    adoptedSalt = if (saltAdopted) activeSalt else null,
                    adoptedKdf = if (saltAdopted) activeKdf else null
                )
            }

            // 2. Ensure parent folder exists (best-effort MKCOL)
            val pathParts = (uri.rawPath ?: "").split("/").filter { it.isNotEmpty() }
            if (pathParts.size >= 2) {
                val parentPath = "/" + pathParts.dropLast(1).joinToString("/") + "/"
                val portPart = if (uri.port > 0) ":${uri.port}" else ""
                val parentUrl = "${uri.scheme}://${uri.host}$portPart$parentPath"
                try {
                    val mkcolReq = Request.Builder()
                        .url(parentUrl)
                        .apply { if (authHeader != null) header("Authorization", authHeader) }
                        .method("MKCOL", ByteArray(0).toRequestBody(null))
                        .build()
                    httpClient.newCall(mkcolReq).execute().close()
                } catch (_: Exception) {}
            }

            // 3. Encrypt merged vault and PUT back
            val uploadBundle = VaultCrypto.encryptJson(mergedVault.toJson(), activeKey, activeSalt, activeKdf)
            val payload = uploadBundle.toJson().toString(2)
            val putReq = Request.Builder()
                .url(urlStr)
                .apply { if (authHeader != null) header("Authorization", authHeader) }
                .put(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(putReq).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 201 && resp.code != 204) {
                    return SyncOutcome.Error(if (resp.code == 402) "Cloud requires paid plan or storage full (HTTP 402)" else "Upload failed (HTTP ${resp.code})")
                }
            }

            return SyncOutcome.Success(
                vault = mergedVault,
                bundle = uploadBundle,
                stats = stats,
                syncedAt = System.currentTimeMillis(),
                changedLocal = changedLocal || saltAdopted,
                uploaded = true,
                adoptedKey = if (saltAdopted) activeKey else null,
                adoptedSalt = if (saltAdopted) activeSalt else null,
                adoptedKdf = if (saltAdopted) activeKdf else null
            )
        } catch (e: Exception) {
            return SyncOutcome.Error(e.message ?: "Network error")
        }
    }

    // --- Zero-Cloud VK2G (ultra-compact) + VK1G (legacy) QR Transfer ---
    fun createCompactTransferPackage(
        vault: VaultData,
        aesKey: SecretKey,
        saltBytes: ByteArray,
        chunkSize: Int = 340
    ): TransferPackage {
        val qrVault = vault.copy(items = vault.items.map { if (it.attachments.isNotEmpty()) it.copy(attachments = emptyList()) else it })
        val rawBytes = qrVault.toJson().toString().toByteArray(Charsets.UTF_8)
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(rawBytes) }
        val gzBytes = baos.toByteArray()

        val iv = VaultCrypto.randomBytes(VaultCrypto.IV_LENGTH)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(gzBytes)

        val packed = ByteArray(saltBytes.size + iv.size + ct.size)
        System.arraycopy(saltBytes, 0, packed, 0, saltBytes.size)
        System.arraycopy(iv, 0, packed, saltBytes.size, iv.size)
        System.arraycopy(ct, 0, packed, saltBytes.size + iv.size, ct.size)

        val payload = Base64.encodeToString(packed, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val sid = VaultCrypto.randomBytes(2).joinToString("") { "%02x".format(it) }
        val total = maxOf(1, (payload.length + chunkSize - 1) / chunkSize)
        val chunks = (0 until total).map { i ->
            val slice = payload.substring(i * chunkSize, minOf(payload.length, (i + 1) * chunkSize))
            "VK2G:$sid:${i + 1}/$total:$slice"
        }
        return TransferPackage(sid, total, chunks, chunks.joinToString("\n"))
    }

    fun parseTransferChunk(raw: String): TransferChunk? {
        val m = CHUNK_REGEX.matchEntire(raw.trim()) ?: return null
        val index = m.groupValues[3].toIntOrNull() ?: return null
        val total = m.groupValues[4].toIntOrNull() ?: return null
        if (index < 1 || total < 1 || index > total) return null
        val tag = m.groupValues[1]
        return TransferChunk(
            version = if (tag.length >= 3 && tag[2] == '2') 2 else 1,
            gz = tag.endsWith("G"),
            sid = m.groupValues[2],
            index = index,
            total = total,
            data = m.groupValues[5]
        )
    }

    fun reassembleAndDecryptTransfer(
        chunksMap: Map<Int, String>,
        total: Int,
        gz: Boolean,
        version: Int,
        localKey: SecretKey?,
        localSalt: ByteArray?,
        masterPassword: String = ""
    ): DecryptOutcome {
        val sb = StringBuilder()
        for (i in 1..total) {
            val part = chunksMap[i] ?: return DecryptOutcome.Error("Missing part #$i")
            sb.append(part)
        }
        val b64 = sb.toString()
        val padded = when (b64.length % 4) {
            2 -> "$b64=="
            3 -> "$b64="
            else -> b64
        }
        val decoded = try {
            Base64.decode(padded, Base64.URL_SAFE or Base64.NO_WRAP)
        } catch (_: Exception) {
            return DecryptOutcome.Error("Corrupted transfer encoding")
        }

        if (version == 2) {
            if (decoded.size < 44) return DecryptOutcome.Error("Corrupted VK2 packet")
            val saltBytes = decoded.copyOfRange(0, 16)
            val ivBytes = decoded.copyOfRange(16, 28)
            val ctBytes = decoded.copyOfRange(28, decoded.size)

            fun decryptWith(key: SecretKey): VaultData {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, ivBytes))
                val decBytes = cipher.doFinal(ctBytes)
                val plainBytes = if (gz) {
                    gunzipBounded(decBytes)
                } else {
                    if (decBytes.size.toLong() > MAX_TRANSFER_DECOMPRESSED_BYTES) {
                        throw IllegalArgumentException("Transfer payload exceeds 32 MB limit")
                    }
                    decBytes
                }
                return VaultData.fromJson(JSONObject(String(plainBytes, Charsets.UTF_8)))
            }

            if (localKey != null && localSalt != null && saltBytes.contentEquals(localSalt)) {
                try {
                    return DecryptOutcome.Success(decryptWith(localKey))
                } catch (_: Exception) {}
            }
            if (masterPassword.isEmpty()) {
                return DecryptOutcome.NeedMasterPassword
            }
            return try {
                val derivedA2 = VaultCrypto.deriveKeyArgon2id(masterPassword, saltBytes)
                DecryptOutcome.Success(decryptWith(derivedA2), remoteKdf = VaultCrypto.ARGON2ID_DEFAULTS)
            } catch (_: Exception) {
                try {
                    val derivedPb = VaultCrypto.deriveKeyPbkdf2(masterPassword, saltBytes, VaultCrypto.PBKDF2_ITERATIONS)
                    DecryptOutcome.Success(decryptWith(derivedPb), remoteKdf = VaultCrypto.PBKDF2_DEFAULTS)
                } catch (_: Exception) {
                    DecryptOutcome.Error("Incorrect master password")
                }
            }
        }

        // Legacy VK1G / VK1R format
        return try {
            val plainBytes = if (gz) {
                gunzipBounded(decoded)
            } else {
                if (decoded.size.toLong() > MAX_TRANSFER_DECOMPRESSED_BYTES) {
                    throw IllegalArgumentException("Transfer payload exceeds 32 MB limit")
                }
                decoded
            }
            val bundle = EncryptedBundle.fromJson(JSONObject(String(plainBytes, Charsets.UTF_8)))
                ?: return DecryptOutcome.Error("Invalid SovKey transfer JSON")
            decryptIncomingBundle(bundle, localKey, localSalt, masterPassword)
        } catch (e: Exception) {
            DecryptOutcome.Error(e.message ?: "Transfer decode error")
        }
    }

    fun generateQrBitmap(content: String, sizePx: Int = 600): Bitmap {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L,
            EncodeHintType.MARGIN to 4,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val offset = y * w
            for (x in 0 until w) {
                pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }
}
