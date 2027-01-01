package dev.sovkey.app.autofill

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import dev.sovkey.app.biometric.BiometricVaultHelper
import dev.sovkey.app.crypto.VaultCrypto
import dev.sovkey.app.model.CardUtils
import dev.sovkey.app.model.DomainMatcher
import dev.sovkey.app.model.VaultData
import dev.sovkey.app.model.VaultItem
import dev.sovkey.app.storage.ClipboardHelper
import dev.sovkey.app.storage.VaultRepository
import dev.sovkey.app.storage.VaultSessionHolder
import dev.sovkey.app.totp.TotpEngine
import dev.sovkey.app.ui.AppStrings
import dev.sovkey.app.ui.SiteAvatar
import dev.sovkey.app.ui.VaultColors
import dev.sovkey.app.ui.VaultKeyTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class QuickCopyActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!VaultRepository(this).loadSettings().allowScreenshots) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }

        val repo = VaultRepository(this)
        val settings = repo.loadSettings()
        val s = AppStrings.resolve(settings.language)
        val bioEnabled = BiometricVaultHelper.isEnabled(this)

        fun copyAndReturn(value: String, label: String, sensitive: Boolean) {
            ClipboardHelper.copy(applicationContext, "SovKey", value, sensitive, settings.clipboardClearSeconds)
            Toast.makeText(applicationContext, "$label — ${s.copied}", Toast.LENGTH_SHORT).show()
            finish()
        }

        setContent {
            VaultKeyTheme(themePref = settings.theme) {
                var unlocked by remember { mutableStateOf(VaultSessionHolder.isUnlocked()) }
                var masterPass by remember { mutableStateOf("") }
                var errorMsg by remember { mutableStateOf("") }
                var busy by remember { mutableStateOf(false) }
                var query by remember { mutableStateOf("") }
                var tickNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
                val scope = rememberCoroutineScope()

                LaunchedEffect(unlocked) {
                    if (unlocked) {
                        while (true) {
                            delay(1000L)
                            tickNow = System.currentTimeMillis()
                        }
                    }
                }

                fun triggerBio() {
                    BiometricVaultHelper.unlock(
                        activity = this@QuickCopyActivity,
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
                            Text("SovKey", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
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
                            TextButton(onClick = { finish() }) { Text(s.close) }
                        }
                    } else {
                        val allItems = remember(unlocked) {
                            VaultSessionHolder.vault?.items?.filter { it.isActive && !it.isNote } ?: emptyList()
                        }
                        val filtered = remember(allItems, query) {
                            val q = query.trim().lowercase()
                            allItems.filter {
                                q.isEmpty() ||
                                    it.name.lowercase().contains(q) ||
                                    it.url.lowercase().contains(q) ||
                                    it.username.lowercase().contains(q) ||
                                    (it.card?.holder?.lowercase()?.contains(q) == true) ||
                                    (it.card?.resolvedBrand?.lowercase()?.contains(q) == true) ||
                                    (it.card?.number?.takeLast(4)?.contains(q) == true) ||
                                    (it.identity?.fullName?.lowercase()?.contains(q) == true) ||
                                    (it.identity?.email?.lowercase()?.contains(q) == true) ||
                                    (it.identity?.phone?.lowercase()?.contains(q) == true)
                            }.sortedWith(
                                compareByDescending<VaultItem> { it.favorite }
                                    .thenByDescending { it.lastUsedAt }
                                    .thenBy { it.name.lowercase() }
                            )
                        }

                        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("SovKey — ${s.quickCopyTitle}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = {
                                        val pw = VaultCrypto.generatePassword(20)
                                        VaultSessionHolder.addGeneratedPassword(pw)
                                        copyAndReturn(pw, s.genQuickToast, true)
                                    }) {
                                        Icon(Icons.Filled.AutoAwesome, contentDescription = s.genTitle, tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { finish() }) {
                                        Icon(Icons.Filled.Close, contentDescription = s.close)
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = { Text(s.searchHint) },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(filtered, key = { it.id }) { item ->
                                    val totpRes = remember(item.totp, tickNow / 1000L) {
                                        item.totp?.let { cfg ->
                                            try { TotpEngine.generate(cfg, tickNow) } catch (_: Exception) { null }
                                        }
                                    }
                                    Surface(shape = RoundedCornerShape(15.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline), modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                SiteAvatar(
                                                    name = item.name,
                                                    host = if (item.isCard) "" else DomainMatcher.extractHost(item.url),
                                                    isNote = false,
                                                    showFavicon = settings.showFavicons,
                                                    size = 38.dp,
                                                    isCard = item.isCard,
                                                    isIdentity = item.isIdentity
                                                )
                                                Spacer(Modifier.width(10.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        item.name.ifBlank { DomainMatcher.extractHost(item.url) },
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    val subText = when {
                                                        item.isCard && item.card != null -> {
                                                            val c = item.card
                                                            listOf(c.resolvedBrand, CardUtils.maskNumber(c.number), c.formattedExpiry)
                                                                .filter { it.isNotBlank() }
                                                                .joinToString(" · ")
                                                        }
                                                        item.isIdentity && item.identity != null -> {
                                                            val id = item.identity
                                                            listOf(id.fullName, id.email.ifBlank { id.phone })
                                                                .filter { it.isNotBlank() }
                                                                .joinToString(" · ")
                                                        }
                                                        else -> item.username
                                                    }
                                                    if (subText.isNotBlank()) {
                                                        Text(
                                                            subText,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                                if (totpRes != null) {
                                                    val displayCode = if (settings.hideTotpCodes) "••• •••" else totpRes.formatted
                                                    Text(
                                                        if (totpRes.isHotp) "$displayCode (#${totpRes.counter})" else "$displayCode (${totpRes.remaining}${s.secSuffix})",
                                                        fontFamily = FontFamily.Monospace,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = Color(0xFF4ADE80)
                                                    )
                                                }
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                                if (item.isIdentity && item.identity != null) {
                                                    val id = item.identity
                                                    if (id.fullName.isNotBlank()) {
                                                        Button(
                                                            onClick = { copyAndReturn(id.fullName, s.idFullNameLabel, false) },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                            modifier = Modifier.weight(1f)
                                                        ) { Text(s.idFullNameLabel, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                                    }
                                                    val contactVal = id.email.ifBlank { id.phone }
                                                    val contactLbl = if (id.email.isNotBlank()) s.idEmailLabel else s.idPhoneLabel
                                                    if (contactVal.isNotBlank()) {
                                                        OutlinedButton(
                                                            onClick = { copyAndReturn(contactVal, contactLbl, false) },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                            modifier = Modifier.weight(1f)
                                                        ) { Text(contactLbl, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                                    }
                                                    if (id.idNumber.isNotBlank()) {
                                                        OutlinedButton(
                                                            onClick = { copyAndReturn(id.idNumber, s.idNumberLabel, true) },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                            modifier = Modifier.weight(0.75f)
                                                        ) { Text("ID", fontSize = 11.5.sp, maxLines = 1) }
                                                    }
                                                } else if (item.isCard && item.card != null) {
                                                    val c = item.card
                                                    if (c.number.isNotBlank()) {
                                                        Button(
                                                            onClick = { copyAndReturn(CardUtils.cleanNumber(c.number), s.cardNumberLabel, true) },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                            modifier = Modifier.weight(1f)
                                                        ) { Text(s.cardNumberLabel, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                                    }
                                                    if (c.formattedExpiry.isNotBlank()) {
                                                        OutlinedButton(
                                                            onClick = { copyAndReturn(c.formattedExpiry, s.cardExpiryLabel, false) },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                            modifier = Modifier.weight(0.75f)
                                                        ) { Text(c.formattedExpiry, fontSize = 11.5.sp, maxLines = 1) }
                                                    }
                                                    if (c.cvv.isNotBlank()) {
                                                        OutlinedButton(
                                                            onClick = { copyAndReturn(c.cvv, s.cardCvvLabel, true) },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                            modifier = Modifier.weight(0.75f)
                                                        ) { Text("CVV", fontSize = 11.5.sp, maxLines = 1) }
                                                    }
                                                } else {
                                                    if (item.username.isNotBlank()) {
                                                        OutlinedButton(
                                                            onClick = { copyAndReturn(item.username, s.fieldLogin, false) },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                            modifier = Modifier.weight(1f)
                                                        ) { Text(s.typeLogin, fontSize = 12.sp, maxLines = 1) }
                                                    }
                                                    if (item.password.isNotBlank()) {
                                                        OutlinedButton(
                                                            onClick = { copyAndReturn(item.password, s.fieldPassword, true) },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                            modifier = Modifier.weight(1f)
                                                        ) { Text(s.fieldPassword, fontSize = 12.sp, maxLines = 1) }
                                                    }
                                                    if (totpRes != null) {
                                                        Button(
                                                            onClick = {
                                                                val lbl = if (settings.hideTotpCodes) "2FA" else "2FA (${totpRes.formatted})"
                                                                copyAndReturn(totpRes.code, lbl, true)
                                                            },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                            modifier = Modifier.weight(1f)
                                                        ) { Text("2FA", fontSize = 12.sp, maxLines = 1) }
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
        }
    }
}
