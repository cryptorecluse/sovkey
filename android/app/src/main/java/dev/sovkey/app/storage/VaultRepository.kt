package dev.sovkey.app.storage

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import dev.sovkey.app.crypto.EncryptedBundle
import dev.sovkey.app.crypto.KdfParams
import dev.sovkey.app.crypto.VaultCrypto
import dev.sovkey.app.model.AppSettings
import dev.sovkey.app.model.VaultData
import dev.sovkey.app.ui.FaviconCache
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.crypto.SecretKey

/**
 * RAM-only unlocked session shared between MainActivity and VaultKeyAutofillService.
 * Automatically purged on lock or timeout.
 */
object VaultSessionHolder {
    @Volatile var aesKey: SecretKey? = null
    @Volatile var salt: ByteArray? = null
    @Volatile var kdfParams: KdfParams = VaultCrypto.ARGON2ID_DEFAULTS
    @Volatile var vault: VaultData? = null
    @Volatile var expiresAt: Long = 0L

    fun isUnlocked(): Boolean {
        val key = aesKey
        val v = vault
        if (key == null || v == null) return false
        if (expiresAt > 0L && System.currentTimeMillis() > expiresAt) {
            lock()
            return false
        }
        return true
    }

    fun setUnlocked(key: SecretKey, saltBytes: ByteArray, data: VaultData, autoLockMinutes: Int, kdf: KdfParams = VaultCrypto.ARGON2ID_DEFAULTS) {
        aesKey = key
        salt = saltBytes.copyOf()
        kdfParams = kdf
        vault = data
        touch(autoLockMinutes)
    }

    fun touch(autoLockMinutes: Int) {
        expiresAt = if (autoLockMinutes > 0) {
            System.currentTimeMillis() + autoLockMinutes * 60_000L
        } else 0L
    }

    @Volatile var lastLoginTarget: String = ""
    @Volatile var lastLoginAt: Long = 0L

    fun noteLoginFill(packageName: String?, webDomain: String?) {
        val key = (webDomain?.takeIf { it.isNotBlank() } ?: packageName.orEmpty()).lowercase()
        if (key.isNotEmpty()) {
            lastLoginTarget = key
            lastLoginAt = System.currentTimeMillis()
        }
    }

    fun wasRecentLoginFill(packageName: String?, webDomain: String?, windowMs: Long = 180_000L): Boolean {
        val key = (webDomain?.takeIf { it.isNotBlank() } ?: packageName.orEmpty()).lowercase()
        if (key.isEmpty() || lastLoginTarget != key) return false
        return System.currentTimeMillis() - lastLoginAt in 0..windowMs
    }

    private val genHistoryLock = Any()
    private val genHistoryList = ArrayDeque<Pair<String, Long>>()

    fun addGeneratedPassword(password: String) {
        if (password.isBlank()) return
        synchronized(genHistoryLock) {
            genHistoryList.removeAll { it.first == password }
            genHistoryList.addFirst(password to System.currentTimeMillis())
            while (genHistoryList.size > 10) {
                genHistoryList.removeLast()
            }
        }
    }

    fun getGeneratedHistory(): List<Pair<String, Long>> =
        synchronized(genHistoryLock) { genHistoryList.toList() }

    fun clearGeneratedHistory() {
        synchronized(genHistoryLock) { genHistoryList.clear() }
    }

    fun lock() {
        aesKey = null
        salt?.fill(0)
        salt = null
        vault = null
        expiresAt = 0L
        lastLoginTarget = ""
        lastLoginAt = 0L
        clearGeneratedHistory()
    }
}

class VaultRepository(private val context: Context) {
    companion object {
        private val fileLock = Any()
    }

    private val prefs = context.getSharedPreferences("vk_android_prefs", Context.MODE_PRIVATE)
    private val vaultFile: File get() = File(context.filesDir, "sovkey-vault.skdb")
    private val backupVaultFile: File get() = File(context.filesDir, "sovkey-vault.skdb.bak")
    private val legacyVaultFile: File get() = File(context.filesDir, "vaultkey-vault.vkdb")

    fun hasVault(): Boolean = synchronized(fileLock) {
        (vaultFile.exists() && vaultFile.length() > 10) ||
            (backupVaultFile.exists() && backupVaultFile.length() > 10) ||
            (legacyVaultFile.exists() && legacyVaultFile.length() > 10)
    }

    private fun tryReadBundle(file: File): EncryptedBundle? {
        if (!file.exists() || file.length() <= 10) return null
        return try {
            EncryptedBundle.fromJson(JSONObject(file.readText(Charsets.UTF_8)))
        } catch (_: Exception) {
            null
        }
    }

    fun readEncryptedBundle(): EncryptedBundle? = synchronized(fileLock) {
        tryReadBundle(vaultFile)
            ?: tryReadBundle(backupVaultFile)
            ?: tryReadBundle(legacyVaultFile)
    }

    private fun writeFileAtomically(target: File, tmpName: String, payload: ByteArray): Boolean {
        val tmp = File(context.filesDir, tmpName)
        FileOutputStream(tmp).use { fos ->
            fos.write(payload)
            fos.flush()
            try { fos.fd.sync() } catch (_: Exception) {}
        }
        if (!tmp.renameTo(target)) {
            tmp.delete()
            return false
        }
        return true
    }

