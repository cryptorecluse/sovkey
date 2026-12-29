package dev.sovkey.app.model

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@Immutable
data class TotpConfig(
    val secret: String,
    val digits: Int = 6,
    val period: Int = 30,
    val algorithm: String = "SHA-1",
    val type: String = "totp",
    val counter: Long = 0L
) {
    val isHotp: Boolean get() = type.equals("hotp", ignoreCase = true)

    fun toJson(): JSONObject = JSONObject().apply {
        put("type", if (isHotp) "hotp" else "totp")
        put("secret", secret)
        put("digits", digits)
        put("period", period)
        put("counter", if (isHotp) counter.coerceAtLeast(0L) else 0L)
        put("algorithm", algorithm)
    }

    companion object {
        fun fromJson(obj: JSONObject?): TotpConfig? {
            if (obj == null) return null
            val secret = obj.optString("secret").trim()
            if (secret.isEmpty()) return null
            val rawType = obj.optString("type", "totp").trim().lowercase()
            val isHotp = rawType == "hotp"
            return TotpConfig(
                secret = secret,
                digits = obj.optInt("digits", 6),
                period = obj.optInt("period", 30),
                algorithm = obj.optString("algorithm", "SHA-1"),
                type = if (isHotp) "hotp" else "totp",
                counter = if (isHotp) obj.optLong("counter", 0L).coerceAtLeast(0L) else 0L
            )
        }
    }
}

object CardUtils {
    fun cleanNumber(raw: String?): String =
        (raw ?: "").filter { it.isDigit() }.take(19)

    fun detectBrand(raw: String?): String {
        val d = cleanNumber(raw)
        if (d.isEmpty()) return ""
        return when {
            Regex("^220[0-4]").containsMatchIn(d) -> "Mir"
            d.startsWith("4") -> "Visa"
            Regex("^(5[1-5]|222[1-9]|22[3-9]|2[3-6]|27[01]|2720)").containsMatchIn(d) -> "Mastercard"
            Regex("^3[47]").containsMatchIn(d) -> "Amex"
            d.startsWith("62") -> "UnionPay"
            Regex("^(6011|65|64[4-9])").containsMatchIn(d) -> "Discover"
            d.startsWith("35") -> "JCB"
            else -> "Card"
        }
    }

    fun isValidLuhn(raw: String?): Boolean {
        val d = cleanNumber(raw)
        if (d.length !in 12..19) return false
        var sum = 0
        var alt = false
        for (i in d.length - 1 downTo 0) {
            var n = d[i] - '0'
            if (alt) {
                n *= 2
                if (n > 9) n -= 9
            }
            sum += n
            alt = !alt
        }
        return sum % 10 == 0
    }

    fun formatNumber(raw: String?): String {
        val d = cleanNumber(raw)
        if (d.isEmpty()) return ""
        if (Regex("^3[47]").containsMatchIn(d)) {
            return listOf(d.take(4), d.drop(4).take(6), d.drop(10).take(5)).filter { it.isNotEmpty() }.joinToString(" ")
        }
        return d.chunked(4).joinToString(" ")
    }

    fun maskNumber(raw: String?): String {
        val d = cleanNumber(raw)
        if (d.isEmpty()) return ""
        if (d.length <= 4) return d
        return "•••• •••• •••• ${d.takeLast(4)}"
    }
}

