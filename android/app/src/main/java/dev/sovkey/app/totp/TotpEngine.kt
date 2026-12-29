package dev.sovkey.app.totp

import dev.sovkey.app.model.TotpConfig
import java.net.URI
import java.net.URLDecoder
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

data class TotpResult(
    val code: String,
    val formatted: String,
    val remaining: Int,
    val period: Int,
    val isHotp: Boolean = false,
    val counter: Long = 0L
)

data class ParsedOtpUri(
    val config: TotpConfig,
    val issuer: String,
    val account: String
)

object TotpEngine {
    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun normalizeAlgorithm(alg: String?): String {
        val clean = (alg ?: "SHA-1").uppercase().replace(Regex("[^A-Z0-9]"), "")
        return when (clean) {
            "SHA256" -> "SHA-256"
            "SHA512" -> "SHA-512"
            else -> "SHA-1"
        }
    }

    fun cleanSecret(secret: String?): String =
        (secret ?: "").replace(Regex("[\\s-]"), "").uppercase().trimEnd('=')

    fun base32ToBytes(base32: String): ByteArray {
        val cleaned = cleanSecret(base32)
        require(cleaned.isNotEmpty() && cleaned.all { it in BASE32_ALPHABET }) {
            "Invalid Base32 2FA secret"
        }
        var bits = 0
        var value = 0
        val out = ArrayList<Byte>(cleaned.length * 5 / 8)
        for (ch in cleaned) {
            val idx = BASE32_ALPHABET.indexOf(ch)
            value = (value shl 5) or idx
            bits += 5
            if (bits >= 8) {
                out.add(((value ushr (bits - 8)) and 0xff).toByte())
                bits -= 8
            }
        }
        return out.toByteArray()
    }

    fun parseOtpInput(raw: String?): ParsedOtpUri? {
        val text = (raw ?: "").trim()
        if (text.isEmpty()) return null

        if (text.startsWith("otpauth://", ignoreCase = true)) {
            return try {
                val uri = URI(text)
                val hostType = (uri.host ?: "").lowercase()
                if (hostType != "totp" && hostType != "hotp") return null
                val params = parseQuery(uri.rawQuery ?: "")
                val secret = cleanSecret(params["secret"])
                if (secret.length < 8 || !secret.all { it in BASE32_ALPHABET }) return null

                val rawPath = (uri.rawPath ?: "").trimStart('/')
                val label = try {
                    URLDecoder.decode(rawPath, "UTF-8")
                } catch (_: Exception) {
                    rawPath
                }

                var issuer = params["issuer"] ?: ""
                var account = label
                if (label.contains(":")) {
                    val parts = label.split(":", limit = 2)
                    if (issuer.isEmpty()) issuer = parts[0].trim()
                    account = parts[1].trim()
                }

                val digits = (params["digits"]?.toIntOrNull() ?: 6).coerceIn(6, 8)
                val period = (params["period"]?.toIntOrNull() ?: 30).coerceAtLeast(10)
                val counter = (params["counter"]?.toLongOrNull() ?: 0L).coerceAtLeast(0L)
                val algorithm = normalizeAlgorithm(params["algorithm"])
                ParsedOtpUri(
                    TotpConfig(
                        secret = secret,
                        digits = digits,
                        period = period,
                        algorithm = algorithm,
                        type = hostType,
                        counter = if (hostType == "hotp") counter else 0L
                    ),
                    issuer,
                    account
                )
            } catch (_: Exception) {
                null
            }
        }

        val secret = cleanSecret(text)
        if (secret.length < 8 || !secret.all { it in BASE32_ALPHABET }) return null
        return ParsedOtpUri(TotpConfig(secret = secret, digits = 6, period = 30, algorithm = "SHA-1", type = "totp", counter = 0L), "", "")
    }

    private fun parseQuery(rawQuery: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        if (rawQuery.isEmpty()) return map
        for (pair in rawQuery.split("&")) {
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = URLDecoder.decode(pair.substring(0, eq), "UTF-8").lowercase()
                val v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
                map[k] = v
            }
        }
        return map
    }

    private fun computeHmacOtp(secret: String, counter: Long, digits: Int, algorithm: String): Pair<String, String> {
        val algName = when (normalizeAlgorithm(algorithm)) {
            "SHA-256" -> "HmacSHA256"
            "SHA-512" -> "HmacSHA512"
            else -> "HmacSHA1"
        }
        val msg = ByteBuffer.allocate(8).putLong(counter.coerceAtLeast(0L)).array()
        val keyBytes = base32ToBytes(secret)
        val mac = Mac.getInstance(algName)
        mac.init(SecretKeySpec(keyBytes, algName))
        val hash = mac.doFinal(msg)

        val offset = hash[hash.lastIndex].toInt() and 0x0f
        val binary =
            ((hash[offset].toInt() and 0x7f) shl 24) or
                ((hash[offset + 1].toInt() and 0xff) shl 16) or
                ((hash[offset + 2].toInt() and 0xff) shl 8) or
                (hash[offset + 3].toInt() and 0xff)

        val mod = 10.0.pow(digits).toInt()
        val code = (binary % mod).toString().padStart(digits, '0')
        val formatted = if (digits == 6) "${code.substring(0, 3)} ${code.substring(3)}" else code
        return code to formatted
    }

    fun generate(config: TotpConfig, nowMs: Long = System.currentTimeMillis()): TotpResult {
        val digits = config.digits.coerceIn(6, 8)
        if (config.isHotp) {
            val cnt = config.counter.coerceAtLeast(0L)
            val (code, formatted) = computeHmacOtp(config.secret, cnt, digits, config.algorithm)
            return TotpResult(code = code, formatted = formatted, remaining = 0, period = 0, isHotp = true, counter = cnt)
        }
        val period = config.period.coerceAtLeast(10)
        val epochSec = nowMs / 1000L
        val counter = epochSec / period
        val remaining = (period - (epochSec % period)).toInt()
        val (code, formatted) = computeHmacOtp(config.secret, counter, digits, config.algorithm)
        return TotpResult(code = code, formatted = formatted, remaining = remaining, period = period, isHotp = false, counter = counter)
    }
}
