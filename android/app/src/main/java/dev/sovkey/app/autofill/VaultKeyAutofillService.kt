package dev.sovkey.app.autofill

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.InlinePresentation
import android.service.autofill.Presentations
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.text.InputType
import android.util.Log
import dev.sovkey.app.BuildConfig
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.v1.InlineSuggestionUi
import dev.sovkey.app.MainActivity
import dev.sovkey.app.R
import dev.sovkey.app.model.CardUtils
import dev.sovkey.app.model.DomainMatcher
import dev.sovkey.app.model.TrustedBrowsers
import dev.sovkey.app.model.VaultItem
import dev.sovkey.app.storage.VaultRepository
import dev.sovkey.app.storage.VaultSessionHolder
import dev.sovkey.app.totp.TotpEngine
import dev.sovkey.app.ui.AppStrings
import java.util.concurrent.atomic.AtomicInteger

data class ParsedAutofillFields(
    val usernameId: AutofillId? = null,
    val passwordId: AutofillId? = null,
    val otpSingleId: AutofillId? = null,
    val cardNumberId: AutofillId? = null,
    val cardHolderId: AutofillId? = null,
    val cardExpId: AutofillId? = null,
    val cardExpMonthId: AutofillId? = null,
    val cardExpYearId: AutofillId? = null,
    val cardCvvId: AutofillId? = null,
    val extraOtpSingleIds: List<AutofillId> = emptyList(),
    val otpSplitIds: List<AutofillId> = emptyList(),
    val focusedEditableId: AutofillId? = null,
    val focusedIsOtp: Boolean = false,
    val focusedIsNumeric: Boolean = false,
    val pageHasOtpContext: Boolean = false,
    val pageHasAuthContext: Boolean = false,
    val fallbackEditableId: AutofillId? = null,
    val webDomain: String? = null,
    val webDomainUnsafe: Boolean = false,
    val packageName: String? = null,
    val editableCount: Int = 0,
    val debugSummary: String = ""
) {
    val hasOtpTarget: Boolean
        get() = otpSingleId != null || otpSplitIds.isNotEmpty()
    val hasCardTarget: Boolean
        get() = cardNumberId != null || cardCvvId != null || cardExpId != null || cardExpMonthId != null
}

class VaultKeyAutofillService : AutofillService() {