@Immutable
data class CardData(
    val number: String = "",
    val holder: String = "",
    val expMonth: String = "",
    val expYear: String = "",
    val cvv: String = "",
    val pin: String = "",
    val brand: String = ""
) {
    val resolvedBrand: String
        get() = brand.ifBlank { CardUtils.detectBrand(number) }

    val formattedExpiry: String
        get() = if (expMonth.isNotBlank() && expYear.isNotBlank()) "${expMonth.padStart(2, '0').takeLast(2)}/${expYear.takeLast(2)}" else ""

    fun toJson(): JSONObject = JSONObject().apply {
        put("number", CardUtils.cleanNumber(number))
        put("holder", holder)
        put("expMonth", expMonth)
        put("expYear", expYear)
        put("cvv", cvv)
        put("pin", pin)
        put("brand", resolvedBrand)
    }

    companion object {
        fun fromJson(obj: JSONObject?): CardData? {
            if (obj == null) return null
            val num = CardUtils.cleanNumber(obj.optString("number", ""))
            val holder = obj.optString("holder", "").trim()
            val expM = obj.optString("expMonth", "").filter { it.isDigit() }.take(2)
            val expY = obj.optString("expYear", "").filter { it.isDigit() }.takeLast(2)
            val cvv = obj.optString("cvv", "").filter { it.isDigit() }.take(4)
            val pin = obj.optString("pin", "").filter { it.isDigit() }.take(8)
            val brand = obj.optString("brand", "").trim().ifBlank { CardUtils.detectBrand(num) }
            if (num.isEmpty() && holder.isEmpty() && cvv.isEmpty()) return null
            return CardData(num, holder, expM, expY, cvv, pin, brand)
        }
    }
}

@Immutable
data class CustomField(
    val name: String,
    val value: String,
    val hidden: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("value", value)
        put("hidden", hidden)
    }

    companion object {
        fun fromJson(obj: JSONObject?): CustomField? {
            if (obj == null) return null
            val n = obj.optString("name")
            val v = obj.optString("value")
            if (n.isEmpty() && v.isEmpty()) return null
            return CustomField(n, v, obj.optBoolean("hidden", false))
        }
    }
}

@Immutable
data class PasswordHistoryEntry(
    val value: String,
    val changedAt: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("value", value)
        put("changedAt", changedAt)
    }

    companion object {
        fun fromJson(obj: JSONObject?): PasswordHistoryEntry? {
            if (obj == null) return null
            val v = obj.optString("value")
            if (v.isEmpty()) return null
            return PasswordHistoryEntry(v, obj.optLong("changedAt", 0L))
        }
    }
}

@Immutable
data class WebdavConfig(
    val preset: String = "off",
    val url: String = "",
    val username: String = "",
    val password: String = "",
    val autoSync: Boolean = false
) {
    fun isConfigured(): Boolean = when {
        preset == "off" || preset.isBlank() -> false
        preset == "github_gist" -> password.trim().isNotEmpty()
        else -> url.trim().isNotEmpty()
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("preset", preset)
        put("url", url)
        put("username", username)
        put("password", password)
        put("autoSync", autoSync)
    }

    companion object {
        fun fromJson(obj: JSONObject?): WebdavConfig {
            if (obj == null) return WebdavConfig()
            return WebdavConfig(
                preset = obj.optString("preset", "off"),
                url = obj.optString("url", ""),
                username = obj.optString("username", ""),
                password = obj.optString("password", ""),
                autoSync = obj.optBoolean("autoSync", false)
            )
        }
    }
}

@Immutable
data class AliasConfig(
    val provider: String = "off", // "off", "simplelogin", "addy"
    val apiKey: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("provider", provider)
        put("apiKey", apiKey)
    }

    companion object {
        fun fromJson(obj: JSONObject?): AliasConfig {
            if (obj == null) return AliasConfig()
            return AliasConfig(
                provider = obj.optString("provider", "off").ifBlank { "off" },
                apiKey = obj.optString("apiKey", "")
            )
        }
    }
}

@Immutable
data class IdentityData(
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val company: String = "",
    val address: String = "",
    val city: String = "",
    val postalCode: String = "",
    val country: String = "",
    val idNumber: String = ""
) {
    val fullAddress: String
        get() = listOf(address, city, postalCode, country).filter { it.isNotBlank() }.joinToString(", ")

    fun toJson(): JSONObject = JSONObject().apply {
        put("fullName", fullName)
        put("email", email)
        put("phone", phone)
        put("company", company)
        put("address", address)
        put("city", city)
        put("postalCode", postalCode)
        put("country", country)
        put("idNumber", idNumber)
    }

    companion object {
        fun fromJson(obj: JSONObject?): IdentityData? {
            if (obj == null) return null
            val fn = obj.optString("fullName", "").trim()
            val em = obj.optString("email", "").trim()
            val ph = obj.optString("phone", "").trim()
            val co = obj.optString("company", "").trim()
            val ad = obj.optString("address", "").trim()
            val ci = obj.optString("city", "").trim()
            val po = obj.optString("postalCode", "").trim()
            val cn = obj.optString("country", "").trim()
            val idn = obj.optString("idNumber", "").trim()
            if (listOf(fn, em, ph, co, ad, ci, po, cn, idn).all { it.isEmpty() }) return null
            return IdentityData(fn, em, ph, co, ad, ci, po, cn, idn)
        }
    }
}

