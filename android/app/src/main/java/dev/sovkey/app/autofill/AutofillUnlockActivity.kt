package dev.sovkey.app.autofill

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.autofill.Dataset
import android.service.autofill.Presentations
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import dev.sovkey.app.R
import dev.sovkey.app.biometric.BiometricVaultHelper
import dev.sovkey.app.crypto.VaultCrypto
import dev.sovkey.app.model.AppSettings
import dev.sovkey.app.model.CardUtils
import dev.sovkey.app.model.DomainMatcher
import dev.sovkey.app.model.VaultData
import dev.sovkey.app.model.VaultItem
import dev.sovkey.app.storage.ClipboardHelper
import dev.sovkey.app.storage.VaultRepository
import dev.sovkey.app.storage.VaultSessionHolder
import dev.sovkey.app.totp.TotpEngine
import dev.sovkey.app.ui.AppStrings
import dev.sovkey.app.ui.VaultKeyTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AutofillUnlockActivity : FragmentActivity() {

    companion object {
        const val EXTRA_USERNAME_ID = "vk_af_user_id"
        const val EXTRA_PASSWORD_ID = "vk_af_pass_id"
        const val EXTRA_OTP_SINGLE_ID = "vk_af_otp_single_id"
        const val EXTRA_OTP_SPLIT_IDS = "vk_af_otp_split_ids"
        const val EXTRA_CARD_NUMBER_ID = "vk_af_cc_num_id"
        const val EXTRA_CARD_HOLDER_ID = "vk_af_cc_holder_id"
        const val EXTRA_CARD_EXP_ID = "vk_af_cc_exp_id"
        const val EXTRA_CARD_EXP_MONTH_ID = "vk_af_cc_exp_m_id"
        const val EXTRA_CARD_EXP_YEAR_ID = "vk_af_cc_exp_y_id"
        const val EXTRA_CARD_CVV_ID = "vk_af_cc_cvv_id"
        const val EXTRA_FOCUSED_ID = "vk_af_focused_id"
        const val EXTRA_IS_OTP_MODE = "vk_af_is_otp_mode"
        const val EXTRA_IS_CARD_MODE = "vk_af_is_card_mode"
        const val EXTRA_WEB_DOMAIN = "vk_af_web_domain"
        const val EXTRA_PACKAGE_NAME = "vk_af_pkg_name"
    }

    @Suppress("DEPRECATION")
    private fun getAutofillIdExtra(key: String): AutofillId? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, AutofillId::class.java)
        } else {
            intent.getParcelableExtra(key)
        }

    @Suppress("DEPRECATION")
    private fun getAutofillIdListExtra(key: String): List<AutofillId> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(key, AutofillId::class.java) ?: emptyList()
        } else {
            intent.getParcelableArrayListExtra<AutofillId>(key) ?: emptyList()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!VaultRepository(this).loadSettings().allowScreenshots) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }

        val userId = getAutofillIdExtra(EXTRA_USERNAME_ID)
        val passId = getAutofillIdExtra(EXTRA_PASSWORD_ID)
        val otpSingleId = getAutofillIdExtra(EXTRA_OTP_SINGLE_ID)
        val otpSplitIds = getAutofillIdListExtra(EXTRA_OTP_SPLIT_IDS)
        val cardNumberId = getAutofillIdExtra(EXTRA_CARD_NUMBER_ID)
        val cardHolderId = getAutofillIdExtra(EXTRA_CARD_HOLDER_ID)
        val cardExpId = getAutofillIdExtra(EXTRA_CARD_EXP_ID)
        val cardExpMonthId = getAutofillIdExtra(EXTRA_CARD_EXP_MONTH_ID)
        val cardExpYearId = getAutofillIdExtra(EXTRA_CARD_EXP_YEAR_ID)
        val cardCvvId = getAutofillIdExtra(EXTRA_CARD_CVV_ID)
        val focusedId = getAutofillIdExtra(EXTRA_FOCUSED_ID)
        val isOtpMode = intent.getBooleanExtra(EXTRA_IS_OTP_MODE, false)
        val isCardMode = intent.getBooleanExtra(EXTRA_IS_CARD_MODE, false)
        val webDomain = intent.getStringExtra(EXTRA_WEB_DOMAIN)
        val pkgName = intent.getStringExtra(EXTRA_PACKAGE_NAME)

        val repo = VaultRepository(this)
        val settings = repo.loadSettings()
        val s = AppStrings.resolve(settings.language)
        val bioEnabled = BiometricVaultHelper.isEnabled(this)

        setContent {
            VaultKeyTheme(themePref = settings.theme) {
                var unlocked by remember { mutableStateOf(VaultSessionHolder.isUnlocked()) }
                var pickerMode by remember { mutableStateOf(when { isCardMode -> "card"; isOtpMode -> "otp"; else -> "login" }) }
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

                fun triggerBiometric() {
                    BiometricVaultHelper.unlock(
                        activity = this@AutofillUnlockActivity,
                        title = s.unlockTitle,
                        cancelText = s.cancel,
                        onSuccess = { key, salt ->
                            scope.launch {
                                busy = true
                                val bundle = withContext(Dispatchers.IO) { repo.readEncryptedBundle() }
                                if (bundle != null) {
                                    try {
                                        val data = withContext(Dispatchers.IO) {
                                            VaultData.fromJson(VaultCrypto.decryptJson(bundle, key))
                                        }
                                        VaultSessionHolder.setUnlocked(key, salt, data, settings.autoLockMinutes, bundle.kdfParams())
                                        unlocked = true
                                    } catch (_: Exception) {
                                        errorMsg = s.wrongPassword
                                    }
                                }
                                busy = false
                            }
                        },
                        onError = { msg -> errorMsg = msg }
                    )
                }

                LaunchedEffect(Unit) {
                    if (!unlocked && bioEnabled) {
                        triggerBiometric()
                    }
                }

                Surface(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding(), color = MaterialTheme.colorScheme.background) {
                    if (!unlocked) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Filled.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                when { isCardMode -> "SovKey • ${s.tabCards}"; isOtpMode -> "SovKey • 2FA"; else -> s.unlockTitle },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                webDomain ?: pkgName ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(20.dp))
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
                            ) {
                                Text(if (busy) "..." else s.unlockBtn)
                            }
                            if (bioEnabled) {
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton(
                                    onClick = { triggerBiometric() },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Filled.Fingerprint, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(s.unlockBioBtn)
                                }
                            }
                        }
                    } else {
                        val allItems = remember(unlocked, pickerMode) {
                            val base = VaultSessionHolder.vault?.items?.filter { it.isActive && !it.isNote } ?: emptyList()
                            when (pickerMode) {
                                "card" -> base.filter { it.isCard && it.card != null }
                                "otp" -> base.filter { !it.isCard && !it.isIdentity && it.totp != null }
                                else -> base.filter { !it.isCard && !it.isIdentity }
                            }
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
                                    (it.card?.number?.takeLast(4)?.contains(q) == true)
                            }.sortedWith(
                                compareByDescending<VaultItem> { DomainMatcher.matchesWebOrPackage(it, webDomain, pkgName) }
                                    .thenByDescending { it.favorite }
                                    .thenByDescending { it.lastUsedAt }
                                    .thenBy { it.name.lowercase() }
                            )
                        }
                        val isBindableNativeApp = !pkgName.isNullOrBlank() &&
                            webDomain.isNullOrBlank() &&
                            !DomainMatcher.isBrowserPackage(pkgName)
                        val alreadyHasMatch = remember(allItems) {
                            isBindableNativeApp && allItems.any { DomainMatcher.matchesWebOrPackage(it, null, pkgName) }
                        }
                        var bindAppToSelected by remember(alreadyHasMatch) {
                            mutableStateOf(isBindableNativeApp && !alreadyHasMatch)
                        }
                        var savingSelection by remember { mutableStateOf(false) }

                        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                            Text(
                                text = when (pickerMode) {
                                    "card" -> "SovKey ${s.tabCards} — ${webDomain ?: pkgName ?: ""}"
                                    "otp" -> "SovKey 2FA — ${webDomain ?: pkgName ?: ""}"
                                    else -> "SovKey — ${webDomain ?: pkgName ?: ""}"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = pickerMode == "login",
                                    onClick = { pickerMode = "login" },
                                    label = { Text(s.typeLogin) }
                                )
                                FilterChip(
                                    selected = pickerMode == "otp",
                                    onClick = { pickerMode = "otp" },
                                    label = { Text("2FA") }
                                )
                                FilterChip(
                                    selected = pickerMode == "card",
                                    onClick = { pickerMode = "card" },
                                    label = { Text(s.tabCards) }
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = { Text(s.searchHint) },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            if (isBindableNativeApp) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { bindAppToSelected = !bindAppToSelected }
                                        .padding(bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = bindAppToSelected,
                                        onCheckedChange = { bindAppToSelected = it }
                                    )
                                    Text(
                                        text = "${s.autofillBindAppLabel} ($pkgName)",
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(filtered, key = { it.id }) { item ->
                                    val totpRes = remember(item.totp, tickNow / 1000L) {
                                        item.totp?.let { cfg ->
                                            try { TotpEngine.generate(cfg, tickNow) } catch (_: Exception) { null }
                                        }
                                    }
                                    Card(
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !savingSelection) {
                                                savingSelection = true
                                                scope.launch {
                                                    if (isBindableNativeApp && bindAppToSelected && !pkgName.isNullOrBlank()) {
                                                        val key = VaultSessionHolder.aesKey
                                                        val salt = VaultSessionHolder.salt
                                                        val curVault = VaultSessionHolder.vault
                                                        if (key != null && salt != null && curVault != null &&
                                                            !DomainMatcher.matchesWebOrPackage(item, null, pkgName)
                                                        ) {
                                                            val appUri = "androidapp://$pkgName"
                                                            val urls = DomainMatcher.splitUrls(item.url).toMutableList()
                                                            if (urls.none { it.equals(appUri, ignoreCase = true) }) {
                                                                urls.add(appUri)
                                                                val updated = item.copy(
                                                                    url = urls.joinToString("\n"),
                                                                    updatedAt = System.currentTimeMillis()
                                                                )
                                                                val nextVault = curVault.copy(
                                                                    items = curVault.items.map { if (it.id == item.id) updated else it }
                                                                )
                                                                VaultSessionHolder.vault = nextVault
                                                                withContext(Dispatchers.IO + NonCancellable) {
                                                                    try { repo.saveVault(nextVault, key, salt) } catch (_: Exception) {}
                                                                }
                                                            }
                                                        }
                                                    }
                                                    if (pickerMode == "login") {
                                                        VaultSessionHolder.noteLoginFill(pkgName, webDomain)
                                                    }
                                                    returnCredential(
                                                        item = item,
                                                        userId = userId,
                                                        passId = passId,
                                                        otpSingleId = otpSingleId,
                                                        otpSplitIds = otpSplitIds,
                                                        cardNumberId = cardNumberId,
                                                        cardHolderId = cardHolderId,
                                                        cardExpId = cardExpId,
                                                        cardExpMonthId = cardExpMonthId,
                                                        cardExpYearId = cardExpYearId,
                                                        cardCvvId = cardCvvId,
                                                        focusedId = focusedId,
                                                        isOtpMode = pickerMode == "otp",
                                                        settings = settings,
                                                        strings = s
                                                    )
                                                }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp).fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    item.name.ifBlank { DomainMatcher.extractHost(item.url) },
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val rowSub = if (item.isCard && item.card != null) {
                                                    val c = item.card
                                                    val last4 = if (c.number.isNotEmpty()) CardUtils.maskNumber(c.number) else s.typeCard
                                                    listOf(c.resolvedBrand, last4, c.formattedExpiry).filter { it.isNotBlank() }.joinToString(" · ")
                                                } else {
                                                    item.username.ifBlank { DomainMatcher.extractHost(item.url) }
                                                }
                                                Text(
                                                    rowSub,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (totpRes != null) {
                                                Spacer(Modifier.width(10.dp))
                                                Column(horizontalAlignment = Alignment.End) {
                                                    Text(
                                                        text = if (settings.hideTotpCodes) "••• •••" else totpRes.formatted,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 15.sp,
                                                        color = Color(0xFF4ADE80)
                                                    )
                                                    Text(
                                                        text = "2FA • ${totpRes.remaining}${s.secSuffix}",
                                                        fontSize = 11.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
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

    @Suppress("DEPRECATION")
    private fun returnCredential(
        item: VaultItem,
        userId: AutofillId?,
        passId: AutofillId?,
        otpSingleId: AutofillId?,
        otpSplitIds: List<AutofillId>,
        cardNumberId: AutofillId?,
        cardHolderId: AutofillId?,
        cardExpId: AutofillId?,
        cardExpMonthId: AutofillId?,
        cardExpYearId: AutofillId?,
        cardCvvId: AutofillId?,
        focusedId: AutofillId?,
        isOtpMode: Boolean,
        settings: AppSettings,
        strings: AppStrings
    ) {
        val presentation = RemoteViews(packageName, R.layout.autofill_dataset_item).apply {
            setTextViewText(R.id.af_title, item.name.ifBlank { "SovKey" })
            setTextViewText(
                R.id.af_subtitle,
                if (item.isCard && item.card != null) CardUtils.maskNumber(item.card.number) else item.username
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Dataset.Builder(Presentations.Builder().setMenuPresentation(presentation).build())
        } else {
            Dataset.Builder(presentation)
        }

        val freshTotp = item.totp?.let {
            try { TotpEngine.generate(it) } catch (_: Exception) { null }
        }

        if (item.isCard && item.card != null) {
            val c = item.card
            val cleanNum = CardUtils.cleanNumber(c.number)
            var filledAny = false
            if (cardNumberId != null && cleanNum.isNotEmpty()) {
                builder.setValue(cardNumberId, AutofillValue.forText(cleanNum))
                filledAny = true
            }
            if (cardHolderId != null && c.holder.isNotBlank()) {
                builder.setValue(cardHolderId, AutofillValue.forText(c.holder))
                filledAny = true
            }
            if (cardExpId != null && c.formattedExpiry.isNotBlank()) {
                builder.setValue(cardExpId, AutofillValue.forText(c.formattedExpiry))
                filledAny = true
            }
            if (cardExpMonthId != null && c.expMonth.isNotBlank()) {
                builder.setValue(cardExpMonthId, AutofillValue.forText(c.expMonth.padStart(2, '0').takeLast(2)))
                filledAny = true
            }
            if (cardExpYearId != null && c.expYear.isNotBlank()) {
                builder.setValue(cardExpYearId, AutofillValue.forText(c.expYear.takeLast(2)))
                filledAny = true
            }
            if (cardCvvId != null && c.cvv.isNotBlank()) {
                builder.setValue(cardCvvId, AutofillValue.forText(c.cvv))
                filledAny = true
            }
            if (!filledAny && focusedId != null && cleanNum.isNotEmpty()) {
                builder.setValue(focusedId, AutofillValue.forText(cleanNum))
            }
        } else if (isOtpMode) {
            val code = freshTotp?.code.orEmpty()
            if (code.isNotEmpty()) {
                if (otpSplitIds.size >= 4 && otpSplitIds.size <= code.length) {
                    for (i in otpSplitIds.indices) {
                        builder.setValue(otpSplitIds[i], AutofillValue.forText(code[i].toString()))
                    }
                } else if (otpSingleId != null) {
                    builder.setValue(otpSingleId, AutofillValue.forText(code))
                } else if (focusedId != null) {
                    builder.setValue(focusedId, AutofillValue.forText(code))
                }
            }
        } else {
            if (userId != null && item.username.isNotEmpty()) {
                builder.setValue(userId, AutofillValue.forText(item.username))
            } else if (userId == null && passId == null && focusedId != null && item.username.isNotEmpty()) {
                builder.setValue(focusedId, AutofillValue.forText(item.username))
            }
            if (passId != null && item.password.isNotEmpty()) {
                builder.setValue(passId, AutofillValue.forText(item.password))
            }
            if (freshTotp != null) {
                if (otpSplitIds.size >= 4 && otpSplitIds.size <= freshTotp.code.length) {
                    for (i in otpSplitIds.indices) {
                        builder.setValue(otpSplitIds[i], AutofillValue.forText(freshTotp.code[i].toString()))
                    }
                } else if (otpSingleId != null) {
                    builder.setValue(otpSingleId, AutofillValue.forText(freshTotp.code))
                } else if (settings.autoCopyTotpOnFill) {
                    // Fallback safety net: auto-copy live 2FA to clipboard for instant 1-tap paste on Step 2!
                    ClipboardHelper.copy(
                        context = applicationContext,
                        label = "SovKey 2FA",
                        text = freshTotp.code,
                        sensitive = true,
                        clearAfterSeconds = maxOf(60, settings.clipboardClearSeconds)
                    )
                    Toast.makeText(
                        applicationContext,
                        if (settings.hideTotpCodes) strings.totpCopiedToast else "${strings.totpCopiedToast} ${freshTotp.formatted}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        val reply = Intent().apply {
            putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, builder.build())
        }
        setResult(Activity.RESULT_OK, reply)
        finish()
    }
}
