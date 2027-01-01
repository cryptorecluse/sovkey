package dev.sovkey.app.autofill

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import dev.sovkey.app.biometric.BiometricVaultHelper
import dev.sovkey.app.crypto.VaultCrypto
import dev.sovkey.app.model.DomainMatcher
import dev.sovkey.app.model.PasswordHistoryEntry
import dev.sovkey.app.model.VaultData
import dev.sovkey.app.model.VaultItem
import dev.sovkey.app.storage.LocalBackupHelper
import dev.sovkey.app.storage.VaultRepository
import dev.sovkey.app.storage.VaultSessionHolder
import dev.sovkey.app.sync.SyncOutcome
import dev.sovkey.app.sync.VaultSync
import dev.sovkey.app.ui.AppStrings
import dev.sovkey.app.ui.VaultKeyTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class AutofillSaveActivity : FragmentActivity() {

    companion object {
        const val EXTRA_USERNAME = "vk_save_user"
        const val EXTRA_PASSWORD = "vk_save_pass"
        const val EXTRA_WEB_DOMAIN = "vk_save_web"
        const val EXTRA_PACKAGE_NAME = "vk_save_pkg"
    }

    private fun resolveAppLabel(pkgName: String?): String {
        if (pkgName.isNullOrBlank()) return ""
        return try {
            val ai = packageManager.getApplicationInfo(pkgName, 0)
            packageManager.getApplicationLabel(ai)?.toString().orEmpty()
        } catch (_: Exception) {
            pkgName.substringAfterLast('.')
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!VaultRepository(this).loadSettings().allowScreenshots) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }

        val initUser = intent.getStringExtra(EXTRA_USERNAME).orEmpty().trim()
        val initPass = intent.getStringExtra(EXTRA_PASSWORD).orEmpty()
        val webDomain = intent.getStringExtra(EXTRA_WEB_DOMAIN)?.trim()?.takeIf { it.isNotEmpty() }
        val pkgName = intent.getStringExtra(EXTRA_PACKAGE_NAME)?.trim()?.takeIf { it.isNotEmpty() }

        if (initPass.isBlank()) {
            setResult(Activity.RESULT_CANCELED)
            finish()
            return
        }

        val repo = VaultRepository(this)
        val settings = repo.loadSettings()
        val s = AppStrings.resolve(settings.language)
        val bioEnabled = BiometricVaultHelper.isEnabled(this)

        val defaultUrl = when {
            !webDomain.isNullOrBlank() -> "https://$webDomain"
            !pkgName.isNullOrBlank() && !DomainMatcher.isBrowserPackage(pkgName) -> "androidapp://$pkgName"
            else -> ""
        }
        val defaultName = when {
            !webDomain.isNullOrBlank() -> DomainMatcher.getBaseDomain(webDomain).substringBefore('.').replaceFirstChar { it.uppercaseChar() }
            !pkgName.isNullOrBlank() && !DomainMatcher.isBrowserPackage(pkgName) -> resolveAppLabel(pkgName).ifBlank { pkgName }
            else -> "Account"
        }

        setContent {
            VaultKeyTheme(themePref = settings.theme) {
                var unlocked by remember { mutableStateOf(VaultSessionHolder.isUnlocked()) }
                var masterPass by remember { mutableStateOf("") }
                var errorMsg by remember { mutableStateOf("") }
                var busy by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()

                fun triggerBio() {
                    BiometricVaultHelper.unlock(
                        activity = this@AutofillSaveActivity,
                        title = s.unlockTitle,
                        cancelText = s.cancel,
                        onSuccess = { key, salt ->
                            scope.launch {
                                busy = true
                                val ok = withContext(Dispatchers.IO) {
                                    try {
                                        val bundle = repo.readEncryptedBundle() ?: return@withContext false
                                        val data = VaultData.fromJson(VaultCrypto.decryptJson(bundle, key))
                                        VaultSessionHolder.setUnlocked(key, salt, data, settings.autoLockMinutes, bundle.kdfParams())
                                        true
                                    } catch (_: Exception) {
                                        false
                                    }
                                }
                                busy = false
                                if (ok) unlocked = true else errorMsg = s.wrongPassword
                            }
                        },
                        onError = { msg -> errorMsg = msg }
                    )
                }

                LaunchedEffect(Unit) {
                    if (!unlocked && bioEnabled) triggerBio()
                }

                Surface(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding(), color = MaterialTheme.colorScheme.background) {
                    if (!unlocked) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                            Spacer(Modifier.height(12.dp))
                            Text(s.autofillSaveTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(webDomain ?: pkgName ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(18.dp))
                            var showMasterPass by remember { mutableStateOf(false) }
                            OutlinedTextField(
                                value = masterPass,
                                onValueChange = { masterPass = it; errorMsg = "" },
                                label = { Text(s.masterPassword) },
                                visualTransformation = if (showMasterPass) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showMasterPass = !showMasterPass }) {
                                        Icon(if (showMasterPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (errorMsg.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Text(errorMsg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                            Spacer(Modifier.height(14.dp))
                            Button(
                                enabled = !busy && masterPass.isNotEmpty(),
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        errorMsg = ""
                                        val ok = withContext(Dispatchers.IO) {
                                            try {
                                                val bundle = repo.readEncryptedBundle() ?: return@withContext false
                                                val unlocked = VaultCrypto.decryptBundleWithPassword(bundle, masterPass)
                                                val data = VaultData.fromJson(unlocked.json)
                                                VaultSessionHolder.setUnlocked(unlocked.key, unlocked.salt, data, settings.autoLockMinutes, unlocked.kdfParams)
                                                if (unlocked.headerHealed) repo.saveVault(data, unlocked.key, unlocked.salt, unlocked.kdfParams)
                                                true
                                            } catch (_: Exception) {
                                                false
                                            }
                                        }
                                        busy = false
                                        if (ok) unlocked = true else errorMsg = s.wrongPassword
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(if (busy) "..." else s.unlockBtn) }
                            if (bioEnabled) {
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton(onClick = { triggerBio() }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Filled.Fingerprint, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(s.unlockBioBtn)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            TextButton(onClick = { setResult(Activity.RESULT_CANCELED); finish() }) { Text(s.cancel) }
                        }
                    } else {
                        val curVault = remember(unlocked) { VaultSessionHolder.vault ?: VaultData() }
                        val matchingItems = remember(curVault) {
                            curVault.items.filter { it.isActive && !it.isNote && DomainMatcher.matchesWebOrPackage(it, webDomain, pkgName) }
                        }
                        val bestExisting = remember(matchingItems) {
                            matchingItems.firstOrNull { initUser.isNotEmpty() && it.username.equals(initUser, ignoreCase = true) }
                                ?: matchingItems.firstOrNull()
                        }

                        var targetId by remember(bestExisting) { mutableStateOf(bestExisting?.id ?: "__new__") }
                        var targetMenuOpen by remember { mutableStateOf(false) }
                        var name by remember(bestExisting) { mutableStateOf(bestExisting?.name?.ifBlank { defaultName } ?: defaultName) }
                        var username by remember(bestExisting) { mutableStateOf(initUser.ifBlank { bestExisting?.username.orEmpty() }) }
                        var password by remember { mutableStateOf(initPass) }
                        var revealPass by remember { mutableStateOf(false) }

                        val selectedLabel = remember(targetId, matchingItems) {
                            if (targetId == "__new__") {
                                s.passkeyCreateNewOption
                            } else {
                                val it = matchingItems.firstOrNull { x -> x.id == targetId }
                                if (it != null) "${s.autofillUpdatePrefix}: ${it.name.ifBlank { defaultName }}" else s.passkeyCreateNewOption
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Filled.Save, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                                Column {
                                    Text(
                                        text = if (targetId == "__new__") s.autofillSaveTitle else s.autofillUpdateTitle,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = webDomain ?: pkgName ?: defaultUrl,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (matchingItems.isNotEmpty()) {
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    OutlinedTextField(
                                        value = selectedLabel,
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text(s.autofillSaveTargetLabel) },
                                        shape = RoundedCornerShape(12.dp),
                                        trailingIcon = {
                                            IconButton(onClick = { targetMenuOpen = true }) {
                                                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().clickable { targetMenuOpen = true }
                                    )
                                    DropdownMenu(expanded = targetMenuOpen, onDismissRequest = { targetMenuOpen = false }) {
                                        matchingItems.forEach { entry ->
                                            val sub = entry.username.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                                            DropdownMenuItem(
                                                text = { Text("${entry.name.ifBlank { defaultName }}$sub") },
                                                onClick = {
                                                    targetId = entry.id
                                                    name = entry.name.ifBlank { defaultName }
                                                    if (username.isBlank()) username = entry.username
                                                    targetMenuOpen = false
                                                }
                                            )
                                        }
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(s.passkeyCreateNewOption, fontWeight = FontWeight.SemiBold) },
                                            onClick = {
                                                targetId = "__new__"
                                                name = defaultName
                                                targetMenuOpen = false
                                            }
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(15.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedTextField(
                                        value = name,
                                        onValueChange = { name = it },
                                        label = { Text(s.fieldName) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = username,
                                        onValueChange = { username = it },
                                        label = { Text(s.fieldLogin) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = password,
                                        onValueChange = { password = it },
                                        label = { Text(s.fieldPassword) },
                                        visualTransformation = if (revealPass) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            IconButton(onClick = { revealPass = !revealPass }) {
                                                Icon(if (revealPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                                            }
                                        },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            if (errorMsg.isNotEmpty()) {
                                Text(errorMsg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }

                            Button(
                                enabled = !busy && password.isNotBlank(),
                                shape = RoundedCornerShape(12.dp),
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        errorMsg = ""
                                        try {
                                            withContext(Dispatchers.IO) {
                                                val key = VaultSessionHolder.aesKey ?: throw IllegalStateException("Vault locked")
                                                val salt = VaultSessionHolder.salt ?: throw IllegalStateException("Vault locked")
                                                val liveVault = VaultSessionHolder.vault ?: throw IllegalStateException("Vault empty")
                                                val now = System.currentTimeMillis()

                                                val nextVault = if (targetId != "__new__") {
                                                    val existing = liveVault.items.firstOrNull { it.id == targetId && it.isActive }
                                                    if (existing != null) {
                                                        val prevPass = existing.password
                                                        val nextHist = if (prevPass.isNotEmpty() && prevPass != password) {
                                                            (listOf(PasswordHistoryEntry(prevPass, now)) + existing.passwordHistory).take(5)
                                                        } else existing.passwordHistory
                                                        val urls = DomainMatcher.splitUrls(existing.url).toMutableList()
                                                        if (defaultUrl.isNotEmpty() && urls.none { it.equals(defaultUrl, ignoreCase = true) }) {
                                                            urls.add(defaultUrl)
                                                        }
                                                        val updated = existing.copy(
                                                            name = name.trim().ifBlank { existing.name },
                                                            url = urls.joinToString("\n"),
                                                            username = username.trim().ifBlank { existing.username },
                                                            password = password,
                                                            hibpBreached = if (prevPass == password) existing.hibpBreached else false,
                                                            passwordHistory = nextHist,
                                                            lastUsedAt = now,
                                                            updatedAt = now
                                                        )
                                                        liveVault.copy(items = liveVault.items.map { if (it.id == existing.id) updated else it })
                                                    } else liveVault
                                                } else {
                                                    val created = VaultItem(
                                                        id = UUID.randomUUID().toString(),
                                                        type = "login",
                                                        name = name.trim().ifBlank { defaultName },
                                                        url = defaultUrl,
                                                        username = username.trim(),
                                                        password = password,
                                                        lastUsedAt = now,
                                                        updatedAt = now
                                                    )
                                                    liveVault.copy(items = liveVault.items + created)
                                                }

                                                val bundle = repo.saveVault(nextVault, key, salt)
                                                VaultSessionHolder.vault = nextVault
                                                if (settings.autoBackupTreeUri.isNotBlank()) {
                                                    LocalBackupHelper.writeBackupToTree(applicationContext, settings.autoBackupTreeUri, bundle)
                                                }
                                                val wd = nextVault.getWebdavConfig()
                                                if (wd.autoSync && wd.isConfigured()) {
                                                    val syncOutcome = VaultSync.webdavSync(wd, nextVault, key, salt, "", VaultSessionHolder.kdfParams)
                                                    if (syncOutcome is SyncOutcome.Success) {
                                                        val activeKey = syncOutcome.adoptedKey ?: key
                                                        val activeSalt = syncOutcome.adoptedSalt ?: salt
                                                        val activeKdf = syncOutcome.adoptedKdf ?: VaultSessionHolder.kdfParams
                                                        val finalCfg = if (syncOutcome.updatedUrl.isNotBlank()) wd.copy(url = syncOutcome.updatedUrl) else wd
                                                        val latestLocal = VaultSessionHolder.vault ?: nextVault
                                                        val merged = if (latestLocal != nextVault) {
                                                            VaultSync.mergeVaults(latestLocal, syncOutcome.vault).vault.withWebdavConfig(finalCfg)
                                                        } else {
                                                            syncOutcome.vault.withWebdavConfig(finalCfg)
                                                        }
                                                        if (syncOutcome.changedLocal || finalCfg != nextVault.getWebdavConfig() || syncOutcome.adoptedKey != null || latestLocal != nextVault) {
                                                            val syncedBundle = repo.saveVault(merged, activeKey, activeSalt, activeKdf)
                                                            if (syncOutcome.adoptedKey != null && syncOutcome.adoptedSalt != null) {
                                                                VaultSessionHolder.setUnlocked(activeKey, activeSalt, merged, settings.autoLockMinutes, activeKdf)
                                                            } else {
                                                                VaultSessionHolder.vault = merged
                                                            }
                                                            if (settings.autoBackupTreeUri.isNotBlank()) {
                                                                LocalBackupHelper.writeBackupToTree(applicationContext, settings.autoBackupTreeUri, syncedBundle)
                                                            }
                                                        }
                                                        val updatedSettings = repo.loadSettings().copy(
                                                            lastSyncAt = syncOutcome.syncedAt,
                                                            lastSyncAdded = syncOutcome.stats.added,
                                                            lastSyncUpdated = syncOutcome.stats.updated
                                                        )
                                                        repo.saveSettings(updatedSettings)
                                                    }
                                                }
                                            }
                                            Toast.makeText(applicationContext, s.autofillSavedToast, Toast.LENGTH_SHORT).show()
                                            setResult(Activity.RESULT_OK)
                                            finish()
                                        } catch (e: Exception) {
                                            busy = false
                                            errorMsg = e.message ?: "Save failed"
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Text(if (busy) "..." else s.saveBtn, fontWeight = FontWeight.SemiBold)
                            }

                            OutlinedButton(
                                shape = RoundedCornerShape(12.dp),
                                onClick = { setResult(Activity.RESULT_CANCELED); finish() },
                                modifier = Modifier.fillMaxWidth().height(46.dp)
                            ) {
                                Text(s.cancel)
                            }
                        }
                    }
                }
            }
        }
    }
}