@Immutable
data class VaultAttachment(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "file.bin",
    val mime: String = "application/octet-stream",
    val size: Long = 0L,
    val gz: Boolean = false,
    val data: String = "",
    val addedAt: Long = System.currentTimeMillis()
) {
    fun storedBytesEstimate(): Long = (data.length.toLong() * 3L) / 4L

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("mime", mime)
        put("size", size)
        put("gz", gz)
        put("data", data)
        put("addedAt", addedAt)
    }

    companion object {
        fun fromJson(obj: JSONObject?): VaultAttachment? {
            if (obj == null) return null
            val data = obj.optString("data", "")
            if (data.isEmpty()) return null
            return VaultAttachment(
                id = obj.optString("id").ifEmpty { UUID.randomUUID().toString() },
                name = obj.optString("name", "file.bin").ifBlank { "file.bin" },
                mime = obj.optString("mime", "application/octet-stream").ifBlank { "application/octet-stream" },
                size = obj.optLong("size", (data.length.toLong() * 3L) / 4L),
                gz = obj.optBoolean("gz", false),
                data = data,
                addedAt = obj.optLong("addedAt", 0L)
            )
        }
    }
}

object AttachmentUtils {
    const val MAX_FILE_BYTES: Long = 1L * 1024L * 1024L
    const val MAX_VAULT_BYTES: Long = 5L * 1024L * 1024L

    fun formatSize(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L)
        return when {
            b < 1024L -> "$b B"
            b < 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f KB", b / 1024.0)
            else -> String.format(java.util.Locale.US, "%.2f MB", b / (1024.0 * 1024.0))
        }
    }

    fun totalVaultBytes(items: List<VaultItem>, excludeItemId: String? = null): Long {
        var total = 0L
        for (it in items) {
            if (!it.isActive) continue
            if (excludeItemId != null && it.id == excludeItemId) continue
            for (att in it.attachments) {
                total += att.storedBytesEstimate()
            }
        }
        return total
    }

    fun totalAttachmentCount(items: List<VaultItem>): Int =
        items.filter { it.isActive }.sumOf { it.attachments.size }

    fun encodeFile(rawBytes: ByteArray, fileName: String, mimeType: String?): VaultAttachment {
        require(rawBytes.isNotEmpty()) { "Empty file" }
        require(rawBytes.size.toLong() <= MAX_FILE_BYTES) { "File exceeds 1 MB limit" }
        var payload = rawBytes
        var gz = false
        try {
            val bos = ByteArrayOutputStream()
            GZIPOutputStream(bos).use { it.write(rawBytes) }
            val compressed = bos.toByteArray()
            if (compressed.size < rawBytes.size) {
                payload = compressed
                gz = true
            }
        } catch (_: Exception) {}
        return VaultAttachment(
            id = UUID.randomUUID().toString(),
            name = fileName.trim().ifBlank { "file.bin" }.take(140),
            mime = (mimeType ?: "application/octet-stream").ifBlank { "application/octet-stream" }.take(120),
            size = rawBytes.size.toLong(),
            gz = gz,
            data = Base64.encodeToString(payload, Base64.NO_WRAP),
            addedAt = System.currentTimeMillis()
        )
    }

    fun decodeFile(att: VaultAttachment): ByteArray {
        val raw = Base64.decode(att.data, Base64.DEFAULT)
        return if (att.gz) {
            GZIPInputStream(ByteArrayInputStream(raw)).use { it.readBytes() }
        } else {
            raw
        }
    }
}

