package dev.sovkey.app.ui

import dev.sovkey.app.BuildConfig

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object FaviconCache {
    private val memCache = LruCache<String, ImageBitmap>(256)
    private val failedHosts = ConcurrentHashMap.newKeySet<String>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    fun normalizeHost(rawHost: String): String =
        rawHost.trim().lowercase().removePrefix("www.")

    private fun safeFileName(host: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(host.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2 + 4)
        for (b in digest) {
            sb.append(String.format(Locale.US, "%02x", b.toInt() and 0xff))
        }
        sb.append(".img")
        return sb.toString()
    }

    fun clearMemory() {
        memCache.evictAll()
        failedHosts.clear()
    }

    fun clear(context: Context) {
        clearMemory()
        try {
            val dir = File(context.cacheDir, "favicons")
            if (dir.exists()) {
                dir.deleteRecursively()
            }
        } catch (_: Exception) {}
    }

    fun getMemory(cleanHost: String): ImageBitmap? =
        if (cleanHost.isEmpty()) null else memCache.get(cleanHost)

    suspend fun load(context: Context, rawHost: String): ImageBitmap? {
        val host = normalizeHost(rawHost)
        if (host.isEmpty() || !host.contains('.')) return null

        memCache.get(host)?.let { return it }
        if (failedHosts.contains(host)) return null

        return withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "favicons")
            if (!dir.exists()) dir.mkdirs()
            val diskFile = File(dir, safeFileName(host))

            // 1. Check disk cache first (instant & works 100% offline!)
            if (diskFile.exists() && diskFile.length() > 32) {
                val bmp = BitmapFactory.decodeFile(diskFile.absolutePath)
                if (bmp != null) {
                    val img = bmp.asImageBitmap()
                    memCache.put(host, img)
                    return@withContext img
                }
            }

            // 2. Fetch privacy-respecting favicon from DuckDuckGo (no referrer, no cookies)
            try {
                val req = Request.Builder()
                    .url("https://icons.duckduckgo.com/ip3/$host.ico")
                    .header("User-Agent", "SovKey/${BuildConfig.VERSION_NAME}")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        failedHosts.add(host)
                        return@withContext null
                    }
                    val bytes = resp.body?.bytes()
                    if (bytes == null || bytes.size < 32) {
                        failedHosts.add(host)
                        return@withContext null
                    }
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (bmp == null) {
                        failedHosts.add(host)
                        return@withContext null
                    }
                    try { diskFile.writeBytes(bytes) } catch (_: Exception) {}
                    val img = bmp.asImageBitmap()
                    memCache.put(host, img)
                    return@withContext img
                }
            } catch (_: Exception) {
                return@withContext null
            }
        }
    }
}

@Composable
fun SiteAvatar(
    name: String,
    host: String,
    isNote: Boolean,
    showFavicon: Boolean,
    size: Dp = 42.dp,
    isCard: Boolean = false,
    isIdentity: Boolean = false
) {
    val shape = remember(size) { RoundedCornerShape(if (size >= 48.dp) 14.dp else 11.dp) }

    if (isIdentity) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(Color(0xFF0EA5E9).copy(alpha = 0.16f))
                .border(1.dp, Color(0xFF0EA5E9).copy(alpha = 0.35f), shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Person,
                contentDescription = null,
                tint = Color(0xFF38BDF8),
                modifier = Modifier.size(size * 0.52f)
            )
        }
        return
    }

    if (isCard) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(Color(0xFF10B981).copy(alpha = 0.16f))
                .border(1.dp, Color(0xFF10B981).copy(alpha = 0.35f), shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.CreditCard,
                contentDescription = null,
                tint = Color(0xFF34D399),
                modifier = Modifier.size(size * 0.52f)
            )
        }
        return
    }

    if (isNote) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(Color(0xFF7C3AED).copy(alpha = 0.16f))
                .border(1.dp, Color(0xFF7C3AED).copy(alpha = 0.35f), shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Description,
                contentDescription = null,
                tint = Color(0xFFC084FC),
                modifier = Modifier.size(size * 0.5f)
            )
        }
        return
    }

    val cleanHost = remember(host) { FaviconCache.normalizeHost(host) }
    val cachedImg = if (showFavicon && cleanHost.isNotEmpty()) FaviconCache.getMemory(cleanHost) else null
    var loadedImg by remember(cleanHost, showFavicon) { mutableStateOf(cachedImg) }

    if (showFavicon && cleanHost.isNotEmpty() && loadedImg == null) {
        val context = LocalContext.current
        LaunchedEffect(cleanHost) {
            val fetched = FaviconCache.load(context, cleanHost)
            if (fetched != null) loadedImg = fetched
        }
    }

    val img = loadedImg
    if (img != null) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(Color.White)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), shape)
                .padding(size * 0.16f),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = img,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    } else {
        val avColor = remember(cleanHost, name) { avatarColorFor(cleanHost.ifEmpty { name }) }
        val letter = remember(name) { name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?" }
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(avColor.copy(alpha = 0.18f))
                .border(1.dp, avColor.copy(alpha = 0.42f), shape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = letter,
                color = avColor,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.42f).sp
            )
        }
    }
}
