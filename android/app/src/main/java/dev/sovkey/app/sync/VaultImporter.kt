package dev.sovkey.app.sync

import android.net.Uri
import android.util.Base64
import dev.sovkey.app.model.CardData
import dev.sovkey.app.model.CardUtils
import dev.sovkey.app.model.IdentityData
import dev.sovkey.app.model.TotpConfig
import dev.sovkey.app.model.VaultData
import dev.sovkey.app.model.VaultItem
import dev.sovkey.app.totp.TotpEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ImportResult(
    val formatName: String,
    val items: List<VaultItem>,
    val skippedHotp: Int = 0
)

object VaultImporter {

    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    private fun bytesToBase32(bytes: ByteArray): String {
        var bits = 0
        var value = 0
        val out = StringBuilder()
        for (b in bytes) {
            value = (value shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                out.append(BASE32_ALPHABET[(value ushr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) {
            out.append(BASE32_ALPHABET[(value shl (5 - bits)) and 31])
        }
        return out.toString()
    }

    private class PbReader(private val buf: ByteArray) {
        var pos: Int = 0
        val hasMore: Boolean get() = pos < buf.size

        fun readVarint(): Long {
            var result = 0L
            var shift = 0
            while (pos < buf.size) {
                val b = buf[pos++].toInt() and 0xff
                result = result or ((b and 0x7f).toLong() shl shift)
                if ((b and 0x80) == 0) break
                shift += 7
                if (shift > 63) break
            }
            return result
        }

        fun readBytes(): ByteArray {
            val len = readVarint().toInt().coerceAtLeast(0).coerceAtMost(buf.size - pos)
            val slice = buf.copyOfRange(pos, pos + len)
            pos += len
            return slice
        }

        fun skip(wireType: Int) {
            when (wireType) {
                0 -> readVarint()
                1 -> pos = (pos + 8).coerceAtMost(buf.size)
                2 -> readBytes()
                5 -> pos = (pos + 4).coerceAtMost(buf.size)
                else -> pos = buf.size
            }
        }
    }

    fun parseOtpOrMigration(rawInput: String): ImportResult {
        val text = rawInput.trim()
        if (text.startsWith("otpauth-migration://", ignoreCase = true)) {
            return parseGoogleMigrationUri(text)
        }
        val items = mutableListOf<VaultItem>()
        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("otpauth://", ignoreCase = true)) {
                val parsed = TotpEngine.parseOtpInput(trimmed)
                if (parsed != null) {
                    items.add(
                        VaultItem(
                            id = UUID.randomUUID().toString(),
                            type = "login",
                            name = parsed.issuer.ifBlank { parsed.account.ifBlank { "2FA" } },
                            username = parsed.account,
                            totp = parsed.config,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
        if (items.isNotEmpty()) {
            return ImportResult("OTP URI", items)
        }
        throw IllegalArgumentException("Unsupported OTP / migration URI")
    }

    fun parseGoogleMigrationUri(uriStr: String): ImportResult {
        val uri = Uri.parse(uriStr.trim())
        if (!uri.scheme.equals("otpauth-migration", ignoreCase = true)) {
            throw IllegalArgumentException("Not an otpauth-migration:// link")
        }
        var dataParam = uri.getQueryParameter("data")
            ?: throw IllegalArgumentException("Missing data parameter")
        dataParam = dataParam.replace(Regex("\\s+"), "+").replace('-', '+').replace('_', '/')
        while (dataParam.length % 4 != 0) dataParam += "="

        val rawBytes = Base64.decode(dataParam, Base64.DEFAULT)
        val reader = PbReader(rawBytes)
        val items = mutableListOf<VaultItem>()
        var skippedHotp = 0

        while (reader.hasMore) {
            val tag = reader.readVarint().toInt()
            val fieldNum = tag ushr 3
            val wireType = tag and 7
            if (fieldNum == 1 && wireType == 2) {
                val sub = PbReader(reader.readBytes())
                var secretBytes: ByteArray? = null
                var name = ""
                var issuer = ""
                var algCode = 1
                var digitsCode = 1
                var typeCode = 2
                var counterVal = 0L

                while (sub.hasMore) {
                    val sTag = sub.readVarint().toInt()
                    val sField = sTag ushr 3
                    val sWire = sTag and 7
                    when (sField) {
                        1 -> if (sWire == 2) secretBytes = sub.readBytes() else sub.skip(sWire)
                        2 -> if (sWire == 2) name = String(sub.readBytes(), Charsets.UTF_8) else sub.skip(sWire)
                        3 -> if (sWire == 2) issuer = String(sub.readBytes(), Charsets.UTF_8) else sub.skip(sWire)
                        4 -> if (sWire == 0) algCode = sub.readVarint().toInt() else sub.skip(sWire)
                        5 -> if (sWire == 0) digitsCode = sub.readVarint().toInt() else sub.skip(sWire)
                        6 -> if (sWire == 0) typeCode = sub.readVarint().toInt() else sub.skip(sWire)
                        7 -> if (sWire == 0) counterVal = sub.readVarint() else sub.skip(sWire)
                        else -> sub.skip(sWire)
                    }
                }

                if (secretBytes == null || secretBytes.isEmpty()) continue
                val isHotp = typeCode == 1

                val algorithm = when (algCode) {
                    2 -> "SHA-256"
                    3 -> "SHA-512"
                    else -> "SHA-1"
                }
                val digits = if (digitsCode == 2) 8 else 6
                val secret = bytesToBase32(secretBytes)

                var cleanIssuer = issuer.trim()
                var cleanAccount = name.trim()
                if (cleanAccount.contains(':')) {
                    val parts = cleanAccount.split(':', limit = 2)
                    if (cleanIssuer.isEmpty()) cleanIssuer = parts[0].trim()
                    cleanAccount = parts[1].trim()
                }

                items.add(
                    VaultItem(
                        id = UUID.randomUUID().toString(),
                        type = "login",
                        name = cleanIssuer.ifBlank { cleanAccount.ifBlank { "Google Authenticator" } },
                        username = cleanAccount,
                        totp = TotpConfig(secret = secret, digits = digits, period = 30, algorithm = algorithm, type = if (isHotp) "hotp" else "totp", counter = if (isHotp) counterVal.coerceAtLeast(0L) else 0L),
                        updatedAt = System.currentTimeMillis()
                    )
                )
            } else {
                reader.skip(wireType)
            }
        }

        return ImportResult("Google Authenticator", items, skippedHotp)
    }

    fun parseImportFile(rawText: String): ImportResult {
        val text = rawText.removePrefix("\uFEFF").trim()
        if (text.isEmpty()) throw IllegalArgumentException("Empty file")

        if (text.startsWith("otpauth", ignoreCase = true)) {
            return parseOtpOrMigration(text)
        }

        if (text.startsWith("{") || text.startsWith("[")) {
            return parseJsonImport(text)
        }

        return parseCsvImport(text)
    }

    private fun parseJsonImport(text: String): ImportResult {
        val obj = if (text.startsWith("[")) {
            JSONObject().put("items", JSONArray(text))
        } else {
            JSONObject(text)
        }
        val fmt = obj.optString("format")
        if (fmt == "sovkey-encrypted" || fmt == "vaultkey-encrypted") {
            throw IllegalArgumentException("Use Smart Merge (.skdb / .vkdb) for encrypted SovKey backups")
        }

        val now = System.currentTimeMillis()
        val out = mutableListOf<VaultItem>()

        // 1. Proton Pass JSON ({ vaults: { ...: { items: [...] } } })
        val vaultsObj = obj.optJSONObject("vaults")
        if (vaultsObj != null) {
            val vKeys = vaultsObj.keys()
            while (vKeys.hasNext()) {
                val vk = vKeys.next()
                val vObj = vaultsObj.optJSONObject(vk) ?: continue
                val vName = vObj.optString("name", "").trim()
                val vTags = if (vName.isNotEmpty() && !vName.equals("Personal", ignoreCase = true)) listOf(vName) else emptyList()
                val vItems = vObj.optJSONArray("items") ?: continue
                for (i in 0 until vItems.length()) {
                    val entry = vItems.optJSONObject(i) ?: continue
                    if (entry.optInt("state", 1) == 2) continue
                    val data = entry.optJSONObject("data") ?: continue
                    val meta = data.optJSONObject("metadata") ?: JSONObject()
                    val content = data.optJSONObject("content") ?: JSONObject()
                    val pType = data.optString("type", "").lowercase()
                    val name = meta.optString("name", "").trim().ifBlank { "Imported" }
                    val notes = meta.optString("note", "").trim()
                    when (pType) {
                        "note" -> out.add(
                            VaultItem(id = UUID.randomUUID().toString(), type = "note", name = name, tags = vTags, notes = notes, updatedAt = now)
                        )
                        "creditcard" -> {
                            val num = CardUtils.cleanNumber(content.optString("number", ""))
                            val expParts = content.optString("expirationDate", "").split("-")
                            out.add(
                                VaultItem(
                                    id = UUID.randomUUID().toString(),
                                    type = "card",
                                    name = name,
                                    card = CardData(
                                        number = num,
                                        holder = content.optString("cardholderName", "").trim(),
                                        expMonth = expParts.getOrNull(1).orEmpty().filter { it.isDigit() }.padStart(2, '0').takeLast(2),
                                        expYear = expParts.getOrNull(0).orEmpty().filter { it.isDigit() }.takeLast(2),
                                        cvv = content.optString("verificationNumber", "").filter { it.isDigit() }.take(4),
                                        pin = content.optString("pin", "").filter { it.isDigit() }.take(8),
                                        brand = CardUtils.detectBrand(num)
                                    ),
                                    tags = vTags,
                                    notes = notes,
                                    updatedAt = now
                                )
                            )
                        }
                        "identity" -> {
                            val fullName = content.optString("fullName", "").trim().ifBlank {
                                listOf(content.optString("firstName", ""), content.optString("lastName", ""))
                                    .filter { it.isNotBlank() }.joinToString(" ").trim()
                            }
                            out.add(
                                VaultItem(
                                    id = UUID.randomUUID().toString(),
                                    type = "identity",
                                    name = name,
                                    identity = IdentityData(
                                        fullName = fullName,
                                        email = content.optString("email", "").trim(),
                                        phone = content.optString("phoneNumber", "").trim(),
                                        company = content.optString("organization", "").trim(),
                                        address = content.optString("streetAddress", "").trim(),
                                        city = content.optString("city", "").trim(),
                                        postalCode = content.optString("zipOrPostalCode", "").trim(),
                                        country = content.optString("countryOrRegion", "").trim(),
                                        idNumber = content.optString("passportNumber", "").ifBlank { content.optString("socialSecurityNumber", "") }.trim()
                                    ),
                                    tags = vTags,
                                    notes = notes,
                                    updatedAt = now
                                )
                            )
                        }
                        "login" -> {
                            val urlsArr = content.optJSONArray("urls")
                            val urls = mutableListOf<String>()
                            if (urlsArr != null) {
                                for (u in 0 until urlsArr.length()) {
                                    val urlStr = urlsArr.optString(u).trim()
                                    if (urlStr.isNotEmpty()) urls.add(urlStr)
                                }
                            }
                            val user = content.optString("itemEmail", "").ifBlank {
                                content.optString("itemUsername", "").ifBlank { content.optString("username", "") }
                            }.trim()
                            val totpRaw = content.optString("totpUri", "").trim()
                            val totp = if (totpRaw.isNotEmpty()) TotpEngine.parseOtpInput(totpRaw)?.config else null
                            out.add(
                                VaultItem(
                                    id = UUID.randomUUID().toString(),
                                    type = "login",
                                    name = name,
                                    url = urls.joinToString("\n"),
                                    username = user,
                                    password = content.optString("password", ""),
                                    totp = totp,
                                    tags = vTags,
                                    notes = notes,
                                    updatedAt = now
                                )
                            )
                        }
                    }
                }
            }
            if (out.isNotEmpty()) return ImportResult("Proton Pass JSON", out)
        }

        // 2. Aegis JSON ({ db: { entries: [...] } }) — TOTP & HOTP
        val dbObj = obj.optJSONObject("db")
        val aegisArr = dbObj?.optJSONArray("entries")
        if (aegisArr != null) {
            for (i in 0 until aegisArr.length()) {
                val entry = aegisArr.optJSONObject(i) ?: continue
                val et = entry.optString("type", "").lowercase()
                if (et != "totp" && et != "hotp") continue
                val info = entry.optJSONObject("info") ?: continue
                val secret = TotpEngine.cleanSecret(info.optString("secret", ""))
                if (secret.length < 8) continue
                val isHotp = et == "hotp"
                val issuer = entry.optString("issuer", "").trim()
                val acc = entry.optString("name", "").trim()
                out.add(
                    VaultItem(
                        id = UUID.randomUUID().toString(),
                        type = "login",
                        name = issuer.ifBlank { acc.ifBlank { "Aegis 2FA" } },
                        username = acc,
                        totp = TotpConfig(
                            secret = secret,
                            digits = info.optInt("digits", 6).coerceIn(6, 8),
                            period = info.optInt("period", 30).coerceAtLeast(10),
                            algorithm = TotpEngine.normalizeAlgorithm(info.optString("algo", "SHA-1")),
                            type = if (isHotp) "hotp" else "totp",
                            counter = if (isHotp) info.optLong("counter", 0L).coerceAtLeast(0L) else 0L
                        ),
                        updatedAt = now
                    )
                )
            }
            return ImportResult("Aegis JSON", out)
        }

        // 3. 2FAS JSON ({ services: [...] }) — TOTP & HOTP
        val twoFasArr = obj.optJSONArray("services")
        if (twoFasArr != null) {
            for (i in 0 until twoFasArr.length()) {
                val svc = twoFasArr.optJSONObject(i) ?: continue
                val secret = TotpEngine.cleanSecret(svc.optString("secret", ""))
                if (secret.length < 8) continue
                val otp = svc.optJSONObject("otp") ?: JSONObject()
                val isHotp = otp.optString("tokenType", "TOTP").equals("HOTP", ignoreCase = true)
                val name = svc.optString("name", "").trim().ifBlank { otp.optString("issuer", "2FAS").trim() }
                out.add(
                    VaultItem(
                        id = UUID.randomUUID().toString(),
                        type = "login",
                        name = name.ifBlank { "2FAS" },
                        username = otp.optString("account", "").trim(),
                        totp = TotpConfig(
                            secret = secret,
                            digits = otp.optInt("digits", 6).coerceIn(6, 8),
                            period = otp.optInt("period", 30).coerceAtLeast(10),
                            algorithm = TotpEngine.normalizeAlgorithm(otp.optString("algorithm", "SHA-1")),
                            type = if (isHotp) "hotp" else "totp",
                            counter = if (isHotp) otp.optLong("counter", 0L).coerceAtLeast(0L) else 0L
                        ),
                        updatedAt = now
                    )
                )
            }
            return ImportResult("2FAS JSON", out)
        }

        // 4. SovKey / VaultKey Plain JSON & Bitwarden JSON ({ items: [...] })
        val itemsArr = obj.optJSONArray("items") ?: throw IllegalArgumentException("Unrecognized JSON format")
        var detectedBw = false
        for (i in 0 until itemsArr.length()) {
            val it = itemsArr.optJSONObject(i) ?: continue
            val bwType = it.optInt("type", -1)
            if (bwType == 3 && it.has("card")) {
                detectedBw = true
                val c = it.optJSONObject("card")
                if (c != null) {
                    val num = CardUtils.cleanNumber(c.optString("number", ""))
                    out.add(
                        VaultItem(
                            id = UUID.randomUUID().toString(),
                            type = "card",
                            name = it.optString("name", "").trim().ifBlank { c.optString("brand", "Card") },
                            card = CardData(
                                number = num,
                                holder = c.optString("cardholderName", "").trim(),
                                expMonth = c.optString("expMonth", "").filter { ch -> ch.isDigit() }.padStart(2, '0').takeLast(2),
                                expYear = c.optString("expYear", "").filter { ch -> ch.isDigit() }.takeLast(2),
                                cvv = c.optString("code", "").filter { ch -> ch.isDigit() }.take(4),
                                brand = c.optString("brand", "").trim().ifBlank { CardUtils.detectBrand(num) }
                            ),
                            favorite = it.optBoolean("favorite", false),
                            notes = it.optString("notes", "").trim(),
                            updatedAt = now
                        )
                    )
                }
                continue
            }
            if (bwType == 4 && it.has("identity")) {
                detectedBw = true
                val idObj = it.optJSONObject("identity")
                if (idObj != null) {
                    val fn = listOf(idObj.optString("firstName", ""), idObj.optString("middleName", ""), idObj.optString("lastName", ""))
                        .filter { p -> p.isNotBlank() }.joinToString(" ").trim()
                    val addr = listOf(idObj.optString("address1", ""), idObj.optString("address2", ""))
                        .filter { p -> p.isNotBlank() }.joinToString(", ").trim()
                    val idNum = idObj.optString("passportNumber", "").ifBlank {
                        idObj.optString("ssn", "").ifBlank { idObj.optString("licenseNumber", "") }
                    }.trim()
                    out.add(
                        VaultItem(
                            id = UUID.randomUUID().toString(),
                            type = "identity",
                            name = it.optString("name", "").trim().ifBlank { fn.ifBlank { "Identity" } },
                            identity = IdentityData(
                                fullName = fn,
                                email = idObj.optString("email", "").trim(),
                                phone = idObj.optString("phone", "").trim(),
                                company = idObj.optString("company", "").trim(),
                                address = addr,
                                city = idObj.optString("city", "").trim(),
                                postalCode = idObj.optString("postalCode", "").trim(),
                                country = idObj.optString("country", "").trim(),
                                idNumber = idNum
                            ),
                            favorite = it.optBoolean("favorite", false),
                            notes = it.optString("notes", "").trim(),
                            updatedAt = now
                        )
                    )
                }
                continue
            }
            if (it.has("login") || bwType in 1..2) {
                detectedBw = true
                val name = it.optString("name", "").trim()
                val notes = it.optString("notes", "").trim()
                val fav = it.optBoolean("favorite", false)
                if (bwType == 2) {
                    out.add(VaultItem(id = UUID.randomUUID().toString(), type = "note", name = name.ifBlank { "Note" }, notes = notes, favorite = fav, updatedAt = now))
                } else {
                    val login = it.optJSONObject("login") ?: continue
                    val uris = login.optJSONArray("uris")
                    val urlList = mutableListOf<String>()
                    if (uris != null) {
                        for (u in 0 until uris.length()) {
                            val uriStr = uris.optJSONObject(u)?.optString("uri").orEmpty().trim()
                            if (uriStr.isNotEmpty()) urlList.add(uriStr)
                        }
                    }
                    val totpRaw = login.optString("totp", "").trim()
                    val totp = if (totpRaw.isNotEmpty()) TotpEngine.parseOtpInput(totpRaw)?.config else null
                    out.add(
                        VaultItem(
                            id = UUID.randomUUID().toString(),
                            type = "login",
                            name = name.ifBlank { urlList.firstOrNull().orEmpty().ifBlank { "Imported" } },
                            url = urlList.joinToString("\n"),
                            username = login.optString("username", "").trim(),
                            password = login.optString("password", ""),
                            totp = totp,
                            notes = notes,
                            favorite = fav,
                            updatedAt = now
                        )
                    )
                }
            } else {
                out.add(VaultItem.fromJson(it).copy(id = UUID.randomUUID().toString(), updatedAt = now, deletedAt = null))
            }
        }
        return ImportResult(if (detectedBw) "Bitwarden JSON" else "SovKey JSON", out)
    }

    private fun parseCsvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            val next = if (i + 1 < text.length) text[i + 1] else '\u0000'
            if (inQuotes) {
                if (ch == '"' && next == '"') {
                    field.append('"')
                    i += 2
                    continue
                } else if (ch == '"') {
                    inQuotes = false
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        row.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> {
                        if (next == '\n') i++
                        row.add(field.toString())
                        field.setLength(0)
                        if (row.any { it.isNotBlank() }) rows.add(row)
                        row = mutableListOf()
                    }
                    '\n' -> {
                        row.add(field.toString())
                        field.setLength(0)
                        if (row.any { it.isNotBlank() }) rows.add(row)
                        row = mutableListOf()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            if (row.any { it.isNotBlank() }) rows.add(row)
        }
        return rows
    }

    private fun parseCsvImport(text: String): ImportResult {
        val rows = parseCsvRows(text)
        if (rows.size < 2) throw IllegalArgumentException("CSV has no entries")
        val headers = rows[0].map { it.trim().lowercase() }
        fun hasCol(name: String): Boolean = headers.contains(name)

        val formatName = when {
            hasCol("httprealm") || hasCol("formactionorigin") || hasCol("timecreated") -> "Firefox CSV"
            hasCol("login_uri") && hasCol("login_username") -> "Bitwarden CSV"
            hasCol("group") && hasCol("title") && hasCol("url") && hasCol("totp") -> "KeePassXC CSV"
            hasCol("otpauth") || (hasCol("title") && hasCol("url") && hasCol("tags")) -> "1Password CSV"
            hasCol("vault") && hasCol("totp") && hasCol("name") -> "Proton Pass CSV"
            hasCol("name") && hasCol("url") && hasCol("username") && hasCol("password") -> "Chrome / Brave CSV"
            else -> "CSV"
        }

        fun findCol(vararg names: String): Int {
            for (n in names) {
                val exact = headers.indexOfFirst { it == n }
                if (exact >= 0) return exact
            }
            for (n in names) {
                val partial = headers.indexOfFirst { it.contains(n) }
                if (partial >= 0) return partial
            }
            return -1
        }

        val cName = findCol("name", "title", "service", "account")
        val cUrl = findCol("url", "login_uri", "uri", "website", "origin", "urls")
        val cUser = findCol("username", "login_username", "login", "email", "user")
        val cPass = findCol("password", "login_password", "pass")
        val cTotp = findCol("login_totp", "totp", "otpauth", "otp", "2fa", "one-time password")
        val cNotes = findCol("notes", "note", "extra", "comment")
        val cTags = findCol("tags", "tag", "group", "folder", "vault")

        if (cUrl < 0 && cUser < 0 && cPass < 0 && cTotp < 0) {
            throw IllegalArgumentException("Unsupported CSV columns")
        }

        fun cell(r: List<String>, idx: Int): String =
            if (idx in r.indices) r[idx].trim() else ""

        val now = System.currentTimeMillis()
        val out = mutableListOf<VaultItem>()
        for (r in rows.drop(1)) {
            val url = cell(r, cUrl)
            val user = cell(r, cUser)
            val pass = cell(r, cPass)
            val totpRaw = cell(r, cTotp)
            val notes = cell(r, cNotes)
            val tags = cell(r, cTags)
                .split(',', ';', '/')
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals("root", true) && !it.equals("personal", true) }
                .distinctBy { it.lowercase() }
            val name = cell(r, cName).ifBlank {
                url.removePrefix("https://").removePrefix("http://").substringBefore("/")
            }.ifBlank { user }
            if (name.isBlank()) continue
            if (user.isEmpty() && pass.isEmpty() && totpRaw.isEmpty() && notes.isEmpty()) continue
            val totp = if (totpRaw.isNotEmpty()) TotpEngine.parseOtpInput(totpRaw)?.config else null

            out.add(
                VaultItem(
                    id = UUID.randomUUID().toString(),
                    type = "login",
                    name = name,
                    url = url,
                    username = user,
                    password = pass,
                    totp = totp,
                    tags = tags,
                    notes = notes,
                    updatedAt = now
                )
            )
        }
        return ImportResult(formatName, out)
    }

    fun mergeImportedIntoVault(vault: VaultData, imported: List<VaultItem>): Pair<VaultData, Pair<Int, Int>> {
        val current = vault.items.toMutableList()
        var added = 0
        var updated = 0
        val now = System.currentTimeMillis()

        fun normType(item: VaultItem): String = when {
            item.isCard -> "card"
            item.isIdentity -> "identity"
            item.isNote -> "note"
            else -> "login"
        }
        fun normExpMonth(raw: String?): String =
            raw.orEmpty().filter { it.isDigit() }.trimStart('0').ifEmpty {
                if (raw.orEmpty().any { it.isDigit() }) "0" else ""
            }
        fun normExpYear(raw: String?): String =
            raw.orEmpty().filter { it.isDigit() }.takeLast(2)

        for (imp in imported) {
            val impType = normType(imp)
            val impName = imp.name.trim().lowercase()
            val impUser = imp.username.trim().lowercase()
            val impSecret = imp.totp?.secret.orEmpty()

            // Skip exact duplicate (type-aware)
            val exactDup = current.any { ex ->
                if (!ex.isActive || normType(ex) != impType) return@any false
                when (impType) {
                    "card" -> {
                        CardUtils.cleanNumber(ex.card?.number) == CardUtils.cleanNumber(imp.card?.number) &&
                            normExpMonth(ex.card?.expMonth) == normExpMonth(imp.card?.expMonth) &&
                            normExpYear(ex.card?.expYear) == normExpYear(imp.card?.expYear)
                    }
                    "identity" -> {
                        ex.name.trim().lowercase() == impName &&
                            ex.identity?.fullName.orEmpty().trim().equals(imp.identity?.fullName.orEmpty().trim(), ignoreCase = true) &&
                            ex.identity?.email.orEmpty().trim().equals(imp.identity?.email.orEmpty().trim(), ignoreCase = true) &&
                            ex.identity?.idNumber.orEmpty().trim() == imp.identity?.idNumber.orEmpty().trim()
                    }
                    "note" -> {
                        ex.name.trim().lowercase() == impName && ex.notes == imp.notes
                    }
                    else -> {
                        ex.name.trim().lowercase() == impName &&
                            ex.username.trim().lowercase() == impUser &&
                            (imp.password.isEmpty() || ex.password == imp.password) &&
                            (impSecret.isEmpty() || ex.totp?.secret == impSecret)
                    }
                }
            }
            if (exactDup) continue

            // If importing pure 2FA (no password), try attaching to existing login with same name/user without 2FA
            if (impType == "login" && imp.totp != null && imp.password.isEmpty()) {
                val matchIdx = current.indexOfFirst { ex ->
                    if (!ex.isActive || ex.isNote || ex.isCard || ex.isIdentity || ex.totp != null) return@indexOfFirst false
                    val exName = ex.name.trim().lowercase()
                    val nameMatches = exName == impName ||
                        (impName.length >= 3 && exName.length >= 3 && (exName.contains(impName) || impName.contains(exName)))
                    nameMatches && (impUser.isEmpty() || ex.username.trim().lowercase() == impUser)
                }
                if (matchIdx >= 0) {
                    current[matchIdx] = current[matchIdx].copy(totp = imp.totp, updatedAt = now)
                    updated++
                    continue
                }
            }

            current.add(imp.copy(updatedAt = now))
            added++
        }

        return vault.copy(items = current) to (added to updated)
    }
}