@Immutable
data class VaultItem(
    val id: String = UUID.randomUUID().toString(),
    val type: String = "login", // "login", "card", "identity", or "note"
    val name: String = "",
    val url: String = "",
    val urlMatchMode: String = "base",
    val ssoProvider: String = "",
    val username: String = "",
    val password: String = "",
    val hibpBreached: Boolean = false,
    val passwordHistory: List<PasswordHistoryEntry> = emptyList(),
    val customFields: List<CustomField> = emptyList(),
    val totp: TotpConfig? = null,
    val card: CardData? = null,
    val identity: IdentityData? = null,
    val attachments: List<VaultAttachment> = emptyList(),
    val passkeysJson: String = "[]", // Raw JSONArray preserved 1:1 for PC extension WebAuthn keys
    val tags: List<String> = emptyList(),
    val favorite: Boolean = false,
    val notes: String = "",
    val lastUsedAt: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null
) {
    val isActive: Boolean get() = deletedAt == null
    val isNote: Boolean get() = type == "note"
    val isCard: Boolean get() = type == "card"
    val isIdentity: Boolean get() = type == "identity"

    fun passkeyCount(): Int = try {
        JSONArray(passkeysJson).length()
    } catch (_: Exception) {
        0
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type)
        put("name", name)
        put("url", url)
        put("urlMatchMode", urlMatchMode)
        if (ssoProvider.isNotEmpty()) put("ssoProvider", ssoProvider) else put("ssoProvider", "")
        put("username", username)
        put("password", password)
        put("hibpBreached", hibpBreached)
        put("passwordHistory", JSONArray().apply { passwordHistory.forEach { put(it.toJson()) } })
        put("customFields", JSONArray().apply { customFields.forEach { put(it.toJson()) } })
        if (totp != null) put("totp", totp.toJson()) else put("totp", JSONObject.NULL)
        if (card != null) put("card", card.toJson()) else put("card", JSONObject.NULL)
        if (identity != null) put("identity", identity.toJson()) else put("identity", JSONObject.NULL)
        if (attachments.isNotEmpty()) put("attachments", JSONArray().apply { attachments.forEach { put(it.toJson()) } })
        put("passkeys", try { JSONArray(passkeysJson) } catch (_: Exception) { JSONArray() })
        if (tags.isNotEmpty()) put("tags", JSONArray().apply { tags.forEach { put(it) } })
        put("favorite", favorite)
        put("notes", notes)
        put("lastUsedAt", lastUsedAt)
        put("updatedAt", updatedAt)
        if (deletedAt != null) put("deletedAt", deletedAt)
    }

    companion object {
        fun fromJson(obj: JSONObject): VaultItem {
            val histArr = obj.optJSONArray("passwordHistory")
            val histList = mutableListOf<PasswordHistoryEntry>()
            if (histArr != null) {
                for (i in 0 until histArr.length()) {
                    PasswordHistoryEntry.fromJson(histArr.optJSONObject(i))?.let { histList.add(it) }
                }
            }

            val cfArr = obj.optJSONArray("customFields")
            val cfList = mutableListOf<CustomField>()
            if (cfArr != null) {
                for (i in 0 until cfArr.length()) {
                    CustomField.fromJson(cfArr.optJSONObject(i))?.let { cfList.add(it) }
                }
            }

            val tagsArr = obj.optJSONArray("tags")
            val tagsList = mutableListOf<String>()
            if (tagsArr != null) {
                for (i in 0 until tagsArr.length()) {
                    val t = tagsArr.optString(i).trim()
                    if (t.isNotEmpty() && !tagsList.contains(t)) tagsList.add(t)
                }
            }

            val attArr = obj.optJSONArray("attachments")
            val attList = mutableListOf<VaultAttachment>()
            if (attArr != null) {
                for (i in 0 until attArr.length()) {
                    VaultAttachment.fromJson(attArr.optJSONObject(i))?.let { attList.add(it) }
                }
            }

            val pkArr = obj.optJSONArray("passkeys")
            val delVal = if (obj.has("deletedAt") && !obj.isNull("deletedAt")) {
                val v = obj.optLong("deletedAt", 0L)
                if (v > 0L) v else null
            } else null

            return VaultItem(
                id = obj.optString("id").ifEmpty { UUID.randomUUID().toString() },
                type = obj.optString("type", "login").ifEmpty { "login" },
                name = obj.optString("name", ""),
                url = obj.optString("url", ""),
                urlMatchMode = obj.optString("urlMatchMode", "base").ifEmpty { "base" },
                ssoProvider = obj.optString("ssoProvider", ""),
                username = obj.optString("username", ""),
                password = obj.optString("password", ""),
                hibpBreached = obj.optBoolean("hibpBreached", false),
                passwordHistory = histList,
                customFields = cfList,
                totp = TotpConfig.fromJson(obj.optJSONObject("totp")),
                card = CardData.fromJson(obj.optJSONObject("card")),
                identity = IdentityData.fromJson(obj.optJSONObject("identity")),
                attachments = attList,
                passkeysJson = pkArr?.toString() ?: "[]",
                tags = tagsList,
                favorite = obj.optBoolean("favorite", false),
                notes = obj.optString("notes", ""),
                lastUsedAt = obj.optLong("lastUsedAt", 0L),
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                deletedAt = delVal
            )
        }
    }
}

