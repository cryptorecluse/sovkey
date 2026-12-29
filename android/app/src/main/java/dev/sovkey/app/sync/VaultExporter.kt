package dev.sovkey.app.sync

import dev.sovkey.app.model.DomainMatcher
import dev.sovkey.app.model.VaultData
import dev.sovkey.app.model.VaultItem
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

object VaultExporter {

    private fun csvCell(raw: String): String {
        val needsQuotes = raw.contains(',') || raw.contains('"') || raw.contains('\n') || raw.contains('\r')
        if (!needsQuotes) return raw
        return "\"${raw.replace("\"", "\"\"")}\""
    }

    fun buildOtpAuthUri(item: VaultItem): String? {
        val t = item.totp ?: return null
        val secret = t.secret.trim().uppercase()
        if (secret.isEmpty()) return null
        val issuer = item.name.trim().ifBlank { DomainMatcher.extractHost(item.url).ifBlank { "SovKey" } }
        val account = item.username.trim().ifBlank { issuer }
        val encIssuer = URLEncoder.encode(issuer, "UTF-8").replace("+", "%20")
        val encAccount = URLEncoder.encode(account, "UTF-8").replace("+", "%20")
        val alg = t.algorithm.uppercase().replace("-", "").ifBlank { "SHA1" }
        return if (t.isHotp) {
            "otpauth://hotp/$encIssuer:$encAccount?secret=$secret&issuer=$encIssuer&algorithm=$alg&digits=${t.digits}&counter=${t.counter}"
        } else {
            "otpauth://totp/$encIssuer:$encAccount?secret=$secret&issuer=$encIssuer&algorithm=$alg&digits=${t.digits}&period=${t.period}"
        }
    }

    fun exportCsv(vault: VaultData): String {
        val sb = StringBuilder()
        sb.append("name,url,username,password,totp,tags,notes\r\n")
        for (item in vault.items) {
            if (!item.isActive) continue
            val totpUri = if (item.isNote || item.isCard || item.isIdentity) "" else buildOtpAuthUri(item).orEmpty()
            val tagsStr = item.tags.joinToString(", ")
            val row = listOf(
                item.name,
                if (item.isNote || item.isCard || item.isIdentity) "" else item.url.replace("\n", " "),
                if (item.isNote || item.isCard || item.isIdentity) "" else item.username,
                if (item.isNote || item.isCard || item.isIdentity) "" else item.password,
                totpUri,
                tagsStr,
                item.notes
            ).joinToString(",") { csvCell(it) }
            sb.append(row).append("\r\n")
        }
        return sb.toString()
    }

    fun exportJson(vault: VaultData): String {
        val activeArr = JSONArray()
        for (item in vault.items) {
            if (!item.isActive) continue
            activeArr.put(item.toJson())
        }
        val root = JSONObject().apply {
            put("format", "sovkey-plain-json")
            put("version", 2)
            put("exportedAt", System.currentTimeMillis())
            put("items", activeArr)
        }
        return root.toString(2)
    }
}
