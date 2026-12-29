package dev.sovkey.app.crypto

import dev.sovkey.app.BuildConfig

import dev.sovkey.app.model.VaultItem
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed class HibpOutcome {
    data class Success(val breachedItemIds: Set<String>, val checkedCount: Int) : HibpOutcome()
    data class Error(val message: String) : HibpOutcome()
}

object HibpChecker {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun sha1HexUpper(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append("%02X".format(b))
        }
        return sb.toString()
    }

    /**
     * Checks all active login passwords via HIBP k-Anonymity API:
     * Only the first 5 hex characters of the SHA-1 hash are sent (with Add-Padding: true).
     * Plaintext passwords and full hashes NEVER leave the device.
     */
    fun checkVault(items: List<VaultItem>): HibpOutcome {
        val logins = items.filter { it.isActive && !it.isNote && it.password.isNotBlank() }
        if (logins.isEmpty()) {
            return HibpOutcome.Success(emptySet(), 0)
        }

        // Group by 5-char SHA-1 prefix to minimize HTTP requests
        val prefixMap = LinkedHashMap<String, MutableList<Pair<String, String>>>()
        for (item in logins) {
            val hash = sha1HexUpper(item.password)
            val prefix = hash.substring(0, 5)
            val suffix = hash.substring(5)
            prefixMap.getOrPut(prefix) { mutableListOf() }.add(item.id to suffix)
        }

        val breached = HashSet<String>()
        try {
            for ((prefix, entries) in prefixMap) {
                val req = Request.Builder()
                    .url("https://api.pwnedpasswords.com/range/$prefix")
                    .header("Add-Padding", "true")
                    .header("User-Agent", "SovKey-Android/${BuildConfig.VERSION_NAME}")
                    .get()
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return HibpOutcome.Error("HIBP HTTP ${resp.code}")
                    }
                    val body = resp.body?.string().orEmpty()
                    val foundSuffixes = HashSet<String>()
                    for (line in body.lineSequence()) {
                        val colon = line.indexOf(':')
                        if (colon > 0) {
                            val suf = line.substring(0, colon).trim().uppercase()
                            val cnt = line.substring(colon + 1).trim().toIntOrNull() ?: 0
                            if (cnt > 0 && suf.isNotEmpty()) {
                                foundSuffixes.add(suf)
                            }
                        }
                    }
                    for ((itemId, suffix) in entries) {
                        if (foundSuffixes.contains(suffix)) {
                            breached.add(itemId)
                        }
                    }
                }
            }
            return HibpOutcome.Success(breached, logins.size)
        } catch (e: Exception) {
            return HibpOutcome.Error(e.message ?: "Network error")
        }
    }
}