@Immutable
data class VaultData(
    val items: List<VaultItem> = emptyList(),
    val metaJson: String = "{}" // Preserves meta.webdav, meta.alias, and any future fields
) {
    fun getMetaObject(): JSONObject = try {
        JSONObject(metaJson)
    } catch (_: Exception) {
        JSONObject()
    }

    fun getWebdavConfig(): WebdavConfig = WebdavConfig.fromJson(getMetaObject().optJSONObject("webdav"))

    fun getAliasConfig(): AliasConfig = AliasConfig.fromJson(getMetaObject().optJSONObject("alias"))

    fun withAliasConfig(cfg: AliasConfig): VaultData {
        val m = getMetaObject()
        m.put("alias", cfg.toJson())
        return copy(metaJson = m.toString())
    }

    fun withWebdavConfig(cfg: WebdavConfig): VaultData {
        val m = getMetaObject()
        m.put("webdav", cfg.toJson())
        return copy(metaJson = m.toString())
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("items", JSONArray().apply { items.forEach { put(it.toJson()) } })
        put("meta", getMetaObject())
    }

    companion object {
        fun fromJson(obj: JSONObject): VaultData {
            val arr = obj.optJSONArray("items")
            val list = mutableListOf<VaultItem>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { list.add(VaultItem.fromJson(it)) }
                }
            }
            val meta = obj.optJSONObject("meta")?.toString() ?: "{}"
            return VaultData(items = list, metaJson = meta)
        }
    }
}

@Immutable
data class AppSettings(
    val theme: String = "auto", // "auto", "dark", "light"
    val language: String = "auto", // "auto" or any of 24 supported locale codes
    val autoLockMinutes: Int = 15,
    val clipboardClearSeconds: Int = 30,
    val autoCopyTotpOnFill: Boolean = true,
    val showFavicons: Boolean = false,
    val lockOnScreenOff: Boolean = false,
    val requireBioOnPasskey: Boolean = false,
    val hideTotpCodes: Boolean = false,
    val allowScreenshots: Boolean = false,
    val sortOrder: String = "recent", // "recent", "name", "updated"
    val compactCards: Boolean = false,
    val showFavoritesStrip: Boolean = true,
    val lastBackupAt: Long = 0L,
    val autoBackupTreeUri: String = "",
    val lastSyncAt: Long = 0L,
    val lastSyncAdded: Int = 0,
    val lastSyncUpdated: Int = 0
)

