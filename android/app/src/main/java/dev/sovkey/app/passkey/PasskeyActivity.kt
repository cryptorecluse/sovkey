package dev.sovkey.app.passkey

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Log
import dev.sovkey.app.BuildConfig
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PasswordCredential
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPasswordOption
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.CredentialEntry
import androidx.credentials.provider.PasswordCredentialEntry
import androidx.credentials.provider.CallingAppInfo
import androidx.credentials.provider.PendingIntentHandler
import androidx.credentials.provider.PublicKeyCredentialEntry
import androidx.fragment.app.FragmentActivity
import dev.sovkey.app.R
import dev.sovkey.app.biometric.BiometricVaultHelper
import dev.sovkey.app.crypto.VaultCrypto
import dev.sovkey.app.model.DomainMatcher
import dev.sovkey.app.model.TrustedBrowsers
import dev.sovkey.app.model.VaultData
import dev.sovkey.app.storage.VaultRepository
import dev.sovkey.app.storage.VaultSessionHolder
import dev.sovkey.app.sync.VaultSync
import dev.sovkey.app.ui.AppStrings
import dev.sovkey.app.ui.VaultKeyTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class PasskeyActivity : FragmentActivity() {

    companion object {
        const val ACTION_CREATE_PASSKEY = "dev.sovkey.app.ACTION_CREATE_PASSKEY"
        const val ACTION_GET_PASSKEY = "dev.sovkey.app.ACTION_GET_PASSKEY"
        const val ACTION_GET_PASSWORD = "dev.sovkey.app.ACTION_GET_PASSWORD"
        const val ACTION_UNLOCK_FOR_GET = "dev.sovkey.app.ACTION_UNLOCK_FOR_GET"
        const val EXTRA_CREDENTIAL_ID = "vk_pk_cred_id"
        const val EXTRA_ITEM_ID = "vk_pk_item_id"
        private val reqIdGen = AtomicInteger(8000)
    }

    private fun resolveOrigin(callingAppInfo: CallingAppInfo, requestedRpId: String): Pair<String, String?> {
        if (callingAppInfo.isOriginPopulated()) {
            val webOrigin = try {
                callingAppInfo.getOrigin(TrustedBrowsers.privilegedAllowListJson)?.trim()?.takeIf { it.isNotEmpty() }
            } catch (_: Exception) {
                null
            } ?: throw SecurityException("Unable to verify privileged browser origin")

            val uri = try { URI(webOrigin) } catch (_: Exception) { null }
                ?: throw SecurityException("Invalid browser origin")
            val scheme = uri.scheme?.lowercase().orEmpty()
            val originHost = uri.host?.lowercase().orEmpty()
            if (originHost.isEmpty()) throw SecurityException("Missing origin host")
            val isSecureWebOrigin = scheme == "https" || (scheme == "http" && originHost == "localhost")
            if (!isSecureWebOrigin) {
                throw SecurityException("WebAuthn requires HTTPS or localhost origin")
            }

            val effectiveRpId = requestedRpId.trim().lowercase().ifEmpty { originHost }
            if (!DomainMatcher.isValidRpIdForHost(effectiveRpId, originHost)) {
                throw SecurityException("Requested rpId is not valid for origin")
            }
            return webOrigin to null
        }

        val certBytes = callingAppInfo.signingInfo.apkContentsSigners?.firstOrNull()?.toByteArray()
            ?: callingAppInfo.signingInfo.signingCertificateHistory?.lastOrNull()?.toByteArray()
            ?: throw SecurityException("Unable to verify calling app signing certificate")
        return PasskeyEngine.apkOriginFromCert(certBytes) to callingAppInfo.packageName
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!VaultRepository(this).loadSettings().allowScreenshots) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }

        val action = intent.action ?: ""
        if (BuildConfig.DEBUG) Log.d("SovKeyPK", "PasskeyActivity onCreate action=$action unlocked=${VaultSessionHolder.isUnlocked()}")
        val repo = VaultRepository(this)
        val settings = repo.loadSettings()
        val s = AppStrings.resolve(settings.language)
        val bioEnabled = BiometricVaultHelper.isEnabled(this)

        val createReq = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent)
        val getReq = PendingIntentHandler.retrieveProviderGetCredentialRequest(intent)
        val beginGetReq = PendingIntentHandler.retrieveBeginGetCredentialRequest(intent)

        // Fast path: GET Passkey or Password when already unlocked (respecting optional requireBioOnPasskey!)
        if ((action == ACTION_GET_PASSKEY || action == ACTION_GET_PASSWORD) && getReq != null && VaultSessionHolder.isUnlocked()) {
            if (settings.requireBioOnPasskey && bioEnabled) {
                BiometricVaultHelper.verifyPresence(
                    activity = this@PasskeyActivity,
                    title = "SovKey • Passkey",
                    cancelText = s.cancel,
                    onSuccess = {
                        if (action == ACTION_GET_PASSWORD) completeGetPassword(repo) else completeGetAssertion(getReq, repo)
                    },
                    onError = { cancelAndFinish(action) }
                )
                return
            }
            if (action == ACTION_GET_PASSWORD) completeGetPassword(repo) else completeGetAssertion(getReq, repo)
            return
        }

        // Fast path: if already unlocked and this is UNLOCK_FOR_GET -> populate entries & return immediately!
        if (action == ACTION_UNLOCK_FOR_GET && beginGetReq != null && VaultSessionHolder.isUnlocked()) {
            completeUnlockForGet(beginGetReq)
            return
        }

        val createPkReq = createReq?.callingRequest as? CreatePublicKeyCredentialRequest
        val createMeta = try {
            val obj = JSONObject(createPkReq?.requestJson ?: "{}")
            val rp = obj.optJSONObject("rp")
            val user = obj.optJSONObject("user")
            Triple(
                rp?.optString("id").orEmpty(),
                rp?.optString("name").orEmpty(),
                user?.optString("name").orEmpty()
            )
        } catch (_: Exception) {
            Triple("", "", "")
        }

        if (action == ACTION_CREATE_PASSKEY && createReq != null && createPkReq != null) {
            try {
                resolveOrigin(createReq.callingAppInfo, createMeta.first)
            } catch (e: SecurityException) {
                val resIntent = Intent()
                PendingIntentHandler.setCreateCredentialException(
                    resIntent,
                    CreateCredentialUnknownException(e.message ?: "Origin verification failed")
                )
                setResult(Activity.RESULT_OK, resIntent)
                finish()
                return
            }
        }

        setContent {
            VaultKeyTheme(themePref = settings.theme) {
                var unlocked by remember { mutableStateOf(VaultSessionHolder.isUnlocked()) }
                var masterPass by remember { mutableStateOf("") }
                var errorMsg by remember { mutableStateOf("") }
                var busy by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()

                fun onAfterUnlock() {
                    unlocked = true
                    when {
                        action == ACTION_GET_PASSKEY && getReq != null -> completeGetAssertion(getReq, repo)
                        action == ACTION_GET_PASSWORD && getReq != null -> completeGetPassword(repo)
                        action == ACTION_UNLOCK_FOR_GET && beginGetReq != null -> completeUnlockForGet(beginGetReq)
                    }
                }

                fun triggerBio() {
                    BiometricVaultHelper.unlock(
                        activity = this@PasskeyActivity,
                        title = "SovKey Passkey",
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
                                if (ok) onAfterUnlock() else errorMsg = s.wrongPassword
                            }
                        },
                        onError = { msg -> errorMsg = msg }
                    )
                }

                LaunchedEffect(Unit) {
                    if (!unlocked && bioEnabled) {
                        triggerBio()
                    }
                }

                Surface(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding(), color = MaterialTheme.colorScheme.background) {
                    if (!unlocked) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Filled.Key,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text("SovKey • Passkey", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            if (createMeta.first.isNotEmpty()) {
                                Text(createMeta.first, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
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
                                        if (ok) onAfterUnlock() else errorMsg = s.wrongPassword
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (busy) "..." else s.unlockBtn)
                            }
                            if (bioEnabled) {
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton(onClick = { triggerBio() }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Filled.Fingerprint, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(s.unlockBioBtn)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            TextButton(onClick = { cancelAndFinish(action) }) { Text(s.cancel) }
                        }
                    } else if (createReq != null && createPkReq != null) {
                        val curVaultSnap = remember(unlocked) { VaultSessionHolder.vault ?: VaultData() }
                        val callingPkg = createReq.callingAppInfo.packageName
                        val allLoginItems = remember(curVaultSnap) {
                            val ranked = PasskeyEngine.findCandidateEntriesForPasskey(
                                vault = curVaultSnap,
                                rpId = createMeta.first,
                                rpName = createMeta.second,
                                userName = createMeta.third,
                                callingPackage = callingPkg
                            )
                            val rankedIds = ranked.map { it.id }.toSet()
                            val rest = curVaultSnap.items
                                .filter { it.isActive && !it.isNote && !rankedIds.contains(it.id) }
                                .sortedBy { it.name.lowercase() }
                            ranked + rest
                        }
                        val bestMatch = remember(curVaultSnap) {
                            PasskeyEngine.findCandidateEntriesForPasskey(
                                vault = curVaultSnap,
                                rpId = createMeta.first,
                                rpName = createMeta.second,
                                userName = createMeta.third,
                                callingPackage = callingPkg
                            ).firstOrNull()
                        }
                        var selectedTargetId by remember(bestMatch) {
                            mutableStateOf(bestMatch?.id ?: "__new__")
                        }
                        var targetMenuOpen by remember { mutableStateOf(false) }

                        val selectedLabel = remember(selectedTargetId, allLoginItems) {
                            if (selectedTargetId == "__new__") {
                                s.passkeyCreateNewOption
                            } else {
                                val it = allLoginItems.firstOrNull { x -> x.id == selectedTargetId }
                                if (it != null) {
                                    val sub = it.username.takeIf { u -> u.isNotBlank() }?.let { u -> " ($u)" } ?: ""
                                    "${it.name.ifBlank { createMeta.first }}$sub"
                                } else s.passkeyCreateNewOption
                            }
                        }

                        Column(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Filled.Key,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(52.dp)
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(s.passkeySaveTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(10.dp))
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(createMeta.second.ifBlank { createMeta.first }, fontWeight = FontWeight.Bold)
                                    if (createMeta.first.isNotEmpty()) {
                                        Text(createMeta.first, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (createMeta.third.isNotEmpty()) {
                                        Text(createMeta.third, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Box(modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = selectedLabel,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text(s.passkeyAttachLabel) },
                                    trailingIcon = {
                                        IconButton(onClick = { targetMenuOpen = true }) {
                                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().clickable { targetMenuOpen = true }
                                )
                                DropdownMenu(
                                    expanded = targetMenuOpen,
                                    onDismissRequest = { targetMenuOpen = false }
                                ) {
                                    allLoginItems.take(25).forEach { entry ->
                                        val sub = entry.username.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                                        DropdownMenuItem(
                                            text = { Text("${entry.name.ifBlank { entry.url }}$sub") },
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
                            if (errorMsg.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Text(errorMsg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                            Spacer(Modifier.height(18.dp))
                            Button(
                                enabled = !busy,
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        errorMsg = ""
                                        try {
                                            val respJson = withContext(Dispatchers.IO) {
                                                val key = VaultSessionHolder.aesKey ?: throw IllegalStateException("Vault locked")
                                                val salt = VaultSessionHolder.salt ?: throw IllegalStateException("Vault locked")
                                                val curVault = VaultSessionHolder.vault ?: throw IllegalStateException("Vault empty")
                                                val (origin, androidPkg) = resolveOrigin(createReq.callingAppInfo, createMeta.first)
                                                val reqMetaObj = try { JSONObject(createPkReq.requestJson) } catch (_: Exception) { JSONObject() }
                                                if (BuildConfig.DEBUG) Log.d(
                                                    "SovKeyPK",
                                                    "CreatePasskey req pkg=${createReq.callingAppInfo.packageName} " +
                                                        "origPop=${createReq.callingAppInfo.isOriginPopulated()} " +
                                                        "hasCdh=${createPkReq.clientDataHash != null} " +
                                                        "originKind=${origin.take(22)} rp=${createMeta.first} " +
                                                        "attest=${reqMetaObj.optString("attestation", "none")} " +
                                                        "hasExt=${reqMetaObj.has("extensions")}"
                                                )
                                                val created = PasskeyEngine.createPasskey(
                                                    requestJson = createPkReq.requestJson,
                                                    origin = origin,
                                                    androidPackageName = androidPkg,
                                                    clientDataHash = createPkReq.clientDataHash
                                                )
                                                val updatedVault = PasskeyEngine.attachPasskeyToVault(
                                                    vault = curVault,
                                                    record = created.record,
                                                    explicitTargetItemId = selectedTargetId,
                                                    callingPackage = callingPkg
                                                )
                                                repo.saveVault(updatedVault, key, salt)
                                                val wd = updatedVault.getWebdavConfig()
                                                if (wd.autoSync && wd.isConfigured()) {
                                                    VaultSync.webdavSync(wd, updatedVault, key, salt, "", VaultSessionHolder.kdfParams)
                                                }
                                                created.responseJson
                                            }
                                            val resIntent = Intent()
                                            PendingIntentHandler.setCreateCredentialResponse(
                                                resIntent,
                                                CreatePublicKeyCredentialResponse(respJson)
                                            )
                                            if (BuildConfig.DEBUG) Log.d("SovKeyPK", "CreatePasskey SUCCESS rp=${createMeta.first} target=$selectedTargetId")
                                            setResult(Activity.RESULT_OK, resIntent)
                                            finish()
                                        } catch (e: SecurityException) {
                                            if (BuildConfig.DEBUG) Log.e("SovKeyPK", "CreatePasskey SECURITY ERROR: ${e.message}")
                                            val resIntent = Intent()
                                            PendingIntentHandler.setCreateCredentialException(
                                                resIntent,
                                                CreateCredentialUnknownException(e.message ?: "Origin verification failed")
                                            )
                                            setResult(Activity.RESULT_OK, resIntent)
                                            finish()
                                        } catch (e: Exception) {
                                            if (BuildConfig.DEBUG) Log.e("SovKeyPK", "CreatePasskey ERROR: ${e.message}")
                                            busy = false
                                            errorMsg = e.message ?: "Passkey creation failed"
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (busy) "..." else s.saveBtn)
                            }
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(onClick = { cancelAndFinish(action) }, modifier = Modifier.fillMaxWidth()) {
                                Text(s.cancel)
                            }
                        }
                    } else {
                        LaunchedEffect(Unit) { cancelAndFinish(action) }
                    }
                }
            }
        }
    }

    private fun completeUnlockForGet(beginGetReq: androidx.credentials.provider.BeginGetCredentialRequest) {
        val vault = VaultSessionHolder.vault
        val pkOptions = beginGetReq.beginGetCredentialOptions.filterIsInstance<BeginGetPublicKeyCredentialOption>()
        val pwdOptions = beginGetReq.beginGetCredentialOptions.filterIsInstance<BeginGetPasswordOption>()
        val entries = mutableListOf<CredentialEntry>()

        if (vault != null) {
            val callerInfo = beginGetReq.callingAppInfo
            for (opt in pkOptions) {
                val reqObj = try { JSONObject(opt.requestJson) } catch (_: Exception) { continue }
                val rpId = reqObj.optString("rpId", "").trim().lowercase()
                if (rpId.isEmpty()) continue
                if (callerInfo != null && callerInfo.isOriginPopulated()) {
                    try {
                        resolveOrigin(callerInfo, rpId)
                    } catch (_: SecurityException) {
                        continue
                    }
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
                for (found in matches.take(8)) {
                    val itemIntent = Intent(this, PasskeyActivity::class.java).apply {
                        action = ACTION_GET_PASSKEY
                        putExtra(EXTRA_CREDENTIAL_ID, found.record.id)
                        putExtra(EXTRA_ITEM_ID, found.item.id)
                    }
                    val pi = PendingIntent.getActivity(
                        this,
                        reqIdGen.incrementAndGet(),
                        itemIntent,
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
        }

        val callingPkg = beginGetReq.callingAppInfo?.packageName
        if (vault != null && pwdOptions.isNotEmpty() && !callingPkg.isNullOrBlank() &&
            beginGetReq.callingAppInfo?.isOriginPopulated() != true && !DomainMatcher.isBrowserPackage(callingPkg)
        ) {
            val pwdMatches = vault.items.filter { item ->
                item.isActive && !item.isNote &&
                    item.username.isNotBlank() && item.password.isNotBlank() &&
                    DomainMatcher.matchesWebOrPackage(item, null, callingPkg)
            }.sortedByDescending { it.lastUsedAt }

            for (pwdOpt in pwdOptions) {
                for (item in pwdMatches.take(6)) {
                    val itemIntent = Intent(this, PasskeyActivity::class.java).apply {
                        action = ACTION_GET_PASSWORD
                        putExtra(EXTRA_ITEM_ID, item.id)
                    }
                    val pi = PendingIntent.getActivity(
                        this,
                        reqIdGen.incrementAndGet(),
                        itemIntent,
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

        val resIntent = Intent()
        val response = BeginGetCredentialResponse.Builder()
            .setCredentialEntries(entries)
            .build()
        PendingIntentHandler.setBeginGetCredentialResponse(resIntent, response)
        setResult(Activity.RESULT_OK, resIntent)
        finish()
    }

    private fun completeGetAssertion(
        getReq: androidx.credentials.provider.ProviderGetCredentialRequest,
        repo: VaultRepository
    ) {
        try {
            val opt = getReq.credentialOptions.filterIsInstance<GetPublicKeyCredentialOption>().firstOrNull()
                ?: throw IllegalStateException("No Passkey get option")
            val credId = intent.getStringExtra(EXTRA_CREDENTIAL_ID).orEmpty()
            val vault = VaultSessionHolder.vault ?: throw IllegalStateException("Vault locked")
            val reqObj = JSONObject(opt.requestJson)
            val rpId = reqObj.optString("rpId", "").trim().lowercase()

            val found = PasskeyEngine.findMatchingPasskeys(
                vault = vault,
                rpId = rpId,
                allowIds = if (credId.isNotEmpty()) setOf(credId) else emptySet()
            ).firstOrNull() ?: throw IllegalStateException("Passkey not found")

            val (origin, androidPkg) = resolveOrigin(getReq.callingAppInfo, rpId.ifEmpty { found.record.rpId })
            if (BuildConfig.DEBUG) Log.d(
                "SovKeyPK",
                "GetPasskey req pkg=${getReq.callingAppInfo.packageName} origPop=${getReq.callingAppInfo.isOriginPopulated()} hasCdh=${opt.clientDataHash != null} rp=$rpId"
            )
            val assertionJson = PasskeyEngine.signAssertion(
                record = found.record,
                requestJson = opt.requestJson,
                origin = origin,
                androidPackageName = androidPkg,
                clientDataHash = opt.clientDataHash
            )

            // Update lastUsedAt in memory immediately and persist asynchronously off the UI thread
            val key = VaultSessionHolder.aesKey
            val salt = VaultSessionHolder.salt
            if (key != null && salt != null) {
                val now = System.currentTimeMillis()
                val updated = vault.copy(items = vault.items.map {
                    if (it.id == found.item.id) it.copy(lastUsedAt = now) else it
                })
                VaultSessionHolder.vault = updated
                val appCtx = applicationContext
                val kdfSnap = VaultSessionHolder.kdfParams
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        VaultRepository(appCtx).saveVault(updated, key, salt, kdfSnap)
                    } catch (_: Exception) {}
                }
            }

            val resIntent = Intent()
            PendingIntentHandler.setGetCredentialResponse(
                resIntent,
                GetCredentialResponse(PublicKeyCredential(assertionJson))
            )
            setResult(Activity.RESULT_OK, resIntent)
            finish()
        } catch (e: Exception) {
            val resIntent = Intent()
            PendingIntentHandler.setGetCredentialException(
                resIntent,
                GetCredentialUnknownException(e.message ?: "Passkey assertion failed")
            )
            setResult(Activity.RESULT_OK, resIntent)
            finish()
        }
    }

    private fun completeGetPassword(repo: VaultRepository) {
        try {
            val itemId = intent.getStringExtra(EXTRA_ITEM_ID).orEmpty()
            val vault = VaultSessionHolder.vault ?: throw IllegalStateException("Vault locked")
            val item = vault.items.firstOrNull { it.isActive && !it.isNote && it.id == itemId }
                ?: throw IllegalStateException("Password entry not found")

            val key = VaultSessionHolder.aesKey
            val salt = VaultSessionHolder.salt
            if (key != null && salt != null) {
                val now = System.currentTimeMillis()
                val updated = vault.copy(items = vault.items.map {
                    if (it.id == item.id) it.copy(lastUsedAt = now) else it
                })
                VaultSessionHolder.vault = updated
                val appCtx = applicationContext
                val kdfSnap = VaultSessionHolder.kdfParams
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        VaultRepository(appCtx).saveVault(updated, key, salt, kdfSnap)
                    } catch (_: Exception) {}
                }
            }

            val resIntent = Intent()
            PendingIntentHandler.setGetCredentialResponse(
                resIntent,
                GetCredentialResponse(PasswordCredential(item.username, item.password))
            )
            setResult(Activity.RESULT_OK, resIntent)
            finish()
        } catch (e: Exception) {
            val resIntent = Intent()
            PendingIntentHandler.setGetCredentialException(
                resIntent,
                GetCredentialUnknownException(e.message ?: "Password credential failed")
            )
            setResult(Activity.RESULT_OK, resIntent)
            finish()
        }
    }

    private fun cancelAndFinish(action: String) {
        val resIntent = Intent()
        if (action == ACTION_CREATE_PASSKEY) {
            PendingIntentHandler.setCreateCredentialException(resIntent, CreateCredentialCancellationException())
        } else {
            PendingIntentHandler.setGetCredentialException(resIntent, GetCredentialCancellationException())
        }
        setResult(Activity.RESULT_OK, resIntent)
        finish()
    }
}
