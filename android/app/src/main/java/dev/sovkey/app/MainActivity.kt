package dev.sovkey.app

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.sovkey.app.autofill.VaultKeyTileService
import dev.sovkey.app.biometric.BiometricVaultHelper
import dev.sovkey.app.passkey.PasskeyEngine
import dev.sovkey.app.crypto.EncryptedBundle
import dev.sovkey.app.crypto.KdfParams
import dev.sovkey.app.crypto.HibpChecker
import dev.sovkey.app.crypto.HibpOutcome
import dev.sovkey.app.crypto.VaultCrypto
import dev.sovkey.app.model.VaultData
import dev.sovkey.app.model.PasswordHistoryEntry
import android.provider.OpenableColumns
import dev.sovkey.app.model.AttachmentUtils
import dev.sovkey.app.model.VaultAttachment
import dev.sovkey.app.model.VaultItem
import dev.sovkey.app.model.WebdavConfig
import dev.sovkey.app.storage.ClipboardHelper
import dev.sovkey.app.storage.LocalBackupHelper
import dev.sovkey.app.storage.VaultRepository
import dev.sovkey.app.storage.VaultSessionHolder
import dev.sovkey.app.sync.DecryptOutcome
import dev.sovkey.app.sync.SetupGistOutcome
import dev.sovkey.app.sync.SyncOutcome
import dev.sovkey.app.sync.TransferPackage
import dev.sovkey.app.sync.AliasHelper
import dev.sovkey.app.sync.AliasOutcome
import dev.sovkey.app.sync.VaultExporter
import dev.sovkey.app.sync.VaultImporter
import dev.sovkey.app.sync.VaultSync
import dev.sovkey.app.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Screen {
    SETUP, UNLOCK, LIST, DETAIL, EDITOR, GENERATOR, SMART_QR, SETTINGS, HEALTH, IMPORT, P2P_SEND, P2P_RECV, TRASH
}

private const val MAX_VAULT_IMPORT_BYTES = 32L * 1024L * 1024L