    companion object {
        private const val TAG = "SovKeyAF"
        private val reqIdGen = AtomicInteger(1000)

        private val RE_OTP_HINT = Regex(
            "(one.?time.?code|2fa|totp|mfa|multi.?factor|authenticator|authentication.?code|auth.?code|backup.?code|otp|verification.?code|security.?code|passcode|app.?code|token|two.?factor|two.?step|6.?digit|8.?digit|000000|123456|6.?знач|8.?знач|шестизнач|код.?подтвержд|код.?безопасн|код.?аутент|резервн.*код|двухфактор|двухэтап|аутентификатор|одноразов)",
            RegexOption.IGNORE_CASE
        )
        private val RE_OTP_PAGE_CTX = Regex(
            "(2fa|totp|mfa|multi.?factor|authenticator|authentication.?code|auth.?code|backup.?code|google.?auth|two.?factor|two.?step|one.?time|verification.?code|security.?code|security.?verification|enter.?the.?code|enter.?code|6.?digit|8.?digit|6.?знач|8.?знач|шестизнач|аутентификатор|двухфактор|двухэтап|код.?подтвержд|код.?безопасн|код.?аутент|резервн.*код|код.?из.?приложен|введите.?код|подтверждени|верификац|одноразов)",
            RegexOption.IGNORE_CASE
        )
        private val RE_NON_AUTH_EXCLUDE = Regex(
            "(search|query|filter|promo|coupon|referral|invite|zip|postal|captcha|поиск|промокод|реферал|индекс|капча)",
            RegexOption.IGNORE_CASE
        )
        private val RE_USERNAME_META = Regex(
            "(email|e-mail|user|login|account|subaccount|phone|mobile|логин|почт|эл\\.?\\s*почт|имя.?пользовател|аккаунт|субаккаунт|телефон|номер)",
            RegexOption.IGNORE_CASE
        )
        private val RE_PASSWORD_META = Regex(
            "(^|[^a-zа-я])(password|passwd|парол)([^a-zа-я]|$)",
            RegexOption.IGNORE_CASE
        )
        private val RE_AUTH_PAGE_CTX = Regex(
            "(sign.?in|log.?in|login|password|passkey|forgot.?password|subaccount|create.?account|войти|вход|пароль|забыли.?пароль|субаккаунт|авториз|продолжить|далее|next|continue)",
            RegexOption.IGNORE_CASE
        )
        private val RE_SMS_ONLY = Regex(
            "(sms|text.?message|email.?code|email.?verification|mail.?code|смс|код.?на.?почт|код.?из.?письм|почт.*код)",
            RegexOption.IGNORE_CASE
        )
        private val RE_CC_NUM = Regex("(credit.?card.?num|card.?num|cc.?num|номер.?карт|карт[аы])", RegexOption.IGNORE_CASE)
        private val RE_CC_CVV = Regex("(cvv|cvc|csc|security.?code|credit.?card.?sec|код.?безопасн)", RegexOption.IGNORE_CASE)
        private val RE_CC_EXP_M = Regex("(exp.?month|card.?month|cc.?month|месяц)", RegexOption.IGNORE_CASE)
        private val RE_CC_EXP_Y = Regex("(exp.?year|card.?year|cc.?year|год)", RegexOption.IGNORE_CASE)
        private val RE_CC_EXP = Regex("(expir|mm\\s*/\\s*yy|мм\\s*/\\s*гг|срок.?действ|valid.?thru)", RegexOption.IGNORE_CASE)
        private val RE_CC_HOLDER = Regex("(card.?holder|cc.?name|name.?on.?card|владел|держател)", RegexOption.IGNORE_CASE)
    }

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess(null)
            return
        }

        val isManual = (request.flags and FillRequest.FLAG_MANUAL_REQUEST) != 0
        val parsed = parseStructure(structure, isManual)

        if (parsed.webDomainUnsafe && !isManual) {
            callback.onSuccess(null)
            return
        }

        val isNativeApp = !parsed.packageName.isNullOrBlank() && !DomainMatcher.isBrowserPackage(parsed.packageName)
        val hasUnlockedNativeMatch = isNativeApp && VaultSessionHolder.isUnlocked() &&
            (VaultSessionHolder.vault?.items?.any {
                DomainMatcher.matchesWebOrPackage(it, parsed.webDomain, parsed.packageName)
            } == true)
        val recentLoginStep2 = VaultSessionHolder.wasRecentLoginFill(parsed.packageName, parsed.webDomain)

        val candidateFallback = parsed.focusedEditableId ?: parsed.fallbackEditableId
        var effectiveParsed = parsed

        // Step-2 heuristic: if user just filled Login+Password for this app/site and now sees a single field -> treat as OTP target!
        val isSingleNonUserScreen =
            effectiveParsed.editableCount == 1 &&
                effectiveParsed.usernameId == null &&
                candidateFallback != null

        if (isSingleNonUserScreen && !effectiveParsed.hasOtpTarget && (recentLoginStep2 || effectiveParsed.pageHasOtpContext || effectiveParsed.focusedIsNumeric)) {
            effectiveParsed = effectiveParsed.copy(
                otpSingleId = candidateFallback,
                focusedIsOtp = true
            )
        }

        // Ensure the currently focused editable field is ALWAYS mapped on auth/OTP/matched native screens
        if (effectiveParsed.focusedEditableId != null) {
            val fId = effectiveParsed.focusedEditableId
            val focusedMapped =
                fId == effectiveParsed.usernameId ||
                    fId == effectiveParsed.passwordId ||
                    fId == effectiveParsed.otpSingleId ||
                    effectiveParsed.extraOtpSingleIds.contains(fId) ||
                    effectiveParsed.otpSplitIds.contains(fId)

            if (!focusedMapped) {
                when {
                    effectiveParsed.passwordId == null && (effectiveParsed.pageHasOtpContext || effectiveParsed.focusedIsNumeric || recentLoginStep2) -> {
                        effectiveParsed = effectiveParsed.copy(otpSingleId = fId, focusedIsOtp = true)
                    }
                    effectiveParsed.passwordId != null && effectiveParsed.usernameId == null -> {
                        effectiveParsed = effectiveParsed.copy(usernameId = fId)
                    }
                    effectiveParsed.pageHasAuthContext || hasUnlockedNativeMatch || isManual -> {
                        effectiveParsed = effectiveParsed.copy(usernameId = fId)
                    }
                }
            }
        } else if (effectiveParsed.usernameId == null && effectiveParsed.passwordId == null && !effectiveParsed.hasOtpTarget && candidateFallback != null) {
            if (effectiveParsed.pageHasOtpContext || recentLoginStep2) {
                effectiveParsed = effectiveParsed.copy(otpSingleId = candidateFallback, focusedIsOtp = true)
            } else if (effectiveParsed.pageHasAuthContext || hasUnlockedNativeMatch || isManual) {
                effectiveParsed = effectiveParsed.copy(usernameId = candidateFallback)
            }
        }

        val hasLoginTarget = effectiveParsed.usernameId != null || effectiveParsed.passwordId != null
        if (BuildConfig.DEBUG) Log.d(
            TAG,
            "req pkg=${effectiveParsed.packageName} web=${effectiveParsed.webDomain} manual=$isManual " +
                "editables=${effectiveParsed.editableCount} focused=${effectiveParsed.focusedEditableId != null} " +
                "u=${effectiveParsed.usernameId != null} p=${effectiveParsed.passwordId != null} " +
                "otp=${effectiveParsed.otpSingleId != null} split=${effectiveParsed.otpSplitIds.size} " +
                "otpCtx=${effectiveParsed.pageHasOtpContext} step2=$recentLoginStep2 unlocked=${VaultSessionHolder.isUnlocked()} " +
                "fields=[${effectiveParsed.debugSummary}]"
        )

        if (!hasLoginTarget && !effectiveParsed.hasOtpTarget && !effectiveParsed.hasCardTarget) {
            callback.onSuccess(null)
            return
        }

        AppStrings.init(applicationContext)
        val repo = VaultRepository(this)
        if (!repo.hasVault()) {
            callback.onSuccess(null)
            return
        }

        val inlineSpecs: List<InlinePresentationSpec> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                request.inlineSuggestionsRequest?.inlinePresentationSpecs ?: emptyList()
            } else emptyList()
        val maxInline =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                request.inlineSuggestionsRequest?.maxSuggestionCount ?: 0
            } else 0
        var inlineIdx = 0

        fun nextInlineSpec(): InlinePresentationSpec? {
            if (inlineSpecs.isEmpty() || maxInline <= 0 || inlineIdx >= maxInline) return null
            val spec = inlineSpecs[inlineIdx.coerceAtMost(inlineSpecs.lastIndex)]
            inlineIdx++
            return spec
        }

        val responseBuilder = FillResponse.Builder()
        var addedCount = 0

        if (VaultSessionHolder.isUnlocked()) {
            if (effectiveParsed.hasCardTarget) {
                val cards = VaultSessionHolder.vault?.items?.filter { it.isActive && it.isCard && it.card != null }
                    ?.sortedWith(compareByDescending<VaultItem> { it.favorite }.thenByDescending { it.lastUsedAt })
                    ?: emptyList()
                for (cardItem in cards.take(5)) {
                    val ds = buildCardDataset(cardItem, effectiveParsed, nextInlineSpec())
                    if (ds != null) {
                        responseBuilder.addDataset(ds)
                        addedCount++
                    }
                }
                if (addedCount > 0) {
                    callback.onSuccess(responseBuilder.build())
                    return
                }
            }

            val allActive = VaultSessionHolder.vault?.items?.filter { it.isActive && !it.isNote && !it.isCard && !it.isIdentity } ?: emptyList()
            val matches = allActive
                .filter { DomainMatcher.matchesWebOrPackage(it, effectiveParsed.webDomain, effectiveParsed.packageName) }
                .sortedWith(
                    compareByDescending<VaultItem> { it.favorite }
                        .thenByDescending { it.lastUsedAt }
                        .thenBy { it.name.lowercase() }
                )

            val strings = AppStrings.resolve(repo.loadSettings().language)
            val preferOtpFirst =
                effectiveParsed.hasOtpTarget && (effectiveParsed.focusedIsOtp || effectiveParsed.passwordId == null || recentLoginStep2)

            if (BuildConfig.DEBUG) Log.d(TAG, "matches=${matches.size} preferOtpFirst=$preferOtpFirst extraOtp=${effectiveParsed.extraOtpSingleIds.size} maxInline=$maxInline")

            if (preferOtpFirst) {
                val totpMatches = matches.filter { it.totp != null }
                for (item in totpMatches.take(4)) {
                    val liveDatasets = buildLiveOtpDatasets(
                        item = item,
                        subtitle = strings.liveTotpChipSub,
                        parsed = effectiveParsed,
                        nextSpec = { nextInlineSpec() }
                    )
                    for (ds in liveDatasets) {
                        responseBuilder.addDataset(ds)
                        addedCount++
                    }
                }
                // If this single field also looked like a password (e.g. Proton two-password mode), offer Password as secondary option
                if (effectiveParsed.passwordId != null) {
                    val firstWithPass = matches.firstOrNull { it.password.isNotEmpty() }
                    if (firstWithPass != null) {
                        val ds = buildLoginDataset(
                            title = firstWithPass.name.ifBlank { "SovKey" },
                            subtitle = firstWithPass.username.ifBlank { strings.fieldPassword },
                            username = "",
                            password = firstWithPass.password,
                            totpCode = null,
                            parsed = effectiveParsed,
                            inlineSpec = nextInlineSpec()
                        )
                        if (ds != null) {
                            responseBuilder.addDataset(ds)
                            addedCount++
                        }
                    }
                }
            } else {
                // Login / Password flow
                if (matches.isNotEmpty()) {
                    VaultSessionHolder.noteLoginFill(effectiveParsed.packageName, effectiveParsed.webDomain)
                }

                // On an ambiguous 1-field password screen (u=false, p=true), also offer live JIT 2FA!
                if (effectiveParsed.editableCount == 1 && effectiveParsed.usernameId == null && effectiveParsed.passwordId != null) {
                    val totpMatch = matches.firstOrNull { it.totp != null }
                    if (totpMatch?.totp != null) {
                        val otpParsed = effectiveParsed.copy(otpSingleId = effectiveParsed.passwordId, extraOtpSingleIds = emptyList())
                        val liveDatasets = buildLiveOtpDatasets(
                            item = totpMatch,
                            subtitle = strings.liveTotpChipSub,
                            parsed = otpParsed,
                            nextSpec = { nextInlineSpec() }
                        )
                        for (ds in liveDatasets) {
                            responseBuilder.addDataset(ds)
                            addedCount++
                        }
                    }
                }

                for (item in matches.take(4)) {
                    val siteLabel = item.name.ifBlank { DomainMatcher.extractHost(item.url).ifBlank { "SovKey" } }
                    val subtitle = item.username.ifBlank { DomainMatcher.extractHost(item.url) }

                    val ds = buildLoginDataset(
                        title = siteLabel,
                        subtitle = subtitle,
                        username = item.username,
                        password = item.password,
                        totpCode = null,
                        parsed = effectiveParsed,
                        inlineSpec = nextInlineSpec()
                    )
                    if (ds != null) {
                        responseBuilder.addDataset(ds)
                        addedCount++
                    }
                }

                // On a single-field non-password screen (or when OTP field coexists on screen), offer live JIT 2FA chip too!
                if (effectiveParsed.passwordId == null && (effectiveParsed.focusedEditableId != null || effectiveParsed.hasOtpTarget)) {
                    val firstTotpItem = matches.firstOrNull { it.totp != null }
                    if (firstTotpItem?.totp != null) {
                        val liveDatasets = buildLiveOtpDatasets(
                            item = firstTotpItem,
                            subtitle = strings.liveTotpChipSub,
                            parsed = effectiveParsed,
                            nextSpec = { nextInlineSpec() }
                        )
                        for (ds in liveDatasets) {
                            responseBuilder.addDataset(ds)
                            addedCount++
                        }
                    }
                }
            }

            val pickerCardMode = effectiveParsed.hasCardTarget && !hasLoginTarget
            val pickerTitle = when {
                pickerCardMode -> "SovKey • Card"
                preferOtpFirst -> "SovKey 2FA"
                else -> "SovKey"
            }
            val pickerSub = if (addedCount == 0) strings.afChooseEntry else strings.afOtherEntries
            val pickerDs = buildAuthDataset(
                title = pickerTitle,
                subtitle = pickerSub,
                parsed = effectiveParsed,
                otpMode = !pickerCardMode && preferOtpFirst,
                inlineSpec = nextInlineSpec(),
                cardMode = pickerCardMode
            )
            responseBuilder.addDataset(pickerDs)
            attachSaveInfoIfApplicable(responseBuilder, effectiveParsed)
            callback.onSuccess(responseBuilder.build())
            return
        }

        // Vault is locked -> show biometric unlock chip right above keyboard + dropdown
        val cardMode = effectiveParsed.hasCardTarget && !hasLoginTarget
        val otpMode = !cardMode && effectiveParsed.hasOtpTarget && (effectiveParsed.focusedIsOtp || effectiveParsed.passwordId == null || recentLoginStep2)
        val unlockDs = buildAuthDataset(
            title = when {
                cardMode -> "SovKey • Card"
                otpMode -> "SovKey • 2FA"
                else -> "SovKey"
            },
            subtitle = effectiveParsed.webDomain ?: effectiveParsed.packageName ?: AppStrings.resolve(repo.loadSettings().language).unlockBtn,
            parsed = effectiveParsed,
            otpMode = otpMode,
            inlineSpec = nextInlineSpec(),
            cardMode = cardMode
        )
        responseBuilder.addDataset(unlockDs)
        attachSaveInfoIfApplicable(responseBuilder, effectiveParsed)
        callback.onSuccess(responseBuilder.build())
    }

    private fun attachSaveInfoIfApplicable(
        responseBuilder: FillResponse.Builder,
        parsed: ParsedAutofillFields
    ) {
        val passId = parsed.passwordId ?: return
        if (parsed.focusedIsOtp) return
        val saveTypes = if (parsed.usernameId != null) {
            SaveInfo.SAVE_DATA_TYPE_PASSWORD or SaveInfo.SAVE_DATA_TYPE_USERNAME
        } else {
            SaveInfo.SAVE_DATA_TYPE_PASSWORD
        }
        val saveBuilder = SaveInfo.Builder(saveTypes, arrayOf(passId))
        if (parsed.usernameId != null) {
            saveBuilder.setOptionalIds(arrayOf(parsed.usernameId))
        }
        responseBuilder.setSaveInfo(saveBuilder.build())
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess()
            return
        }
        val parsed = parseStructure(structure, isManual = false)
        val passId = parsed.passwordId
        if (passId == null) {
            callback.onSuccess()
            return
        }

        val valuesById = HashMap<AutofillId, String>()
        fun collectValues(node: AssistStructure.ViewNode) {
            val id = node.autofillId
            if (id != null) {
                val txt = node.autofillValue?.takeIf { it.isText }?.textValue?.toString()
                    ?: node.text?.toString()
                if (!txt.isNullOrEmpty()) {
                    valuesById[id] = txt
                }
            }
            for (i in 0 until node.childCount) {
                collectValues(node.getChildAt(i))
            }
        }
        for (i in 0 until structure.windowNodeCount) {
            collectValues(structure.getWindowNodeAt(i).rootViewNode)
        }

        val passwordVal = valuesById[passId].orEmpty()
        val usernameVal = parsed.usernameId?.let { valuesById[it] }.orEmpty().trim()
        if (passwordVal.isBlank()) {
            callback.onSuccess()
            return
        }

        // Skip prompt if unlocked vault already has an exact matching entry with the exact same password
        if (VaultSessionHolder.isUnlocked()) {
            val alreadyExact = VaultSessionHolder.vault?.items?.any { item ->
                item.isActive && !item.isNote &&
                    DomainMatcher.matchesWebOrPackage(item, parsed.webDomain, parsed.packageName) &&
                    item.password == passwordVal &&
                    (usernameVal.isEmpty() || item.username.equals(usernameVal, ignoreCase = true))
            } == true
            if (alreadyExact) {
                callback.onSuccess()
                return
            }
        }

        if (BuildConfig.DEBUG) Log.d(TAG, "onSaveRequest pkg=${parsed.packageName} web=${parsed.webDomain} hasUser=${usernameVal.isNotEmpty()}")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val intent = Intent(this, AutofillSaveActivity::class.java).apply {
                putExtra(AutofillSaveActivity.EXTRA_USERNAME, usernameVal)
                putExtra(AutofillSaveActivity.EXTRA_PASSWORD, passwordVal)
                putExtra(AutofillSaveActivity.EXTRA_WEB_DOMAIN, parsed.webDomain)
                putExtra(AutofillSaveActivity.EXTRA_PACKAGE_NAME, parsed.packageName)
            }
            val pi = PendingIntent.getActivity(
                this,
                reqIdGen.incrementAndGet(),
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            callback.onSuccess(pi.intentSender)
        } else {
            callback.onSuccess()
        }
    }

    @Suppress("DEPRECATION")
    private fun createDatasetBuilder(
        title: String,
        subtitle: String,
        inlineSpec: InlinePresentationSpec?
    ): Dataset.Builder {
        val rv = makePresentation(title, subtitle)
        val inlinePres = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inlineSpec != null) {
            makeInlinePresentation(title, subtitle, inlineSpec)
        } else null

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val presBuilder = Presentations.Builder().setMenuPresentation(rv)
            if (inlinePres != null) presBuilder.setInlinePresentation(inlinePres)
            Dataset.Builder(presBuilder.build())
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inlinePres != null) {
            Dataset.Builder(rv).setInlinePresentation(inlinePres)
        } else {
            Dataset.Builder(rv)
        }
    }

    @SuppressLint("RestrictedApi")
    @RequiresApi(Build.VERSION_CODES.R)
    private fun makeInlinePresentation(
        title: String,
        subtitle: String,
        spec: InlinePresentationSpec
    ): InlinePresentation? {
        return try {
            val attrIntent = PendingIntent.getActivity(
                this,
                reqIdGen.incrementAndGet(),
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val contentBuilder = InlineSuggestionUi.newContentBuilder(attrIntent)
                .setTitle(title)
                .setStartIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
            if (subtitle.isNotBlank()) {
                contentBuilder.setSubtitle(subtitle)
            }
            InlinePresentation(contentBuilder.build().slice, spec, false)
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun buildSingleLiveOtpDataset(
        item: VaultItem,
        title: String,
        subtitle: String,
        targetSingleId: AutofillId?,
        targetSplitIds: List<AutofillId>,
        parsed: ParsedAutofillFields,
        inlineSpec: InlinePresentationSpec?
    ): Dataset? {
        val intent = Intent(this, TotpInstantFillActivity::class.java).apply {
            putExtra(TotpInstantFillActivity.EXTRA_ITEM_ID, item.id)
            putExtra(TotpInstantFillActivity.EXTRA_OTP_SINGLE_ID, targetSingleId)
            putParcelableArrayListExtra(TotpInstantFillActivity.EXTRA_OTP_SPLIT_IDS, ArrayList(targetSplitIds))
            putExtra(TotpInstantFillActivity.EXTRA_FOCUSED_ID, targetSingleId ?: parsed.focusedEditableId)
            putExtra(TotpInstantFillActivity.EXTRA_WEB_DOMAIN, parsed.webDomain)
            putExtra(TotpInstantFillActivity.EXTRA_PACKAGE_NAME, parsed.packageName)
        }
        val pi = PendingIntent.getActivity(
            this,
            reqIdGen.incrementAndGet(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = createDatasetBuilder(title, subtitle, inlineSpec)
        var bound = false
        if (targetSplitIds.size >= 4) {
            for (id in targetSplitIds) {
                builder.setValue(id, null)
            }
            bound = true
        } else if (targetSingleId != null) {
            builder.setValue(targetSingleId, null)
            bound = true
        } else if (parsed.focusedEditableId != null) {
            builder.setValue(parsed.focusedEditableId, null)
            bound = true
        }

        if (!bound) return null
        builder.setAuthentication(pi.intentSender)
        return builder.build()
    }

    /**
     * Builds Just-In-Time (JIT) 2FA datasets so tapping the chip ALWAYS computes the fresh current TOTP code.
     * On multi-code screens (e.g. Bybit Email Code + 2FA Authenticator), each candidate box gets its own
     * independent Dataset so filling 2FA NEVER overwrites the Email code already pasted in the other box.
     */
    private fun buildLiveOtpDatasets(
        item: VaultItem,
        subtitle: String,
        parsed: ParsedAutofillFields,
        nextSpec: () -> InlinePresentationSpec?
    ): List<Dataset> {
        val siteLabel = item.name.ifBlank { DomainMatcher.extractHost(item.url).ifBlank { "SovKey" } }
        val title = "2FA • $siteLabel"
        val out = mutableListOf<Dataset>()

        if (parsed.otpSplitIds.size >= 4) {
            buildSingleLiveOtpDataset(
                item = item,
                title = title,
                subtitle = subtitle,
                targetSingleId = null,
                targetSplitIds = parsed.otpSplitIds,
                parsed = parsed,
                inlineSpec = nextSpec()
            )?.let { out.add(it) }
            return out
        }

        val targetIds = LinkedHashSet<AutofillId>()
        parsed.otpSingleId?.let { targetIds.add(it) }
        targetIds.addAll(parsed.extraOtpSingleIds)
        if (targetIds.isEmpty()) {
            parsed.focusedEditableId?.let { targetIds.add(it) }
        }

        for (targetId in targetIds.take(3)) {
            buildSingleLiveOtpDataset(
                item = item,
                title = title,
                subtitle = subtitle,
                targetSingleId = targetId,
                targetSplitIds = emptyList(),
                parsed = parsed,
                inlineSpec = nextSpec()
            )?.let { out.add(it) }
        }
        return out
    }

    @Suppress("DEPRECATION")
    private fun buildCardDataset(
        item: VaultItem,
        parsed: ParsedAutofillFields,
        inlineSpec: InlinePresentationSpec?
    ): Dataset? {
        val card = item.card ?: return null
        val cleanNum = CardUtils.cleanNumber(card.number)
        val last4 = if (cleanNum.length >= 4) "•••• ${cleanNum.takeLast(4)}" else card.resolvedBrand
        val title = item.name.ifBlank { card.resolvedBrand.ifBlank { "SovKey Card" } }
        val subtitle = listOf(card.resolvedBrand, last4, card.formattedExpiry).filter { it.isNotBlank() }.joinToString(" · ")
        val builder = createDatasetBuilder(title, subtitle, inlineSpec)
        var hasVal = false
        if (parsed.cardNumberId != null && cleanNum.isNotEmpty()) {
            builder.setValue(parsed.cardNumberId, AutofillValue.forText(cleanNum))
            hasVal = true
        }
        if (parsed.cardHolderId != null && card.holder.isNotBlank()) {
            builder.setValue(parsed.cardHolderId, AutofillValue.forText(card.holder))
            hasVal = true
        }
        if (parsed.cardExpId != null && card.formattedExpiry.isNotBlank()) {
            builder.setValue(parsed.cardExpId, AutofillValue.forText(card.formattedExpiry))
            hasVal = true
        }
        if (parsed.cardExpMonthId != null && card.expMonth.isNotBlank()) {
            builder.setValue(parsed.cardExpMonthId, AutofillValue.forText(card.expMonth.padStart(2, '0').takeLast(2)))
            hasVal = true
        }
        if (parsed.cardExpYearId != null && card.expYear.isNotBlank()) {
            builder.setValue(parsed.cardExpYearId, AutofillValue.forText(card.expYear.takeLast(2)))
            hasVal = true
        }
        if (parsed.cardCvvId != null && card.cvv.isNotBlank()) {
            builder.setValue(parsed.cardCvvId, AutofillValue.forText(card.cvv))
            hasVal = true
        }
        return if (hasVal) builder.build() else null
    }

    @Suppress("DEPRECATION")
    private fun buildLoginDataset(
        title: String,
        subtitle: String,
        username: String,
        password: String,
        totpCode: String?,
        parsed: ParsedAutofillFields,
        inlineSpec: InlinePresentationSpec?
    ): Dataset? {
        val builder = createDatasetBuilder(title, subtitle, inlineSpec)
        var hasVal = false
        if (parsed.usernameId != null && username.isNotEmpty()) {
            builder.setValue(parsed.usernameId, AutofillValue.forText(username))
            hasVal = true
        }
        if (parsed.passwordId != null && password.isNotEmpty()) {
            builder.setValue(parsed.passwordId, AutofillValue.forText(password))
            hasVal = true
        }
        if (!totpCode.isNullOrEmpty()) {
            if (parsed.otpSplitIds.size >= 4 && parsed.otpSplitIds.size <= totpCode.length) {
                for (i in parsed.otpSplitIds.indices) {
                    builder.setValue(parsed.otpSplitIds[i], AutofillValue.forText(totpCode[i].toString()))
                }
                hasVal = true
            } else if (parsed.otpSingleId != null) {
                builder.setValue(parsed.otpSingleId, AutofillValue.forText(totpCode))
                hasVal = true
            }
        }
        return if (hasVal) builder.build() else null
    }

    @Suppress("DEPRECATION")
    private fun buildAuthDataset(
        title: String,
        subtitle: String,
        parsed: ParsedAutofillFields,
        otpMode: Boolean,
        inlineSpec: InlinePresentationSpec?,
        cardMode: Boolean = false
    ): Dataset {
        val intent = Intent(this, AutofillUnlockActivity::class.java).apply {
            putExtra(AutofillUnlockActivity.EXTRA_USERNAME_ID, parsed.usernameId)
            putExtra(AutofillUnlockActivity.EXTRA_PASSWORD_ID, parsed.passwordId)
            putExtra(AutofillUnlockActivity.EXTRA_OTP_SINGLE_ID, parsed.otpSingleId)
            putParcelableArrayListExtra(AutofillUnlockActivity.EXTRA_OTP_SPLIT_IDS, ArrayList(parsed.otpSplitIds))
            putExtra(AutofillUnlockActivity.EXTRA_CARD_NUMBER_ID, parsed.cardNumberId)
            putExtra(AutofillUnlockActivity.EXTRA_CARD_HOLDER_ID, parsed.cardHolderId)
            putExtra(AutofillUnlockActivity.EXTRA_CARD_EXP_ID, parsed.cardExpId)
            putExtra(AutofillUnlockActivity.EXTRA_CARD_EXP_MONTH_ID, parsed.cardExpMonthId)
            putExtra(AutofillUnlockActivity.EXTRA_CARD_EXP_YEAR_ID, parsed.cardExpYearId)
            putExtra(AutofillUnlockActivity.EXTRA_CARD_CVV_ID, parsed.cardCvvId)
            putExtra(AutofillUnlockActivity.EXTRA_FOCUSED_ID, parsed.focusedEditableId)
            putExtra(AutofillUnlockActivity.EXTRA_IS_OTP_MODE, otpMode)
            putExtra(AutofillUnlockActivity.EXTRA_IS_CARD_MODE, cardMode)
            putExtra(AutofillUnlockActivity.EXTRA_WEB_DOMAIN, parsed.webDomain)
            putExtra(AutofillUnlockActivity.EXTRA_PACKAGE_NAME, parsed.packageName)
        }
        val pi = PendingIntent.getActivity(
            this,
            reqIdGen.incrementAndGet(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = createDatasetBuilder(title, subtitle, inlineSpec)
        val ids = LinkedHashSet<AutofillId>()
        parsed.usernameId?.let { ids.add(it) }
        parsed.passwordId?.let { ids.add(it) }
        parsed.otpSingleId?.let { ids.add(it) }
        parsed.cardNumberId?.let { ids.add(it) }
        parsed.cardHolderId?.let { ids.add(it) }
        parsed.cardExpId?.let { ids.add(it) }
        parsed.cardExpMonthId?.let { ids.add(it) }
        parsed.cardExpYearId?.let { ids.add(it) }
        parsed.cardCvvId?.let { ids.add(it) }
        ids.addAll(parsed.extraOtpSingleIds)
        ids.addAll(parsed.otpSplitIds)
        parsed.focusedEditableId?.let { ids.add(it) }
        for (id in ids) {
            builder.setValue(id, null)
        }
        builder.setAuthentication(pi.intentSender)
        return builder.build()
    }

    private fun makePresentation(title: String, subtitle: String): RemoteViews =
        RemoteViews(packageName, R.layout.autofill_dataset_item).apply {
            setTextViewText(R.id.af_title, title)
            setTextViewText(R.id.af_subtitle, subtitle)
        }

    private data class CandidateInput(
        val id: AutofillId,
        val isFocused: Boolean,
        val isRealEditText: Boolean,
        val isPassword: Boolean,
        val isVisiblePasswordStyle: Boolean,
        val isUsername: Boolean,
        val isExplicitOtp: Boolean,
        val isSmsOnly: Boolean,
        val isNumeric: Boolean,
        val isSingleChar: Boolean,
        val isOtpLength: Boolean,
        val isExcluded: Boolean,
        val isCardNumber: Boolean = false,
        val isCardHolder: Boolean = false,
        val isCardExp: Boolean = false,
        val isCardExpMonth: Boolean = false,
        val isCardExpYear: Boolean = false,
        val isCardCvv: Boolean = false,
        val debugTag: String
    )

    private fun hasRealEditableDescendant(node: AssistStructure.ViewNode, depth: Int = 0): Boolean {
        if (depth > 4) return false
        for (i in 0 until node.childCount) {
            val ch = node.getChildAt(i)
            val cls = (ch.className ?: "").lowercase()
            val htmlTag = ch.htmlInfo?.tag?.lowercase() ?: ""
            if (cls.contains("edittext") || cls.contains("autocompletetextview") || htmlTag == "input") {
                return true
            }
            if (ch.childCount > 0 && hasRealEditableDescendant(ch, depth + 1)) {
                return true
            }
        }
        return false
    }

    private fun parseStructure(structure: AssistStructure, isManual: Boolean): ParsedAutofillFields {
        val pkgName = structure.activityComponent?.packageName
        val isVerifiedBrowser = TrustedBrowsers.isTrustedBrowserSignature(this, pkgName)
        val observedWebDomains = LinkedHashSet<String>()
        var hasInsecureWebScheme = false
        var webDomainConflict = false
        val inputs = mutableListOf<CandidateInput>()
        val pageTextBuilder = StringBuilder()

        fun shortLabelOf(node: AssistStructure.ViewNode): String {
            val h = node.hint?.toString().orEmpty().trim()
            val cd = node.contentDescription?.toString().orEmpty().trim()
            val t = node.text?.toString().orEmpty().trim()
            val parts = mutableListOf<String>()
            if (h.isNotEmpty() && h.length <= 50) parts.add(h)
            if (cd.isNotEmpty() && cd.length <= 50) parts.add(cd)
            if (t.isNotEmpty() && t.length <= 40) parts.add(t)
            return parts.joinToString(" ")
        }

        fun visit(node: AssistStructure.ViewNode, parentHint: String) {
            val rawNodeDomain = node.webDomain?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            if (isVerifiedBrowser && rawNodeDomain != null) {
                observedWebDomains.add(rawNodeDomain)
                if (observedWebDomains.size > 1) {
                    webDomainConflict = true
                }
                val scheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    node.webScheme?.trim()?.lowercase().orEmpty()
                } else {
                    ""
                }
                val schemeAllowed = scheme == "https" ||
                    (scheme == "http" && DomainMatcher.isLocalHttpHost(rawNodeDomain))
                if (!schemeAllowed) {
                    hasInsecureWebScheme = true
                }
            }

            if (node.visibility == View.VISIBLE) {
                val txt = node.text?.toString().orEmpty().trim()
                if (txt.isNotEmpty() && txt.length <= 160 && pageTextBuilder.length < 4000) {
                    pageTextBuilder.append(' ').append(txt)
                }
                val cd = node.contentDescription?.toString().orEmpty().trim()
                if (cd.isNotEmpty() && cd.length <= 100 && pageTextBuilder.length < 4000) {
                    pageTextBuilder.append(' ').append(cd)
                }
                val h = node.hint?.toString().orEmpty().trim()
                if (h.isNotEmpty() && h.length <= 100 && pageTextBuilder.length < 4000) {
                    pageTextBuilder.append(' ').append(h)
                }
            }

            val afId = node.autofillId
            val className = (node.className ?: "").lowercase()
            val htmlTag = node.htmlInfo?.tag?.lowercase() ?: ""
            val isRealEditText =
                htmlTag == "input" ||
                    className.contains("edittext") ||
                    className.contains("autocompletetextview")

            // CRITICAL: skip wrapper layouts (like ProtonInput / TextInputLayout) that wrap a real EditText child!
            val isWrapperContainer = !isRealEditText && node.childCount > 0 && hasRealEditableDescendant(node)

            if (afId != null && node.visibility == View.VISIBLE && !isWrapperContainer) {
                val htmlAttrs = node.htmlInfo?.attributes
                fun attr(name: String): String =
                    htmlAttrs?.firstOrNull { it.first.equals(name, true) }?.second?.lowercase()?.trim() ?: ""

                val htmlType = attr("type")
                val htmlName = attr("name")
                val htmlId = attr("id")
                val htmlAc = attr("autocomplete")
                val htmlPlaceholder = attr("placeholder")
                val htmlAria = attr("aria-label")
                val htmlInputMode = attr("inputmode")
                val htmlMaxLen = attr("maxlength").toIntOrNull() ?: -1

                val hints = node.autofillHints?.map { it.lowercase() } ?: emptyList()
                val inputType = node.inputType
                val inputClass = inputType and InputType.TYPE_MASK_CLASS
                val variation = inputType and InputType.TYPE_MASK_VARIATION

                val isNonTextInput = htmlType in setOf("hidden", "checkbox", "radio", "submit", "button", "file", "date", "color", "range") ||
                    className.contains("button") || className.contains("checkbox") || className.contains("switch")

                val isStaticTextView =
                    (className == "android.widget.textview" ||
                        className.endsWith(".appcompattextview") ||
                        className.endsWith(".materialtextview") ||
                        className.contains("imageview")) &&
                        !isRealEditText &&
                        node.autofillType != View.AUTOFILL_TYPE_TEXT

                val isEditable = !isStaticTextView && !isNonTextInput && (
                    isRealEditText ||
                        node.autofillType == View.AUTOFILL_TYPE_TEXT ||
                        hints.isNotEmpty()
                    )

                if (isEditable) {
                    val idEntry = (node.idEntry ?: "").lowercase()
                    val hintText = (node.hint ?: "").lowercase()
                    val cdText = (node.contentDescription?.toString() ?: "").lowercase()
                    val ownMeta = "$idEntry $hintText $cdText $htmlName $htmlId $htmlAc $htmlPlaceholder $htmlAria ${hints.joinToString(" ")}"
                    val metaWithParent = "$ownMeta ${parentHint.lowercase()}"

                    val isTextClass = inputClass == InputType.TYPE_CLASS_TEXT || inputClass == 0
                    val isNumberClass = inputClass == InputType.TYPE_CLASS_NUMBER

                    val isTallMultiLine =
                        (inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0 &&
                            node.height > 320 &&
                            !(isTextClass && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))

                    val isUrlBar = idEntry.contains("url_bar") || idEntry.contains("omnibox") || idEntry.contains("address_bar")
                    val isSearch = htmlType == "search" || RE_NON_AUTH_EXCLUDE.containsMatchIn(ownMeta)
                    val isExcluded = isUrlBar || isSearch || isTallMultiLine

                    val maxLen = when {
                        htmlMaxLen > 0 -> htmlMaxLen
                        node.maxTextLength > 0 -> node.maxTextLength
                        else -> -1
                    }
                    val isSingleChar = maxLen == 1
                    val isOtpLength = maxLen in 6..8
                    val isNumeric =
                        isNumberClass ||
                            htmlType == "number" ||
                            htmlType == "tel" ||
                            htmlInputMode == "numeric" ||
                            htmlInputMode == "decimal"

                    val isExplicitOtp = !isExcluded && (
                        htmlAc == "one-time-code" ||
                            hints.any { it.contains("otp") || it.contains("onetime") || it.contains("2fa") } ||
                            RE_OTP_HINT.containsMatchIn(ownMeta) ||
                            (RE_OTP_HINT.containsMatchIn(parentHint) && (isNumeric || isOtpLength || isSingleChar))
                        )

                    // STRICT class+variation checks (fixes TYPE_NUMBER_VARIATION_PASSWORD == TYPE_TEXT_VARIATION_URI == 0x10 bug!)
                    val isMaskedPasswordType =
                        (isTextClass && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
                            (isNumberClass && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
                    val isVisiblePasswordStyle = isTextClass && variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD

                    val isPassword = !isExplicitOtp && (
                        htmlType == "password" ||
                            htmlAc == "current-password" ||
                            htmlAc == "new-password" ||
                            hints.any { it.contains("password") } ||
                            isMaskedPasswordType ||
                            (!isExcluded && !isNumeric && !isSingleChar && RE_PASSWORD_META.containsMatchIn(metaWithParent))
                        )

                    val isSmsOnly = RE_SMS_ONLY.containsMatchIn(ownMeta) &&
                        !metaWithParent.contains("authenticator") && !metaWithParent.contains("totp") && !metaWithParent.contains("аутентификатор")

                    val isUsername = !isPassword && !isExplicitOtp && !isSingleChar && !isExcluded && (
                        htmlType == "email" ||
                            htmlAc == "username" ||
                            htmlAc == "email" ||
                            hints.any { it.contains("username") || it.contains("email") } ||
                            (isTextClass && (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)) ||
                            RE_USERNAME_META.containsMatchIn(metaWithParent)
                        )

                    val shortCls = className.substringAfterLast('.')
                    val dTag = "$shortCls(f=${if (node.isFocused) 1 else 0},it=0x${inputType.toString(16)},ml=$maxLen,h=${hints.joinToString(",")})"

                    val isCardNum = !isExcluded && (
                        htmlAc.contains("cc-number") ||
                            hints.any { it.contains("creditcardnumber") || it == "cc-number" } ||
                            (RE_CC_NUM.containsMatchIn(ownMeta) && !RE_CC_CVV.containsMatchIn(ownMeta) && !RE_CC_EXP.containsMatchIn(ownMeta))
                        )
                    val isCardCvv = !isExcluded && !isCardNum && (
                        htmlAc.contains("cc-csc") ||
                            hints.any { it.contains("creditcardsecuritycode") || it == "cc-csc" } ||
                            RE_CC_CVV.containsMatchIn(ownMeta)
                        )
                    val isCardExpM = !isExcluded && !isCardNum && (
                        htmlAc.contains("cc-exp-month") ||
                            hints.any { it.contains("creditcardexpirationmonth") } ||
                            RE_CC_EXP_M.containsMatchIn(ownMeta)
                        )
                    val isCardExpY = !isExcluded && !isCardNum && (
                        htmlAc.contains("cc-exp-year") ||
                            hints.any { it.contains("creditcardexpirationyear") } ||
                            RE_CC_EXP_Y.containsMatchIn(ownMeta)
                        )
                    val isCardExp = !isExcluded && !isCardNum && !isCardExpM && !isCardExpY && (
                        htmlAc == "cc-exp" ||
                            hints.any { it.contains("creditcardexpirationdate") } ||
                            RE_CC_EXP.containsMatchIn(ownMeta)
                        )
                    val isCardHolder = !isExcluded && !isCardNum && !isCardCvv && !isCardExp && (
                        htmlAc.contains("cc-name") ||
                            hints.any { it.contains("creditcardname") } ||
                            RE_CC_HOLDER.containsMatchIn(ownMeta)
                        )

                    inputs.add(
                        CandidateInput(
                            id = afId,
                            isFocused = node.isFocused,
                            isRealEditText = isRealEditText,
                            isPassword = isPassword && !isCardCvv && !isCardNum,
                            isVisiblePasswordStyle = isVisiblePasswordStyle,
                            isUsername = isUsername && !isCardNum && !isCardHolder,
                            isExplicitOtp = isExplicitOtp && !isCardCvv && !isCardNum,
                            isSmsOnly = isSmsOnly,
                            isNumeric = isNumeric,
                            isSingleChar = isSingleChar,
                            isOtpLength = isOtpLength,
                            isExcluded = isExcluded,
                            isCardNumber = isCardNum,
                            isCardHolder = isCardHolder,
                            isCardExp = isCardExp,
                            isCardExpMonth = isCardExpM,
                            isCardExpYear = isCardExpY,
                            isCardCvv = isCardCvv,
                            debugTag = dTag
                        )
                    )
                }
            }

            // Pass direct container label (1 level deep — e.g. TextInputLayout / ProtonInput)
            val directHint = when {
                isWrapperContainer -> shortLabelOf(node)
                className.contains("textinputlayout") || className.contains("input") -> shortLabelOf(node)
                node.childCount in 2..5 -> {
                    val hasEdChild = (0 until node.childCount).any { i ->
                        val ch = node.getChildAt(i)
                        val c = (ch.className ?: "").lowercase()
                        c.contains("edittext") || ch.autofillType == View.AUTOFILL_TYPE_TEXT
                    }
                    if (hasEdChild) {
                        (0 until node.childCount)
                            .mapNotNull { i ->
                                val ch = node.getChildAt(i)
                                val c = (ch.className ?: "").lowercase()
                                if (!c.contains("edittext") && ch.autofillType != View.AUTOFILL_TYPE_TEXT) {
                                    shortLabelOf(ch).takeIf { it.isNotEmpty() }
                                } else null
                            }
                            .joinToString(" ")
                            .take(80)
                    } else ""
                }
                else -> ""
            }

            val nextHint = directHint.ifEmpty { if (isWrapperContainer) parentHint else "" }
            for (i in 0 until node.childCount) {
                visit(node.getChildAt(i), nextHint)
            }
        }

        for (i in 0 until structure.windowNodeCount) {
            visit(structure.getWindowNodeAt(i).rootViewNode, "")
        }

        val pageText = pageTextBuilder.toString()
        val pageHasOtpContext = RE_OTP_PAGE_CTX.containsMatchIn(pageText)
        val pageHasAuthContext = RE_AUTH_PAGE_CTX.containsMatchIn(pageText)

        // Prefer focused real EditText first, then any real EditText, then virtual Autofill nodes
        val passwordNode =
            inputs.firstOrNull { it.isPassword && it.isFocused && it.isRealEditText }
                ?: inputs.firstOrNull { it.isPassword && it.isRealEditText }
                ?: inputs.firstOrNull { it.isPassword && it.isFocused }
                ?: inputs.firstOrNull { it.isPassword }
                ?: inputs.firstOrNull { it.isVisiblePasswordStyle && inputs.size >= 2 && !it.isUsername && !it.isExplicitOtp }

        var usernameNode =
            inputs.firstOrNull { it.isUsername && it.isFocused && it.isRealEditText }
                ?: inputs.firstOrNull { it.isUsername && it.isRealEditText }
                ?: inputs.firstOrNull { it.isUsername && it.isFocused }
                ?: inputs.firstOrNull { it.isUsername }

        // Positional fallback: visible text input directly before password is Username/Email
        if (passwordNode != null && usernameNode == null) {
            val pwIdx = inputs.indexOf(passwordNode)
            for (i in (pwIdx - 1) downTo 0) {
                val cand = inputs[i]
                if (!cand.isPassword && !cand.isExcluded && !cand.isSingleChar && !cand.isExplicitOtp) {
                    usernameNode = cand
                    break
                }
            }
        }

        val focusedNode = inputs.firstOrNull { it.isFocused && !it.isExcluded }
        val fallbackEditable = focusedNode ?: inputs.firstOrNull { !it.isExcluded && !it.isSingleChar }

        // 1. Detect Split 6-box or 8-box OTP inputs
        var splitOtpIds: List<AutofillId> = emptyList()
        val singleCharRuns = mutableListOf<List<CandidateInput>>()
        var currentRun = mutableListOf<CandidateInput>()
        for (inp in inputs) {
            if (inp.isSingleChar && !inp.isPassword && !inp.isExcluded) {
                currentRun.add(inp)
            } else {
                if (currentRun.size in 6..8) singleCharRuns.add(currentRun.toList())
                currentRun = mutableListOf()
            }
        }
        if (currentRun.size in 6..8) singleCharRuns.add(currentRun.toList())

        if (singleCharRuns.isNotEmpty()) {
            val chosenRun = singleCharRuns.firstOrNull { run -> run.any { it.isFocused } }
                ?: singleCharRuns.firstOrNull { run -> run.none { it.isSmsOnly } }
                ?: singleCharRuns.first()
            splitOtpIds = chosenRun.map { it.id }
        }

        // 2. Detect Single OTP field
        val explicitOtps = inputs.filter { it.isExplicitOtp && !it.isSingleChar }
        var otpSingleNode =
            explicitOtps.firstOrNull { it.isFocused }
                ?: explicitOtps.firstOrNull { !it.isSmsOnly }
                ?: explicitOtps.firstOrNull()

        if (otpSingleNode == null && splitOtpIds.isEmpty() && passwordNode == null) {
            otpSingleNode =
                focusedNode?.takeIf { !it.isUsername && (it.isOtpLength || it.isNumeric || it.isVisiblePasswordStyle || pageHasOtpContext) }
                    ?: inputs.firstOrNull { !it.isExcluded && !it.isUsername && (it.isOtpLength || (it.isNumeric && pageHasOtpContext)) }
                    ?: if (pageHasOtpContext) fallbackEditable?.takeIf { !it.isUsername } else null
                    ?: if (isManual && pageHasOtpContext) fallbackEditable else null
        }

        // Collect additional OTP-like fields on multi-code screens (e.g., Bybit Email code + Google Authenticator 2FA)
        val extraOtpIds = mutableListOf<AutofillId>()
        if (splitOtpIds.isEmpty() && passwordNode == null) {
            val secondaryPool = inputs.filter { inp ->
                inp.id != otpSingleNode?.id &&
                    !inp.isPassword &&
                    !inp.isExcluded &&
                    !inp.isSingleChar &&
                    !inp.isUsername &&
                    !inp.isSmsOnly &&
                    (inp.isExplicitOtp || inp.isOtpLength || inp.isNumeric || pageHasOtpContext)
            }
            for (cand in secondaryPool.take(2)) {
                extraOtpIds.add(cand.id)
            }
        }

        val focusedIsOtp = focusedNode != null && (
            focusedNode.id == otpSingleNode?.id ||
                extraOtpIds.contains(focusedNode.id) ||
                splitOtpIds.contains(focusedNode.id) ||
                (passwordNode == null && (focusedNode.isExplicitOtp || focusedNode.isVisiblePasswordStyle || (pageHasOtpContext && !focusedNode.isUsername)))
            )

        val summary = inputs.take(5).joinToString("; ") { it.debugTag }

        val webDomainUnsafe = webDomainConflict || hasInsecureWebScheme
        val webDomain: String? = if (isVerifiedBrowser && !webDomainUnsafe && observedWebDomains.size == 1) {
            observedWebDomains.first()
        } else {
            null
        }

        return ParsedAutofillFields(
            usernameId = usernameNode?.id,
            passwordId = passwordNode?.id,
            otpSingleId = otpSingleNode?.id,
            cardNumberId = inputs.firstOrNull { it.isCardNumber }?.id,
            cardHolderId = inputs.firstOrNull { it.isCardHolder }?.id,
            cardExpId = inputs.firstOrNull { it.isCardExp }?.id,
            cardExpMonthId = inputs.firstOrNull { it.isCardExpMonth }?.id,
            cardExpYearId = inputs.firstOrNull { it.isCardExpYear }?.id,
            cardCvvId = inputs.firstOrNull { it.isCardCvv }?.id,
            extraOtpSingleIds = extraOtpIds,
            otpSplitIds = splitOtpIds,
            focusedEditableId = focusedNode?.id,
            focusedIsOtp = focusedIsOtp,
            focusedIsNumeric = focusedNode?.isNumeric == true,
            pageHasOtpContext = pageHasOtpContext,
            pageHasAuthContext = pageHasAuthContext,
            fallbackEditableId = fallbackEditable?.id,
            webDomain = webDomain,
            webDomainUnsafe = webDomainUnsafe,
            packageName = pkgName,
            editableCount = inputs.size,
            debugSummary = summary
        )
    }
}
