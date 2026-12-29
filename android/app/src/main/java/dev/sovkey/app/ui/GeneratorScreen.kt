package dev.sovkey.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sovkey.app.crypto.VaultCrypto
import dev.sovkey.app.storage.VaultSessionHolder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasswordGeneratorScreen(
    s: AppStrings,
    onBack: () -> Unit,
    onCopyPassword: (String) -> Unit,
    onCreateEntryWithPassword: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var mode by remember { mutableStateOf("password") } // password | passphrase

    // Password mode params
    var length by remember { mutableIntStateOf(20) }
    var useUpper by remember { mutableStateOf(true) }
    var useLower by remember { mutableStateOf(true) }
    var useDigits by remember { mutableStateOf(true) }
    var useSymbols by remember { mutableStateOf(true) }
    var noAmbiguous by remember { mutableStateOf(true) }

    // Passphrase mode params
    var words by remember { mutableIntStateOf(4) }
    var separator by remember { mutableStateOf("-") }
    var capitalize by remember { mutableStateOf(true) }
    var includeNumber by remember { mutableStateOf(true) }

    fun generateNow(): String = if (mode == "passphrase") {
        VaultCrypto.generatePassphrase(
            words = words,
            separator = separator,
            capitalize = capitalize,
            includeNumber = includeNumber
        )
    } else {
        VaultCrypto.generatePassword(
            length = length,
            upper = useUpper,
            lower = useLower,
            digits = useDigits,
            symbols = useSymbols,
            excludeAmbiguous = noAmbiguous
        )
    }

    var current by remember { mutableStateOf(generateNow()) }
    var sessionHistory by remember { mutableStateOf(VaultSessionHolder.getGeneratedHistory()) }

    fun regenerate(savePrevious: Boolean = true) {
        if (savePrevious && current.isNotBlank()) {
            VaultSessionHolder.addGeneratedPassword(current)
            sessionHistory = VaultSessionHolder.getGeneratedHistory()
        }
        current = generateNow()
    }

    // Regenerate immediately when user adjusts any parameter
    LaunchedEffect(mode, length, useUpper, useLower, useDigits, useSymbols, noAmbiguous, words, separator, capitalize, includeNumber) {
        current = generateNow()
    }

    val strength = remember(current) { VaultCrypto.evaluateStrength(current) }
    val strengthColor = when (strength.score) {
        1 -> VaultColors.Danger
        2 -> VaultColors.Amber
        3 -> VaultColors.Cobalt
        else -> VaultColors.EmeraldBright
    }
    val strengthText = when (strength.level) {
        "weak" -> s.strengthWeak
        "fair" -> s.strengthFair
        "good" -> s.strengthGood
        else -> s.strengthStrong
    }

    val coloredPassword = remember(current) {
        buildAnnotatedString {
            for (ch in current) {
                when {
                    ch.isDigit() -> withStyle(SpanStyle(color = Color(0xFF60A5FA))) { append(ch) }
                    !ch.isLetterOrDigit() -> withStyle(SpanStyle(color = Color(0xFFC084FC))) { append(ch) }
                    else -> append(ch)
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(s.genTitle, fontWeight = FontWeight.Bold) },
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
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Mode Switcher
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        "password" to s.genModePassword,
                        "passphrase" to s.genModePassphrase
                    ).forEach { (id, label) ->
                        val active = mode == id
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { mode = id }
                        ) {
                            Box(modifier = Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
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

            // Password Preview Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = coloredPassword,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 26.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        FilledTonalIconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                regenerate(savePrevious = true)
                            }
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                        }
                    }

                    // Strength bar
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { (strength.score / 4f).coerceIn(0.15f, 1f) },
                            color = strengthColor,
                            trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth().height(5.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = strengthText,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = strengthColor
                            )
                            Text(
                                text = "${current.length} ch",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            shape = RoundedCornerShape(11.dp),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                VaultSessionHolder.addGeneratedPassword(current)
                                sessionHistory = VaultSessionHolder.getGeneratedHistory()
                                onCopyPassword(current)
                            },
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.genCopyBtn, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    OutlinedButton(
                        shape = RoundedCornerShape(11.dp),
                        onClick = {
                            VaultSessionHolder.addGeneratedPassword(current)
                            onCreateEntryWithPassword(current)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.genCreateEntryBtn)
                    }
                }
            }

            // Options Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (mode == "password") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(s.genLengthLabel, fontWeight = FontWeight.SemiBold)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "$length",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Slider(
                            value = length.toFloat(),
                            onValueChange = { length = it.roundToInt().coerceIn(8, 64) },
                            valueRange = 8f..64f
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = useUpper,
                                onClick = { if (!useUpper || useLower || useDigits || useSymbols) useUpper = !useUpper },
                                label = { Text(s.genUpper) },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = useLower,
                                onClick = { if (!useLower || useUpper || useDigits || useSymbols) useLower = !useLower },
                                label = { Text(s.genLower) },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = useDigits,
                                onClick = { if (!useDigits || useUpper || useLower || useSymbols) useDigits = !useDigits },
                                label = { Text(s.genDigits) },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = useSymbols,
                                onClick = { if (!useSymbols || useUpper || useLower || useDigits) useSymbols = !useSymbols },
                                label = { Text(s.genSymbols) },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(s.genNoAmbiguous, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Switch(checked = noAmbiguous, onCheckedChange = { noAmbiguous = it })
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(s.genWordsLabel, fontWeight = FontWeight.SemiBold)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "$words",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Slider(
                            value = words.toFloat(),
                            onValueChange = { words = it.roundToInt().coerceIn(3, 8) },
                            valueRange = 3f..8f,
                            steps = 4
                        )

                        Text(s.genSeparatorLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("-" to "-", "_" to "_", "." to ".", " " to s.genSpaceSep).forEach { (sep, lbl) ->
                                FilterChip(
                                    selected = separator == sep,
                                    onClick = { separator = sep },
                                    label = { Text(lbl, maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(s.genCapitalize, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Switch(checked = capitalize, onCheckedChange = { capitalize = it })
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(s.genIncludeNumber, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Switch(checked = includeNumber, onCheckedChange = { includeNumber = it })
                        }
                    }
                }
            }

            // Session History Card (RAM-only, automatically purged on lock)
            if (sessionHistory.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.genSessionHistoryTitle, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                Text(s.genSessionHistoryHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = {
                                VaultSessionHolder.clearGeneratedHistory()
                                sessionHistory = emptyList()
                            }) {
                                Text(s.genClearHistoryBtn, fontSize = 12.sp)
                            }
                        }

                        sessionHistory.forEachIndexed { idx, (pw, ts) ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ts))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pw,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = timeStr,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onCopyPassword(pw)
                                }) {
                                    Icon(
                                        Icons.Filled.ContentCopy,
                                        contentDescription = s.genCopyBtn,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
