package dev.sovkey.app.autofill

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.autofill.Dataset
import android.service.autofill.Presentations
import android.util.Log
import dev.sovkey.app.BuildConfig
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import dev.sovkey.app.R
import dev.sovkey.app.storage.VaultSessionHolder
import dev.sovkey.app.totp.TotpEngine

/**
 * Invisible, zero-animation helper Activity triggered when the user taps a live 2FA Autofill chip.
 * Solves Android Autofill's session caching: generates the TOTP code at the EXACT millisecond of tap
 * (even if the Bybit / exchange screen sat open for minutes while waiting for an email code).
 */
class TotpInstantFillActivity : Activity() {

    companion object {
        private const val TAG = "SovKeyAF"
        const val EXTRA_ITEM_ID = "vk_jit_item_id"
        const val EXTRA_OTP_SINGLE_ID = "vk_jit_otp_single_id"
        const val EXTRA_OTP_SPLIT_IDS = "vk_jit_otp_split_ids"
        const val EXTRA_FOCUSED_ID = "vk_jit_focused_id"
        const val EXTRA_WEB_DOMAIN = "vk_jit_web_domain"
        const val EXTRA_PACKAGE_NAME = "vk_jit_pkg_name"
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

    private fun disableTransitions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        disableTransitions()
        super.onCreate(savedInstanceState)

        val itemId = intent.getStringExtra(EXTRA_ITEM_ID).orEmpty()
        val otpSingleId = getAutofillIdExtra(EXTRA_OTP_SINGLE_ID)
        val otpSplitIds = getAutofillIdListExtra(EXTRA_OTP_SPLIT_IDS)
        val focusedId = getAutofillIdExtra(EXTRA_FOCUSED_ID)
        val webDomain = intent.getStringExtra(EXTRA_WEB_DOMAIN)
        val pkgName = intent.getStringExtra(EXTRA_PACKAGE_NAME)

        // If vault auto-locked while user waited for email code -> seamlessly forward to biometric unlock
        if (!VaultSessionHolder.isUnlocked()) {
            val unlockIntent = Intent(this, AutofillUnlockActivity::class.java).apply {
                putExtra(AutofillUnlockActivity.EXTRA_OTP_SINGLE_ID, otpSingleId)
                putParcelableArrayListExtra(AutofillUnlockActivity.EXTRA_OTP_SPLIT_IDS, ArrayList(otpSplitIds))
                putExtra(AutofillUnlockActivity.EXTRA_FOCUSED_ID, focusedId)
                putExtra(AutofillUnlockActivity.EXTRA_IS_OTP_MODE, true)
                putExtra(AutofillUnlockActivity.EXTRA_WEB_DOMAIN, webDomain)
                putExtra(AutofillUnlockActivity.EXTRA_PACKAGE_NAME, pkgName)
                addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
            }
            startActivity(unlockIntent)
            finish()
            disableTransitions()
            return
        }

        val item = VaultSessionHolder.vault?.items?.firstOrNull {
            it.isActive && !it.isNote && it.id == itemId && it.totp != null
        }

        if (item == null || item.totp == null) {
            setResult(RESULT_CANCELED)
            finish()
            disableTransitions()
            return
        }

        val fresh = try {
            TotpEngine.generate(item.totp, System.currentTimeMillis())
        } catch (_: Exception) {
            null
        }

        if (fresh == null || fresh.code.isEmpty()) {
            setResult(RESULT_CANCELED)
            finish()
            disableTransitions()
            return
        }

        val presentation = RemoteViews(packageName, R.layout.autofill_dataset_item).apply {
            setTextViewText(R.id.af_title, "2FA • ${item.name.ifBlank { "SovKey" }}")
            setTextViewText(R.id.af_subtitle, item.username)
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Dataset.Builder(Presentations.Builder().setMenuPresentation(presentation).build())
        } else {
            Dataset.Builder(presentation)
        }

        var filled = false
        val code = fresh.code
        if (otpSplitIds.size >= 4 && otpSplitIds.size <= code.length) {
            for (i in otpSplitIds.indices) {
                builder.setValue(otpSplitIds[i], AutofillValue.forText(code[i].toString()))
            }
            filled = true
        } else if (otpSingleId != null) {
            builder.setValue(otpSingleId, AutofillValue.forText(code))
            filled = true
        } else if (focusedId != null) {
            builder.setValue(focusedId, AutofillValue.forText(code))
            filled = true
        }

        if (filled) {
            if (BuildConfig.DEBUG) Log.d(TAG, "JIT TOTP filled pkg=$pkgName web=$webDomain rem=${fresh.remaining}s")
            val reply = Intent().apply {
                putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, builder.build())
            }
            setResult(RESULT_OK, reply)
        } else {
            setResult(RESULT_CANCELED)
        }

        finish()
        disableTransitions()
    }
}