object DomainMatcher {
    private val EQUIVALENT_GROUPS = listOf(
        listOf("proton.me", "protonmail.com", "protonmail.ch", "pm.me", "proton.ch"),
        listOf("binance.com", "binance.me", "binance.info", "binance.us"),
        listOf("bybit.com", "bybit.eu", "bybitglobal.com", "bybit.nl", "bybit.kz", "bybit-tr.com"),
        listOf("redotpay.com", "redotpay.io", "redotpay.hk", "redotpay.co"),
        listOf("okx.com", "okex.com", "okx.cab"),
        listOf("discord.com", "discordapp.com", "discord.gg"),
        listOf("ubisoft.com", "ubi.com", "ubisoftconnect.com"),
        listOf("mexc.com", "mexc.co"),
        listOf("gate.io", "gate.com"),
        listOf("kucoin.com", "kucoin.eu"),
        listOf("bitget.com", "bitget.site"),
        listOf("google.com", "google.ru", "google.de", "google.co.uk", "youtube.com", "gmail.com"),
        listOf("yandex.ru", "ya.ru", "yandex.com", "yandex.by", "yandex.kz"),
        listOf("amazon.com", "amazon.de", "amazon.co.uk"),
        listOf("microsoft.com", "live.com", "outlook.com", "hotmail.com"),
        listOf("apple.com", "icloud.com"),
        listOf("x.com", "twitter.com"),
        listOf("vk.com", "vk.ru", "rustore.ru", "vk.id"),
        listOf("steampowered.com", "steamcommunity.com")
    )

    // Well-known Android package -> domain hints for seamless native app autofill
    private val PACKAGE_DOMAIN_HINTS = mapOf(
        // Proton suite
        "ch.protonmail.android" to "proton.me",
        "me.proton.android.mail" to "proton.me",
        "me.proton.android.drive" to "proton.me",
        "me.proton.android.calendar" to "proton.me",
        "ch.protonvpn.android" to "proton.me",
        "proton.android.pass" to "proton.me",
        // Crypto exchanges (global & regional variants)
        "com.bybit.app" to "bybit.com",
        "com.bybit.global" to "bybit.com",
        "com.bybit.eu" to "bybit.com",
        "com.bybit.tr" to "bybit.com",
        "com.bybit.kz" to "bybit.com",
        "com.bybit.nl" to "bybit.com",
        "com.bybit.lite" to "bybit.com",
        "com.redotpay.app" to "redotpay.com",
        "com.redotpay.android" to "redotpay.com",
        "com.redotpay" to "redotpay.com",
        "com.redotpay.wallet" to "redotpay.com",
        "com.redotpay.card" to "redotpay.com",
        "com.binance.dev" to "binance.com",
        "com.binance.us" to "binance.com",
        "com.okinc.okex" to "okx.com",
        "com.okinc.okex.gp" to "okx.com",
        "com.okx.wallet" to "okx.com",
        "com.okx.app" to "okx.com",
        "com.kubi.kucoin" to "kucoin.com",
        "com.gateio.gateio" to "gate.io",
        "com.mexcpro.client" to "mexc.com",
        "com.bitget.exchange" to "bitget.com",
        "com.bingx.app" to "bingx.com",
        "com.coinbase.android" to "coinbase.com",
        "com.coingecko.coingeckoapp" to "coingecko.com",
        "com.coinmarketcap.android" to "coinmarketcap.com",
        // Social, Dev & Everyday apps
        "com.discord" to "discord.com",
        "com.discord.beta" to "discord.com",
        "com.discord.canary" to "discord.com",
        "com.ubisoft.ubisoftconnect" to "ubisoft.com",
        "com.ubisoft.uplay" to "ubisoft.com",
        "com.github.android" to "github.com",
        "com.twitter.android" to "x.com",
        "com.instagram.android" to "instagram.com",
        "com.reddit.frontpage" to "reddit.com",
        "org.telegram.messenger" to "telegram.org",
        "org.telegram.messenger.web" to "telegram.org",
        "ru.yandex.mail" to "yandex.ru",
        "ru.yandex.disk" to "yandex.ru",
        "ru.yandex.searchplugin" to "yandex.ru",
        "com.vkontakte.android" to "vk.com",
        "ru.vk.store" to "rustore.ru",
        "com.vk.im" to "vk.com",
        "com.vk.vkvideo" to "vk.com",
        "ru.mail.mailapp" to "mail.ru",
        "com.valvesoftware.android.steam.community" to "steampowered.com",
        "ru.rostel" to "gosuslugi.ru"
    )

    fun splitUrls(urlField: String): List<String> =
        urlField.split(Regex("[\\r\\n,]+")).map { it.trim() }.filter { it.isNotEmpty() }

