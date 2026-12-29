package dev.sovkey.app.sync

import dev.sovkey.app.model.AliasConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed class AliasOutcome {
    data class Success(val email: String) : AliasOutcome()
    data class Error(val message: String) : AliasOutcome()
}

object AliasHelper {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    fun generateAlias(cfg: AliasConfig, siteHint: String): AliasOutcome {
        if (cfg.provider == "off" || cfg.apiKey.isBlank()) {
            return AliasOutcome.Error("Alias provider not configured")
        }
        val cleanHint = siteHint.trim().ifBlank { "SovKey" }
        return try {
            when (cfg.provider.lowercase()) {
                "simplelogin" -> {
                    val body = JSONObject().put("note", "SovKey: $cleanHint").toString().toRequestBody(JSON_MEDIA)
                    val req = Request.Builder()
                        .url("https://app.simplelogin.io/api/alias/random/new")
                        .header("Authentication", cfg.apiKey.trim())
                        .post(body)
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        val text = resp.body?.string().orEmpty()
                        val data = try { JSONObject(text) } catch (_: Exception) { JSONObject() }
                        val email = data.optString("alias").trim()
                        if (resp.isSuccessful && email.isNotEmpty()) {
                            AliasOutcome.Success(email)
                        } else {
                            AliasOutcome.Error(data.optString("error").ifBlank { "HTTP ${resp.code}" })
                        }
                    }
                }
                "addy" -> {
                    val body = JSONObject().put("description", "SovKey: $cleanHint").toString().toRequestBody(JSON_MEDIA)
                    val req = Request.Builder()
                        .url("https://app.addy.io/api/v1/aliases")
                        .header("Authorization", "Bearer ${cfg.apiKey.trim()}")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .post(body)
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        val text = resp.body?.string().orEmpty()
                        val data = try { JSONObject(text) } catch (_: Exception) { JSONObject() }
                        val email = data.optJSONObject("data")?.optString("email").orEmpty().trim()
                        if (resp.isSuccessful && email.isNotEmpty()) {
                            AliasOutcome.Success(email)
                        } else {
                            AliasOutcome.Error(data.optString("message").ifBlank { "HTTP ${resp.code}" })
                        }
                    }
                }
                else -> AliasOutcome.Error("Unsupported alias provider")
            }
        } catch (e: Exception) {
            AliasOutcome.Error(e.message ?: "Network error")
        }
    }
}
