package dev.sovkey.app.passkey

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import android.util.Log
import dev.sovkey.app.BuildConfig
import androidx.annotation.RequiresApi
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.provider.AuthenticationAction
import androidx.credentials.provider.BeginCreateCredentialRequest
import androidx.credentials.provider.BeginCreateCredentialResponse
import androidx.credentials.provider.BeginCreatePublicKeyCredentialRequest
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPasswordOption
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.CreateEntry
import androidx.credentials.provider.CredentialEntry
import androidx.credentials.provider.CredentialProviderService
import androidx.credentials.provider.PasswordCredentialEntry
import androidx.credentials.provider.ProviderClearCredentialStateRequest
import androidx.credentials.provider.PublicKeyCredentialEntry
import dev.sovkey.app.R
import dev.sovkey.app.model.DomainMatcher
import dev.sovkey.app.model.TrustedBrowsers
import dev.sovkey.app.storage.VaultRepository
import dev.sovkey.app.storage.VaultSessionHolder
import dev.sovkey.app.ui.AppStrings
import org.json.JSONObject
import java.net.URI
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class VaultKeyCredentialProviderService : CredentialProviderService() {

    companion object {
        private const val TAG = "SovKeyPK"
        private val reqIdGen = AtomicInteger(5000)
    }

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>
    ) {
        val callingPkg = request.callingAppInfo?.packageName ?: "unknown"
        if (BuildConfig.DEBUG) Log.d(TAG, "onBeginCreate type=${request.type} pkg=$callingPkg")

        if (request !is BeginCreatePublicKeyCredentialRequest) {
            callback.onError(CreateCredentialUnknownException("Unsupported credential type"))
            return
        }

        val repo = VaultRepository(this)
        if (!repo.hasVault()) {
            if (BuildConfig.DEBUG) Log.d(TAG, "onBeginCreate aborted: vault not initialized")
            callback.onError(CreateCredentialUnknownException("SovKey vault not initialized"))
            return
        }

        val rpId = try {
            JSONObject(request.requestJson).optJSONObject("rp")?.optString("id").orEmpty()
        } catch (_: Exception) {
            ""
        }

        val intent = Intent(this, PasskeyActivity::class.java).apply {
            action = PasskeyActivity.ACTION_CREATE_PASSKEY
        }
        val pi = PendingIntent.getActivity(
            this,
            reqIdGen.incrementAndGet(),
            intent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        AppStrings.init(applicationContext)
        val pkCount = VaultSessionHolder.vault?.items?.sumOf { if (it.isActive) it.passkeyCount() else 0 } ?: 0
        val entryBuilder = CreateEntry.Builder(
            accountName = "SovKey",
            pendingIntent = pi
        )
            .setDescription(if (rpId.isNotEmpty()) "Passkey · $rpId" else AppStrings.resolve(VaultRepository(this).loadSettings().language).pkSaveDesc)
            .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
            .setLastUsedTime(Instant.now())

        if (pkCount > 0) {
            entryBuilder.setPublicKeyCredentialCount(pkCount)
        }

        val response = BeginCreateCredentialResponse.Builder()
            .setCreateEntries(listOf(entryBuilder.build()))
            .build()
        if (BuildConfig.DEBUG) Log.d(TAG, "onBeginCreate -> offered CreateEntry for rpId=$rpId")
        callback.onResult(response)
    }

    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>
    ) {
        val callerInfo = request.callingAppInfo
        val callingPkg = callerInfo?.packageName
        val pkOptions = request.beginGetCredentialOptions.filterIsInstance<BeginGetPublicKeyCredentialOption>()
        val pwdOptions = request.beginGetCredentialOptions.filterIsInstance<BeginGetPasswordOption>()

        if (BuildConfig.DEBUG) Log.d(TAG, "onBeginGet pkg=${callingPkg ?: "unknown"} pkOpts=${pkOptions.size} pwdOpts=${pwdOptions.size} unlocked=${VaultSessionHolder.isUnlocked()}")

        val repo = VaultRepository(this)
        if (!repo.hasVault()) {
            callback.onError(NoCredentialException("SovKey vault not initialized"))
            return
        }

        if (pkOptions.isEmpty() && pwdOptions.isEmpty()) {
            callback.onError(NoCredentialException("No supported credential options"))
            return
        }

        if (!VaultSessionHolder.isUnlocked()) {
            val unlockIntent = Intent(this, PasskeyActivity::class.java).apply {
                action = PasskeyActivity.ACTION_UNLOCK_FOR_GET
            }
            val pi = PendingIntent.getActivity(
                this,
                reqIdGen.incrementAndGet(),
                unlockIntent,
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val authAction = AuthenticationAction(
                title = "SovKey",
                pendingIntent = pi
            )
            val response = BeginGetCredentialResponse.Builder()
                .setAuthenticationActions(listOf(authAction))
                .build()
            if (BuildConfig.DEBUG) Log.d(TAG, "onBeginGet -> locked, returning AuthenticationAction")
            callback.onResult(response)
            return
        }

        val vault = VaultSessionHolder.vault
        if (vault == null) {
            callback.onError(NoCredentialException("Vault unavailable"))
            return
        }

        val entries = mutableListOf<CredentialEntry>()

        // 1. Matching Passkeys
        for (opt in pkOptions) {
            val reqObj = try { JSONObject(opt.requestJson) } catch (_: Exception) { continue }
            val rpId = reqObj.optString("rpId", "").trim().lowercase()
            if (rpId.isEmpty()) continue
            if (callerInfo != null && callerInfo.isOriginPopulated()) {
                val webOrigin = try {
                    callerInfo.getOrigin(TrustedBrowsers.privilegedAllowListJson)?.trim()?.takeIf { it.isNotEmpty() }
                } catch (_: Exception) {
                    null
                } ?: continue
                val uri = try { URI(webOrigin) } catch (_: Exception) { null } ?: continue
                val scheme = uri.scheme?.lowercase().orEmpty()
                val originHost = uri.host?.lowercase().orEmpty()
                val isSecure = scheme == "https" || (scheme == "http" && originHost == "localhost")
                if (!isSecure || !DomainMatcher.isValidRpIdForHost(rpId, originHost)) continue
            }

            val allowIds = mutableSetOf<String>()
            val allowArr = reqObj.optJSONArray("allowCredentials")
            if (allowArr != null) {
                for (i in 0 until allowArr.length()) {
                    val id = allowArr.optJSONObject(i)?.optString("id").orEmpty()
                    if (id.isNotEmpty()) allowIds.add(id)
                }
            }

            val matches = PasskeyEngine.findMatchingPasskeys(vault, rpId, allowIds)
            if (BuildConfig.DEBUG) Log.d(TAG, "onBeginGet rpId=$rpId pkMatches=${matches.size}")
            for (found in matches.take(8)) {
                val intent = Intent(this, PasskeyActivity::class.java).apply {
                    action = PasskeyActivity.ACTION_GET_PASSKEY
                    putExtra(PasskeyActivity.EXTRA_CREDENTIAL_ID, found.record.id)
                    putExtra(PasskeyActivity.EXTRA_ITEM_ID, found.item.id)
                }
                val pi = PendingIntent.getActivity(
                    this,
                    reqIdGen.incrementAndGet(),
                    intent,
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val username = found.record.userName.ifBlank { found.item.username.ifBlank { rpId } }
                val displayName = found.item.name.ifBlank { found.record.rpName.ifBlank { rpId } }
                entries.add(
                    PublicKeyCredentialEntry.Builder(
                        context = this,
                        username = username,
                        pendingIntent = pi,
                        beginGetPublicKeyCredentialOption = opt
                    )
                        .setDisplayName(displayName)
                        .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
                        .build()
                )
            }
        }

        // 2. Matching Passwords via Android Credential Manager (BeginGetPasswordOption)
        if (pwdOptions.isNotEmpty() && !callingPkg.isNullOrBlank() &&
            callerInfo?.isOriginPopulated() != true && !DomainMatcher.isBrowserPackage(callingPkg)
        ) {
            val pwdMatches = vault.items.filter { item ->
                item.isActive && !item.isNote &&
                    item.username.isNotBlank() && item.password.isNotBlank() &&
                    DomainMatcher.matchesWebOrPackage(item, null, callingPkg)
            }.sortedByDescending { it.lastUsedAt }

            for (pwdOpt in pwdOptions) {
                val allowed = pwdOpt.allowedUserIds
                val filtered = if (allowed.isEmpty()) pwdMatches else pwdMatches.filter { allowed.contains(it.username) }
                for (item in filtered.take(6)) {
                    val intent = Intent(this, PasskeyActivity::class.java).apply {
                        action = PasskeyActivity.ACTION_GET_PASSWORD
                        putExtra(PasskeyActivity.EXTRA_ITEM_ID, item.id)
                    }
                    val pi = PendingIntent.getActivity(
                        this,
                        reqIdGen.incrementAndGet(),
                        intent,
                        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                    entries.add(
                        PasswordCredentialEntry.Builder(
                            context = this,
                            username = item.username,
                            pendingIntent = pi,
                            beginGetPasswordOption = pwdOpt
                        )
                            .setDisplayName(item.name.ifBlank { callingPkg })
                            .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
                            .build()
                    )
                }
            }
        }

        if (entries.isEmpty()) {
            callback.onError(NoCredentialException("No matching credentials in VaultKey"))
            return
        }

        val response = BeginGetCredentialResponse.Builder()
            .setCredentialEntries(entries)
            .build()
        callback.onResult(response)
    }

    override fun onClearCredentialStateRequest(
        request: ProviderClearCredentialStateRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<Void?, ClearCredentialException>
    ) {
        callback.onResult(null)
    }
}