    fun extractHost(urlStr: String): String {
        val urls = splitUrls(urlStr)
        val first = urls.firstOrNull { !it.startsWith("androidapp://", true) } ?: return ""
        return try {
            val normalized = if (first.startsWith("http://", true) || first.startsWith("https://", true)) {
                first
            } else {
                "https://$first"
            }
            (URI(normalized).host ?: "").removePrefix("www.").lowercase()
        } catch (_: Exception) {
            ""
        }
    }

    fun getBaseDomain(host: String): String {
        val clean = host.removePrefix("www.").lowercase()
        if (!clean.contains(".")) return clean
        val parts = clean.split(".")
        return if (parts.size <= 2) clean else parts.takeLast(2).joinToString(".")
    }

    fun domainsMatch(hostA: String, hostB: String): Boolean {
        if (hostA.isEmpty() || hostB.isEmpty()) return false
        val a = hostA.removePrefix("www.").lowercase()
        val b = hostB.removePrefix("www.").lowercase()
        if (a == b) return true
        val baseA = getBaseDomain(a)
        val baseB = getBaseDomain(b)
        if (baseA == baseB) return true
        return EQUIVALENT_GROUPS.any { it.contains(baseA) && it.contains(baseB) }
    }

    private val BROWSER_PACKAGES = setOf(
        "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary",
        "com.brave.browser", "com.brave.browser_beta", "com.brave.browser_nightly",
        "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus",
        "com.microsoft.emmx", "com.opera.browser", "com.opera.mini.native", "com.vivaldi.browser",
        "com.sec.android.app.sbrowser", "com.yandex.browser", "com.duckduckgo.mobile.android",
        "org.cromite.cromite", "com.kiwibrowser.browser"
    )

    fun isBrowserPackage(packageName: String?): Boolean =
        !packageName.isNullOrBlank() && BROWSER_PACKAGES.contains(packageName.lowercase())

    fun matchesWebOrPackage(item: VaultItem, webDomain: String?, packageName: String?): Boolean {
        if (!item.isActive || item.isNote || item.urlMatchMode == "never") return false
        val urls = splitUrls(item.url)

        if (!webDomain.isNullOrBlank()) {
            val cleanTarget = webDomain.trim().lowercase().removePrefix("www.")
            return when (item.urlMatchMode.lowercase()) {
                "never" -> false
                "host", "exact" -> urls.any { extractHost(it).equals(cleanTarget, ignoreCase = true) }
                else -> urls.any { domainsMatch(extractHost(it), cleanTarget) }
            }
        }

        if (!packageName.isNullOrBlank() && !isBrowserPackage(packageName)) {
            val pkg = packageName.lowercase()
            if (urls.any { it.lowercase().contains(pkg) }) return true

            val mappedDomain = PACKAGE_DOMAIN_HINTS[pkg]
            if (mappedDomain != null && urls.any { domainsMatch(extractHost(it), mappedDomain) }) {
                return true
            }

            // Smart reverse-DNS token matching (e.g. ch.protonmail.android -> proton.me, com.bybit.global -> bybit.com)
            val generic = setOf(
                "com", "org", "net", "io", "ch", "me", "ru", "de", "co", "uk", "eu", "us", "tr", "kz",
                "app", "android", "client", "mobile", "dev", "pro", "global", "lite", "official", "mail", "auth"
            )
            val tokens = pkg.split(".").filter { it.length >= 3 && !generic.contains(it) }
            val nameLower = item.name.lowercase().trim()
            val baseLabels = urls.map { getBaseDomain(extractHost(it)).substringBefore(".") }.filter { it.isNotEmpty() }

            for (tok in tokens) {
                for (base in baseLabels) {
                    if (base == tok) return true
                    if (base.length >= 4 && tok.length >= 4 && (tok.startsWith(base) || base.startsWith(tok))) {
                        return true
                    }
                }
                if (nameLower.isNotEmpty()) {
                    if (nameLower == tok) return true
                    if (nameLower.length >= 4 && tok.length >= 4 && (tok.contains(nameLower) || nameLower.contains(tok))) {
                        return true
                    }
                }
            }
        }
        return false
    }
}