    fun writeEncryptedBundle(bundle: EncryptedBundle) = synchronized(fileLock) {
        val payload = bundle.toJson().toString(2).toByteArray(Charsets.UTF_8)
        if (!writeFileAtomically(vaultFile, "sovkey-vault.skdb.tmp", payload)) {
            throw IOException("Failed to atomically replace sovkey-vault.skdb")
        }
        // Keep a rolling backup copy of the last known-good encrypted vault
        try {
            writeFileAtomically(backupVaultFile, "sovkey-vault.skdb.bak.tmp", payload)
        } catch (_: Exception) {}
    }

    fun saveVault(vault: VaultData, key: SecretKey, salt: ByteArray, kdfParams: KdfParams = VaultSessionHolder.kdfParams): EncryptedBundle = synchronized(fileLock) {
        val cleaned = purgeExpiredTrash(vault)
        val bundle = VaultCrypto.encryptJson(cleaned.toJson(), key, salt, kdfParams)
        writeEncryptedBundle(bundle)
        VaultSessionHolder.vault = cleaned
        bundle
    }

    fun purgeExpiredTrash(vault: VaultData): VaultData {
        val cutoff = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
        val kept = vault.items.filter { it.deletedAt == null || it.deletedAt > cutoff }
        return if (kept.size != vault.items.size) vault.copy(items = kept) else vault
    }

    fun deleteVault() = synchronized(fileLock) {
        VaultSessionHolder.lock()
        if (vaultFile.exists()) vaultFile.delete()
        if (backupVaultFile.exists()) backupVaultFile.delete()
        if (legacyVaultFile.exists()) legacyVaultFile.delete()
        File(context.filesDir, "sovkey-vault.skdb.tmp").delete()
        File(context.filesDir, "sovkey-vault.skdb.bak.tmp").delete()
        FaviconCache.clear(context)
        prefs.edit().remove("bio_iv").remove("bio_data").remove("bio_salt").apply()
    }

    fun loadSettings(): AppSettings = AppSettings(
        theme = prefs.getString("theme", "auto") ?: "auto",
        language = prefs.getString("language", "auto") ?: "auto",
        autoLockMinutes = prefs.getInt("autoLockMinutes", 15),
        clipboardClearSeconds = prefs.getInt("clipboardClearSeconds", 30),
        autoCopyTotpOnFill = prefs.getBoolean("autoCopyTotpOnFill", true),
        showFavicons = prefs.getBoolean("showFavicons", false),
        lockOnScreenOff = prefs.getBoolean("lockOnScreenOff", false),
        requireBioOnPasskey = prefs.getBoolean("requireBioOnPasskey", false),
        hideTotpCodes = prefs.getBoolean("hideTotpCodes", false),
        allowScreenshots = prefs.getBoolean("allowScreenshots", false),
        sortOrder = prefs.getString("sortOrder", "recent") ?: "recent",
        compactCards = prefs.getBoolean("compactCards", false),
        showFavoritesStrip = prefs.getBoolean("showFavoritesStrip", true),
        lastBackupAt = prefs.getLong("lastBackupAt", 0L),
        autoBackupTreeUri = prefs.getString("autoBackupTreeUri", "") ?: "",
        lastSyncAt = prefs.getLong("lastSyncAt", 0L),
        lastSyncAdded = prefs.getInt("lastSyncAdded", 0),
        lastSyncUpdated = prefs.getInt("lastSyncUpdated", 0)
    )

    fun saveSettings(s: AppSettings) {
        prefs.edit()
            .putString("theme", s.theme)
            .putString("language", s.language)
            .putInt("autoLockMinutes", s.autoLockMinutes)
            .putInt("clipboardClearSeconds", s.clipboardClearSeconds)
            .putBoolean("autoCopyTotpOnFill", s.autoCopyTotpOnFill)
            .putBoolean("showFavicons", s.showFavicons)
            .putBoolean("lockOnScreenOff", s.lockOnScreenOff)
            .putBoolean("requireBioOnPasskey", s.requireBioOnPasskey)
            .putBoolean("hideTotpCodes", s.hideTotpCodes)
            .putBoolean("allowScreenshots", s.allowScreenshots)
            .putString("sortOrder", s.sortOrder)
            .putBoolean("compactCards", s.compactCards)
            .putBoolean("showFavoritesStrip", s.showFavoritesStrip)
            .putLong("lastBackupAt", s.lastBackupAt)
            .putString("autoBackupTreeUri", s.autoBackupTreeUri)
            .putLong("lastSyncAt", s.lastSyncAt)
            .putInt("lastSyncAdded", s.lastSyncAdded)
            .putInt("lastSyncUpdated", s.lastSyncUpdated)
            .apply()
    }
}

object ClipboardHelper {
    private val handler = Handler(Looper.getMainLooper())
    private var clearRunnable: Runnable? = null

    fun copy(context: Context, label: String, text: String, sensitive: Boolean, clearAfterSeconds: Int) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText(label, text)
        if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        cm.setPrimaryClip(clip)

        clearRunnable?.let { handler.removeCallbacks(it) }
        if (sensitive && clearAfterSeconds > 0) {
            val r = Runnable {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        cm.clearPrimaryClip()
                    } else {
                        cm.setPrimaryClip(ClipData.newPlainText("", ""))
                    }
                } catch (_: Exception) {}
            }
            clearRunnable = r
            handler.postDelayed(r, clearAfterSeconds * 1000L)
        }
    }
}