private fun readStreamBounded(input: java.io.InputStream, maxBytes: Long): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    var total = 0L
    while (true) {
        val n = input.read(buf)
        if (n <= 0) break
        total += n
        if (total > maxBytes) {
            throw IllegalArgumentException("File exceeds maximum allowed size (${(maxBytes / (1024L * 1024L)).coerceAtLeast(1L)} MB)")
        }
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

class MainActivity : FragmentActivity() {

    private val pendingShortcutState = mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra("vk_shortcut")?.takeIf { it.isNotBlank() }?.let {
            pendingShortcutState.value = it
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        )
        AppStrings.init(applicationContext)
        val repo = VaultRepository(this)
        // Security: block screenshots by default; user can optionally enable them in Settings -> Security
        if (!repo.loadSettings().allowScreenshots) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }
        intent?.getStringExtra("vk_shortcut")?.takeIf { it.isNotBlank() }?.let {
            pendingShortcutState.value = it
        }

        setContent {
            var settings by remember { mutableStateOf(repo.loadSettings()) }
            val s = remember(settings.language) { AppStrings.resolve(settings.language) }

            var screen by remember {
                mutableStateOf(
                    when {
                        VaultSessionHolder.isUnlocked() -> Screen.LIST
                        repo.hasVault() -> Screen.UNLOCK
                        else -> Screen.SETUP
                    }
                )
            }

            var vault by remember { mutableStateOf(VaultSessionHolder.vault ?: VaultData()) }
            var selectedId by remember { mutableStateOf<String?>(null) }
            var editingItem by remember { mutableStateOf<VaultItem?>(null) }
            var editorPrefillPass by remember { mutableStateOf("") }
            var busy by remember { mutableStateOf(false) }
            var unlockErr by remember { mutableStateOf("") }
            var failedAttempts by remember { mutableIntStateOf(0) }
            var blockedUntil by remember { mutableLongStateOf(0L) }
            var cooldownSec by remember { mutableIntStateOf(0) }

            var bioAvailable by remember { mutableStateOf(BiometricVaultHelper.isAvailable(this@MainActivity)) }
            var bioEnabled by remember { mutableStateOf(BiometricVaultHelper.isEnabled(this@MainActivity)) }
            var currentKdf by remember { mutableStateOf(VaultSessionHolder.kdfParams) }

            var syncing by remember { mutableStateOf(false) }
            var pendingAutoSync by remember { mutableStateOf(false) }
            var syncStatusText by remember { mutableStateOf("") }
            var needSyncRemotePass by remember { mutableStateOf(false) }
            var showSyncPassDialog by remember { mutableStateOf(false) }
            var syncDialogPass by remember { mutableStateOf("") }
            var showSyncDialogPass by remember { mutableStateOf(false) }
            var syncDialogCfg by remember { mutableStateOf<WebdavConfig?>(null) }
            var p2pPkg by remember { mutableStateOf<TransferPackage?>(null) }
            var p2pBusy by remember { mutableStateOf(false) }
            var p2pStatus by remember { mutableStateOf("") }
            var hibpChecking by remember { mutableStateOf(false) }
            var hibpStatus by remember { mutableStateOf("") }
            var healthBackScreen by remember { mutableStateOf(Screen.SETTINGS) }
            var pendingP2pChunk by remember { mutableStateOf("") }
            var qr2faDialogItem by remember { mutableStateOf<VaultItem?>(null) }
            var qr2faAuthItem by remember { mutableStateOf<VaultItem?>(null) }
            var qr2faAuthPass by remember { mutableStateOf("") }
            var qr2faAuthErr by remember { mutableStateOf("") }
            var qr2faAuthBusy by remember { mutableStateOf(false) }

            val needsBackupReminder = remember(vault.items, settings.lastBackupAt, settings.lastSyncAt) {
                val activeCount = vault.items.count { it.isActive }
                if (activeCount < 3) false
                else {
                    val lastSafe = maxOf(settings.lastBackupAt, settings.lastSyncAt)
                    lastSafe == 0L || (System.currentTimeMillis() - lastSafe > 30L * 24 * 60 * 60 * 1000)
                }
            }

            LaunchedEffect(settings.allowScreenshots) {
                if (settings.allowScreenshots) {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            val healthIssueCount = remember(vault.items) {
                val logins = vault.items.filter { it.isActive && !it.isNote && !it.isCard && !it.isIdentity && it.password.isNotBlank() }
                val pwCounts = logins.groupingBy { it.password }.eachCount()
                logins.count { item ->
                    item.hibpBreached ||
                        (pwCounts[item.password] ?: 0) >= 2 ||
                        VaultCrypto.evaluateStrength(item.password).isWeak
                }
            }
            var importStatus by remember { mutableStateOf("") }
            var listInitialFilter by remember { mutableStateOf("all") }
            var listAutoFocusSearch by remember { mutableStateOf(false) }
            val activeShortcut by pendingShortcutState

            // Optional password dialog when Smart-Merging a file with a different salt
            var pendingFileBundle by remember { mutableStateOf<EncryptedBundle?>(null) }
            var pendingFilePass by remember { mutableStateOf("") }

            val snackbar = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()

            fun toast(msg: String) {
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(msg)
                }
            }

            var resumeSyncTick by remember { mutableIntStateOf(0) }

            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                if (screen != Screen.SETUP && screen != Screen.UNLOCK) {
                    if (!VaultSessionHolder.isUnlocked()) {
                        vault = VaultData()
                        screen = Screen.UNLOCK
                    } else {
                        VaultSessionHolder.vault?.let { latest ->
                            if (latest != vault) vault = latest
                        }
                        resumeSyncTick++
                    }
                }
            }

            LaunchedEffect(activeShortcut, screen) {
                val sc = activeShortcut
                if (sc != null && screen != Screen.SETUP && screen != Screen.UNLOCK) {
                    when (sc) {
                        "qr" -> screen = Screen.SMART_QR
                        "generator" -> screen = Screen.GENERATOR
                        "totp" -> {
                            listInitialFilter = "totp"
                            listAutoFocusSearch = false
                            screen = Screen.LIST
                        }
                        "search" -> {
                            listInitialFilter = "all"
                            listAutoFocusSearch = true
                            screen = Screen.LIST
                        }
                    }
                    pendingShortcutState.value = null
                }
            }

            LaunchedEffect(blockedUntil) {
                while (blockedUntil > System.currentTimeMillis()) {
                    cooldownSec = ((blockedUntil - System.currentTimeMillis() + 999) / 1000).toInt()
                    delay(300L)
                }
                cooldownSec = 0
            }

            fun runWebdavSync(cfg: WebdavConfig, remotePass: String = "", silent: Boolean = false) {
                val key = VaultSessionHolder.aesKey ?: return
                val salt = VaultSessionHolder.salt ?: return
                if (!cfg.isConfigured()) return
                if (syncing) {
                    pendingAutoSync = true
                    return
                }
                scope.launch {
                    syncing = true
                    if (!silent) syncStatusText = s.syncRunning
                    val syncStartVault = vault
                    val outcome = withContext(Dispatchers.IO) {
                        VaultSync.webdavSync(cfg, syncStartVault, key, salt, remotePass, VaultSessionHolder.kdfParams)
                    }
                    syncing = false
                    when (outcome) {
                        is SyncOutcome.NeedMasterPassword -> {
                            needSyncRemotePass = true
                            syncStatusText = s.syncNeedPass
                            if (!silent) {
                                if (screen != Screen.SETTINGS) {
                                    syncDialogCfg = cfg
                                    syncDialogPass = ""
                                    showSyncDialogPass = false
                                    showSyncPassDialog = true
                                } else {
                                    toast(s.syncNeedPass)
                                }
                            }
                        }
                        is SyncOutcome.Error -> {
                            syncStatusText = outcome.message
                            if (!silent) toast(outcome.message)
                        }
                        is SyncOutcome.Success -> {
                            needSyncRemotePass = false
                            showSyncPassDialog = false
                            syncDialogPass = ""
                            val adoptedKey = outcome.adoptedKey
                            val adoptedSalt = outcome.adoptedSalt
                            val adoptedKdf = outcome.adoptedKdf
                            val activeKey = adoptedKey ?: key
                            val activeSalt = adoptedSalt ?: salt
                            val activeKdf = adoptedKdf ?: VaultSessionHolder.kdfParams
                            val saltAdopted = adoptedKey != null && adoptedSalt != null
                            val finalCfg = if (outcome.updatedUrl.isNotBlank()) cfg.copy(url = outcome.updatedUrl) else cfg
                            val latestLocal = VaultSessionHolder.vault ?: vault
                            val localMutatedDuringSync = latestLocal != syncStartVault
                            val mergedResultVault = if (localMutatedDuringSync) {
                                VaultSync.mergeVaults(latestLocal, outcome.vault).vault
                            } else {
                                outcome.vault
                            }
                            if (localMutatedDuringSync) {
                                pendingAutoSync = true
                            }
                            val cfgChanged = finalCfg != latestLocal.getWebdavConfig()
                            var bioCleared = false
                            if (outcome.changedLocal || cfgChanged || saltAdopted || localMutatedDuringSync) {
                                vault = mergedResultVault.withWebdavConfig(finalCfg)
                                if (saltAdopted) {
                                    VaultSessionHolder.setUnlocked(activeKey, activeSalt, vault, settings.autoLockMinutes, activeKdf)
                                    currentKdf = activeKdf
                                    if (bioEnabled) {
                                        BiometricVaultHelper.disable(this@MainActivity)
                                        bioEnabled = false
                                        bioCleared = true
                                    }
                                } else {
                                    VaultSessionHolder.vault = vault
                                }
                                withContext(Dispatchers.IO) { repo.saveVault(vault, activeKey, activeSalt, activeKdf) }
                            }
                            settings = settings.copy(
                                lastSyncAt = outcome.syncedAt,
                                lastSyncAdded = outcome.stats.added,
                                lastSyncUpdated = outcome.stats.updated
                            )
                            repo.saveSettings(settings)
                            syncStatusText = "${s.syncDone} (+${outcome.stats.added} / ↻${outcome.stats.updated})"
                            if (saltAdopted) {
                                toast(if (bioCleared) s.saltAlignedBioToast else s.saltAlignedToast)
                            } else if (!silent || outcome.stats.added > 0 || outcome.stats.updated > 0) {
                                toast(syncStatusText)
                            }
                        }
                    }
                    if (pendingAutoSync) {
                        pendingAutoSync = false
                        val latestWd = vault.getWebdavConfig()
                        if (latestWd.autoSync && latestWd.isConfigured()) {
                            runWebdavSync(latestWd, silent = true)
                        }
                    }
                }
            }

            // Auto-pull whenever returning to an already-unlocked app (8s cooldown)
            LaunchedEffect(resumeSyncTick) {
                if (resumeSyncTick <= 0) return@LaunchedEffect
                if (screen == Screen.SETUP || screen == Screen.UNLOCK) return@LaunchedEffect
                val wd = vault.getWebdavConfig()
                if (wd.autoSync && wd.isConfigured() && !syncing) {
                    if (System.currentTimeMillis() - settings.lastSyncAt >= 8_000L) {
                        runWebdavSync(wd, silent = true)
                    }
                }
            }

            // Periodic lightweight foreground auto-sync every 45s while unlocked (1 GET if unchanged)
            val autoSyncActive = screen != Screen.SETUP &&
                screen != Screen.UNLOCK &&
                vault.getWebdavConfig().let { it.autoSync && it.isConfigured() }
            LaunchedEffect(autoSyncActive) {
                if (!autoSyncActive) return@LaunchedEffect
                while (true) {
                    delay(45_000L)
                    if (!syncing && VaultSessionHolder.isUnlocked()) {
                        val wd = vault.getWebdavConfig()
                        if (wd.autoSync && wd.isConfigured()) {
                            runWebdavSync(wd, silent = true)
                        }
                    }
                }
            }

            fun persistVault(newVault: VaultData, allowAutoSync: Boolean = true) {
                val key = VaultSessionHolder.aesKey ?: return
                val salt = VaultSessionHolder.salt ?: return
                vault = newVault
                VaultSessionHolder.vault = newVault
                val backupTree = settings.autoBackupTreeUri
                scope.launch {
                    val savedBundle = withContext(Dispatchers.IO) { repo.saveVault(newVault, key, salt) }
                    if (backupTree.isNotBlank()) {
                        val backedUp = withContext(Dispatchers.IO) {
                            LocalBackupHelper.writeBackupToTree(applicationContext, backupTree, savedBundle)
                        }
                        if (backedUp) {
                            settings = settings.copy(lastBackupAt = System.currentTimeMillis())
                            repo.saveSettings(settings)
                        }
                    }
                    VaultSessionHolder.touch(settings.autoLockMinutes)
                    val wd = newVault.getWebdavConfig()
                    if (allowAutoSync && wd.autoSync && wd.isConfigured()) {
                        runWebdavSync(wd, silent = true)
                    }
                }
            }

            fun onVaultUnlocked(loaded: VaultData) {
                vault = loaded
                failedAttempts = 0
                blockedUntil = 0L
                unlockErr = ""
                screen = Screen.LIST
                val wd = loaded.getWebdavConfig()
                if (wd.autoSync && wd.isConfigured()) {
                    runWebdavSync(wd, silent = true)
                }
            }

            fun triggerBiometricUnlock() {
                BiometricVaultHelper.unlock(
                    activity = this@MainActivity,
                    title = s.unlockTitle,
                    cancelText = s.cancel,
                    onSuccess = { key, salt ->
                        scope.launch {
                            busy = true
                            val result = withContext(Dispatchers.IO) {
                                try {
                                    val bundle = repo.readEncryptedBundle() ?: return@withContext null
                                    val data = VaultData.fromJson(VaultCrypto.decryptJson(bundle, key))
                                    val cleaned = repo.purgeExpiredTrash(data)
                                    val kdf = bundle.kdfParams()
                                    VaultSessionHolder.setUnlocked(key, salt, cleaned, settings.autoLockMinutes, kdf)
                                    currentKdf = kdf
                                    cleaned
                                } catch (_: Exception) {
                                    null
                                }
                            }
                            busy = false
                            if (result != null) onVaultUnlocked(result) else unlockErr = s.wrongPassword
                        }
                    },
                    onError = { msg -> unlockErr = msg }
                )
            }

            // SAF: Restore full backup (.json / .vkdb) during Setup
            var pendingAttachUsedBytes by remember { mutableLongStateOf(0L) }
            var pendingAttachCallback by remember { mutableStateOf<((VaultAttachment) -> Unit)?>(null) }
            var pendingExportAttachment by remember { mutableStateOf<VaultAttachment?>(null) }

            val pickAttachmentLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri == null) return@rememberLauncherForActivityResult
                val cb = pendingAttachCallback ?: return@rememberLauncherForActivityResult
                val usedBefore = pendingAttachUsedBytes
                scope.launch {
                    val outcome = withContext(Dispatchers.IO) {
                        try {
                            var displayName = "file.bin"
                            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                                if (c.moveToFirst()) {
                                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                    if (idx >= 0) {
                                        val nm = c.getString(idx)
                                        if (!nm.isNullOrBlank()) displayName = nm
                                    }
                                }
                            }
                            val mime = contentResolver.getType(uri) ?: "application/octet-stream"
                            val bytes = contentResolver.openInputStream(uri)?.use {
                                readStreamBounded(it, AttachmentUtils.MAX_FILE_BYTES + 1L)
                            } ?: return@withContext Pair<VaultAttachment?, String>(null, "Cannot read file")
                            if (bytes.size.toLong() > AttachmentUtils.MAX_FILE_BYTES) {
                                return@withContext Pair<VaultAttachment?, String>(null, s.attachmentTooLargeToast)
                            }
                            val encoded = AttachmentUtils.encodeFile(bytes, displayName, mime)
                            if (usedBefore + encoded.storedBytesEstimate() > AttachmentUtils.MAX_VAULT_BYTES) {
                                return@withContext Pair<VaultAttachment?, String>(null, s.attachmentQuotaExceededToast)
                            }
                            Pair(encoded, "")
                        } catch (e: Exception) {
                            Pair<VaultAttachment?, String>(null, e.message ?: "Attachment error")
                        }
                    }
                    val att = outcome.first
                    if (att != null) {
                        cb(att)
                        toast("${s.attachmentAddedToast}: ${att.name}")
                    } else {
                        toast(outcome.second)
                    }
                }
            }

            val saveAttachmentLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("*/*")
            ) { uri: Uri? ->
                val att = pendingExportAttachment
                pendingExportAttachment = null
                if (uri == null || att == null) return@rememberLauncherForActivityResult
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        try {
                            val plainBytes = AttachmentUtils.decodeFile(att)
                            contentResolver.openOutputStream(uri)?.use { it.write(plainBytes) }
                            true
                        } catch (_: Exception) {
                            false
                        }
                    }
                    if (ok) toast(s.attachmentSavedToast) else toast("Save failed")
                }
            }

            var verifyBackupBundle by remember { mutableStateOf<EncryptedBundle?>(null) }
            var verifyBackupFilename by remember { mutableStateOf("") }
            var verifyBackupPass by remember { mutableStateOf("") }
            var verifyBackupShowPass by remember { mutableStateOf(false) }
            var verifyBackupResult by remember { mutableStateOf("") }
            var verifyBackupIsOk by remember { mutableStateOf(false) }
            var verifyBackupBusy by remember { mutableStateOf(false) }

            val verifyBackupLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri == null) return@rememberLauncherForActivityResult
                scope.launch {
                    val loaded = withContext(Dispatchers.IO) {
                        try {
                            var nm = "backup.skdb"
                            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                                if (c.moveToFirst()) {
                                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                    if (idx >= 0) c.getString(idx)?.takeIf { it.isNotBlank() }?.let { nm = it }
                                }
                            }
                            val text = contentResolver.openInputStream(uri)?.use {
                                String(readStreamBounded(it, MAX_VAULT_IMPORT_BYTES), Charsets.UTF_8)
                            } ?: return@withContext null
                            val b = EncryptedBundle.fromJson(JSONObject(text)) ?: return@withContext null
                            Pair(b, nm)
                        } catch (_: Exception) {
                            null
                        }
                    }
                    if (loaded != null) {
                        verifyBackupBundle = loaded.first
                        verifyBackupFilename = loaded.second
                        verifyBackupPass = ""
                        verifyBackupResult = ""
                        verifyBackupIsOk = false
                    } else {
                        toast(s.verifyBackupInvalidFile)
                    }
                }
            }

            val restoreBackupLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri == null) return@rememberLauncherForActivityResult
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        try {
                            val text = contentResolver.openInputStream(uri)?.use {
                                String(readStreamBounded(it, MAX_VAULT_IMPORT_BYTES), Charsets.UTF_8)
                            } ?: return@withContext false
                            val bundle = EncryptedBundle.fromJson(JSONObject(text)) ?: return@withContext false
                            repo.writeEncryptedBundle(bundle)
                            true
                        } catch (_: Exception) {
                            false
                        }
                    }
                    if (ok) {
                        BiometricVaultHelper.disable(this@MainActivity)
                        bioEnabled = false
                        screen = Screen.UNLOCK
                        toast(s.unlockSubtitle)
                    } else {
                        toast("Invalid SovKey backup file")
                    }
                }
            }

            // SAF: Export encrypted backup (.vkdb)
            val exportCsvLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("text/csv")
            ) { uri: Uri? ->
                if (uri == null) return@rememberLauncherForActivityResult
                scope.launch {
                    try {
                        val csvText = withContext(Dispatchers.Default) { VaultExporter.exportCsv(vault) }
                        withContext(Dispatchers.IO) {
                            contentResolver.openOutputStream(uri)?.use { it.write(csvText.toByteArray(Charsets.UTF_8)) }
                        }
                        toast(s.exportedToast)
                    } catch (e: Exception) {
                        toast(e.message ?: "Export error")
                    }
                }
            }

            val exportJsonLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/json")
            ) { uri: Uri? ->
                if (uri == null) return@rememberLauncherForActivityResult
                scope.launch {
                    try {
                        val jsonText = withContext(Dispatchers.Default) { VaultExporter.exportJson(vault) }
                        withContext(Dispatchers.IO) {
                            contentResolver.openOutputStream(uri)?.use { it.write(jsonText.toByteArray(Charsets.UTF_8)) }
                        }
                        toast(s.exportedToast)
                    } catch (e: Exception) {
                        toast(e.message ?: "Export error")
                    }
                }
            }

            val exportBackupLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/json")
            ) { uri: Uri? ->
                if (uri == null) return@rememberLauncherForActivityResult
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        try {
                            val bundle = repo.readEncryptedBundle() ?: return@withContext false
                            contentResolver.openOutputStream(uri)?.use { os ->
                                os.write(bundle.toJson().toString(2).toByteArray(Charsets.UTF_8))
                            }
                            true
                        } catch (_: Exception) {
                            false
                        }
                    }
                    if (ok) {
                        settings = settings.copy(lastBackupAt = System.currentTimeMillis())
                        repo.saveSettings(settings)
                    }
                    toast(if (ok) s.saved else "Export error")
                }
            }

            // SAF: Smart Merge encrypted file (.json / .vkdb)
            val autoBackupTreeLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocumentTree()
            ) { uri: Uri? ->
                if (uri == null) return@rememberLauncherForActivityResult
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                } catch (_: Exception) {}
                settings = settings.copy(autoBackupTreeUri = uri.toString())
                repo.saveSettings(settings)
                val key = VaultSessionHolder.aesKey
                val salt = VaultSessionHolder.salt
                if (key != null && salt != null) {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            val b = VaultCrypto.encryptJson(vault.toJson(), key, salt, VaultSessionHolder.kdfParams)
                            LocalBackupHelper.writeBackupToTree(applicationContext, uri.toString(), b)
                        }
                        if (ok) toast(s.autoBackupSavedToast)
                    }
                }
            }

            val importFileLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri == null) return@rememberLauncherForActivityResult
                scope.launch {
                    try {
                        val text = withContext(Dispatchers.IO) {
                            contentResolver.openInputStream(uri)?.use {
                                String(readStreamBounded(it, MAX_VAULT_IMPORT_BYTES), Charsets.UTF_8)
                            }
                        } ?: throw IllegalStateException("Cannot read file")
                        val parsed = withContext(Dispatchers.Default) { VaultImporter.parseImportFile(text) }
                        val (mergedVault, counts) = VaultImporter.mergeImportedIntoVault(vault, parsed.items)
                        persistVault(mergedVault)
                        val msg = "${parsed.formatName}: +${counts.first} / ↻${counts.second}"
                        importStatus = msg
                        toast(msg)
                    } catch (e: Exception) {
                        importStatus = e.message ?: "Import error"
                        toast(importStatus)
                    }
                }
            }

            val mergeFileLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri == null) return@rememberLauncherForActivityResult
                scope.launch {
                    val bundle = withContext(Dispatchers.IO) {
                        try {
                            val text = contentResolver.openInputStream(uri)?.use {
                                String(readStreamBounded(it, MAX_VAULT_IMPORT_BYTES), Charsets.UTF_8)
                            } ?: return@withContext null
                            EncryptedBundle.fromJson(JSONObject(text))
                        } catch (_: Exception) {
                            null
                        }
                    }
                    if (bundle == null) {
                        toast("Invalid SovKey file")
                        return@launch
                    }
                    when (val dec = withContext(Dispatchers.IO) {
                        VaultSync.decryptIncomingBundle(bundle, VaultSessionHolder.aesKey, VaultSessionHolder.salt, "")
                    }) {
                        is DecryptOutcome.NeedMasterPassword -> {
                            pendingFileBundle = bundle
                            pendingFilePass = ""
                        }
                        is DecryptOutcome.Error -> toast(dec.message)
                        is DecryptOutcome.Success -> {
                            val m = VaultSync.mergeVaults(vault, dec.vault)
                            persistVault(m.vault)
                            toast("+${m.stats.added} / ↻${m.stats.updated}")
                            screen = Screen.LIST
                        }
                    }
                }
            }

            val layoutDir = if (AppStrings.isRtl(settings.language)) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
            VaultKeyTheme(themePref = settings.theme) {
                if (showSyncPassDialog) {
                    AlertDialog(
                        onDismissRequest = { showSyncPassDialog = false },
                        title = { Text(s.syncSection, fontWeight = FontWeight.Bold) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(s.syncNeedPass, style = MaterialTheme.typography.bodySmall)
                                OutlinedTextField(
                                    value = syncDialogPass,
                                    onValueChange = { syncDialogPass = it },
                                    label = { Text(s.masterPassword) },
                                    visualTransformation = if (showSyncDialogPass) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(onClick = { showSyncDialogPass = !showSyncDialogPass }) {
                                            Icon(if (showSyncDialogPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                                        }
                                    },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = syncDialogPass.isNotEmpty() && !syncing,
                                onClick = {
                                    val cfgToUse = syncDialogCfg ?: vault.getWebdavConfig()
                                    val pw = syncDialogPass
                                    showSyncPassDialog = false
                                    runWebdavSync(cfgToUse, remotePass = pw, silent = false)
                                }
                            ) { Text(s.syncNowBtn, fontWeight = FontWeight.SemiBold) }
                        },
                        dismissButton = {
                            TextButton(onClick = { showSyncPassDialog = false }) { Text(s.cancel) }
                        }
                    )
                }

                if (pendingFileBundle != null) {
                    AlertDialog(
                        onDismissRequest = { pendingFileBundle = null },
                        title = { Text(s.smartMergeFileBtn) },
                        text = {
                            var showPendingFilePass by remember { mutableStateOf(false) }
                            OutlinedTextField(
                                value = pendingFilePass,
                                onValueChange = { pendingFilePass = it },
                                label = { Text(s.p2pRemotePassHint) },
                                visualTransformation = if (showPendingFilePass) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showPendingFilePass = !showPendingFilePass }) {
                                        Icon(if (showPendingFilePass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                                    }
                                },
                                singleLine = true
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                val b = pendingFileBundle ?: return@TextButton
                                val pw = pendingFilePass
                                pendingFileBundle = null
                                toast(s.syncRunning)
                                scope.launch {
                                    when (val dec = withContext(Dispatchers.IO) {
                                        VaultSync.decryptIncomingBundle(b, VaultSessionHolder.aesKey, VaultSessionHolder.salt, pw)
                                    }) {
                                        is DecryptOutcome.Success -> {
                                            val m = VaultSync.mergeVaults(vault, dec.vault)
                                            persistVault(m.vault)
                                            toast("+${m.stats.added} / ↻${m.stats.updated}")
                                            screen = Screen.LIST
                                        }
                                        is DecryptOutcome.Error -> toast(dec.message)
                                        is DecryptOutcome.NeedMasterPassword -> toast(s.wrongPassword)
                                    }
                                }
                            }) { Text(s.p2pMergeBtn) }
                        },
                        dismissButton = {
                            TextButton(onClick = { pendingFileBundle = null }) { Text(s.cancel) }
                        }
                    )
                }

                fun duplicateVaultItem(src: VaultItem, openDetail: Boolean = true) {
                    val now = System.currentTimeMillis()
                    val clone = VaultItem(
                        id = java.util.UUID.randomUUID().toString(),
                        type = src.type,
                        name = "${src.name.ifBlank { s.untitled }} ${s.copySuffix}".trim(),
                        url = src.url,
                        urlMatchMode = src.urlMatchMode,
                        ssoProvider = src.ssoProvider,
                        username = src.username,
                        password = src.password,
                        hibpBreached = src.hibpBreached,
                        passwordHistory = emptyList(),
                        customFields = src.customFields.map { it.copy() },
                        totp = if (!src.isNote && !src.isCard && !src.isIdentity) src.totp?.copy() else null,
                        card = if (src.isCard) src.card?.copy() else null,
                        identity = if (src.isIdentity) src.identity?.copy() else null,
                        attachments = src.attachments.map { it.copy(id = java.util.UUID.randomUUID().toString()) },
                        passkeysJson = "[]",
                        tags = src.tags.toList(),
                        favorite = false,
                        notes = src.notes,
                        lastUsedAt = 0L,
                        updatedAt = now,
                        deletedAt = null
                    )
                    persistVault(vault.copy(items = vault.items + clone))
                    toast(s.duplicatedToast)
                    if (openDetail) {
                        selectedId = clone.id
                        screen = Screen.DETAIL
                    }
                }

                fun requestShow2faQr(target: VaultItem) {
                    if (target.totp == null) return
                    if (bioEnabled && bioAvailable) {
                        BiometricVaultHelper.verifyPresence(
                            activity = this@MainActivity,
                            title = s.confirmIdentityTitle,
                            subtitle = target.name.ifBlank { "2FA" },
                            cancelText = s.cancel,
                            onSuccess = { qr2faDialogItem = target },
                            onError = {}
                        )
                    } else {
                        qr2faAuthPass = ""
                        qr2faAuthErr = ""
                        qr2faAuthItem = target
                    }
                }

                val vBundle = verifyBackupBundle
                if (vBundle != null) {
                    AlertDialog(
                        onDismissRequest = { if (!verifyBackupBusy) verifyBackupBundle = null },
                        title = { Text(s.verifyBackupTitle) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(verifyBackupFilename, fontWeight = FontWeight.SemiBold)
                                Text(s.verifyBackupDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                OutlinedTextField(
                                    value = verifyBackupPass,
                                    onValueChange = { verifyBackupPass = it; verifyBackupResult = "" },
                                    label = { Text(s.masterPassword) },
                                    singleLine = true,
                                    visualTransformation = if (verifyBackupShowPass) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(onClick = { verifyBackupShowPass = !verifyBackupShowPass }) {
                                            Icon(if (verifyBackupShowPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (verifyBackupResult.isNotEmpty()) {
                                    Text(
                                        text = verifyBackupResult,
                                        color = if (verifyBackupIsOk) VaultColors.EmeraldBright else MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = !verifyBackupBusy && verifyBackupPass.isNotEmpty(),
                                onClick = {
                                    val pw = verifyBackupPass
                                    verifyBackupBusy = true
                                    verifyBackupResult = ""
                                    scope.launch {
                                        val outcome = withContext(Dispatchers.IO) {
                                            try {
                                                val u = VaultCrypto.decryptBundleWithPassword(vBundle, pw)
                                                val v = VaultData.fromJson(u.json)
                                                val act = v.items.filter { it.isActive }
                                                val logins = act.count { !it.isNote && !it.isCard && !it.isIdentity }
                                                val cards = act.count { it.isCard }
                                                val ids = act.count { it.isIdentity }
                                                val notes = act.count { it.isNote }
                                                val atts = act.sumOf { it.attachments.size }
                                                val kdfLbl = if (u.kdfParams.isArgon2id) "Argon2id (v2 · ${u.kdfParams.memoryKiB / 1024} MB)" else "PBKDF2-SHA256 (v1)"
                                                Pair(true, "${s.verifyBackupValid} · $kdfLbl · ${act.size} ($logins / $cards / $ids / $notes) · $atts")
                                            } catch (_: Exception) {
                                                Pair(false, s.verifyBackupBadPass)
                                            }
                                        }
                                        verifyBackupBusy = false
                                        verifyBackupIsOk = outcome.first
                                        verifyBackupResult = outcome.second
                                        if (outcome.first) verifyBackupPass = ""
                                    }
                                }
                            ) { Text(s.verifyBackupRunBtn) }
                        },
                        dismissButton = {
                            TextButton(enabled = !verifyBackupBusy, onClick = { verifyBackupBundle = null }) { Text(s.close) }
                        }
                    )
                }

                val pendingAuthTarget = qr2faAuthItem
                if (pendingAuthTarget != null) {
                    AlertDialog(
                        onDismissRequest = { if (!qr2faAuthBusy) qr2faAuthItem = null },
                        title = { Text(s.confirmIdentityTitle, fontWeight = FontWeight.Bold) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                var showQrAuthPass by remember { mutableStateOf(false) }
                                OutlinedTextField(
                                    value = qr2faAuthPass,
                                    onValueChange = { qr2faAuthPass = it; qr2faAuthErr = "" },
                                    label = { Text(s.masterPassword) },
                                    visualTransformation = if (showQrAuthPass) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(onClick = { showQrAuthPass = !showQrAuthPass }) {
                                            Icon(if (showQrAuthPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                                        }
                                    },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (qr2faAuthErr.isNotEmpty()) {
                                    Text(qr2faAuthErr, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = !qr2faAuthBusy && qr2faAuthPass.isNotEmpty(),
                                onClick = {
                                    scope.launch {
                                        qr2faAuthBusy = true
                                        val ok = withContext(Dispatchers.IO) {
                                            try {
                                                val bundle = repo.readEncryptedBundle() ?: return@withContext false
                                                VaultCrypto.decryptBundleWithPassword(bundle, qr2faAuthPass)
                                                true
                                            } catch (_: Exception) {
                                                false
                                            }
                                        }
                                        qr2faAuthBusy = false
                                        if (ok) {
                                            qr2faAuthItem = null
                                            qr2faAuthPass = ""
                                            qr2faDialogItem = pendingAuthTarget
                                        } else {
                                            qr2faAuthErr = s.wrongPassword
                                        }
                                    }
                                }
                            ) { Text(if (qr2faAuthBusy) "..." else s.unlockBtn) }
                        },
                        dismissButton = {
                            TextButton(enabled = !qr2faAuthBusy, onClick = { qr2faAuthItem = null }) { Text(s.cancel) }
                        }
                    )
                }

                val activeQrItem = qr2faDialogItem
                if (activeQrItem != null && activeQrItem.totp != null) {
                    val otpUri = remember(activeQrItem.id, activeQrItem.totp) {
                        VaultExporter.buildOtpAuthUri(activeQrItem).orEmpty()
                    }
                    val qrBmp = remember(otpUri) {
                        if (otpUri.isNotEmpty()) VaultSync.generateQrBitmap(otpUri, 520) else null
                    }
                    AlertDialog(
                        onDismissRequest = { qr2faDialogItem = null },
                        title = { Text("${s.show2faQrTitle} — ${activeQrItem.name.ifBlank { s.untitled }}", fontWeight = FontWeight.Bold) },
                        text = {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (qrBmp != null) {
                                    Surface(shape = RoundedCornerShape(14.dp), color = Color.White) {
                                        Image(
                                            bitmap = qrBmp.asImageBitmap(),
                                            contentDescription = "2FA QR",
                                            modifier = Modifier.size(230.dp).padding(10.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = activeQrItem.totp.secret,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = s.show2faQrWarn,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VaultColors.Amber
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                ClipboardHelper.copy(this@MainActivity, "SovKey 2FA Secret", activeQrItem.totp.secret, true, settings.clipboardClearSeconds)
                                toast("2FA — ${s.copied}")
                            }) { Text(s.genCopyBtn) }
                        },
                        dismissButton = {
                            TextButton(onClick = { qr2faDialogItem = null }) { Text(s.close) }
                        }
                    )
                }

                Scaffold(
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = {
                        SnackbarHost(
                            hostState = snackbar,
                            modifier = Modifier.navigationBarsPadding()
                        )
                    }
                ) { outerPad ->
                    AnimatedContent(
                        targetState = screen,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        modifier = Modifier.fillMaxSize().padding(outerPad),
                        label = "screenTransition"
                    ) { activeScreen ->
                        when (activeScreen) {
                            Screen.SETUP -> SetupScreen(
                                s = s,
                                busy = busy,
                                onCreate = { pass ->
                                    scope.launch {
                                        busy = true
                                        val created = withContext(Dispatchers.IO) {
                                            val salt = VaultCrypto.randomBytes(VaultCrypto.SALT_LENGTH)
                                            val kdf = VaultCrypto.ARGON2ID_DEFAULTS
                                            val key = VaultCrypto.deriveKey(pass, salt, kdf)
                                            val empty = VaultData()
                                            repo.saveVault(empty, key, salt, kdf)
                                            VaultSessionHolder.setUnlocked(key, salt, empty, settings.autoLockMinutes, kdf)
                                            currentKdf = kdf
                                            empty
                                        }
                                        busy = false
                                        onVaultUnlocked(created)
                                    }
                                },
                                onRestoreBackup = {
                                    restoreBackupLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*"))
                                },
                                onConnectGithubGist = { token, gistId, masterPass, onDone ->
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            VaultSync.fetchGistVaultForSetup(token, gistId, masterPass)
                                        }
                                        when (res) {
                                            is SetupGistOutcome.Error -> onDone(res.message)
                                            is SetupGistOutcome.Success -> {
                                                withContext(Dispatchers.IO) {
                                                    repo.saveVault(res.vault, res.key, res.salt, res.kdfParams)
                                                }
                                                VaultSessionHolder.setUnlocked(res.key, res.salt, res.vault, settings.autoLockMinutes, res.kdfParams)
                                                currentKdf = res.kdfParams
                                                settings = settings.copy(
                                                    lastSyncAt = res.syncedAt,
                                                    lastSyncAdded = res.vault.items.size,
                                                    lastSyncUpdated = 0
                                                )
                                                repo.saveSettings(settings)
                                                onDone(null)
                                                vault = res.vault
                                                failedAttempts = 0
                                                blockedUntil = 0L
                                                unlockErr = ""
                                                screen = Screen.LIST
                                                toast(s.syncDone)
                                            }
                                        }
                                    }
                                }
                            )

                            Screen.UNLOCK -> {
                                LaunchedEffect(Unit) {
                                    if (bioEnabled) triggerBiometricUnlock()
                                }
                                UnlockScreen(
                                    s = s,
                                    busy = busy,
                                    bioEnabled = bioEnabled,
                                    errorText = unlockErr,
                                    cooldownSec = cooldownSec,
                                    onUnlockPassword = { pass ->
                                        if (System.currentTimeMillis() < blockedUntil) return@UnlockScreen
                                        scope.launch {
                                            busy = true
                                            unlockErr = ""
                                            val loaded = withContext(Dispatchers.IO) {
                                                try {
                                                    val bundle = repo.readEncryptedBundle() ?: return@withContext null
                                                    val unlocked = VaultCrypto.decryptBundleWithPassword(bundle, pass)
                                                    val data = VaultData.fromJson(unlocked.json)
                                                    val cleaned = repo.purgeExpiredTrash(data)
                                                    VaultSessionHolder.setUnlocked(unlocked.key, unlocked.salt, cleaned, settings.autoLockMinutes, unlocked.kdfParams)
                                                    currentKdf = unlocked.kdfParams
                                                    if (unlocked.headerHealed) {
                                                        repo.saveVault(cleaned, unlocked.key, unlocked.salt, unlocked.kdfParams)
                                                    }
                                                    cleaned
                                                } catch (_: Exception) {
                                                    null
                                                }
                                            }
                                            busy = false
                                            if (loaded != null) {
                                                onVaultUnlocked(loaded)
                                            } else {
                                                failedAttempts++
                                                if (failedAttempts >= 3) {
                                                    val delays = listOf(2, 5, 15, 30)
                                                    val sec = delays[(failedAttempts - 3).coerceAtMost(delays.lastIndex)]
                                                    blockedUntil = System.currentTimeMillis() + sec * 1000L
                                                }
                                                unlockErr = s.wrongPassword
                                            }
                                        }
                                    },
                                    onUnlockBio = { triggerBiometricUnlock() }
                                )
                            }

                            Screen.LIST -> VaultListScreen(
                                s = s,
                                items = vault.items,
                                showFavicons = settings.showFavicons,
                                hideTotpCodes = settings.hideTotpCodes,
                                sortOrder = settings.sortOrder,
                                compactCards = settings.compactCards,
                                showFavoritesStrip = settings.showFavoritesStrip,
                                needsBackupReminder = needsBackupReminder,
                                initialFilter = listInitialFilter,
                                autoFocusSearch = listAutoFocusSearch,
                                onShortcutConsumed = {
                                    listInitialFilter = "all"
                                    listAutoFocusSearch = false
                                },
                                syncing = syncing,
                                webdavEnabled = vault.getWebdavConfig().isConfigured(),
                                onSelectItem = { item ->
                                    selectedId = item.id
                                    screen = Screen.DETAIL
                                },
                                onToggleFavorite = { item ->
                                    val now = System.currentTimeMillis()
                                    val nextFav = !item.favorite
                                    val updated = vault.items.map {
                                        if (it.id == item.id) it.copy(favorite = nextFav, updatedAt = now) else it
                                    }
                                    persistVault(vault.copy(items = updated))
                                    toast(if (nextFav) s.swipeFavAdded else s.swipeFavRemoved)
                                },
                                onDuplicateItem = { item -> duplicateVaultItem(item, openDetail = false) },
                                onMoveToTrash = { item ->
                                    val now = System.currentTimeMillis()
                                    val updated = vault.items.map {
                                        if (it.id == item.id) it.copy(deletedAt = now, updatedAt = now) else it
                                    }
                                    persistVault(vault.copy(items = updated))
                                    toast(s.movedToTrash)
                                },
                                onChangeSortOrder = { nextOrder ->
                                    settings = settings.copy(sortOrder = nextOrder)
                                    repo.saveSettings(settings)
                                },
                                onOpenSmartQr = { screen = Screen.SMART_QR },
                                onAddClick = {
                                    editingItem = null
                                    editorPrefillPass = ""
                                    screen = Screen.EDITOR
                                },
                                healthIssueCount = healthIssueCount,
                                onOpenGenerator = { screen = Screen.GENERATOR },
                                onOpenHealth = {
                                    hibpStatus = ""
                                    healthBackScreen = Screen.LIST
                                    screen = Screen.HEALTH
                                },
                                onSyncNow = { runWebdavSync(vault.getWebdavConfig()) },
                                onOpenSettings = { screen = Screen.SETTINGS },
                                onLock = {
                                    VaultSessionHolder.lock()
                                    vault = VaultData()
                                    screen = Screen.UNLOCK
                                },
                                onCopySensitive = { text, label ->
                                    ClipboardHelper.copy(this@MainActivity, "SovKey", text, true, settings.clipboardClearSeconds)
                                    toast(label)
                                },
                                onAdvanceHotp = { item ->
                                    val t = item.totp
                                    if (t != null && t.isHotp) {
                                        val nextCnt = t.counter + 1L
                                        val now = System.currentTimeMillis()
                                        val updated = vault.items.map {
                                            if (it.id == item.id) it.copy(totp = t.copy(counter = nextCnt), updatedAt = now) else it
                                        }
                                        persistVault(vault.copy(items = updated))
                                        toast("${s.hotpAdvancedToast} (#$nextCnt)")
                                    }
                                }
                            )

                            Screen.DETAIL -> {
                                val current = vault.items.firstOrNull { it.id == selectedId && it.isActive }
                                if (current == null) {
                                    screen = Screen.LIST
                                } else {
                                    DetailScreen(
                                        s = s,
                                        item = current,
                                        allActiveItems = vault.items.filter { it.isActive },
                                        showFavicons = settings.showFavicons,
                                        hideTotpCodes = settings.hideTotpCodes,
                                        onBack = { screen = Screen.LIST },
                                        onEdit = {
                                            editingItem = current
                                            editorPrefillPass = ""
                                            screen = Screen.EDITOR
                                        },
                                        onDuplicate = { duplicateVaultItem(current, openDetail = true) },
                                        onShow2faQr = { requestShow2faQr(current) },
                                        onToggleFav = {
                                            val updated = vault.items.map {
                                                if (it.id == current.id) it.copy(favorite = !it.favorite, updatedAt = System.currentTimeMillis()) else it
                                            }
                                            persistVault(vault.copy(items = updated))
                                        },
                                        onMergeWith = { secondary ->
                                            val merged = PasskeyEngine.mergeTwoVaultItems(vault, current.id, secondary.id)
                                            persistVault(merged)
                                            toast(s.mergedToast)
                                        },
                                        onRestoreHistoryPassword = { oldPass ->
                                            if (oldPass.isNotEmpty() && oldPass != current.password) {
                                                val now = System.currentTimeMillis()
                                                val nextHist = (
                                                    (if (current.password.isNotEmpty()) listOf(PasswordHistoryEntry(current.password, now)) else emptyList()) +
                                                        current.passwordHistory.filter { it.value != oldPass }
                                                    ).take(5)
                                                val updated = vault.items.map {
                                                    if (it.id == current.id) {
                                                        it.copy(
                                                            password = oldPass,
                                                            hibpBreached = false,
                                                            passwordHistory = nextHist,
                                                            updatedAt = now
                                                        )
                                                    } else it
                                                }
                                                persistVault(vault.copy(items = updated))
                                                toast(s.passHistoryRestored)
                                            }
                                        },
                                        onSelectPeer = { peer -> selectedId = peer.id },
                                        onOpenUrl = { raw ->
                                            val href = if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) raw else "https://$raw"
                                            try {
                                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(href)))
                                            } catch (_: Exception) {}
                                        },
                                        onCopy = { text, msg, sensitive ->
                                            ClipboardHelper.copy(this@MainActivity, "SovKey", text, sensitive, settings.clipboardClearSeconds)
                                            val updated = vault.items.map {
                                                if (it.id == current.id) it.copy(lastUsedAt = System.currentTimeMillis()) else it
                                            }
                                            persistVault(vault.copy(items = updated), allowAutoSync = false)
                                            toast(msg)
                                        },
                                        onAdvanceHotp = {
                                            val t = current.totp
                                            if (t != null && t.isHotp) {
                                                val nextCnt = t.counter + 1L
                                                val now = System.currentTimeMillis()
                                                val updated = vault.items.map {
                                                    if (it.id == current.id) it.copy(totp = t.copy(counter = nextCnt), updatedAt = now) else it
                                                }
                                                persistVault(vault.copy(items = updated))
                                                toast("${s.hotpAdvancedToast} (#$nextCnt)")
                                            }
                                        },
                                        onExportAttachment = { att ->
                                            pendingExportAttachment = att
                                            saveAttachmentLauncher.launch(att.name)
                                        }
                                    )
                                }
                            }

                            Screen.SMART_QR -> SmartQrScreen(
                                s = s,
                                activeItems = vault.items.filter { it.isActive },
                                currentSyncConfig = vault.getWebdavConfig(),
                                onBack = { screen = Screen.LIST },
                                onDetectedP2pChunk = { rawChunk ->
                                    pendingP2pChunk = rawChunk
                                    p2pStatus = ""
                                    screen = Screen.P2P_RECV
                                },
                                onConfirmGithubPair = { gistId, token ->
                                    val cfg = WebdavConfig(
                                        preset = "github_gist",
                                        url = gistId,
                                        username = "",
                                        password = token,
                                        autoSync = true
                                    )
                                    persistVault(vault.withWebdavConfig(cfg), allowAutoSync = false)
                                    screen = Screen.LIST
                                    toast(s.pairCodeAppliedToast)
                                    runWebdavSync(cfg, silent = false)
                                },
                                onAttachTotpToItem = { target, cfg ->
                                    val now = System.currentTimeMillis()
                                    val updated = vault.items.map {
                                        if (it.id == target.id) it.copy(totp = cfg, updatedAt = now) else it
                                    }
                                    persistVault(vault.copy(items = updated))
                                    toast(s.smartQrAttachedToast)
                                    selectedId = target.id
                                    screen = Screen.DETAIL
                                },
                                onCreateNewTotpEntry = { issuerName, accountName, cfg ->
                                    val now = System.currentTimeMillis()
                                    val newItem = VaultItem(
                                        id = java.util.UUID.randomUUID().toString(),
                                        type = "login",
                                        name = issuerName,
                                        username = accountName,
                                        totp = cfg,
                                        updatedAt = now
                                    )
                                    persistVault(vault.copy(items = vault.items + newItem))
                                    toast(s.smartQrAttachedToast)
                                    selectedId = newItem.id
                                    screen = Screen.DETAIL
                                },
                                onImportMigrationItems = { res ->
                                    val (mergedVault, counts) = VaultImporter.mergeImportedIntoVault(vault, res.items)
                                    persistVault(mergedVault)
                                    toast("${res.formatName}: +${counts.first} / ↻${counts.second}")
                                    screen = Screen.LIST
                                }
                            )

                            Screen.GENERATOR -> PasswordGeneratorScreen(
                                s = s,
                                onBack = { screen = Screen.LIST },
                                onCopyPassword = { pw ->
                                    ClipboardHelper.copy(this@MainActivity, "SovKey", pw, true, settings.clipboardClearSeconds)
                                    toast("${s.fieldPassword} — ${s.copied}")
                                },
                                onCreateEntryWithPassword = { pw ->
                                    editingItem = null
                                    editorPrefillPass = pw
                                    screen = Screen.EDITOR
                                }
                            )

                            Screen.EDITOR -> EditorScreen(
                                s = s,
                                existing = editingItem,
                                prefillPassword = editorPrefillPass,
                                aliasConfig = vault.getAliasConfig(),
                                otherVaultAttachmentBytes = AttachmentUtils.totalVaultBytes(vault.items, excludeItemId = editingItem?.id),
                                onPickAttachment = { usedNow, onPicked ->
                                    pendingAttachUsedBytes = usedNow
                                    pendingAttachCallback = onPicked
                                    pickAttachmentLauncher.launch(arrayOf("*/*"))
                                },
                                onGenerateAlias = { siteHint, onDone ->
                                    val cfg = vault.getAliasConfig()
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) { AliasHelper.generateAlias(cfg, siteHint) }
                                        when (res) {
                                            is AliasOutcome.Success -> {
                                                ClipboardHelper.copy(this@MainActivity, "SovKey Alias", res.email, false, 0)
                                                toast(s.aliasCreatedToast)
                                                onDone(res.email)
                                            }
                                            is AliasOutcome.Error -> {
                                                toast(res.message)
                                                onDone("")
                                            }
                                        }
                                    }
                                },
                                onBack = {
                                    screen = if (editingItem != null && selectedId == editingItem?.id) Screen.DETAIL else Screen.LIST
                                },
                                onSave = { item ->
                                    val exists = vault.items.any { it.id == item.id }
                                    val nextList = if (exists) {
                                        vault.items.map { if (it.id == item.id) item else it }
                                    } else {
                                        vault.items + item
                                    }
                                    persistVault(vault.copy(items = nextList))
                                    selectedId = item.id
                                    toast(s.saved)
                                    screen = Screen.LIST
                                },
                                onMoveToTrash = { item ->
                                    val now = System.currentTimeMillis()
                                    val nextList = vault.items.map {
                                        if (it.id == item.id) it.copy(deletedAt = now, updatedAt = now) else it
                                    }
                                    persistVault(vault.copy(items = nextList))
                                    toast(s.movedToTrash)
                                    screen = Screen.LIST
                                }
                            )

                            Screen.IMPORT -> ImportScreen(
                                s = s,
                                statusMessage = importStatus,
                                onBack = { screen = Screen.SETTINGS },
                                onImportUriText = { rawUri ->
                                    scope.launch {
                                        try {
                                            val parsed = withContext(Dispatchers.Default) {
                                                VaultImporter.parseOtpOrMigration(rawUri)
                                            }
                                            val (mergedVault, counts) = VaultImporter.mergeImportedIntoVault(vault, parsed.items)
                                            persistVault(mergedVault)
                                            val msg = "${parsed.formatName}: +${counts.first} / ↻${counts.second}"
                                            importStatus = msg
                                            toast(msg)
                                        } catch (e: Exception) {
                                            importStatus = e.message ?: "Import error"
                                            toast(importStatus)
                                        }
                                    }
                                },
                                onPickImportFile = {
                                    importFileLauncher.launch(arrayOf("text/*", "application/json", "application/octet-stream", "*/*"))
                                }
                            )

                            Screen.SETTINGS -> SettingsScreen(
                                s = s,
                                settings = settings,
                                webdavConfig = vault.getWebdavConfig(),
                                aliasConfig = vault.getAliasConfig(),
                                bioAvailable = bioAvailable,
                                bioEnabled = bioEnabled,
                                syncing = syncing,
                                syncStatusText = syncStatusText,
                                needSyncRemotePass = needSyncRemotePass,
                                trashCount = vault.items.count { !it.isActive },
                                healthIssueCount = healthIssueCount,
                                attachmentCount = AttachmentUtils.totalAttachmentCount(vault.items),
                                attachmentBytes = AttachmentUtils.totalVaultBytes(vault.items),
                                needsBackupReminder = needsBackupReminder,
                                onBack = { screen = Screen.LIST },
                                onChangeTheme = { t ->
                                    settings = settings.copy(theme = t)
                                    repo.saveSettings(settings)
                                },
                                onChangeLanguage = { l ->
                                    settings = settings.copy(language = l)
                                    repo.saveSettings(settings)
                                },
                                onToggleFavicons = { enabled ->
                                    settings = settings.copy(showFavicons = enabled)
                                    repo.saveSettings(settings)
                                    if (!enabled) {
                                        FaviconCache.clearMemory()
                                        scope.launch(Dispatchers.IO) {
                                            FaviconCache.clear(applicationContext)
                                        }
                                    }
                                },
                                onChangeAutoLock = { mins ->
                                    settings = settings.copy(autoLockMinutes = mins)
                                    repo.saveSettings(settings)
                                    VaultSessionHolder.touch(mins)
                                },
                                onToggleHideTotp = { enabled ->
                                    settings = settings.copy(hideTotpCodes = enabled)
                                    repo.saveSettings(settings)
                                },
                                onToggleCompactCards = { enabled ->
                                    settings = settings.copy(compactCards = enabled)
                                    repo.saveSettings(settings)
                                },
                                onToggleFavoritesStrip = { enabled ->
                                    settings = settings.copy(showFavoritesStrip = enabled)
                                    repo.saveSettings(settings)
                                },
                                onChangeClipboardClear = { secs ->
                                    settings = settings.copy(clipboardClearSeconds = secs)
                                    repo.saveSettings(settings)
                                },
                                onPrintEmergencySheet = {
                                    val isRu = AppStrings.resolveCode(settings.language) == "ru"
                                    EmergencySheetHelper.printSheet(
                                        context = this@MainActivity,
                                        isRussian = isRu,
                                        itemCount = vault.items.count { it.isActive },
                                        webdavUrl = vault.getWebdavConfig().url
                                    )
                                },
                                onVerifyAndExportPlain = { pass, format, onResult ->
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) {
                                            try {
                                                val bundle = repo.readEncryptedBundle() ?: return@withContext false
                                                VaultCrypto.decryptBundleWithPassword(bundle, pass)
                                                true
                                            } catch (_: Exception) {
                                                false
                                            }
                                        }
                                        if (ok) {
                                            onResult(null)
                                            val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                            if (format == "csv") {
                                                exportCsvLauncher.launch("sovkey-export-$date.csv")
                                            } else {
                                                exportJsonLauncher.launch("sovkey-export-$date.json")
                                            }
                                        } else {
                                            onResult(s.wrongPassword)
                                        }
                                    }
                                },
                                onToggleLockScreenOff = { enabled ->
                                    settings = settings.copy(lockOnScreenOff = enabled)
                                    repo.saveSettings(settings)
                                },
                                onToggleRequireBioPasskey = { enabled ->
                                    settings = settings.copy(requireBioOnPasskey = enabled)
                                    repo.saveSettings(settings)
                                },
                                onToggleAllowScreenshots = { enabled ->
                                    settings = settings.copy(allowScreenshots = enabled)
                                    repo.saveSettings(settings)
                                },
                                currentKdf = currentKdf,
                                onUpgradeKdfToArgon2id = { curPass, onResult ->
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            try {
                                                val bundle = repo.readEncryptedBundle() ?: return@withContext s.wrongPassword
                                                VaultCrypto.decryptBundleWithPassword(bundle, curPass)
                                                val newSalt = VaultCrypto.randomBytes(VaultCrypto.SALT_LENGTH)
                                                val newKdf = VaultCrypto.ARGON2ID_DEFAULTS
                                                val newKey = VaultCrypto.deriveKey(curPass, newSalt, newKdf)
                                                val savedBundle = repo.saveVault(vault, newKey, newSalt, newKdf)
                                                VaultSessionHolder.setUnlocked(newKey, newSalt, vault, settings.autoLockMinutes, newKdf)
                                                if (settings.autoBackupTreeUri.isNotBlank()) {
                                                    LocalBackupHelper.writeBackupToTree(applicationContext, settings.autoBackupTreeUri, savedBundle)
                                                }
                                                null
                                            } catch (_: Exception) {
                                                s.wrongPassword
                                            }
                                        }
                                        if (res == null) {
                                            currentKdf = VaultCrypto.ARGON2ID_DEFAULTS
                                            val hadBio = bioEnabled
                                            if (hadBio) {
                                                BiometricVaultHelper.disable(this@MainActivity)
                                                bioEnabled = false
                                            }
                                            toast(if (hadBio) s.kdfUpgradedBioToast else s.kdfUpgradedToast)
                                            val wd = vault.getWebdavConfig()
                                            if (wd.autoSync && wd.isConfigured()) {
                                                runWebdavSync(wd, silent = true)
                                            }
                                        }
                                        onResult(res)
                                    }
                                },
                                onChangeMasterPassword = { curPass, newPass, onResult ->
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            try {
                                                val bundle = repo.readEncryptedBundle() ?: return@withContext s.wrongPassword
                                                VaultCrypto.decryptBundleWithPassword(bundle, curPass)
                                                val newSalt = VaultCrypto.randomBytes(VaultCrypto.SALT_LENGTH)
                                                val newKdf = VaultCrypto.ARGON2ID_DEFAULTS
                                                val newKey = VaultCrypto.deriveKey(newPass, newSalt, newKdf)
                                                val savedBundle = repo.saveVault(vault, newKey, newSalt, newKdf)
                                                VaultSessionHolder.setUnlocked(newKey, newSalt, vault, settings.autoLockMinutes, newKdf)
                                                currentKdf = newKdf
                                                if (settings.autoBackupTreeUri.isNotBlank()) {
                                                    LocalBackupHelper.writeBackupToTree(applicationContext, settings.autoBackupTreeUri, savedBundle)
                                                }
                                                null
                                            } catch (_: Exception) {
                                                s.wrongPassword
                                            }
                                        }
                                        if (res == null) {
                                            if (bioEnabled) {
                                                BiometricVaultHelper.disable(this@MainActivity)
                                                bioEnabled = false
                                                val nk = VaultSessionHolder.aesKey
                                                val ns = VaultSessionHolder.salt
                                                if (nk != null && ns != null && bioAvailable) {
                                                    BiometricVaultHelper.enroll(
                                                        activity = this@MainActivity,
                                                        vaultAesKey = nk,
                                                        vaultSalt = ns,
                                                        title = s.bioTitle,
                                                        cancelText = s.cancel,
                                                        onSuccess = { bioEnabled = true },
                                                        onError = {}
                                                    )
                                                }
                                            }
                                            toast(s.masterChangedToast)
                                            val wd = vault.getWebdavConfig()
                                            if (wd.autoSync && wd.isConfigured()) {
                                                runWebdavSync(wd, silent = true)
                                            }
                                        }
                                        onResult(res)
                                    }
                                },
                                onSaveAliasConfig = { cfg ->
                                    persistVault(vault.withAliasConfig(cfg))
                                    toast(s.saveBtn)
                                },
                                onPickAutoBackupFolder = {
                                    autoBackupTreeLauncher.launch(null)
                                },
                                onRunAutoBackupNow = {
                                    val tree = settings.autoBackupTreeUri
                                    val key = VaultSessionHolder.aesKey
                                    val salt = VaultSessionHolder.salt
                                    if (tree.isNotBlank() && key != null && salt != null) {
                                        scope.launch {
                                            val ok = withContext(Dispatchers.IO) {
                                                val b = VaultCrypto.encryptJson(vault.toJson(), key, salt, VaultSessionHolder.kdfParams)
                                                LocalBackupHelper.writeBackupToTree(applicationContext, tree, b)
                                            }
                                            toast(if (ok) s.autoBackupSavedToast else "Backup error")
                                        }
                                    }
                                },
                                onDisableAutoBackup = {
                                    settings = settings.copy(autoBackupTreeUri = "")
                                    repo.saveSettings(settings)
                                    toast(s.autoBackupOffStatus)
                                },
                                onOpenImport = {
                                    importStatus = ""
                                    screen = Screen.IMPORT
                                },
                                onEnableBio = {
                                    val key = VaultSessionHolder.aesKey ?: return@SettingsScreen
                                    val salt = VaultSessionHolder.salt ?: return@SettingsScreen
                                    BiometricVaultHelper.enroll(
                                        activity = this@MainActivity,
                                        vaultAesKey = key,
                                        vaultSalt = salt,
                                        title = s.bioTitle,
                                        cancelText = s.cancel,
                                        onSuccess = {
                                            bioEnabled = true
                                            toast(s.bioEnabledMsg)
                                        },
                                        onError = { toast(it) }
                                    )
                                },
                                onDisableBio = {
                                    BiometricVaultHelper.disable(this@MainActivity)
                                    bioEnabled = false
                                    toast(s.bioDisable)
                                },
                                onToggleAutoCopyTotp = { enabled ->
                                    settings = settings.copy(autoCopyTotpOnFill = enabled)
                                    repo.saveSettings(settings)
                                },
                                onOpenAutofillSettings = {
                                    try {
                                        val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
                                            data = Uri.parse("package:$packageName")
                                        }
                                        startActivity(intent)
                                    } catch (_: Exception) {
                                        try {
                                            startActivity(Intent(Settings.ACTION_SETTINGS))
                                        } catch (_: Exception) {}
                                    }
                                },
                                onOpenPasskeySettings = {
                                    var opened = false
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                        try {
                                            val intent = Intent(Settings.ACTION_CREDENTIAL_PROVIDER).apply {
                                                data = Uri.parse("package:$packageName")
                                            }
                                            startActivity(intent)
                                            opened = true
                                        } catch (_: Exception) {}
                                    }
                                    if (!opened) {
                                        try {
                                            startActivity(Intent(Settings.ACTION_SYNC_SETTINGS))
                                            opened = true
                                        } catch (_: Exception) {}
                                    }
                                    if (!opened) {
                                        try {
                                            startActivity(Intent(Settings.ACTION_SETTINGS))
                                        } catch (_: Exception) {}
                                    }
                                },
                                onAddQuickTile = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        try {
                                            val sbm = getSystemService(StatusBarManager::class.java)
                                            sbm?.requestAddTileService(
                                                ComponentName(this@MainActivity, VaultKeyTileService::class.java),
                                                "SovKey",
                                                Icon.createWithResource(this@MainActivity, R.drawable.ic_tile_vaultkey),
                                                mainExecutor
                                            ) { resultCode ->
                                                when (resultCode) {
                                                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED,
                                                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                                        toast(s.quickTileAddedMsg)
                                                }
                                            }
                                        } catch (e: Exception) {
                                            toast(e.message ?: "Tile request failed")
                                        }
                                    } else {
                                        toast(s.quickTileHint)
                                    }
                                },
                                onSaveWebdav = { cfg ->
                                    persistVault(vault.withWebdavConfig(cfg), allowAutoSync = false)
                                    toast(s.saved)
                                    if (cfg.autoSync && cfg.isConfigured()) {
                                        runWebdavSync(cfg, silent = true)
                                    }
                                },
                                onSyncNow = { cfg, remotePass ->
                                    runWebdavSync(cfg, remotePass)
                                },
                                onOpenP2pSend = {
                                    val key = VaultSessionHolder.aesKey ?: return@SettingsScreen
                                    val salt = VaultSessionHolder.salt ?: return@SettingsScreen
                                    scope.launch {
                                        p2pPkg = withContext(Dispatchers.IO) {
                                            VaultSync.createCompactTransferPackage(vault, key, salt, 340)
                                        }
                                        screen = Screen.P2P_SEND
                                    }
                                },
                                onOpenP2pRecv = {
                                    pendingP2pChunk = ""
                                    p2pStatus = ""
                                    p2pBusy = false
                                    screen = Screen.P2P_RECV
                                },
                                onExportBackup = {
                                    val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                    exportBackupLauncher.launch("sovkey-backup-$date.skdb")
                                },
                                onSmartMergeFile = {
                                    mergeFileLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*"))
                                },
                                onVerifyBackupFile = {
                                    verifyBackupLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*"))
                                },
                                onOpenHealth = { hibpStatus = ""; healthBackScreen = Screen.SETTINGS; screen = Screen.HEALTH },
                                onOpenTrash = { screen = Screen.TRASH },
                                onWipeVault = {
                                    repo.deleteVault()
                                    BiometricVaultHelper.disable(this@MainActivity)
                                    bioEnabled = false
                                    vault = VaultData()
                                    screen = Screen.SETUP
                                }
                            )

                            Screen.P2P_SEND -> {
                                val pkg = p2pPkg
                                if (pkg == null) {
                                    screen = Screen.SETTINGS
                                } else {
                                    P2pSendScreen(
                                        s = s,
                                        pkg = pkg,
                                        onBack = { screen = Screen.SETTINGS },
                                        onCopyCode = { code ->
                                            ClipboardHelper.copy(this@MainActivity, "SovKeyTransfer", code, false, 0)
                                            toast(s.copied)
                                        }
                                    )
                                }
                            }

                            Screen.P2P_RECV -> P2pReceiveScreen(
                                s = s,
                                busy = p2pBusy,
                                statusMessage = p2pStatus,
                                initialRawChunk = pendingP2pChunk,
                                onBack = {
                                    pendingP2pChunk = ""
                                    screen = Screen.SETTINGS
                                },
                                onMergeChunks = { map, total, gz, ver, remotePass ->
                                    scope.launch {
                                        p2pBusy = true
                                        p2pStatus = ""
                                        val outcome = withContext(Dispatchers.IO) {
                                            VaultSync.reassembleAndDecryptTransfer(
                                                chunksMap = map,
                                                total = total,
                                                gz = gz,
                                                version = ver,
                                                localKey = VaultSessionHolder.aesKey,
                                                localSalt = VaultSessionHolder.salt,
                                                masterPassword = remotePass
                                            )
                                        }
                                        p2pBusy = false
                                        when (outcome) {
                                            is DecryptOutcome.NeedMasterPassword -> {
                                                p2pStatus = s.syncNeedPass
                                                toast(s.syncNeedPass)
                                            }
                                            is DecryptOutcome.Error -> {
                                                p2pStatus = outcome.message
                                                toast(outcome.message)
                                            }
                                            is DecryptOutcome.Success -> {
                                                val m = VaultSync.mergeVaults(vault, outcome.vault)
                                                persistVault(m.vault)
                                                toast("+${m.stats.added} / ↻${m.stats.updated}")
                                                screen = Screen.LIST
                                            }
                                        }
                                    }
                                }
                            )

                            Screen.HEALTH -> PasswordHealthScreen(
                                s = s,
                                items = vault.items,
                                showFavicons = settings.showFavicons,
                                hibpChecking = hibpChecking,
                                hibpStatus = hibpStatus,
                                onBack = { screen = healthBackScreen },
                                onRunHibp = {
                                    if (hibpChecking) return@PasswordHealthScreen
                                    scope.launch {
                                        hibpChecking = true
                                        hibpStatus = s.hibpChecking
                                        val res = withContext(Dispatchers.IO) {
                                            HibpChecker.checkVault(vault.items)
                                        }
                                        hibpChecking = false
                                        when (res) {
                                            is HibpOutcome.Error -> {
                                                hibpStatus = res.message
                                                toast(res.message)
                                            }
                                            is HibpOutcome.Success -> {
                                                var changed = false
                                                val updatedItems = vault.items.map { item ->
                                                    if (!item.isActive || item.isNote || item.password.isBlank()) {
                                                        item
                                                    } else {
                                                        val isB = res.breachedItemIds.contains(item.id)
                                                        if (item.hibpBreached != isB) {
                                                            changed = true
                                                            item.copy(hibpBreached = isB, updatedAt = System.currentTimeMillis())
                                                        } else item
                                                    }
                                                }
                                                if (changed) {
                                                    persistVault(vault.copy(items = updatedItems))
                                                }
                                                hibpStatus = if (res.breachedItemIds.isEmpty()) {
                                                    s.hibpCleanMsg
                                                } else {
                                                    "${s.hibpFoundPrefix} ${res.breachedItemIds.size}"
                                                }
                                                toast(hibpStatus)
                                            }
                                        }
                                    }
                                },
                                onSelectItem = { item ->
                                    selectedId = item.id
                                    screen = Screen.DETAIL
                                }
                            )

                            Screen.TRASH -> TrashScreen(
                                s = s,
                                trashedItems = vault.items.filter { !it.isActive }.sortedByDescending { it.deletedAt ?: 0L },
                                onBack = { screen = Screen.SETTINGS },
                                onRestore = { item ->
                                    val next = vault.items.map {
                                        if (it.id == item.id) it.copy(deletedAt = null, updatedAt = System.currentTimeMillis()) else it
                                    }
                                    persistVault(vault.copy(items = next))
                                    toast(s.restored)
                                },
                                onDeleteForever = { item ->
                                    val next = vault.items.filter { it.id != item.id }
                                    persistVault(vault.copy(items = next))
                                },
                                onEmptyTrash = {
                                    persistVault(vault.copy(items = vault.items.filter { it.isActive }))
                                    toast(s.trashEmptiedToast)
                                }
                            )
                        }
                    }
                }
            }
            }
        }
    }
}