package dev.sovkey.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.sovkey.app.model.DomainMatcher
import dev.sovkey.app.model.TotpConfig
import dev.sovkey.app.model.VaultItem
import dev.sovkey.app.model.WebdavConfig
import dev.sovkey.app.sync.ImportResult
import dev.sovkey.app.sync.VaultImporter
import dev.sovkey.app.sync.VaultSync
import dev.sovkey.app.totp.ParsedOtpUri
import dev.sovkey.app.totp.TotpEngine

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartQrScreen(
    s: AppStrings,
    activeItems: List<VaultItem>,
    currentSyncConfig: WebdavConfig = WebdavConfig(),
    onBack: () -> Unit,
    onDetectedP2pChunk: (String) -> Unit,
    onConfirmGithubPair: (gistId: String, token: String) -> Unit = { _, _ -> },
    onAttachTotpToItem: (VaultItem, TotpConfig) -> Unit,
    onCreateNewTotpEntry: (String, String, TotpConfig) -> Unit,
    onImportMigrationItems: (ImportResult) -> Unit
) {
    var scanning by remember { mutableStateOf(true) }
    var detectedOtp by remember { mutableStateOf<ParsedOtpUri?>(null) }
    var detectedMigration by remember { mutableStateOf<ImportResult?>(null) }
    var detectedGithubPair by remember { mutableStateOf<Pair<String, String>?>(null) }
    var errorMsg by remember { mutableStateOf("") }

    // Rank matching login items for attaching an otpauth:// 2FA code
    val rankedCandidates = remember(detectedOtp, activeItems) {
        val otp = detectedOtp ?: return@remember emptyList()
        val iss = otp.issuer.trim().lowercase()
        val acc = otp.account.trim().lowercase()
        val logins = activeItems.filter { !it.isNote }
        logins.sortedByDescending { item ->
            var score = 0
            val nameL = item.name.trim().lowercase()
            val userL = item.username.trim().lowercase()
            val hostL = DomainMatcher.extractHost(item.url)
            if (iss.length >= 2 && (nameL.contains(iss) || iss.contains(nameL) || hostL.contains(iss))) score += 100
            if (acc.length >= 3 && (userL == acc || userL.contains(acc))) score += 80
            if (item.totp == null) score += 15
            score
        }
    }

    val bestCandidate = remember(rankedCandidates, detectedOtp) {
        val otp = detectedOtp ?: return@remember null
        val iss = otp.issuer.trim().lowercase()
        val acc = otp.account.trim().lowercase()
        rankedCandidates.firstOrNull { item ->
            val nameL = item.name.trim().lowercase()
            val userL = item.username.trim().lowercase()
            val hostL = DomainMatcher.extractHost(item.url)
            (iss.length >= 2 && (nameL.contains(iss) || iss.contains(nameL) || hostL.contains(iss))) ||
                (acc.length >= 3 && userL == acc)
        }
    }

    var selectedTargetId by remember(bestCandidate, detectedOtp) {
        mutableStateOf(bestCandidate?.id ?: "__new__")
    }
    var targetMenuOpen by remember { mutableStateOf(false) }

    val selectedTargetLabel = remember(selectedTargetId, rankedCandidates, detectedOtp) {
        if (selectedTargetId == "__new__") {
            s.passkeyCreateNewOption
        } else {
            val found = rankedCandidates.firstOrNull { it.id == selectedTargetId }
            if (found != null) {
                val sub = found.username.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                "${found.name.ifBlank { s.untitled }}$sub"
            } else s.passkeyCreateNewOption
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(s.smartQrTitle, fontWeight = FontWeight.Bold) },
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
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = s.smartQrHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        QrScannerBox(
                            onQrDetected = { raw ->
                                val trimmed = raw.trim()
                                // 0. SovKey GitHub Gist Pairing QR (SKGH/VKGH:gistId:token) — requires explicit user confirmation!
                                val ghPair = VaultSync.parseGithubPairCode(trimmed)
                                if (ghPair != null) {
                                    scanning = false
                                    errorMsg = ""
                                    detectedGithubPair = ghPair
                                    return@QrScannerBox
                                }
                                // 1. VaultKey P2P sync QR (VK1/VK2)
                                if (VaultSync.parseTransferChunk(trimmed) != null) {
                                    scanning = false
                                    onDetectedP2pChunk(trimmed)
                                    return@QrScannerBox
                                }
                                // 2. Google Authenticator migration QR
                                if (trimmed.startsWith("otpauth-migration://", ignoreCase = true)) {
                                    try {
                                        val parsed = VaultImporter.parseGoogleMigrationUri(trimmed)
                                        if (parsed.items.isNotEmpty()) {
                                            scanning = false
                                            errorMsg = ""
                                            detectedMigration = parsed
                                            return@QrScannerBox
                                        }
                                    } catch (e: Exception) {
                                        errorMsg = e.message ?: "Migration QR error"
                                    }
                                    return@QrScannerBox
                                }
                                // 3. Standard 2FA otpauth:// QR
                                if (trimmed.startsWith("otpauth://", ignoreCase = true)) {
                                    val parsed = TotpEngine.parseOtpInput(trimmed)
                                    if (parsed != null) {
                                        scanning = false
                                        errorMsg = ""
                                        detectedOtp = parsed
                                        return@QrScannerBox
                                    }
                                }
                                errorMsg = s.smartQrUnrecognized
                            }
                        )
                        if (errorMsg.isNotEmpty()) {
                            Text(errorMsg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            // Detected GitHub Gist Pairing QR — explicit confirmation before replacing cloud sync settings
            val ghPair = detectedGithubPair
            if (ghPair != null) {
                val (gistId, token) = ghPair
                val maskedToken = if (token.length >= 10) {
                    "${token.take(6)}••••${token.takeLast(4)}"
                } else {
                    "••••••"
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, VaultColors.Amber.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = VaultColors.Amber)
                            Text(s.smartQrGithubConfirmTitle, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = s.smartQrGithubConfirmWarn,
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.Amber
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${s.syncGistIdLabel}: ${gistId.ifBlank { s.smartQrGithubNewGist }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${s.syncGistTokenLabel}: $maskedToken",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (currentSyncConfig.isConfigured()) {
                                    Text(
                                        text = "${s.syncSection}: ${currentSyncConfig.preset}${currentSyncConfig.url.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Button(
                            shape = RoundedCornerShape(11.dp),
                            onClick = {
                                detectedGithubPair = null
                                onConfirmGithubPair(gistId, token)
                            },
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) {
                            Text(s.smartQrGithubConfirmBtn, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            shape = RoundedCornerShape(11.dp),
                            onClick = {
                                detectedGithubPair = null
                                errorMsg = ""
                                scanning = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.smartQrRescan)
                        }
                    }
                }
            }

            // Detected single 2FA QR
            val otp = detectedOtp
            if (otp != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, VaultColors.Emerald.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = VaultColors.EmeraldBright)
                            Text(s.smartQrFound2fa, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = otp.issuer.ifBlank { otp.account.ifBlank { "2FA" } },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (otp.account.isNotBlank()) {
                            Text(otp.account, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = selectedTargetLabel,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(s.passkeyAttachLabel) },
                                shape = RoundedCornerShape(12.dp),
                                trailingIcon = {
                                    IconButton(onClick = { targetMenuOpen = true }) {
                                        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().clickable { targetMenuOpen = true }
                            )
                            DropdownMenu(expanded = targetMenuOpen, onDismissRequest = { targetMenuOpen = false }) {
                                rankedCandidates.take(25).forEach { entry ->
                                    val sub = entry.username.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "${entry.name.ifBlank { entry.url }}$sub",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        onClick = {
                                            selectedTargetId = entry.id
                                            targetMenuOpen = false
                                        }
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(s.passkeyCreateNewOption, fontWeight = FontWeight.SemiBold) },
                                    onClick = {
                                        selectedTargetId = "__new__"
                                        targetMenuOpen = false
                                    }
                                )
                            }
                        }

                        Button(
                            shape = RoundedCornerShape(11.dp),
                            onClick = {
                                val target = if (selectedTargetId == "__new__") null else rankedCandidates.firstOrNull { it.id == selectedTargetId }
                                if (target != null) {
                                    onAttachTotpToItem(target, otp.config)
                                } else {
                                    onCreateNewTotpEntry(
                                        otp.issuer.ifBlank { otp.account.ifBlank { "2FA" } },
                                        otp.account,
                                        otp.config
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) { Text(s.saveBtn, fontWeight = FontWeight.SemiBold) }

                        OutlinedButton(
                            shape = RoundedCornerShape(11.dp),
                            onClick = {
                                detectedOtp = null
                                errorMsg = ""
                                scanning = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.smartQrRescan)
                        }
                    }
                }
            }

            // Detected Google Authenticator migration batch
            val mig = detectedMigration
            if (mig != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, VaultColors.Cobalt.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = VaultColors.EmeraldBright)
                            Text("${mig.formatName} (${mig.items.size})", fontWeight = FontWeight.Bold)
                        }
                        mig.items.take(6).forEach { it ->
                            Text(
                                text = "• ${it.name}${if (it.username.isNotBlank()) " (${it.username})" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (mig.items.size > 6) {
                            Text(
                                text = "+${mig.items.size - 6}...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            shape = RoundedCornerShape(11.dp),
                            onClick = { onImportMigrationItems(mig) },
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) {
                            Text("${s.importRunBtn} (${mig.items.size})", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            shape = RoundedCornerShape(11.dp),
                            onClick = {
                                detectedMigration = null
                                errorMsg = ""
                                scanning = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(s.smartQrRescan) }
                    }
                }
            }
        }
    }
}
