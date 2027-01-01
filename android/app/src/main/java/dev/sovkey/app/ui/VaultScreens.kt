package dev.sovkey.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sovkey.app.crypto.VaultCrypto
import dev.sovkey.app.model.AliasConfig
import dev.sovkey.app.model.CustomField
import dev.sovkey.app.model.DomainMatcher
import dev.sovkey.app.model.PasswordHistoryEntry
import dev.sovkey.app.model.TotpConfig
import dev.sovkey.app.model.CardData
import dev.sovkey.app.model.AttachmentUtils
import dev.sovkey.app.model.CardUtils
import dev.sovkey.app.model.IdentityData
import dev.sovkey.app.model.VaultAttachment
import dev.sovkey.app.model.VaultItem
import dev.sovkey.app.passkey.PasskeyEngine
import dev.sovkey.app.totp.TotpEngine
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val AVATAR_COLORS = listOf(
    Color(0xFF4F8CFF), Color(0xFF10B981), Color(0xFFF59E0B), Color(0xFF8B5CF6), Color(0xFFEC4899),
    Color(0xFF06B6D4), Color(0xFFF97316), Color(0xFF6366F1), Color(0xFF14B8A6), Color(0xFFF43F5E)
)

val SSO_OPTIONS = listOf(
    "" to "",
    "google" to "Google",
    "microsoft" to "Microsoft",
    "apple" to "Apple",
    "github" to "GitHub",
    "discord" to "Discord",
    "x" to "X",
    "telegram" to "Telegram",
    "yandex" to "Yandex",
    "vk" to "VK",
    "facebook" to "Facebook",
    "steam" to "Steam",
    "wallet" to "Web3"
)

fun ssoLabel(code: String): String =
    SSO_OPTIONS.firstOrNull { it.first == code }?.second ?: code

fun ssoColor(code: String): Color = when (code) {
    "google", "yandex" -> Color(0xFFEF4444)
    "microsoft", "telegram" -> Color(0xFF0EA5E9)
    "discord" -> Color(0xFF6366F1)
    "vk", "facebook" -> Color(0xFF3B82F6)
    "wallet" -> Color(0xFFF59E0B)
    else -> Color(0xFF94A3B8)
}

fun avatarColorFor(seed: String): Color {
    var h = 0
    for (ch in seed.lowercase()) h = h * 31 + ch.code
    return AVATAR_COLORS[(h and 0x7FFFFFFF) % AVATAR_COLORS.size]
}

