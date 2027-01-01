package dev.sovkey.app.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sovkey.app.BuildConfig
import dev.sovkey.app.crypto.KdfParams
import dev.sovkey.app.crypto.VaultCrypto
import dev.sovkey.app.model.AliasConfig
import dev.sovkey.app.model.AppSettings
import dev.sovkey.app.model.DomainMatcher
import dev.sovkey.app.model.VaultItem
import dev.sovkey.app.model.AttachmentUtils
import dev.sovkey.app.model.WebdavConfig
import dev.sovkey.app.sync.TransferPackage
import dev.sovkey.app.storage.ClipboardHelper
import dev.sovkey.app.storage.LocalBackupHelper
import dev.sovkey.app.sync.VaultSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    s: AppStrings,
    settings: AppSettings,
    webdavConfig: WebdavConfig,
    aliasConfig: AliasConfig,
    bioAvailable: Boolean,
    bioEnabled: Boolean,
    syncing: Boolean,
    syncStatusText: String,
    needSyncRemotePass: Boolean,
    trashCount: Int,
    healthIssueCount: Int,
    attachmentCount: Int = 0,
    attachmentBytes: Long = 0L,
    needsBackupReminder: Boolean = false,
    onBack: () -> Unit,
    onChangeTheme: (String) -> Unit,
    onChangeLanguage: (String) -> Unit,
    onToggleFavicons: (Boolean) -> Unit,
    onToggleHideTotp: (Boolean) -> Unit,
    onToggleCompactCards: (Boolean) -> Unit,
    onToggleFavoritesStrip: (Boolean) -> Unit,
    onChangeAutoLock: (Int) -> Unit,
    onChangeClipboardClear: (Int) -> Unit,
    onPrintEmergencySheet: () -> Unit,
    onVerifyAndExportPlain: (String, String, (String?) -> Unit) -> Unit,
    onToggleLockScreenOff: (Boolean) -> Unit,
    onToggleRequireBioPasskey: (Boolean) -> Unit,
    onToggleAllowScreenshots: (Boolean) -> Unit,
    currentKdf: KdfParams = VaultCrypto.ARGON2ID_DEFAULTS,
    onUpgradeKdfToArgon2id: (String, (String?) -> Unit) -> Unit = { _, done -> done("Not supported") },
    onChangeMasterPassword: (String, String, (String?) -> Unit) -> Unit,
    onSaveAliasConfig: (AliasConfig) -> Unit,
    onPickAutoBackupFolder: () -> Unit,
    onRunAutoBackupNow: () -> Unit,
    onDisableAutoBackup: () -> Unit,
    onOpenImport: () -> Unit,
    onEnableBio: () -> Unit,
    onDisableBio: () -> Unit,
    onOpenAutofillSettings: () -> Unit,
    onOpenPasskeySettings: () -> Unit,
    onAddQuickTile: () -> Unit,
    onToggleAutoCopyTotp: (Boolean) -> Unit,
    onSaveWebdav: (WebdavConfig) -> Unit,
    onSyncNow: (WebdavConfig, String) -> Unit,
    onOpenP2pSend: () -> Unit,
    onOpenP2pRecv: () -> Unit,
    onExportBackup: () -> Unit,
    onSmartMergeFile: () -> Unit,
    onVerifyBackupFile: () -> Unit = {},
    onOpenHealth: () -> Unit,
    onOpenTrash: () -> Unit,
    onWipeVault: () -> Unit
) {
    var tab by remember { mutableStateOf("general") } // general, security, sync
    var preset by remember(webdavConfig) {
        val raw = webdavConfig.preset.ifBlank { "off" }
        val normalized = when (raw) {
            "off", "github_gist", "custom" -> raw
            else -> "custom"
        }
        mutableStateOf(normalized)
    }
    var wdUrl by remember(webdavConfig) { mutableStateOf(webdavConfig.url) }
    var wdUser by remember(webdavConfig) { mutableStateOf(webdavConfig.username) }
    var wdPass by remember(webdavConfig) { mutableStateOf(webdavConfig.password) }
    var wdAuto by remember(webdavConfig) { mutableStateOf(webdavConfig.autoSync) }
    var remoteMaster by remember { mutableStateOf("") }
    var presetMenu by remember { mutableStateOf(false) }
    var showWipeDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showChangeMasterDialog by remember { mutableStateOf(false) }
    var showUpgradeKdfDialog by remember { mutableStateOf(false) }
    var upgradeKdfPass by remember { mutableStateOf("") }
    var showUpgradeKdfPass by remember { mutableStateOf(false) }
    var upgradeKdfErr by remember { mutableStateOf("") }
    var upgradeKdfBusy by remember { mutableStateOf(false) }
    var curMasterInput by remember { mutableStateOf("") }
    var newMasterInput by remember { mutableStateOf("") }
    var confirmMasterInput by remember { mutableStateOf("") }
    var masterErr by remember { mutableStateOf("") }
    var masterBusy by remember { mutableStateOf(false) }
    var showPlainExportDialog by remember { mutableStateOf(false) }
    var exportMasterInput by remember { mutableStateOf("") }
    var exportErr by remember { mutableStateOf("") }
    var exportBusy by remember { mutableStateOf(false) }

    var aliasProv by remember(aliasConfig) { mutableStateOf(aliasConfig.provider.ifBlank { "off" }) }
    var aliasKey by remember(aliasConfig) { mutableStateOf(aliasConfig.apiKey) }
    var aliasMenu by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var showWdPass by remember { mutableStateOf(false) }
    var showRemoteMaster by remember { mutableStateOf(false) }
    var showAliasKey by remember { mutableStateOf(false) }
    var showCurMaster by remember { mutableStateOf(false) }
    var showNewMaster by remember { mutableStateOf(false) }
    var showConfirmMaster by remember { mutableStateOf(false) }
    var showExportMaster by remember { mutableStateOf(false) }
    var showPairQrDialog by remember { mutableStateOf(false) }

    val presets = listOf(
        "off" to s.syncOff,
        "github_gist" to s.syncPresetGithub,
        "custom" to s.syncPresetCustom
    )

    if (showLanguageDialog) {
        var langQuery by remember { mutableStateOf("") }
        val detectedAutoName = remember { AppStrings.nativeNameFor(AppStrings.detectSystemCode()) }
        val filteredLanguages = remember(langQuery) {
            val q = langQuery.trim().lowercase()
            if (q.isEmpty()) {
                AppStrings.SUPPORTED_LANGUAGES
            } else {
                AppStrings.SUPPORTED_LANGUAGES.filter { opt ->
                    opt.nativeName.lowercase().contains(q) ||
                        opt.englishName.lowercase().contains(q) ||
                        opt.code.lowercase().contains(q)
                }
            }
        }
        val showAutoOption = remember(langQuery, s.langAuto, detectedAutoName) {
            val q = langQuery.trim().lowercase()
            q.isEmpty() ||
                "auto".contains(q) ||
                "system".contains(q) ||
                s.langAuto.lowercase().contains(q) ||
                detectedAutoName.lowercase().contains(q)
        }

        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(s.langPickerTitle, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = langQuery,
                        onValueChange = { langQuery = it },
                        placeholder = { Text(s.langSearchHint) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(19.dp)) },
                        trailingIcon = {
                            if (langQuery.isNotEmpty()) {
                                IconButton(onClick = { langQuery = "" }) {
                                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                    ) {
                        if (showAutoOption) {
                            item(key = "auto") {
                                val selected = settings.language.isBlank() || settings.language == "auto"
                                Surface(
                                    shape = RoundedCornerShape(11.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onChangeLanguage("auto")
                                            showLanguageDialog = false
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${s.langAuto} ($detectedAutoName)",
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = s.themeAuto,
                                                fontSize = 11.5.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (selected) {
                                            Icon(
                                                Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        items(filteredLanguages, key = { it.code }) { opt ->
                            val selected = settings.language.equals(opt.code, ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onChangeLanguage(opt.code)
                                        showLanguageDialog = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = opt.nativeName,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${opt.englishName} • ${opt.code}",
                                            fontSize = 11.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) { Text(s.close) }
            }
        )
    }

    if (showPairQrDialog && preset == "github_gist" && wdPass.isNotBlank()) {
        val pairCode = remember(wdUrl, wdPass) { VaultSync.buildGithubPairCode(wdUrl, wdPass) }
        val pairQrBmp = remember(pairCode) {
            if (pairCode.isNotEmpty()) VaultSync.generateQrBitmap(pairCode, 520) else null
        }
        AlertDialog(
            onDismissRequest = { showPairQrDialog = false },
            title = { Text(s.pairDeviceTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (pairQrBmp != null) {
                        Surface(shape = RoundedCornerShape(14.dp), color = Color.White) {
                            Image(
                                bitmap = pairQrBmp.asImageBitmap(),
                                contentDescription = "GitHub Gist Pair QR",
                                modifier = Modifier.size(230.dp).padding(10.dp)
                            )
                        }
                    }
                    Text(
                        text = s.pairDeviceHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.Amber
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    ClipboardHelper.copy(
                        context = context,
                        label = "SovKey Pair",
                        text = pairCode,
                        sensitive = true,
                        clearAfterSeconds = settings.clipboardClearSeconds
                    )
                    android.widget.Toast.makeText(context, s.pairCodeCopiedToast, android.widget.Toast.LENGTH_SHORT).show()
                }) { Text(s.pairCopyCodeBtn) }
            },
            dismissButton = {
                TextButton(onClick = { showPairQrDialog = false }) { Text(s.close) }
            }
        )
    }

    if (showWipeDialog) {
        AlertDialog(
            onDismissRequest = { showWipeDialog = false },
            title = { Text(s.wipeVaultBtn) },
            text = { Text(s.wipeConfirm) },
            confirmButton = {
                TextButton(onClick = { showWipeDialog = false; onWipeVault() }) {
                    Text(s.deleteForeverBtn, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showWipeDialog = false }) { Text(s.cancel) }
            }
        )
    }

    if (showUpgradeKdfDialog) {
        AlertDialog(
            onDismissRequest = { if (!upgradeKdfBusy) showUpgradeKdfDialog = false },
            title = { Text(s.kdfUpgradeTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s.kdfUpgradeDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = upgradeKdfPass,
                        onValueChange = { upgradeKdfPass = it; upgradeKdfErr = "" },
                        label = { Text(s.currentMasterLabel) },
                        visualTransformation = if (showUpgradeKdfPass) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showUpgradeKdfPass = !showUpgradeKdfPass }) {
                                Icon(if (showUpgradeKdfPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (upgradeKdfErr.isNotEmpty()) {
                        Text(upgradeKdfErr, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !upgradeKdfBusy && upgradeKdfPass.isNotEmpty(),
                    onClick = {
                        upgradeKdfBusy = true
                        upgradeKdfErr = ""
                        onUpgradeKdfToArgon2id(upgradeKdfPass) { err ->
                            upgradeKdfBusy = false
                            if (err == null) {
                                upgradeKdfPass = ""
                                showUpgradeKdfDialog = false
                            } else {
                                upgradeKdfErr = err
                            }
                        }
                    }
                ) { Text(if (upgradeKdfBusy) "..." else s.kdfUpgradeBtn, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(enabled = !upgradeKdfBusy, onClick = { showUpgradeKdfDialog = false }) { Text(s.cancel) }
            }
        )
    }

    if (showChangeMasterDialog) {
        AlertDialog(
            onDismissRequest = { if (!masterBusy) showChangeMasterDialog = false },
            title = { Text(s.changeMasterTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = curMasterInput,
                        onValueChange = { curMasterInput = it; masterErr = "" },
                        label = { Text(s.currentMasterLabel) },
                        visualTransformation = if (showCurMaster) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showCurMaster = !showCurMaster }) {
                                Icon(if (showCurMaster) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newMasterInput,
                        onValueChange = { newMasterInput = it; masterErr = "" },
                        label = { Text(s.newMasterLabel) },
                        visualTransformation = if (showNewMaster) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showNewMaster = !showNewMaster }) {
                                Icon(if (showNewMaster) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmMasterInput,
                        onValueChange = { confirmMasterInput = it; masterErr = "" },
                        label = { Text(s.confirmPassword) },
                        visualTransformation = if (showConfirmMaster) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showConfirmMaster = !showConfirmMaster }) {
                                Icon(if (showConfirmMaster) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (masterErr.isNotEmpty()) {
                        Text(masterErr, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !masterBusy,
                    onClick = {
                        when {
                            curMasterInput.isEmpty() -> masterErr = s.wrongPassword
                            newMasterInput.length < 8 -> masterErr = s.min8Chars
                            newMasterInput != confirmMasterInput -> masterErr = s.passMismatch
                            else -> {
                                masterBusy = true
                                masterErr = ""
                                onChangeMasterPassword(curMasterInput, newMasterInput) { err ->
                                    masterBusy = false
                                    if (err == null) {
                                        curMasterInput = ""
                                        newMasterInput = ""
                                        confirmMasterInput = ""
                                        showChangeMasterDialog = false
                                    } else {
                                        masterErr = err
                                    }
                                }
                            }
                        }
                    }
                ) { Text(if (masterBusy) "..." else s.saveBtn) }
            },
            dismissButton = {
                TextButton(enabled = !masterBusy, onClick = { showChangeMasterDialog = false }) { Text(s.cancel) }
            }
        )
    }

    if (showPlainExportDialog) {
        AlertDialog(
            onDismissRequest = { if (!exportBusy) showPlainExportDialog = false },
            title = { Text(s.plainExportTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.plainExportWarn, style = MaterialTheme.typography.bodySmall, color = VaultColors.Amber)
                    OutlinedTextField(
                        value = exportMasterInput,
                        onValueChange = { exportMasterInput = it; exportErr = "" },
                        label = { Text(s.masterPassword) },
                        visualTransformation = if (showExportMaster) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showExportMaster = !showExportMaster }) {
                                Icon(if (showExportMaster) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (exportErr.isNotEmpty()) {
                        Text(exportErr, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            enabled = !exportBusy && exportMasterInput.isNotEmpty(),
                            shape = RoundedCornerShape(10.dp),
                            onClick = {
                                exportBusy = true
                                exportErr = ""
                                onVerifyAndExportPlain(exportMasterInput, "csv") { err ->
                                    exportBusy = false
                                    if (err == null) {
                                        exportMasterInput = ""
                                        showPlainExportDialog = false
                                    } else {
                                        exportErr = err
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text(s.exportCsvBtn, maxLines = 1) }
                        OutlinedButton(
                            enabled = !exportBusy && exportMasterInput.isNotEmpty(),
                            shape = RoundedCornerShape(10.dp),
                            onClick = {
                                exportBusy = true
                                exportErr = ""
                                onVerifyAndExportPlain(exportMasterInput, "json") { err ->
                                    exportBusy = false
                                    if (err == null) {
                                        exportMasterInput = ""
                                        showPlainExportDialog = false
                                    } else {
                                        exportErr = err
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text(s.exportJsonBtn, maxLines = 1) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(enabled = !exportBusy, onClick = { showPlainExportDialog = false }) { Text(s.cancel) }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(s.settingsTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(horizontal = 16.dp)
        ) {
            // 3-Tab Segmented Switcher (strictly aligned with PC VaultKey)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        "general" to s.settingsTabGeneral,
                        "security" to s.settingsTabSecurity,
                        "sync" to s.settingsTabSync
                    ).forEach { (id, label) ->
                        val active = tab == id
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { tab = id }
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 13.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (tab == "general") {
                    SettingsCard {
                        Text(s.appearanceSection, fontWeight = FontWeight.Bold)
                        Text(s.themeLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = settings.theme == "auto", onClick = { onChangeTheme("auto") }, label = { Text(s.themeAuto) })
                            FilterChip(selected = settings.theme == "dark", onClick = { onChangeTheme("dark") }, label = { Text(s.themeDark) })
                            FilterChip(selected = settings.theme == "light", onClick = { onChangeTheme("light") }, label = { Text(s.themeLight) })
                        }
                        Text(s.languageLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showLanguageDialog = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        Icons.Filled.Language,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = AppStrings.displayLabel(settings.language, s.langAuto),
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "24 • ${AppStrings.resolveCode(settings.language)}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Icon(
                                    Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(s.showFaviconsLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Switch(checked = settings.showFavicons, onCheckedChange = onToggleFavicons)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(s.hideTotpLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Switch(checked = settings.hideTotpCodes, onCheckedChange = onToggleHideTotp)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(s.compactCardsLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Switch(checked = settings.compactCards, onCheckedChange = onToggleCompactCards)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(s.favoritesStripLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Switch(checked = settings.showFavoritesStrip, onCheckedChange = onToggleFavoritesStrip)
                        }
                        Text(s.autoLockLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(5 to "5", 15 to "15", 30 to "30", 0 to s.autoLockNever).forEach { (mins, lbl) ->
                                FilterChip(
                                    selected = settings.autoLockMinutes == mins,
                                    onClick = { onChangeAutoLock(mins) },
                                    label = { Text(lbl) }
                                )
                            }
                        }
                    }

                    SettingsCard {
                        Text(s.aliasSectionTitle, fontWeight = FontWeight.Bold)
                        val aliasOptions = listOf("off" to s.syncOff, "simplelogin" to "SimpleLogin", "addy" to "Addy.io")
                        Box {
                            OutlinedTextField(
                                value = aliasOptions.firstOrNull { it.first == aliasProv }?.second ?: s.syncOff,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(s.aliasProviderLabel) },
                                shape = RoundedCornerShape(12.dp),
                                trailingIcon = {
                                    IconButton(onClick = { aliasMenu = true }) {
                                        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().clickable { aliasMenu = true }
                            )
                            DropdownMenu(expanded = aliasMenu, onDismissRequest = { aliasMenu = false }) {
                                aliasOptions.forEach { (code, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        onClick = {
                                            aliasProv = code
                                            aliasMenu = false
                                            if (code == "off") onSaveAliasConfig(AliasConfig("off", ""))
                                        }
                                    )
                                }
                            }
                        }
                        if (aliasProv != "off") {
                            OutlinedTextField(
                                value = aliasKey,
                                onValueChange = { aliasKey = it },
                                label = { Text(s.aliasKeyLabel) },
                                visualTransformation = if (showAliasKey) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showAliasKey = !showAliasKey }) {
                                        Icon(if (showAliasKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                shape = RoundedCornerShape(11.dp),
                                onClick = { onSaveAliasConfig(AliasConfig(aliasProv, aliasKey.trim())) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(s.saveBtn) }
                        }
                    }
                }

                if (tab == "security") {
                    SettingsCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(s.healthCardTitle, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (healthIssueCount == 0) VaultColors.Emerald.copy(alpha = 0.16f) else VaultColors.Amber.copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = if (healthIssueCount == 0) "OK" else "$healthIssueCount",
                                    color = if (healthIssueCount == 0) VaultColors.EmeraldBright else VaultColors.Amber,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(s.healthCardDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = onOpenHealth, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(s.healthOpenBtn)
                        }
                    }
                    if (bioAvailable) {
                        SettingsCard {
                            Text(s.bioTitle, fontWeight = FontWeight.Bold)
                            if (bioEnabled) {
                                Text(s.bioEnabledMsg, style = MaterialTheme.typography.bodySmall, color = VaultColors.EmeraldBright)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onEnableBio, shape = RoundedCornerShape(11.dp), modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Filled.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(s.bioEnable)
                                }
                                if (bioEnabled) {
                                    OutlinedButton(onClick = onDisableBio, shape = RoundedCornerShape(11.dp)) {
                                        Text(s.bioDisable)
                                    }
                                }
                            }
                        }
                    }

                    SettingsCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(s.lockScreenOffLabel, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                Text(s.lockScreenOffDesc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = settings.lockOnScreenOff, onCheckedChange = onToggleLockScreenOff)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(s.requireBioPasskeyLabel, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                Text(s.requireBioPasskeyDesc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = settings.requireBioOnPasskey, onCheckedChange = onToggleRequireBioPasskey)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(s.allowScreenshotsLabel, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                Text(s.allowScreenshotsDesc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = settings.allowScreenshots, onCheckedChange = onToggleAllowScreenshots)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Text(s.clipboardClearLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(15 to "15${s.secSuffix}", 30 to "30${s.secSuffix}", 60 to "60${s.secSuffix}", 0 to s.autoLockNever).forEach { (secs, lbl) ->
                                FilterChip(
                                    selected = settings.clipboardClearSeconds == secs,
                                    onClick = { onChangeClipboardClear(secs) },
                                    label = { Text(lbl) }
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(
                                1.dp,
                                if (currentKdf.isArgon2id) VaultColors.Emerald.copy(alpha = 0.45f) else VaultColors.Amber.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(s.kdfLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = if (currentKdf.isArgon2id) "Argon2id (v2 · ${currentKdf.memoryKiB / 1024} MB)" else "PBKDF2-SHA256 (v1)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (currentKdf.isArgon2id) VaultColors.EmeraldBright else VaultColors.Amber
                                    )
                                }
                                if (!currentKdf.isArgon2id) {
                                    Button(
                                        onClick = {
                                            upgradeKdfPass = ""
                                            upgradeKdfErr = ""
                                            showUpgradeKdfDialog = true
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(s.kdfUpgradeBtn)
                                    }
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { masterErr = ""; showChangeMasterDialog = true },
                            shape = RoundedCornerShape(11.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Password, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(s.changeMasterBtn)
                        }
                        FilledTonalButton(
                            onClick = onPrintEmergencySheet,
                            shape = RoundedCornerShape(11.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(s.emergencySheetBtn)
                        }
                        Text(s.emergencySheetDesc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    SettingsCard {
                        Text(s.autofillSection, fontWeight = FontWeight.Bold)
                        Text(s.autofillDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(s.autoCopyTotpLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Switch(checked = settings.autoCopyTotpOnFill, onCheckedChange = onToggleAutoCopyTotp)
                        }
                        Button(onClick = onOpenPasskeySettings, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(s.openPasskeySettingsBtn)
                        }
                        OutlinedButton(onClick = onOpenAutofillSettings, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(s.openAutofillSettings)
                        }
                        FilledTonalButton(onClick = onAddQuickTile, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(s.addQuickTileBtn)
                        }
                        Text(s.quickTileHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(s.browserAutofillHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                if (tab == "sync") {
                    if (needsBackupReminder) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = VaultColors.Amber.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, VaultColors.Amber.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(s.backupReminderTitle, fontWeight = FontWeight.Bold, color = VaultColors.Amber)
                                Text(s.backupReminderDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                                Button(
                                    onClick = onExportBackup,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(s.backupReminderAction) }
                            }
                        }
                    }
                    SettingsCard {
                        Text(s.syncSection, fontWeight = FontWeight.Bold)
                        Box {
                            OutlinedTextField(
                                value = presets.firstOrNull { it.first == preset }?.second ?: s.syncOff,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(s.syncPresetLabel) },
                                shape = RoundedCornerShape(12.dp),
                                trailingIcon = {
                                    IconButton(onClick = { presetMenu = true }) {
                                        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().clickable { presetMenu = true }
                            )
                            DropdownMenu(expanded = presetMenu, onDismissRequest = { presetMenu = false }) {
                                presets.forEach { (code, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        onClick = {
                                            preset = code
                                            presetMenu = false
                                            if (code == "off") {
                                                onSaveWebdav(WebdavConfig())
                                            } else if (code == "github_gist") {
                                                if (wdUrl.startsWith("http", ignoreCase = true) && !wdUrl.contains("gist.github.com")) {
                                                    wdUrl = ""
                                                }
                                                if (webdavConfig.preset == "off" || webdavConfig.preset.isBlank()) {
                                                    wdAuto = true
                                                }
                                            } else if (code == "custom") {
                                                val trimmedUrl = wdUrl.trim()
                                                if (trimmedUrl.contains("gist.github.com") || Regex("^[a-fA-F0-9]{10,64}$").matches(trimmedUrl)) {
                                                    wdUrl = ""
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        if (preset != "off") {
                            val isGist = preset == "github_gist"
                            if (isGist) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.09f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(s.syncGistHint, style = MaterialTheme.typography.bodySmall)
                                        FilledTonalButton(
                                            shape = RoundedCornerShape(10.dp),
                                            onClick = {
                                                try {
                                                    uriHandler.openUri("https://github.com/settings/tokens/new?scopes=gist&description=SovKey+Sync")
                                                } catch (_: Exception) {}
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) { Text(s.syncGistCreateTokenBtn) }
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = wdUrl,
                                onValueChange = { wdUrl = it },
                                label = { Text(if (isGist) s.syncGistIdLabel else s.syncUrlLabel) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (!isGist) {
                                OutlinedTextField(
                                    value = wdUser,
                                    onValueChange = { wdUser = it },
                                    label = { Text(s.syncUserLabel) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            OutlinedTextField(
                                value = wdPass,
                                onValueChange = { raw ->
                                    if (isGist) {
                                        val parsed = VaultSync.parseGithubPairCode(raw)
                                        if (parsed != null) {
                                            wdPass = parsed.second
                                            if (parsed.first.isNotEmpty()) wdUrl = parsed.first
                                            android.widget.Toast.makeText(context, s.pairCodeAppliedToast, android.widget.Toast.LENGTH_SHORT).show()
                                        } else {
                                            wdPass = raw
                                        }
                                    } else {
                                        wdPass = raw
                                    }
                                },
                                label = { Text(if (isGist) s.syncGistTokenLabel else s.syncPassLabel) },
                                visualTransformation = if (showWdPass) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showWdPass = !showWdPass }) {
                                        Icon(
                                            if (showWdPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                            contentDescription = null
                                        )
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(s.syncAutoLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                Switch(checked = wdAuto, onCheckedChange = { wdAuto = it })
                            }
                            if (needSyncRemotePass) {
                                OutlinedTextField(
                                    value = remoteMaster,
                                    onValueChange = { remoteMaster = it },
                                    label = { Text(s.syncNeedPass) },
                                    visualTransformation = if (showRemoteMaster) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(onClick = { showRemoteMaster = !showRemoteMaster }) {
                                            Icon(if (showRemoteMaster) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                                        }
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    shape = RoundedCornerShape(11.dp),
                                    onClick = {
                                        onSaveWebdav(WebdavConfig(preset, wdUrl.trim(), if (preset == "github_gist") "" else wdUser.trim(), wdPass.trim(), wdAuto))
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text(s.syncSaveBtn) }
                                Button(
                                    enabled = !syncing,
                                    shape = RoundedCornerShape(11.dp),
                                    onClick = {
                                        onSyncNow(WebdavConfig(preset, wdUrl.trim(), if (preset == "github_gist") "" else wdUser.trim(), wdPass.trim(), wdAuto), remoteMaster)
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text(if (syncing) "..." else s.syncNowBtn) }
                            }
                            if (isGist && wdPass.isNotBlank()) {
                                FilledTonalButton(
                                    shape = RoundedCornerShape(11.dp),
                                    onClick = { showPairQrDialog = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(s.pairDeviceBtn)
                                }
                            }
                            val statusLine = syncStatusText.ifBlank {
                                if (settings.lastSyncAt > 0L) {
                                    val fmt = SimpleDateFormat("HH:mm dd.MM", Locale.getDefault()).format(Date(settings.lastSyncAt))
                                    "${s.syncDone} $fmt (+${settings.lastSyncAdded} / ↻${settings.lastSyncUpdated})"
                                } else s.syncNever
                            }
                            Text(statusLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    SettingsCard {
                        Text(s.p2pSection, fontWeight = FontWeight.Bold)
                        Text(s.p2pDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onOpenP2pRecv, shape = RoundedCornerShape(11.dp), modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(s.p2pRecvBtn, maxLines = 1)
                            }
                            OutlinedButton(onClick = onOpenP2pSend, shape = RoundedCornerShape(11.dp), modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(s.p2pSendBtn, maxLines = 1)
                            }
                        }
                    }

                    SettingsCard {
                        Text(s.autoBackupTitle, fontWeight = FontWeight.Bold)
                        Text(s.autoBackupDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val folderLabel = if (settings.autoBackupTreeUri.isNotBlank()) {
                            LocalBackupHelper.folderDisplayName(settings.autoBackupTreeUri)
                        } else s.autoBackupOffStatus
                        Text(
                            text = folderLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (settings.autoBackupTreeUri.isNotBlank()) VaultColors.EmeraldBright else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onPickAutoBackupFolder, shape = RoundedCornerShape(11.dp), modifier = Modifier.weight(1f)) {
                                Text(s.autoBackupPickBtn, maxLines = 1)
                            }
                            if (settings.autoBackupTreeUri.isNotBlank()) {
                                OutlinedButton(onClick = onRunAutoBackupNow, shape = RoundedCornerShape(11.dp), modifier = Modifier.weight(1f)) {
                                    Text(s.autoBackupNowBtn, maxLines = 1)
                                }
                            }
                        }
                        if (settings.autoBackupTreeUri.isNotBlank()) {
                            TextButton(onClick = onDisableAutoBackup, modifier = Modifier.fillMaxWidth()) {
                                Text(s.autoBackupDisableBtn, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    SettingsCard {
                        Text(s.dataSection, fontWeight = FontWeight.Bold)
                        Button(onClick = onOpenImport, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(s.importBtn)
                        }
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(s.storageCardTitle, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "$attachmentCount · ${AttachmentUtils.formatSize(attachmentBytes)} / ${AttachmentUtils.formatSize(AttachmentUtils.MAX_VAULT_BYTES)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                val frac = (attachmentBytes.toFloat() / AttachmentUtils.MAX_VAULT_BYTES.toFloat()).coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { frac },
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp)),
                                    color = when {
                                        frac >= 0.9f -> MaterialTheme.colorScheme.error
                                        frac >= 0.7f -> VaultColors.Amber
                                        else -> VaultColors.Cobalt
                                    }
                                )
                            }
                        }
                        OutlinedButton(onClick = onExportBackup, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(s.exportBackupBtn)
                        }
                        OutlinedButton(
                            onClick = { exportErr = ""; exportMasterInput = ""; showPlainExportDialog = true },
                            shape = RoundedCornerShape(11.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(s.plainExportBtn)
                        }
                        OutlinedButton(onClick = onVerifyBackupFile, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(s.verifyBackupBtn)
                        }
                        OutlinedButton(onClick = onSmartMergeFile, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(s.smartMergeFileBtn)
                        }
                        OutlinedButton(onClick = onOpenTrash, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
                            Text("${s.trashBtn} ($trashCount)")
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        TextButton(onClick = { showWipeDialog = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(s.wipeVaultBtn, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                Text(
                    text = "SovKey v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Argon2id + AES-256-GCM · MIT",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun P2pSendScreen(
    s: AppStrings,
    pkg: TransferPackage,
    onBack: () -> Unit,
    onCopyCode: (String) -> Unit
) {
    var frameIdx by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(pkg.total > 1) }

    LaunchedEffect(playing, pkg.total) {
        while (playing && pkg.total > 1) {
            delay(450L)
            frameIdx = (frameIdx + 1) % pkg.total
        }
    }

    val currentChunk = pkg.chunks[frameIdx.coerceIn(0, pkg.chunks.lastIndex)]
    val qrBitmap = remember(currentChunk) { VaultSync.generateQrBitmap(currentChunk, 600) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(s.p2pSendTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = "QR",
                    modifier = Modifier.size(280.dp).padding(10.dp)
                )
            }
            Text("${frameIdx + 1} / ${pkg.total}", fontWeight = FontWeight.Bold)
            if (pkg.total > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = {
                        playing = false
                        frameIdx = (frameIdx - 1 + pkg.total) % pkg.total
                    }) { Text("◀") }
                    OutlinedButton(onClick = { playing = !playing }) {
                        Text(if (playing) "⏸" else "▶")
                    }
                    OutlinedButton(onClick = {
                        playing = false
                        frameIdx = (frameIdx + 1) % pkg.total
                    }) { Text("▶") }
                }
            }
            Button(
                shape = RoundedCornerShape(12.dp),
                onClick = { onCopyCode(pkg.fullText) },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(s.p2pCopyCode)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun P2pReceiveScreen(
    s: AppStrings,
    busy: Boolean,
    statusMessage: String,
    initialRawChunk: String = "",
    onBack: () -> Unit,
    onMergeChunks: (Map<Int, String>, Int, Boolean, Int, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanning by remember { mutableStateOf(true) }
    var sid by remember { mutableStateOf("") }
    var total by remember { mutableIntStateOf(0) }
    var gz by remember { mutableStateOf(true) }
    var version by remember { mutableIntStateOf(2) }
    val chunksMap = remember { mutableStateMapOf<Int, String>() }
    var pasted by remember { mutableStateOf("") }
    var remotePass by remember { mutableStateOf("") }
    var parsingClip by remember { mutableStateOf(false) }

    val tokenRegex = remember { Regex("VK[12][GR]:[0-9a-f]{4}:\\d+/\\d+:[A-Za-z0-9_-]+") }

    fun applyParsedList(parsedList: List<dev.sovkey.app.sync.TransferChunk>) {
        for (parsed in parsedList) {
            if (sid.isNotEmpty() && sid != parsed.sid) {
                chunksMap.clear()
            }
            sid = parsed.sid
            total = parsed.total
            gz = parsed.gz
            version = parsed.version
            chunksMap[parsed.index] = parsed.data
        }
        if (total > 0 && chunksMap.size >= total) {
            scanning = false
        }
    }

    fun ingestSingle(raw: String) {
        val parsed = VaultSync.parseTransferChunk(raw)
        if (parsed != null) {
            applyParsedList(listOf(parsed))
            return
        }
        val list = tokenRegex.findAll(raw).mapNotNull { VaultSync.parseTransferChunk(it.value) }.toList()
        if (list.isNotEmpty()) applyParsedList(list)
    }

    LaunchedEffect(initialRawChunk) {
        if (initialRawChunk.isNotBlank()) {
            ingestSingle(initialRawChunk)
        }
    }

    val missingIndices = remember(total, chunksMap.size) {
        if (total <= 0) emptyList()
        else (1..total).filter { !chunksMap.containsKey(it) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(s.p2pRecvTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (scanning) {
                QrScannerBox(onQrDetected = { qr -> ingestSingle(qr) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    shape = RoundedCornerShape(11.dp),
                    onClick = { scanning = !scanning },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (scanning) s.close else s.p2pScanCamera, maxLines = 1)
                }
                FilledTonalButton(
                    enabled = !parsingClip && !busy,
                    shape = RoundedCornerShape(11.dp),
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clip = cm?.primaryClip
                        val clipText = if (clip != null && clip.itemCount > 0) {
                            clip.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        } else ""
                        if (clipText.isNotBlank()) {
                            parsingClip = true
                            scope.launch {
                                val parsed = withContext(Dispatchers.Default) {
                                    tokenRegex.findAll(clipText)
                                        .mapNotNull { VaultSync.parseTransferChunk(it.value) }
                                        .toList()
                                }
                                applyParsedList(parsed)
                                parsingClip = false
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (parsingClip) "..." else s.p2pPasteClipboardBtn, maxLines = 1)
                }
            }

            if (total > 0) {
                val allDone = missingIndices.isEmpty()
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (allDone) VaultColors.Emerald.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (allDone) VaultColors.Emerald.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (allDone) "${chunksMap.size} / $total — ${s.p2pReadyToMerge}" else "${chunksMap.size} / $total",
                            fontWeight = FontWeight.Bold,
                            color = if (allDone) VaultColors.EmeraldBright else MaterialTheme.colorScheme.onSurface
                        )
                        LinearProgressIndicator(
                            progress = { (chunksMap.size.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (missingIndices.isNotEmpty() && missingIndices.size <= 10) {
                            Text(
                                text = "${s.p2pMissingPrefix} ${missingIndices.joinToString(", ") { "#$it" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = VaultColors.Amber
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = pasted,
                onValueChange = { txt ->
                    if (txt.length > 600) {
                        pasted = ""
                        parsingClip = true
                        scope.launch {
                            val parsed = withContext(Dispatchers.Default) {
                                tokenRegex.findAll(txt).mapNotNull { VaultSync.parseTransferChunk(it.value) }.toList()
                            }
                            applyParsedList(parsed)
                            parsingClip = false
                        }
                    } else {
                        pasted = txt
                        ingestSingle(txt)
                    }
                },
                label = { Text(s.p2pPasteHint) },
                minLines = 1,
                maxLines = 2,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            var showP2pPass by remember { mutableStateOf(false) }
            OutlinedTextField(
                value = remotePass,
                onValueChange = { remotePass = it },
                label = { Text(s.p2pRemotePassHint) },
                visualTransformation = if (showP2pPass) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showP2pPass = !showP2pPass }) {
                        Icon(if (showP2pPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (statusMessage.isNotEmpty()) {
                Text(
                    text = statusMessage,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Button(
                enabled = !busy && total > 0 && chunksMap.size >= total,
                shape = RoundedCornerShape(12.dp),
                onClick = { onMergeChunks(chunksMap.toMap(), total, gz, version, remotePass) },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    Spacer(Modifier.width(8.dp))
                }
                Text(s.p2pMergeBtn, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    s: AppStrings,
    trashedItems: List<VaultItem>,
    onBack: () -> Unit,
    onRestore: (VaultItem) -> Unit,
    onDeleteForever: (VaultItem) -> Unit,
    onEmptyTrash: () -> Unit = {}
) {
    var confirmEmpty by remember { mutableStateOf(false) }

    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text(s.emptyTrashBtn, fontWeight = FontWeight.Bold) },
            text = { Text(s.emptyTrashConfirm) },
            confirmButton = {
                TextButton(onClick = { confirmEmpty = false; onEmptyTrash() }) {
                    Text(s.deleteForeverBtn, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmpty = false }) { Text(s.cancel) }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(s.trashBtn, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    if (trashedItems.isNotEmpty()) {
                        TextButton(onClick = { confirmEmpty = true }) {
                            Text(s.emptyTrashBtn, color = MaterialTheme.colorScheme.error, fontSize = 12.5.sp)
                        }
                    }
                }
            )
        }
    ) { pad ->
        if (trashedItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                Text(s.trashEmpty, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(pad).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(trashedItems, key = { it.id }) { item ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(item.name.ifBlank { s.untitled }, fontWeight = FontWeight.SemiBold)
                            Text(item.username, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { onRestore(item) }, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)) {
                                    Text(s.restoreBtn)
                                }
                                TextButton(onClick = { onDeleteForever(item) }, modifier = Modifier.weight(1f)) {
                                    Text(s.deleteForeverBtn, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


private data class PasswordHealthIssue(
    val item: VaultItem,
    val isWeak: Boolean,
    val isBreached: Boolean,
    val peers: List<VaultItem>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasswordHealthScreen(
    s: AppStrings,
    items: List<VaultItem>,
    showFavicons: Boolean,
    hibpChecking: Boolean,
    hibpStatus: String,
    onBack: () -> Unit,
    onRunHibp: () -> Unit,
    onSelectItem: (VaultItem) -> Unit
) {
    val logins = remember(items) {
        items.filter { it.isActive && !it.isNote && !it.isCard && !it.isIdentity && it.password.isNotBlank() }
    }

    val analysis = remember(logins) {
        val groups = LinkedHashMap<String, MutableList<VaultItem>>()
        for (it in logins) {
            groups.getOrPut(it.password) { mutableListOf() }.add(it)
        }
        var weakCount = 0
        var reusedCount = 0
        var breachedCount = 0
        val issues = mutableListOf<PasswordHealthIssue>()
        for (it in logins) {
            val isWeak = VaultCrypto.evaluateStrength(it.password).isWeak
            val peers = (groups[it.password] ?: emptyList()).filter { other -> other.id != it.id }
            val isReused = peers.isNotEmpty()
            val isBreached = it.hibpBreached
            if (isWeak) weakCount++
            if (isReused) reusedCount++
            if (isBreached) breachedCount++
            if (isWeak || isReused || isBreached) {
                issues.add(PasswordHealthIssue(it, isWeak, isBreached, peers))
            }
        }
        val sorted = issues.sortedWith(
            compareByDescending<PasswordHealthIssue> { it.isBreached }
                .thenByDescending { it.isWeak }
                .thenByDescending { it.peers.size }
                .thenBy { it.item.name.lowercase() }
        )
        Triple(Triple(weakCount, reusedCount, breachedCount), sorted, logins.size)
    }

    val (counts, issues, totalLogins) = analysis
    val (weakCount, reusedCount, breachedCount) = counts

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(s.healthTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                }
            )
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)
        ) {
            item {
                // 3 Stat Tiles
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    HealthStatTile(
                        label = s.healthStatBreached,
                        count = breachedCount,
                        accent = if (breachedCount > 0) VaultColors.Danger else VaultColors.EmeraldBright,
                        modifier = Modifier.weight(1f)
                    )
                    HealthStatTile(
                        label = s.healthStatWeak,
                        count = weakCount,
                        accent = if (weakCount > 0) VaultColors.Amber else VaultColors.EmeraldBright,
                        modifier = Modifier.weight(1f)
                    )
                    HealthStatTile(
                        label = s.healthStatReused,
                        count = reusedCount,
                        accent = if (reusedCount > 0) VaultColors.Amber else VaultColors.EmeraldBright,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                SettingsCard {
                    Button(
                        enabled = !hibpChecking && totalLogins > 0,
                        shape = RoundedCornerShape(11.dp),
                        onClick = onRunHibp,
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        if (hibpChecking) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                            Spacer(Modifier.width(8.dp))
                            Text(s.hibpChecking)
                        } else {
                            Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(s.hibpCheckBtn, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (hibpStatus.isNotEmpty()) {
                        Text(
                            text = hibpStatus,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (breachedCount > 0) VaultColors.Danger else VaultColors.EmeraldBright
                        )
                    }
                    Text(
                        text = s.hibpPrivacyNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (totalLogins == 0) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = s.healthNoPasswords,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else if (issues.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = VaultColors.Emerald.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, VaultColors.Emerald.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = VaultColors.EmeraldBright)
                            Text(s.healthAllGood, fontWeight = FontWeight.SemiBold, color = VaultColors.EmeraldBright)
                        }
                    }
                }
            } else {
                item {
                    Text(
                        text = "${s.healthIssuesSummary} ${issues.size}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                items(issues, key = { it.item.id }) { issue ->
                    val host = DomainMatcher.extractHost(issue.item.url)
                    Surface(
                        shape = RoundedCornerShape(15.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (issue.isBreached) VaultColors.Danger.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectItem(issue.item) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SiteAvatar(
                                name = issue.item.name,
                                host = host,
                                isNote = false,
                                showFavicon = showFavicons,
                                size = 40.dp
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = issue.item.name.ifBlank { s.untitled },
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (issue.peers.isNotEmpty()) {
                                    val peerNames = issue.peers.joinToString(", ") { p ->
                                        p.name.ifBlank { DomainMatcher.extractHost(p.url).ifBlank { s.untitled } }
                                    }
                                    Text(
                                        text = "${s.sharedWith} $peerNames",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VaultColors.Amber,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else if (issue.item.username.isNotBlank()) {
                                    Text(
                                        text = issue.item.username,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (issue.isBreached) {
                                        Surface(shape = RoundedCornerShape(5.dp), color = VaultColors.Danger.copy(alpha = 0.16f)) {
                                            Text(s.breachedTag, color = VaultColors.Danger, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                                        }
                                    }
                                    if (issue.isWeak) {
                                        Surface(shape = RoundedCornerShape(5.dp), color = VaultColors.Amber.copy(alpha = 0.16f)) {
                                            Text(s.strengthWeak, color = VaultColors.Amber, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                                        }
                                    }
                                    if (issue.peers.isNotEmpty()) {
                                        Surface(shape = RoundedCornerShape(5.dp), color = VaultColors.Amber.copy(alpha = 0.16f)) {
                                            Text("${s.reusedTag} ×${issue.peers.size + 1}", color = VaultColors.Amber, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthStatTile(
    label: String,
    count: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "$count",
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accent
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