@Composable
fun TotpCountdownRing(
    remaining: Int,
    period: Int,
    size: Dp = 30.dp,
    strokeWidth: Dp = 2.8.dp,
    animate: Boolean = false
) {
    val targetFraction = (remaining.toFloat() / period.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    val animatedFraction = if (animate) {
        animateFloatAsState(
            targetValue = targetFraction,
            animationSpec = tween(durationMillis = 380),
            label = "totpRing"
        ).value
    } else {
        targetFraction
    }
    val ringColor = when {
        remaining <= 5 -> VaultColors.Amber
        else -> MaterialTheme.colorScheme.primary
    }
    val trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)

    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = stroke
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f * animatedFraction,
                useCenter = false,
                style = stroke
            )
        }
        Text(
            text = "$remaining",
            fontSize = if (size >= 36.dp) 11.sp else 9.5.sp,
            fontWeight = FontWeight.Bold,
            color = if (remaining <= 5) VaultColors.Amber else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun SetupScreen(
    s: AppStrings,
    busy: Boolean,
    onCreate: (String) -> Unit,
    onRestoreBackup: () -> Unit,
    onConnectGithubGist: (token: String, gistId: String, masterPass: String, onDone: (String?) -> Unit) -> Unit = { _, _, _, done -> done("Not supported") }
) {
    var pass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }

    var showGistDialog by remember { mutableStateOf(false) }
    var gistToken by remember { mutableStateOf("") }
    var gistId by remember { mutableStateOf("") }
    var gistMasterPass by remember { mutableStateOf("") }
    var showGistToken by remember { mutableStateOf(false) }
    var showGistMaster by remember { mutableStateOf(false) }
    var scanningPairQr by remember { mutableStateOf(false) }
    var gistBusy by remember { mutableStateOf(false) }
    var gistErr by remember { mutableStateOf("") }

    if (showGistDialog) {
        AlertDialog(
            onDismissRequest = { if (!gistBusy) { showGistDialog = false; scanningPairQr = false } },
            title = { Text(s.setupGistTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                ) {
                    if (scanningPairQr) {
                        QrScannerBox(
                            onQrDetected = { raw ->
                                val parsed = dev.sovkey.app.sync.VaultSync.parseGithubPairCode(raw)
                                if (parsed != null) {
                                    gistToken = parsed.second
                                    if (parsed.first.isNotEmpty()) gistId = parsed.first
                                    scanningPairQr = false
                                    gistErr = ""
                                } else {
                                    val t = raw.trim()
                                    if (t.startsWith("ghp_") || t.startsWith("github_pat_")) {
                                        gistToken = t
                                        scanningPairQr = false
                                        gistErr = ""
                                    }
                                }
                            }
                        )
                        OutlinedButton(
                            enabled = !gistBusy,
                            shape = RoundedCornerShape(10.dp),
                            onClick = { scanningPairQr = false },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(s.close)
                        }
                    } else {
                        FilledTonalButton(
                            enabled = !gistBusy,
                            shape = RoundedCornerShape(10.dp),
                            onClick = { scanningPairQr = true; gistErr = "" },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(s.setupGistScanBtn)
                        }
                    }
                    OutlinedTextField(
                        value = gistToken,
                        onValueChange = { raw ->
                            val parsed = dev.sovkey.app.sync.VaultSync.parseGithubPairCode(raw)
                            if (parsed != null) {
                                gistToken = parsed.second
                                if (parsed.first.isNotEmpty()) gistId = parsed.first
                            } else {
                                gistToken = raw
                            }
                            gistErr = ""
                        },
                        label = { Text(s.setupGistTokenHint) },
                        visualTransformation = if (showGistToken) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showGistToken = !showGistToken }) {
                                Icon(if (showGistToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = gistId,
                        onValueChange = { gistId = it; gistErr = "" },
                        label = { Text(s.syncGistIdLabel) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = gistMasterPass,
                        onValueChange = { gistMasterPass = it; gistErr = "" },
                        label = { Text(s.masterPassword) },
                        visualTransformation = if (showGistMaster) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showGistMaster = !showGistMaster }) {
                                Icon(if (showGistMaster) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (gistErr.isNotEmpty()) {
                        Text(gistErr, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !gistBusy && gistToken.isNotBlank() && gistMasterPass.isNotEmpty(),
                    onClick = {
                        gistBusy = true
                        gistErr = ""
                        scanningPairQr = false
                        onConnectGithubGist(gistToken.trim(), gistId.trim(), gistMasterPass) { errText ->
                            gistBusy = false
                            if (errText == null) {
                                showGistDialog = false
                                gistMasterPass = ""
                            } else {
                                gistErr = errText
                            }
                        }
                    }
                ) {
                    Text(if (gistBusy) "..." else s.setupGistConnectBtn, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(enabled = !gistBusy, onClick = { showGistDialog = false; scanningPairQr = false }) {
                    Text(s.cancel)
                }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.size(58.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(s.setupTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    s.setupSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(20.dp))
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it; err = "" },
                    label = { Text(s.masterPassword) },
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(if (showPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it; err = "" },
                    label = { Text(s.confirmPassword) },
                    visualTransformation = if (showConfirm) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showConfirm = !showConfirm }) {
                            Icon(if (showConfirm) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (err.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        when {
                            pass.length < 8 -> err = s.min8Chars
                            pass != confirm -> err = s.passMismatch
                            else -> onCreate(pass)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Text(s.createAndOpen, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    onClick = { gistErr = ""; showGistDialog = true },
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Icon(Icons.Filled.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(s.setupGistBtn, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    onClick = onRestoreBackup,
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text(s.restoreBackup)
                }
            }
        }
    }
}

@Composable
fun UnlockScreen(
    s: AppStrings,
    busy: Boolean,
    bioEnabled: Boolean,
    errorText: String,
    cooldownSec: Int,
    onUnlockPassword: (String) -> Unit,
    onUnlockBio: () -> Unit
) {
    var pass by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.size(58.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(s.unlockTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    s.unlockSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(20.dp))
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text(s.masterPassword) },
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(if (showPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorText.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(errorText, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    enabled = !busy && cooldownSec <= 0 && pass.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                    onClick = { onUnlockPassword(pass) },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    when {
                        busy -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        cooldownSec > 0 -> Text("${s.cooldownWait} ${cooldownSec}${s.secSuffix}...")
                        else -> Text(s.unlockBtn, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (bioEnabled) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        enabled = !busy,
                        shape = RoundedCornerShape(12.dp),
                        onClick = onUnlockBio,
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        Icon(Icons.Filled.Fingerprint, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(s.unlockBioBtn)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun VaultListScreen(
    s: AppStrings,
    items: List<VaultItem>,
    showFavicons: Boolean,
    hideTotpCodes: Boolean,
    sortOrder: String = "recent",
    compactCards: Boolean = false,
    showFavoritesStrip: Boolean = true,
    needsBackupReminder: Boolean = false,
    initialFilter: String = "all",
    autoFocusSearch: Boolean = false,
    onShortcutConsumed: () -> Unit = {},
    syncing: Boolean,
    webdavEnabled: Boolean,
    onSelectItem: (VaultItem) -> Unit,
    onToggleFavorite: (VaultItem) -> Unit,
    onDuplicateItem: (VaultItem) -> Unit = {},
    onMoveToTrash: (VaultItem) -> Unit = {},
    onChangeSortOrder: (String) -> Unit = {},
    healthIssueCount: Int = 0,
    onAddClick: () -> Unit,
    onOpenSmartQr: () -> Unit = {},
    onOpenGenerator: () -> Unit,
    onOpenHealth: () -> Unit = {},
    onSyncNow: () -> Unit,
    onOpenSettings: () -> Unit,
    onLock: () -> Unit,
    onCopySensitive: (String, String) -> Unit,
    onAdvanceHotp: (VaultItem) -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    val searchFocus = remember { FocusRequester() }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(initialFilter) } // all, totp, passkeys, notes
    var selectedTag by remember { mutableStateOf<String?>(null) }
    // Isolated 1s clock: NOT read in VaultListScreen/LazyColumn, only inside LiveCardTotpStrip!
    val tickSecState = remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }

    LaunchedEffect(initialFilter, autoFocusSearch) {
        if (initialFilter != "all") {
            filter = initialFilter
            onShortcutConsumed()
        }
        if (autoFocusSearch) {
            delay(120L)
            try { searchFocus.requestFocus() } catch (_: Exception) {}
            onShortcutConsumed()
        }
    }

    val activeRows = remember(items, s) {
        items.asSequence()
            .filter { it.isActive }
            .map { item ->
                val host = if (item.isNote || item.isCard || item.isIdentity) "" else DomainMatcher.extractHost(item.url)
                val pkCnt = if (item.isNote || item.isCard || item.isIdentity) 0 else item.passkeyCount()
                val sub = when {
                    item.isCard -> {
                        val c = item.card
                        val last4 = c?.number?.takeIf { it.isNotBlank() }?.let { "•••• ${it.takeLast(4)}" } ?: s.typeCard
                        val exp = c?.formattedExpiry.orEmpty()
                        if (exp.isNotEmpty()) "$last4 · $exp" else last4
                    }
                    item.isIdentity -> {
                        val id = item.identity
                        listOf(id?.fullName.orEmpty(), id?.email.orEmpty().ifBlank { id?.phone.orEmpty() })
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                            .ifBlank { s.typeIdentity }
                    }
                    item.isNote -> item.notes.lineSequence().firstOrNull().orEmpty().ifBlank { s.typeNote }
                    item.username.isNotBlank() -> item.username
                    item.ssoProvider.isNotEmpty() -> "${s.signInWith} ${ssoLabel(item.ssoProvider)}"
                    host.isNotBlank() -> host
                    else -> s.noLogin
                }
                VaultListRowUi(
                    item = item,
                    host = host,
                    passkeyCount = pkCnt,
                    subtitle = sub,
                    canSwipeCopy = (!item.isNote && !item.isCard && !item.isIdentity && (item.totp != null || item.password.isNotBlank())) || (item.isCard && !item.card?.number.isNullOrBlank()) || (item.isIdentity && (!item.identity?.email.isNullOrBlank() || !item.identity?.fullName.isNullOrBlank()))
                )
            }
            .toList()
    }

    val totpCount = remember(activeRows) { activeRows.count { !it.item.isNote && !it.item.isCard && !it.item.isIdentity && it.item.totp != null } }
    val pkCount = remember(activeRows) { activeRows.count { it.passkeyCount > 0 } }
    val cardsCount = remember(activeRows) { activeRows.count { it.item.isCard } }
    val identityCount = remember(activeRows) { activeRows.count { it.item.isIdentity } }
    val notesCount = remember(activeRows) { activeRows.count { it.item.isNote } }

    LaunchedEffect(totpCount > 0) {
        if (totpCount <= 0) return@LaunchedEffect
        while (true) {
            val nowMs = System.currentTimeMillis()
            tickSecState.longValue = nowMs / 1000L
            delay(1000L - (nowMs % 1000L) + 16L)
        }
    }

    val allTags = remember(activeRows) {
        activeRows.flatMap { it.item.tags }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
    }

    val favoriteRows = remember(activeRows) {
        activeRows.filter { it.item.favorite }.sortedByDescending { it.item.lastUsedAt }
    }

    val filtered = remember(activeRows, query, filter, selectedTag, sortOrder) {
        val q = query.trim().lowercase()
        val tagLower = selectedTag?.lowercase()
        val base = activeRows.filter { row ->
            val item = row.item
            val tabOk = when (filter) {
                "totp" -> !item.isNote && !item.isCard && !item.isIdentity && item.totp != null
                "passkeys" -> row.passkeyCount > 0
                "cards" -> item.isCard
                "identity" -> item.isIdentity
                "notes" -> item.isNote
                else -> true
            }
            if (!tabOk) return@filter false
            if (tagLower != null && item.tags.none { it.equals(tagLower, ignoreCase = true) }) {
                return@filter false
            }
            if (q.isEmpty()) return@filter true
            item.name.lowercase().contains(q) ||
                item.url.lowercase().contains(q) ||
                item.username.lowercase().contains(q) ||
                item.notes.lowercase().contains(q) ||
                item.ssoProvider.lowercase().contains(q) ||
                item.tags.any { it.lowercase().contains(q) } ||
                (item.card?.holder?.lowercase()?.contains(q) == true) ||
                (item.card?.resolvedBrand?.lowercase()?.contains(q) == true) ||
                (item.card?.number?.takeLast(4)?.contains(q) == true) ||
                (item.identity?.fullName?.lowercase()?.contains(q) == true) ||
                (item.identity?.email?.lowercase()?.contains(q) == true) ||
                (item.identity?.phone?.lowercase()?.contains(q) == true) ||
                (item.identity?.company?.lowercase()?.contains(q) == true) ||
                (item.identity?.city?.lowercase()?.contains(q) == true)
        }
        when (sortOrder) {
            "name" -> base.sortedWith(
                compareByDescending<VaultListRowUi> { it.item.favorite }
                    .thenBy { it.item.name.lowercase() }
            )
            "updated" -> base.sortedWith(
                compareByDescending<VaultListRowUi> { it.item.favorite }
                    .thenByDescending { it.item.updatedAt }
                    .thenBy { it.item.name.lowercase() }
            )
            else -> base.sortedWith(
                compareByDescending<VaultListRowUi> { it.item.favorite }
                    .thenByDescending { it.item.lastUsedAt }
                    .thenBy { it.item.name.lowercase() }
            )
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding()
                    .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Row 1: Brand + full-size Settings & Lock buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.Shield,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "SovKey",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 20.sp,
                                lineHeight = 22.sp,
                                letterSpacing = (-0.3).sp,
                                maxLines = 1
                            )
                            Text(
                                text = "${activeRows.size} • $totpCount 2FA • $pkCount PK",
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.size(42.dp).clickable(onClick = onOpenSettings)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Box(contentAlignment = Alignment.TopEnd) {
                                    Icon(
                                        Icons.Filled.Settings,
                                        contentDescription = s.settingsTitle,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    if (needsBackupReminder) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(VaultColors.Amber)
                                        )
                                    }
                                }
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.size(42.dp).clickable(onClick = onLock)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.Lock,
                                    contentDescription = "Lock",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }

                // Row 2: Full-size Quick Action tiles (QR, Generator, Health, Cloud Sync)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HeaderQuickTile(
                        label = s.quickQrLabel,
                        icon = Icons.Filled.QrCodeScanner,
                        tint = MaterialTheme.colorScheme.primary,
                        accentBg = true,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenSmartQr
                    )
                    HeaderQuickTile(
                        label = s.quickGenLabel,
                        icon = Icons.Filled.AutoAwesome,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenGenerator
                    )
                    HeaderQuickTile(
                        label = s.quickHealthLabel,
                        icon = Icons.Filled.HealthAndSafety,
                        tint = if (healthIssueCount > 0) VaultColors.Amber else MaterialTheme.colorScheme.onSurface,
                        badgeColor = if (healthIssueCount > 0) VaultColors.Danger else null,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenHealth
                    )
                    if (webdavEnabled) {
                        HeaderQuickTile(
                            label = s.quickSyncLabel,
                            icon = Icons.Filled.Sync,
                            tint = if (syncing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            spinning = syncing,
                            enabled = !syncing,
                            modifier = Modifier.weight(1f),
                            onClick = onSyncNow
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddClick,
                shape = RoundedCornerShape(16.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White
            ) {
                Icon(Icons.Filled.Add, contentDescription = s.newEntry)
            }
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(horizontal = 14.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = {
                    Text(
                        s.searchHint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = null)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedBorderColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(searchFocus)
            )

            Spacer(Modifier.height(10.dp))

            if (showFavoritesStrip && favoriteRows.isNotEmpty() && query.isBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    favoriteRows.take(8).forEach { favRow ->
                        val fav = favRow.item
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, VaultColors.Amber.copy(alpha = 0.35f)),
                            modifier = Modifier.clickable { onSelectItem(fav) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SiteAvatar(
                                    name = fav.name,
                                    host = favRow.host,
                                    isNote = fav.isNote,
                                    showFavicon = showFavicons,
                                    size = 24.dp,
                                    isCard = fav.isCard,
                                    isIdentity = fav.isIdentity
                                )
                                Text(
                                    text = fav.name.ifBlank { s.untitled },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 92.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                FilterPill(label = s.tabAll, count = activeRows.size, selected = filter == "all") { filter = "all" }
                FilterPill(label = s.tabTotp, count = totpCount, selected = filter == "totp") { filter = "totp" }
                FilterPill(label = s.tabPasskeys, count = pkCount, selected = filter == "passkeys") { filter = "passkeys" }
                FilterPill(label = s.tabCards, count = cardsCount, selected = filter == "cards") { filter = "cards" }
                FilterPill(label = s.tabIdentity, count = identityCount, selected = filter == "identity") { filter = "identity" }
                FilterPill(label = s.tabNotes, count = notesCount, selected = filter == "notes") { filter = "notes" }

                val nextSort = when (sortOrder) {
                    "recent" -> "name"
                    "name" -> "updated"
                    else -> "recent"
                }
                val sortLabel = when (sortOrder) {
                    "name" -> s.sortName
                    "updated" -> s.sortUpdated
                    else -> s.sortRecent
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.clickable { onChangeSortOrder(nextSort) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Filled.SwapVert,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = sortLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (allTags.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    allTags.forEach { tag ->
                        val isSel = selectedTag.equals(tag, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSel) VaultColors.Cobalt.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(
                                1.dp,
                                if (isSel) VaultColors.Cobalt else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier.clickable {
                                selectedTag = if (isSel) null else tag
                            }
                        ) {
                            Text(
                                text = "#$tag",
                                fontSize = 11.5.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSel) VaultColors.Cobalt else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (activeRows.isEmpty()) s.emptyVault else s.emptySearch,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(if (compactCards) 6.dp else 9.dp),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(
                        items = filtered,
                        key = { it.item.id },
                        contentType = { row ->
                            when {
                                row.item.isNote -> 2
                                row.item.totp != null -> 1
                                else -> 0
                            }
                        }
                    ) { row ->
                        val item = row.item
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { target ->
                                when (target) {
                                    SwipeToDismissBoxValue.StartToEnd -> {
                                        if (row.canSwipeCopy) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            when {
                                                item.isCard && !item.card?.number.isNullOrBlank() -> {
                                                    onCopySensitive(CardUtils.cleanNumber(item.card.number), "${s.cardNumberLabel} — ${s.copied}")
                                                }
                                                item.isIdentity && item.identity != null -> {
                                                    val idVal = item.identity.email.ifBlank { item.identity.phone.ifBlank { item.identity.fullName } }
                                                    if (idVal.isNotBlank()) onCopySensitive(idVal, "${s.typeIdentity} — ${s.copied}")
                                                }
                                                item.totp != null -> {
                                                    val res = try { TotpEngine.generate(item.totp, System.currentTimeMillis()) } catch (_: Exception) { null }
                                                    if (res != null) {
                                                        onCopySensitive(res.code, "2FA (${res.formatted}) — ${s.copied}")
                                                    }
                                                }
                                                item.password.isNotBlank() -> {
                                                    onCopySensitive(item.password, "${s.fieldPassword} — ${s.copied}")
                                                }
                                            }
                                        }
                                        false
                                    }
                                    SwipeToDismissBoxValue.EndToStart -> {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onToggleFavorite(item)
                                        false
                                    }
                                    else -> false
                                }
                            }
                        )

                        SwipeToDismissBox(
                            state = dismissState,
                            enableDismissFromStartToEnd = row.canSwipeCopy,
                            enableDismissFromEndToStart = true,
                            backgroundContent = {
                                val dir = dismissState.dismissDirection
                                if (dir == SwipeToDismissBoxValue.Settled) return@SwipeToDismissBox
                                val isStart = dir == SwipeToDismissBoxValue.StartToEnd
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(if (compactCards) 12.dp else 15.dp))
                                        .background(
                                            if (isStart) VaultColors.Emerald.copy(alpha = 0.22f)
                                            else VaultColors.Amber.copy(alpha = 0.22f)
                                        )
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = if (isStart) Alignment.CenterStart else Alignment.CenterEnd
                                ) {
                                    Icon(
                                        imageVector = if (isStart) Icons.Filled.ContentCopy
                                        else if (item.favorite) Icons.Filled.StarBorder
                                        else Icons.Filled.Star,
                                        contentDescription = null,
                                        tint = if (isStart) VaultColors.EmeraldBright else VaultColors.Amber
                                    )
                                }
                            }
                        ) {
                            VaultItemCard(
                                row = row,
                                s = s,
                                showFavicons = showFavicons,
                                hideTotpCodes = hideTotpCodes,
                                compact = compactCards,
                                tickSecProvider = { tickSecState.longValue },
                                onClick = { onSelectItem(item) },
                                onCopyLogin = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onCopySensitive(item.username, "${s.fieldLogin} — ${s.copied}")
                                },
                                onCopyPassword = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    when {
                                        item.isCard && !item.card?.number.isNullOrBlank() ->
                                            onCopySensitive(CardUtils.cleanNumber(item.card.number), "${s.cardNumberLabel} — ${s.copied}")
                                        item.isIdentity && item.identity != null -> {
                                            val v = item.identity.email.ifBlank { item.identity.phone.ifBlank { item.identity.fullName } }
                                            if (v.isNotBlank()) onCopySensitive(v, "${s.typeIdentity} — ${s.copied}")
                                        }
                                        else -> onCopySensitive(item.password, "${s.fieldPassword} — ${s.copied}")
                                    }
                                },
                                onCopyTotp = { code, fmt ->
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onCopySensitive(code, if (item.isCard || item.isIdentity) "$fmt — ${s.copied}" else "2FA ($fmt) — ${s.copied}")
                                },
                                onToggleFavorite = { onToggleFavorite(item) },
                                onDuplicate = { onDuplicateItem(item) },
                                onMoveToTrash = { onMoveToTrash(item) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Immutable
private data class VaultListRowUi(
    val item: VaultItem,
    val host: String,
    val passkeyCount: Int,
    val subtitle: String,
    val canSwipeCopy: Boolean
)

@Composable
private fun SpinningHeaderIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color
) {
    val spinTransition = rememberInfiniteTransition(label = "syncSpin")
    val spinAngle by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "syncAngle"
    )
    Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = tint,
        modifier = Modifier.size(24.dp).rotate(spinAngle)
    )
}

@Composable
private fun HeaderQuickTile(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    accentBg: Boolean = false,
    badgeColor: Color? = null,
    spinning: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (accentBg) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (accentBg) MaterialTheme.colorScheme.primary.copy(alpha = 0.36f) else MaterialTheme.colorScheme.outline
        ),
        modifier = modifier
            .height(54.dp)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                if (spinning) {
                    SpinningHeaderIcon(icon = icon, contentDescription = label, tint = tint)
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = tint,
                        modifier = Modifier.size(24.dp)
                    )
                }
                if (badgeColor != null) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(badgeColor)
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 10.5.sp,
                lineHeight = 12.sp,
                fontWeight = if (accentBg) FontWeight.SemiBold else FontWeight.Medium,
                color = if (accentBg) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FilterPill(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = "$count",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultItemCard(
    row: VaultListRowUi,
    s: AppStrings,
    showFavicons: Boolean,
    hideTotpCodes: Boolean,
    compact: Boolean,
    tickSecProvider: () -> Long,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onCopyLogin: () -> Unit,
    onCopyPassword: () -> Unit,
    onCopyTotp: (String, String) -> Unit,
    onAdvanceHotp: () -> Unit = {},
    onToggleFavorite: () -> Unit,
    onDuplicate: () -> Unit,
    onMoveToTrash: () -> Unit
) {
    val item = row.item
    val haptic = LocalHapticFeedback.current
    var ctxMenuOpen by remember { mutableStateOf(false) }
    val cardShape = remember(compact) { RoundedCornerShape(if (compact) 12.dp else 15.dp) }

    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline, cardShape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        ctxMenuOpen = true
                    }
                )
                .padding(if (compact) 9.dp else 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SiteAvatar(
                    name = item.name,
                    host = row.host,
                    isNote = item.isNote,
                    showFavicon = showFavicons,
                    size = if (compact) 34.dp else 42.dp,
                    isCard = item.isCard,
                    isIdentity = item.isIdentity
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = item.name.ifBlank { s.untitled },
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (item.favorite) {
                            Text("★", color = VaultColors.Amber, fontSize = 13.sp)
                        }
                        if (item.isIdentity) {
                            Text(
                                text = "ID",
                                color = Color(0xFF38BDF8),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF0EA5E9).copy(alpha = 0.16f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        if (item.isCard) {
                            val bLabel = item.card?.resolvedBrand?.ifBlank { s.typeCard } ?: s.typeCard
                            Text(
                                text = bLabel.uppercase(),
                                color = VaultColors.EmeraldBright,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(VaultColors.Emerald.copy(alpha = 0.16f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        if (item.ssoProvider.isNotEmpty()) {
                            val sc = ssoColor(item.ssoProvider)
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(sc.copy(alpha = 0.16f))
                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(Modifier.size(5.dp).clip(CircleShape).background(sc))
                                Text(
                                    text = ssoLabel(item.ssoProvider),
                                    color = sc,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (row.passkeyCount > 0) {
                            Text(
                                text = "PK",
                                color = VaultColors.VioletSoft,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(VaultColors.Violet.copy(alpha = 0.18f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        if (item.attachments.isNotEmpty()) {
                            Text(
                                text = "📎${item.attachments.size}",
                                color = Color(0xFF38BDF8),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF38BDF8).copy(alpha = 0.14f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = row.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (item.isCard && !item.card?.number.isNullOrBlank()) {
                    IconButton(
                        onClick = onCopyPassword,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Filled.CreditCard,
                            contentDescription = s.cardNumberLabel,
                            tint = VaultColors.EmeraldBright,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                } else if (item.isIdentity && item.identity != null && (item.identity.email.isNotBlank() || item.identity.phone.isNotBlank() || item.identity.fullName.isNotBlank())) {
                    IconButton(
                        onClick = onCopyPassword,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription = s.typeIdentity,
                            tint = Color(0xFF38BDF8),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else if (!item.isNote && !item.isCard && !item.isIdentity && item.password.isNotBlank()) {
                    IconButton(
                        onClick = onCopyPassword,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Filled.Key,
                            contentDescription = s.copyPasswordBtn,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            if (!item.isNote && !item.isCard && !item.isIdentity && item.totp != null) {
                LiveCardTotpStrip(
                    itemId = item.id,
                    totp = item.totp,
                    s = s,
                    hideTotpCodes = hideTotpCodes,
                    compact = compact,
                    tickSecProvider = tickSecProvider,
                    onCopyTotp = onCopyTotp,
                    onAdvanceHotp = onAdvanceHotp
                )
            }
        }

        if (ctxMenuOpen) {
            DropdownMenu(
                expanded = true,
                onDismissRequest = { ctxMenuOpen = false }
            ) {
                if (item.isCard && item.card != null) {
                    if (item.card.number.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text(s.cardNumberLabel) },
                            leadingIcon = { Icon(Icons.Filled.CreditCard, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = { ctxMenuOpen = false; onCopyPassword() }
                        )
                    }
                    if (item.card.cvv.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text(s.cardCvvLabel) },
                            leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = { ctxMenuOpen = false; onCopyTotp(item.card.cvv, s.cardCvvLabel) }
                        )
                    }
                } else if (item.isIdentity && item.identity != null) {
                    if (item.identity.fullName.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text(s.idFullNameLabel) },
                            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = { ctxMenuOpen = false; onCopyTotp(item.identity.fullName, s.idFullNameLabel) }
                        )
                    }
                    val contact = item.identity.email.ifBlank { item.identity.phone }
                    if (contact.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text(if (item.identity.email.isNotBlank()) s.idEmailLabel else s.idPhoneLabel) },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = { ctxMenuOpen = false; onCopyPassword() }
                        )
                    }
                } else {
                    if (!item.isNote && item.username.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text(s.ctxCopyLogin) },
                            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = { ctxMenuOpen = false; onCopyLogin() }
                        )
                    }
                    if (!item.isNote && item.password.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text(s.ctxCopyPass) },
                            leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = { ctxMenuOpen = false; onCopyPassword() }
                        )
                    }
                }
                if (!item.isNote && !item.isCard && !item.isIdentity && item.totp != null) {
                    DropdownMenuItem(
                        text = { Text(s.ctxCopy2fa) },
                        leadingIcon = { Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            ctxMenuOpen = false
                            val res = try { TotpEngine.generate(item.totp, System.currentTimeMillis()) } catch (_: Exception) { null }
                            if (res != null) onCopyTotp(res.code, res.formatted)
                        }
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(if (item.favorite) s.swipeFavRemoved else s.swipeFavAdded) },
                    leadingIcon = {
                        Icon(
                            if (item.favorite) Icons.Filled.StarBorder else Icons.Filled.Star,
                            contentDescription = null,
                            tint = VaultColors.Amber,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = { ctxMenuOpen = false; onToggleFavorite() }
                )
                DropdownMenuItem(
                    text = { Text(s.duplicateBtn) },
                    leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { ctxMenuOpen = false; onDuplicate() }
                )
                DropdownMenuItem(
                    text = { Text(s.ctxMoveTrash, color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp)) },
                    onClick = { ctxMenuOpen = false; onMoveToTrash() }
                )
            }
        }
    }
}

@Composable
private fun LiveCardTotpStrip(
    itemId: String,
    totp: TotpConfig,
    s: AppStrings,
    hideTotpCodes: Boolean,
    compact: Boolean,
    tickSecProvider: () -> Long,
    onCopyTotp: (String, String) -> Unit,
    onAdvanceHotp: () -> Unit = {}
) {
    val nowSec = if (totp.isHotp) 0L else tickSecProvider()
    var revealUntilSec by remember(itemId, hideTotpCodes) { mutableLongStateOf(0L) }
    val isHidden = hideTotpCodes && (System.currentTimeMillis() / 1000L) > revealUntilSec
    val res = remember(totp, nowSec) {
        try { TotpEngine.generate(totp, nowSec * 1000L) } catch (_: Exception) { null }
    } ?: return

    val stripShape = remember { RoundedCornerShape(10.dp) }
    val accent = if (totp.isHotp) VaultColors.VioletSoft else VaultColors.EmeraldBright
    val accentBg = if (totp.isHotp) VaultColors.Violet else VaultColors.Emerald
    Spacer(Modifier.height(if (compact) 7.dp else 10.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(stripShape)
            .background(accentBg.copy(alpha = 0.08f))
            .border(1.dp, accentBg.copy(alpha = 0.24f), stripShape)
            .clickable {
                if (isHidden) {
                    revealUntilSec = (System.currentTimeMillis() / 1000L) + 10L
                } else {
                    onCopyTotp(res.code, res.formatted)
                }
            }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                if (totp.isHotp) "HOTP" else "2FA",
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(accentBg.copy(alpha = 0.18f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Text(
                text = if (isHidden) "••• •••" else res.formatted,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                letterSpacing = 1.6.sp
            )
        }
        if (totp.isHotp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("#${res.counter}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = VaultColors.Cobalt.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, VaultColors.Cobalt.copy(alpha = 0.4f)),
                    modifier = Modifier.clickable { onAdvanceHotp() }
                ) {
                    Text(
                        s.hotpNextBtn,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VaultColors.Cobalt,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        } else {
            TotpCountdownRing(
                remaining = res.remaining,
                period = res.period,
                size = if (compact) 24.dp else 28.dp,
                strokeWidth = 2.4.dp,
                animate = false
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    s: AppStrings,
    item: VaultItem,
    allActiveItems: List<VaultItem>,
    showFavicons: Boolean,
    hideTotpCodes: Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit = {},
    onShow2faQr: () -> Unit = {},
    onToggleFav: () -> Unit,
    onMergeWith: (VaultItem) -> Unit,
    onRestoreHistoryPassword: (String) -> Unit,
    onSelectPeer: (VaultItem) -> Unit,
    onOpenUrl: (String) -> Unit,
    onCopy: (String, String, Boolean) -> Unit,
    onAdvanceHotp: () -> Unit = {},
    onExportAttachment: (VaultAttachment) -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    var revealPass by remember(item.id) { mutableStateOf(false) }
    var showHistory by remember(item.id) { mutableStateOf(false) }
    var revealedHistoryIdx by remember(item.id) { mutableStateOf<Set<Int>>(emptySet()) }
    var showMergeDialog by remember(item.id) { mutableStateOf(false) }
    var tickNow by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(item.id) {
        while (true) {
            delay(1000L)
            tickNow = System.currentTimeMillis()
        }
    }

    val isLoginItem = !item.isNote && !item.isCard && !item.isIdentity
    val host = if (!isLoginItem) "" else DomainMatcher.extractHost(item.url)
    val firstUrl = remember(item.url) { DomainMatcher.splitUrls(item.url).firstOrNull() }
    val passkeys = remember(item.passkeysJson) { PasskeyEngine.listPasskeys(item) }

    val reusePeers = remember(item, allActiveItems) {
        if (!isLoginItem || item.password.isBlank()) emptyList()
        else allActiveItems.filter { it.id != item.id && !it.isNote && !it.isCard && !it.isIdentity && it.password == item.password }
    }

    val mergeCandidates = remember(item, allActiveItems) {
        if (item.isNote) emptyList()
        else {
            val baseRoot = DomainMatcher.getBaseDomain(host).substringBefore(".")
            val myName = item.name.trim().lowercase()
            allActiveItems
                .filter { it.id != item.id && !it.isNote }
                .sortedByDescending { other ->
                    val oh = DomainMatcher.extractHost(other.url)
                    val oRoot = DomainMatcher.getBaseDomain(oh).substringBefore(".")
                    val oName = other.name.trim().lowercase()
                    when {
                        host.isNotEmpty() && DomainMatcher.domainsMatch(host, oh) -> 3
                        baseRoot.length >= 3 && (oRoot == baseRoot || oName.contains(baseRoot)) -> 2
                        myName.length >= 3 && (oName.contains(myName) || myName.contains(oName)) -> 1
                        else -> 0
                    }
                }
        }
    }

    if (showMergeDialog) {
        AlertDialog(
            onDismissRequest = { showMergeDialog = false },
            title = { Text(s.mergeDialogTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s.mergeDialogHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(mergeCandidates, key = { it.id }) { cand ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showMergeDialog = false
                                        onMergeWith(cand)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(cand.name.ifBlank { s.untitled }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            cand.username.ifBlank { DomainMatcher.extractHost(cand.url).ifBlank { s.noLogin } },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (cand.passkeyCount() > 0) {
                                            Text("PK", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = VaultColors.VioletSoft)
                                        }
                                        if (cand.totp != null) {
                                            Text("2FA", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = VaultColors.EmeraldBright)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showMergeDialog = false }) { Text(s.cancel) }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(item.name.ifBlank { s.untitled }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    if (isLoginItem && mergeCandidates.isNotEmpty()) {
                        IconButton(onClick = { showMergeDialog = true }) {
                            Icon(Icons.Filled.Link, contentDescription = s.mergeDuplicateBtn, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = onToggleFav) {
                        Icon(
                            if (item.favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = null,
                            tint = if (item.favorite) VaultColors.Amber else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDuplicate) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = s.duplicateBtn, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Filled.Edit, contentDescription = s.editEntry)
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
            // 1. Hero Card (matched to PC Quick View)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SiteAvatar(
                            name = item.name,
                            host = host,
                            isNote = item.isNote,
                            showFavicon = showFavicons,
                            size = 52.dp,
                            isCard = item.isCard,
                            isIdentity = item.isIdentity
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                item.name.ifBlank { s.untitled },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isLoginItem && !firstUrl.isNullOrBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.clickable { onOpenUrl(firstUrl) }
                                ) {
                                    Text(
                                        host.ifBlank { firstUrl },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (item.tags.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            item.tags.forEach { tag ->
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = VaultColors.Cobalt.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = "#$tag",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = VaultColors.Cobalt,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (!item.isNote) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            if (item.isCard && !item.card?.number.isNullOrBlank()) {
                                Button(
                                    shape = RoundedCornerShape(11.dp),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onCopy(CardUtils.cleanNumber(item.card.number), "${s.cardNumberLabel} — ${s.copied}", true)
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.CreditCard, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(s.cardNumberLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            } else if (isLoginItem && item.password.isNotBlank()) {
                                Button(
                                    shape = RoundedCornerShape(11.dp),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onCopy(item.password, "${s.fieldPassword} — ${s.copied}", true)
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(s.copyPasswordBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            OutlinedButton(
                                shape = RoundedCornerShape(11.dp),
                                onClick = onEdit
                            ) {
                                Text(s.editEntry)
                            }
                        }
                    }
                }
            }

            // 2. SSO Banner
            if (isLoginItem && item.ssoProvider.isNotEmpty()) {
                val c = ssoColor(item.ssoProvider)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = c.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, c.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(c))
                        Text(
                            "${s.signInWith} ${ssoLabel(item.ssoProvider)}",
                            color = c,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 2.5. Payment Card Visual & Fields
            if (item.isCard && item.card != null) {
                val c = item.card
                var revealNum by remember(item.id) { mutableStateOf(false) }
                var revealCvv by remember(item.id) { mutableStateOf(false) }
                var revealPin by remember(item.id) { mutableStateOf(false) }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF16253D),
                    border = BorderStroke(1.dp, VaultColors.Cobalt.copy(alpha = 0.40f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                c.resolvedBrand.ifBlank { s.typeCard }.uppercase(),
                                color = Color(0xFF93C5FD),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (c.number.isNotEmpty() && CardUtils.isValidLuhn(c.number)) {
                                Text("✓", color = VaultColors.EmeraldBright, fontWeight = FontWeight.Bold)
                            }
                        }
                        Text(
                            text = if (c.number.isEmpty()) "•••• •••• •••• ••••" else if (revealNum) CardUtils.formatNumber(c.number) else CardUtils.maskNumber(c.number),
                            color = Color.White,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.6.sp
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(c.holder.ifBlank { "—" }, color = Color(0xFFCBD5E1), fontSize = 12.sp)
                            Text(c.formattedExpiry.ifBlank { "--/--" }, color = Color(0xFFCBD5E1), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (c.holder.isNotBlank()) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(s.cardHolderLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(c.holder, fontWeight = FontWeight.Medium)
                                }
                                IconButton(onClick = { onCopy(c.holder, "${s.cardHolderLabel} — ${s.copied}", false) }) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        if (c.number.isNotBlank()) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(s.cardNumberLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        if (revealNum) CardUtils.formatNumber(c.number) else CardUtils.maskNumber(c.number),
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                IconButton(onClick = { revealNum = !revealNum }) {
                                    Icon(if (revealNum) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onCopy(CardUtils.cleanNumber(c.number), "${s.cardNumberLabel} — ${s.copied}", true) }) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        if (c.formattedExpiry.isNotBlank()) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(s.cardExpiryLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(c.formattedExpiry, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
                                }
                                IconButton(onClick = { onCopy(c.formattedExpiry, "${s.cardExpiryLabel} — ${s.copied}", false) }) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        if (c.cvv.isNotBlank()) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(s.cardCvvLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(if (revealCvv) c.cvv else "•••", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
                                }
                                IconButton(onClick = { revealCvv = !revealCvv }) {
                                    Icon(if (revealCvv) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onCopy(c.cvv, "${s.cardCvvLabel} — ${s.copied}", true) }) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        if (c.pin.isNotBlank()) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(s.cardPinLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(if (revealPin) c.pin else "••••", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
                                }
                                IconButton(onClick = { revealPin = !revealPin }) {
                                    Icon(if (revealPin) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onCopy(c.pin, "${s.cardPinLabel} — ${s.copied}", true) }) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            // 2.8. Identity / Documents Card
            if (item.isIdentity && item.identity != null) {
                val id = item.identity
                var revealIdNum by remember(item.id) { mutableStateOf(false) }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val plainRows = listOf(
                            s.idFullNameLabel to id.fullName,
                            s.idEmailLabel to id.email,
                            s.idPhoneLabel to id.phone,
                            s.idCompanyLabel to id.company,
                            s.idAddressLabel to id.fullAddress
                        ).filter { it.second.isNotBlank() }

                        plainRows.forEachIndexed { idx, (lbl, value) ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(lbl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(value, fontWeight = FontWeight.Medium)
                                }
                                IconButton(onClick = { onCopy(value, "$lbl — ${s.copied}", false) }) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        if (id.idNumber.isNotBlank()) {
                            if (plainRows.isNotEmpty()) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(s.idNumberLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        if (revealIdNum) id.idNumber else "••••••••",
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                IconButton(onClick = { revealIdNum = !revealIdNum }) {
                                    Icon(if (revealIdNum) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onCopy(id.idNumber, "${s.idNumberLabel} — ${s.copied}", true) }) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            // 3. Live 2FA Hero Card (TOTP & HOTP)
            if (!item.isNote && !item.isCard && !item.isIdentity && item.totp != null) {
                var detailTotpRevealUntil by remember(item.id, hideTotpCodes) { mutableLongStateOf(0L) }
                val totpMasked = hideTotpCodes && tickNow > detailTotpRevealUntil
                val isHotp = item.totp.isHotp
                val res = remember(item.totp, if (isHotp) 0L else tickNow / 1000L) {
                    try { TotpEngine.generate(item.totp, tickNow) } catch (_: Exception) { null }
                }
                if (res != null) {
                    val accent = if (isHotp) VaultColors.VioletSoft else VaultColors.EmeraldBright
                    val accentBg = if (isHotp) VaultColors.Violet else VaultColors.Emerald
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = accentBg.copy(alpha = 0.09f),
                        border = BorderStroke(1.dp, accentBg.copy(alpha = 0.30f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (totpMasked) {
                                    detailTotpRevealUntil = System.currentTimeMillis() + 12_000L
                                } else {
                                    onCopy(res.code, "2FA (${res.formatted}) — ${s.copied}", true)
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    when {
                                        totpMasked -> "2FA • ${s.hideTotpTapHint}"
                                        isHotp -> "2FA (HOTP #${res.counter})"
                                        else -> "2FA (TOTP)"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    if (totpMasked) "••• •••" else res.formatted,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 2.2.sp
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (isHotp) {
                                    FilledTonalButton(
                                        onClick = { onAdvanceHotp() },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(s.hotpNextBtn, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                } else {
                                    TotpCountdownRing(
                                        remaining = res.remaining,
                                        period = res.period,
                                        size = 38.dp,
                                        strokeWidth = 3.2.dp,
                                        animate = true
                                    )
                                }
                                IconButton(onClick = onShow2faQr, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Filled.QrCode2, contentDescription = s.show2faQrBtn, tint = accent, modifier = Modifier.size(21.dp))
                                }
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }

            // 4. Credentials Group (Login & Password + Health Pills + Shared Peers)
            if (isLoginItem && (item.username.isNotBlank() || item.password.isNotBlank())) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (item.username.isNotBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(s.fieldLogin, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(2.dp))
                                    Text(item.username, fontSize = 15.sp)
                                }
                                IconButton(onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onCopy(item.username, "${s.fieldLogin} — ${s.copied}", false)
                                }) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }

                        if (item.username.isNotBlank() && item.password.isNotBlank()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        }

                        if (item.password.isNotBlank()) {
                            val st = remember(item.password) { VaultCrypto.evaluateStrength(item.password) }
                            val stLabel = when (st.level) {
                                "weak" -> s.strengthWeak
                                "fair" -> s.strengthFair
                                "good" -> s.strengthGood
                                else -> s.strengthStrong
                            }
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                if (!item.hibpBreached && reusePeers.isEmpty()) "${s.fieldPassword} • $stLabel" else s.fieldPassword,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (item.hibpBreached) {
                                                Surface(shape = RoundedCornerShape(5.dp), color = VaultColors.Danger.copy(alpha = 0.16f)) {
                                                    Text(s.breachedTag, color = VaultColors.Danger, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                                                }
                                            }
                                            if (reusePeers.isNotEmpty()) {
                                                Surface(shape = RoundedCornerShape(5.dp), color = VaultColors.Amber.copy(alpha = 0.16f)) {
                                                    Text("${s.reusedTag} ×${reusePeers.size + 1}", color = VaultColors.Amber, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = if (revealPass) item.password else "••••••••••••",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 15.sp
                                        )
                                    }
                                    Row {
                                        IconButton(onClick = { revealPass = !revealPass }) {
                                            Icon(
                                                if (revealPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onCopy(item.password, "${s.fieldPassword} — ${s.copied}", true)
                                        }) {
                                            Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }

                                if (reusePeers.isNotEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(s.sharedWith, fontSize = 11.sp, color = VaultColors.Amber)
                                        for (peer in reusePeers.take(4)) {
                                            AssistChip(
                                                onClick = { onSelectPeer(peer) },
                                                label = { Text(peer.name.ifBlank { DomainMatcher.extractHost(peer.url) }, fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Attached Passkeys Card (NEW on Android — mirrors PC extension!)
            if (isLoginItem && passkeys.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, VaultColors.Violet.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(s.passkeysSectionTitle, style = MaterialTheme.typography.labelSmall, color = VaultColors.VioletSoft, fontWeight = FontWeight.Bold)
                        passkeys.forEachIndexed { idx, pk ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pk.rpId, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    val dateStr = if (pk.createdAt > 0L) {
                                        SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(pk.createdAt))
                                    } else ""
                                    val sub = listOf(pk.userName, dateStr).filter { it.isNotBlank() }.joinToString(" • ")
                                    if (sub.isNotEmpty()) {
                                        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = VaultColors.Violet.copy(alpha = 0.18f)
                                ) {
                                    Text(
                                        "PASSKEY",
                                        color = VaultColors.VioletSoft,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6. Custom Fields
            if (item.customFields.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item.customFields.forEachIndexed { idx, cf ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(cf.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(if (cf.hidden) "••••••••" else cf.value)
                                }
                                IconButton(onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onCopy(cf.value, "${cf.name} — ${s.copied}", cf.hidden)
                                }) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            // 6.5 Password History (collapsible, synced with PC extension)
            if (isLoginItem && item.passwordHistory.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showHistory = !showHistory },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Filled.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${s.passHistoryTitle} (${item.passwordHistory.size})",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            }
                            Icon(
                                if (showHistory) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (showHistory) {
                            item.passwordHistory.forEachIndexed { idx, entry ->
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                val isShown = revealedHistoryIdx.contains(idx)
                                val dateStr = if (entry.changedAt > 0L) {
                                    SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(entry.changedAt))
                                } else ""
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        if (dateStr.isNotEmpty()) {
                                            Text(
                                                text = dateStr,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = if (isShown) entry.value else "••••••••••••",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 13.5.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                revealedHistoryIdx = if (isShown) {
                                                    revealedHistoryIdx - idx
                                                } else {
                                                    revealedHistoryIdx + idx
                                                }
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                if (isShown) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onCopy(entry.value, "${s.fieldPassword} — ${s.copied}", true)
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.ContentCopy,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onRestoreHistoryPassword(entry.value)
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.Restore,
                                                contentDescription = s.passHistoryRestore,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6.5. Encrypted File Attachments
            if (item.attachments.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            s.attachmentsTitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = VaultColors.Cobalt,
                            fontWeight = FontWeight.Bold
                        )
                        item.attachments.forEachIndexed { idx, att ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        Icons.Filled.AttachFile,
                                        contentDescription = null,
                                        tint = Color(0xFF38BDF8),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            att.name,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "${s.attachmentSingleLabel} · ${AttachmentUtils.formatSize(att.size)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                FilledTonalIconButton(onClick = { onExportAttachment(att) }) {
                                    Icon(
                                        Icons.Filled.Download,
                                        contentDescription = s.downloadAttachmentBtn,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 7. Notes
            if (item.notes.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.fieldNotes, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            Text(item.notes, fontSize = 14.sp)
                        }
                        IconButton(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onCopy(item.notes, "${s.fieldNotes} — ${s.copied}", true)
                        }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    s: AppStrings,
    existing: VaultItem?,
    prefillPassword: String = "",
    aliasConfig: AliasConfig = AliasConfig(),
    onGenerateAlias: (String, (String) -> Unit) -> Unit = { _, _ -> },
    otherVaultAttachmentBytes: Long = 0L,
    onPickAttachment: (currentAttachmentsBytes: Long, onPicked: (VaultAttachment) -> Unit) -> Unit = { _, _ -> },
    onBack: () -> Unit,
    onSave: (VaultItem) -> Unit,
    onMoveToTrash: (VaultItem) -> Unit
) {
    var type by remember(existing) { mutableStateOf(existing?.type ?: "login") }
    var name by remember(existing) { mutableStateOf(existing?.name ?: "") }
    var url by remember(existing) { mutableStateOf(existing?.url ?: "") }
    var urlMatchMode by remember(existing) { mutableStateOf(existing?.urlMatchMode?.ifBlank { "base" } ?: "base") }
    var urlMatchMenu by remember { mutableStateOf(false) }
    var sso by remember(existing) { mutableStateOf(existing?.ssoProvider ?: "") }
    var username by remember(existing) { mutableStateOf(existing?.username ?: "") }
    var password by remember(existing, prefillPassword) { mutableStateOf(existing?.password ?: prefillPassword) }
    var showPass by remember { mutableStateOf(false) }
    var totpRaw by remember(existing) {
        mutableStateOf(
            existing?.totp?.let { t ->
                if (t.isHotp) {
                    "otpauth://hotp/SovKey?secret=${t.secret}&digits=${t.digits}&counter=${t.counter}&algorithm=${t.algorithm.replace("-", "")}"
                } else if (t.digits != 6 || t.period != 30 || t.algorithm != "SHA-1") {
                    "otpauth://totp/SovKey?secret=${t.secret}&digits=${t.digits}&period=${t.period}&algorithm=${t.algorithm.replace("-", "")}"
                } else t.secret
            } ?: ""
        )
    }
    var otpType by remember(existing) { mutableStateOf(if (existing?.totp?.isHotp == true) "hotp" else "totp") }
    var hotpCounterText by remember(existing) { mutableStateOf((existing?.totp?.counter ?: 0L).toString()) }
    var cardHolder by remember(existing) { mutableStateOf(existing?.card?.holder ?: "") }
    var cardNumber by remember(existing) { mutableStateOf(existing?.card?.number?.let { CardUtils.formatNumber(it) } ?: "") }
    var cardExpMonth by remember(existing) { mutableStateOf(existing?.card?.expMonth ?: "") }
    var cardExpYear by remember(existing) { mutableStateOf(existing?.card?.expYear ?: "") }
    var cardCvv by remember(existing) { mutableStateOf(existing?.card?.cvv ?: "") }
    var cardPin by remember(existing) { mutableStateOf(existing?.card?.pin ?: "") }
    var showCardCvv by remember { mutableStateOf(false) }
    var showCardPin by remember { mutableStateOf(false) }
    var idFullName by remember(existing) { mutableStateOf(existing?.identity?.fullName ?: "") }
    var idEmail by remember(existing) { mutableStateOf(existing?.identity?.email ?: "") }
    var idPhone by remember(existing) { mutableStateOf(existing?.identity?.phone ?: "") }
    var idCompany by remember(existing) { mutableStateOf(existing?.identity?.company ?: "") }
    var idAddress by remember(existing) { mutableStateOf(existing?.identity?.address ?: "") }
    var idCity by remember(existing) { mutableStateOf(existing?.identity?.city ?: "") }
    var idPostal by remember(existing) { mutableStateOf(existing?.identity?.postalCode ?: "") }
    var idCountry by remember(existing) { mutableStateOf(existing?.identity?.country ?: "") }
    var idNumber by remember(existing) { mutableStateOf(existing?.identity?.idNumber ?: "") }
    var showIdNumber by remember { mutableStateOf(false) }
    var passkeysJson by remember(existing) { mutableStateOf(existing?.passkeysJson ?: "[]") }
    var tagsText by remember(existing) { mutableStateOf(existing?.tags?.joinToString(", ") ?: "") }
    var customFields by remember(existing) { mutableStateOf(existing?.customFields ?: emptyList()) }
    var attachments by remember(existing) { mutableStateOf(existing?.attachments ?: emptyList()) }
    var aliasBusy by remember { mutableStateOf(false) }
    var notes by remember(existing) { mutableStateOf(existing?.notes ?: "") }
    var favorite by remember(existing) { mutableStateOf(existing?.favorite ?: false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var ssoDropdown by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }

    val editPasskeys = remember(passkeysJson) {
        PasskeyEngine.listPasskeys(VaultItem(passkeysJson = passkeysJson))
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(if (existing == null) s.newEntry else s.editEntry, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    IconButton(onClick = { favorite = !favorite }) {
                        Icon(
                            if (favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = null,
                            tint = if (favorite) VaultColors.Amber else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (existing != null) {
                        IconButton(onClick = { onMoveToTrash(existing) }) {
                            Icon(Icons.Filled.Delete, contentDescription = s.deleteBtn, tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                FilterChip(selected = type == "login", onClick = { type = "login" }, label = { Text(s.typeLogin) })
                FilterChip(selected = type == "card", onClick = { type = "card" }, label = { Text(s.typeCard) })
                FilterChip(selected = type == "identity", onClick = { type = "identity" }, label = { Text(s.typeIdentity) })
                FilterChip(selected = type == "note", onClick = { type = "note" }, label = { Text(s.typeNote) })
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it; err = "" },
                label = { Text(s.fieldName) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (type == "login") {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(s.fieldUrl) },
                    minLines = 1,
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                val matchOptions = listOf(
                    "base" to s.urlMatchBase,
                    "host" to s.urlMatchHost,
                    "exact" to s.urlMatchExact,
                    "never" to s.urlMatchNever
                )
                Box {
                    OutlinedTextField(
                        value = matchOptions.firstOrNull { it.first == urlMatchMode }?.second ?: s.urlMatchBase,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(s.urlMatchModeLabel) },
                        shape = RoundedCornerShape(12.dp),
                        trailingIcon = {
                            IconButton(onClick = { urlMatchMenu = true }) {
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().clickable { urlMatchMenu = true }
                    )
                    DropdownMenu(expanded = urlMatchMenu, onDismissRequest = { urlMatchMenu = false }) {
                        matchOptions.forEach { (code, lbl) ->
                            DropdownMenuItem(
                                text = { Text(lbl) },
                                onClick = { urlMatchMode = code; urlMatchMenu = false }
                            )
                        }
                    }
                }

                Box {
                    OutlinedTextField(
                        value = if (sso.isEmpty()) s.ssoStandard else ssoLabel(sso),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(s.fieldSso) },
                        shape = RoundedCornerShape(12.dp),
                        trailingIcon = {
                            IconButton(onClick = { ssoDropdown = true }) {
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().clickable { ssoDropdown = true }
                    )
                    DropdownMenu(expanded = ssoDropdown, onDismissRequest = { ssoDropdown = false }) {
                        SSO_OPTIONS.forEach { (code, lbl) ->
                            DropdownMenuItem(
                                text = { Text(if (code.isEmpty()) s.ssoStandard else lbl) },
                                onClick = { sso = code; ssoDropdown = false }
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(s.fieldLogin) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    if (aliasConfig.provider != "off" && aliasConfig.apiKey.isNotBlank()) {
                        FilledTonalIconButton(
                            enabled = !aliasBusy,
                            onClick = {
                                aliasBusy = true
                                val hint = DomainMatcher.extractHost(url).ifBlank { name.trim() }
                                onGenerateAlias(hint) { generated ->
                                    if (generated.isNotBlank()) username = generated
                                    aliasBusy = false
                                }
                            }
                        ) {
                            Icon(Icons.Filled.AlternateEmail, contentDescription = s.aliasGenBtn)
                        }
                    }
                }

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(s.fieldPassword) },
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(if (showPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        shape = RoundedCornerShape(10.dp),
                        onClick = {
                            password = VaultCrypto.generatePassword(20)
                            showPass = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.generateBtn)
                    }
                    OutlinedButton(
                        shape = RoundedCornerShape(10.dp),
                        onClick = {
                            password = VaultCrypto.generatePassphrase(4)
                            showPass = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(s.passphraseBtn)
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = totpRaw,
                        onValueChange = { totpRaw = it; err = "" },
                        label = { Text(s.fieldTotp) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalIconButton(onClick = { showQrScanner = !showQrScanner }) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = s.scanQrBtn)
                    }
                }

                if (showQrScanner) {
                    QrScannerBox(
                        onQrDetected = { qr ->
                            val parsed = TotpEngine.parseOtpInput(qr)
                            if (parsed != null) {
                                totpRaw = qr
                                otpType = if (parsed.config.isHotp) "hotp" else "totp"
                                hotpCounterText = parsed.config.counter.toString()
                                if (name.isBlank() && parsed.issuer.isNotBlank()) name = parsed.issuer
                                if (username.isBlank() && parsed.account.isNotBlank()) username = parsed.account
                                showQrScanner = false
                            }
                        }
                    )
                }

                if (totpRaw.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FilterChip(
                            selected = otpType == "totp",
                            onClick = { otpType = "totp" },
                            label = { Text("TOTP (30s)") }
                        )
                        FilterChip(
                            selected = otpType == "hotp",
                            onClick = { otpType = "hotp" },
                            label = { Text("HOTP (RFC 4226)") }
                        )
                    }
                    if (otpType == "hotp") {
                        OutlinedTextField(
                            value = hotpCounterText,
                            onValueChange = { v -> hotpCounterText = v.filter { it.isDigit() } },
                            label = { Text(s.hotpCounterLabel) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (editPasskeys.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, VaultColors.Violet.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(s.passkeysSectionTitle, style = MaterialTheme.typography.labelSmall, color = VaultColors.VioletSoft, fontWeight = FontWeight.Bold)
                            editPasskeys.forEach { pk ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pk.rpId, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                                        if (pk.userName.isNotBlank()) {
                                            Text(pk.userName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    IconButton(onClick = {
                                        passkeysJson = PasskeyEngine.removePasskeyFromJson(passkeysJson, pk.id)
                                    }) {
                                        Icon(Icons.Filled.Delete, contentDescription = s.deleteForeverBtn, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (type == "card") {
                val cleanNum = CardUtils.cleanNumber(cardNumber)
                val detectedBrand = CardUtils.detectBrand(cleanNum)
                val luhnState = if (cleanNum.length >= 12) CardUtils.isValidLuhn(cleanNum) else null

                OutlinedTextField(
                    value = cardHolder,
                    onValueChange = { cardHolder = it },
                    label = { Text(s.cardHolderLabel) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cardNumber,
                    onValueChange = { cardNumber = CardUtils.formatNumber(it) },
                    label = {
                        Text(
                            if (detectedBrand.isNotEmpty()) "${s.cardNumberLabel} · $detectedBrand" else s.cardNumberLabel
                        )
                    },
                    supportingText = if (luhnState != null) {
                        {
                            Text(
                                text = if (luhnState) s.cardValidLuhn else s.cardInvalidLuhn,
                                color = if (luhnState) VaultColors.EmeraldBright else VaultColors.Amber
                            )
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = cardExpMonth,
                        onValueChange = { cardExpMonth = it.filter { ch -> ch.isDigit() }.take(2) },
                        label = { Text(s.cardExpMonthLabel) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = cardExpYear,
                        onValueChange = { cardExpYear = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text(s.cardExpYearLabel) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = cardCvv,
                        onValueChange = { cardCvv = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text(s.cardCvvLabel) },
                        visualTransformation = if (showCardCvv) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showCardCvv = !showCardCvv }) {
                                Icon(if (showCardCvv) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = cardPin,
                        onValueChange = { cardPin = it.filter { ch -> ch.isDigit() }.take(8) },
                        label = { Text(s.cardPinLabel) },
                        visualTransformation = if (showCardPin) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showCardPin = !showCardPin }) {
                                Icon(if (showCardPin) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (type == "identity") {
                OutlinedTextField(
                    value = idFullName,
                    onValueChange = { idFullName = it },
                    label = { Text(s.idFullNameLabel) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = idEmail,
                        onValueChange = { idEmail = it },
                        label = { Text(s.idEmailLabel) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = idPhone,
                        onValueChange = { idPhone = it },
                        label = { Text(s.idPhoneLabel) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = idCompany,
                    onValueChange = { idCompany = it },
                    label = { Text(s.idCompanyLabel) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = idAddress,
                    onValueChange = { idAddress = it },
                    label = { Text(s.idAddressLabel) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = idCity,
                        onValueChange = { idCity = it },
                        label = { Text(s.idCityLabel) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = idPostal,
                        onValueChange = { idPostal = it },
                        label = { Text(s.idPostalLabel) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(0.8f)
                    )
                }
                OutlinedTextField(
                    value = idCountry,
                    onValueChange = { idCountry = it },
                    label = { Text(s.idCountryLabel) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = idNumber,
                    onValueChange = { idNumber = it },
                    label = { Text(s.idNumberLabel) },
                    visualTransformation = if (showIdNumber) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showIdNumber = !showIdNumber }) {
                            Icon(if (showIdNumber) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Tags (compact single row with 1-tap presets)
            OutlinedTextField(
                value = tagsText,
                onValueChange = { tagsText = it },
                label = { Text(s.tagsFieldLabel) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val presetTagList = if (s.typeLogin == "Логин" || s.typeLogin == "Логін") {
                    listOf("Крипта", "Почта", "Банки", "Игры", "Работа", "Соцсети")
                } else {
                    listOf("Crypto", "Mail", "Banking", "Gaming", "Work", "Social")
                }
                presetTagList.forEach { presetTag ->
                    val currentTags = tagsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    val hasTag = currentTags.any { it.equals(presetTag, ignoreCase = true) }
                    FilterChip(
                        selected = hasTag,
                        onClick = {
                            val next = if (hasTag) {
                                currentTags.filterNot { it.equals(presetTag, ignoreCase = true) }
                            } else {
                                currentTags + presetTag
                            }
                            tagsText = next.joinToString(", ")
                        },
                        label = { Text("#$presetTag", fontSize = 11.5.sp) }
                    )
                }
            }

            // Custom Fields Editor
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(s.customFieldsTitle, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { customFields = customFields + CustomField("", "", false) }) {
                            Text(s.addCustomFieldBtn, fontSize = 12.sp)
                        }
                    }
                    customFields.forEachIndexed { idx, cf ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = cf.name,
                                onValueChange = { v ->
                                    customFields = customFields.mapIndexed { i, x -> if (i == idx) x.copy(name = v) else x }
                                },
                                placeholder = { Text(s.customFieldNameHint, fontSize = 12.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(0.9f)
                            )
                            OutlinedTextField(
                                value = cf.value,
                                onValueChange = { v ->
                                    customFields = customFields.mapIndexed { i, x -> if (i == idx) x.copy(value = v) else x }
                                },
                                placeholder = { Text(s.customFieldValueHint, fontSize = 12.sp) },
                                visualTransformation = if (cf.hidden) PasswordVisualTransformation() else VisualTransformation.None,
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1.1f)
                            )
                            IconButton(
                                onClick = {
                                    customFields = customFields.mapIndexed { i, x -> if (i == idx) x.copy(hidden = !x.hidden) else x }
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    if (cf.hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    customFields = customFields.filterIndexed { i, _ -> i != idx }
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Encrypted Attachments Editor
            val localAttBytes = attachments.sumOf { it.storedBytesEstimate() }
            val usedAttBytes = otherVaultAttachmentBytes + localAttBytes
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.attachmentsTitle, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "${AttachmentUtils.formatSize(usedAttBytes)} / ${AttachmentUtils.formatSize(AttachmentUtils.MAX_VAULT_BYTES)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = {
                            onPickAttachment(usedAttBytes) { added ->
                                attachments = attachments + added
                            }
                        }) {
                            Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(s.attachFileBtn, fontSize = 12.sp)
                        }
                    }
                    attachments.forEachIndexed { idx, att ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(att.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val meta = if (att.gz) {
                                    "${AttachmentUtils.formatSize(att.size)} → ${AttachmentUtils.formatSize(att.storedBytesEstimate())} (gzip)"
                                } else {
                                    AttachmentUtils.formatSize(att.size)
                                }
                                Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(
                                onClick = { attachments = attachments.filterIndexed { i, _ -> i != idx } },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = s.deleteForeverBtn, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(s.fieldNotes) },
                minLines = if (type == "note") 6 else 2,
                maxLines = 10,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (err.isNotEmpty()) {
                Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Button(
                shape = RoundedCornerShape(12.dp),
                onClick = {
                    val cleanName = name.trim()
                    if (cleanName.isEmpty()) {
                        err = "${s.fieldName}?"
                        return@Button
                    }
                    var totpObj: TotpConfig? = null
                    if (type == "login" && totpRaw.isNotBlank()) {
                        val p = TotpEngine.parseOtpInput(totpRaw)
                        if (p == null) {
                            err = "Invalid 2FA key"
                            return@Button
                        }
                        val finalType = if (totpRaw.trim().startsWith("otpauth://", ignoreCase = true)) {
                            if (p.config.isHotp) "hotp" else "totp"
                        } else otpType
                        val cntVal = hotpCounterText.toLongOrNull()?.coerceAtLeast(0L) ?: p.config.counter
                        totpObj = p.config.copy(
                            type = finalType,
                            counter = if (finalType == "hotp") cntVal else 0L
                        )
                    }

                    val isLogin = type == "login"
                    val isCard = type == "card"
                    val isIdentity = type == "identity"
                    val identityObj = if (isIdentity) {
                        IdentityData(
                            fullName = idFullName.trim(),
                            email = idEmail.trim(),
                            phone = idPhone.trim(),
                            company = idCompany.trim(),
                            address = idAddress.trim(),
                            city = idCity.trim(),
                            postalCode = idPostal.trim(),
                            country = idCountry.trim(),
                            idNumber = idNumber.trim()
                        )
                    } else null
                    val cardObj = if (isCard) {
                        val cleanNum = CardUtils.cleanNumber(cardNumber)
                        CardData(
                            number = cleanNum,
                            holder = cardHolder.trim(),
                            expMonth = cardExpMonth.filter { it.isDigit() }.take(2).let { if (it.isNotEmpty()) it.padStart(2, '0') else "" },
                            expYear = cardExpYear.filter { it.isDigit() }.takeLast(2),
                            cvv = cardCvv.filter { it.isDigit() }.take(4),
                            pin = cardPin.filter { it.isDigit() }.take(8),
                            brand = CardUtils.detectBrand(cleanNum)
                        )
                    } else null

                    val prevPass = existing?.password ?: ""
                    val newPass = if (!isLogin) "" else password
                    val nextHistory = if (isLogin && prevPass.isNotEmpty() && prevPass != newPass) {
                        (listOf(PasswordHistoryEntry(prevPass, System.currentTimeMillis())) +
                            (existing?.passwordHistory ?: emptyList())).take(5)
                    } else {
                        existing?.passwordHistory ?: emptyList()
                    }

                    val updated = VaultItem(
                        id = existing?.id ?: java.util.UUID.randomUUID().toString(),
                        type = type,
                        name = cleanName,
                        url = if (!isLogin) "" else DomainMatcher.splitUrls(url).joinToString("\n"),
                        urlMatchMode = if (!isLogin) "base" else urlMatchMode,
                        ssoProvider = if (!isLogin) "" else sso,
                        username = if (!isLogin) "" else username.trim(),
                        password = newPass,
                        hibpBreached = if (isLogin && existing != null && prevPass == newPass) existing.hibpBreached else false,
                        passwordHistory = nextHistory,
                        customFields = customFields
                            .map { it.copy(name = it.name.trim(), value = it.value.trim()) }
                            .filter { it.name.isNotEmpty() || it.value.isNotEmpty() },
                        totp = totpObj,
                        card = cardObj,
                        identity = identityObj,
                        attachments = attachments,
                        passkeysJson = if (!isLogin) "[]" else passkeysJson,
                        tags = tagsText.split(",")
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .distinctBy { it.lowercase() },
                        favorite = favorite,
                        notes = notes.trim(),
                        lastUsedAt = existing?.lastUsedAt ?: 0L,
                        updatedAt = System.currentTimeMillis(),
                        deletedAt = null
                    )
                    onSave(updated)
                },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text(s.saveBtn, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
