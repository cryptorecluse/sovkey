package dev.sovkey.app.biometric

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import dev.sovkey.app.crypto.VaultCrypto
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object BiometricVaultHelper {
    private const val KEY_ALIAS = "vaultkey_bio_wrap_key_v1"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"

    fun isAvailable(context: Context): Boolean {
        val bm = BiometricManager.from(context)
        return bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    fun isEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences("vk_android_prefs", Context.MODE_PRIVATE)
        return !prefs.getString("bio_data", null).isNullOrEmpty() &&
            !prefs.getString("bio_iv", null).isNullOrEmpty() &&
            !prefs.getString("bio_salt", null).isNullOrEmpty()
    }

    fun disable(context: Context) {
        val prefs = context.getSharedPreferences("vk_android_prefs", Context.MODE_PRIVATE)
        prefs.edit().remove("bio_data").remove("bio_iv").remove("bio_salt").apply()
        try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS)
        } catch (_: Exception) {}
    }

    private fun getOrCreateKeystoreKey(recreate: Boolean = false): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (recreate && ks.containsAlias(KEY_ALIAS)) {
            ks.deleteEntry(KEY_ALIAS)
        }
        if (ks.containsAlias(KEY_ALIAS)) {
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
        }
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    fun enroll(
        activity: FragmentActivity,
        vaultAesKey: SecretKey,
        vaultSalt: ByteArray,
        title: String,
        cancelText: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            val ksKey = getOrCreateKeystoreKey(recreate = true)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, ksKey)

            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    var keyBytes: ByteArray? = null
                    try {
                        val c = result.cryptoObject?.cipher ?: throw IllegalStateException("Cipher missing")
                        keyBytes = vaultAesKey.encoded ?: throw IllegalStateException("Key bytes unavailable")
                        val wrapped = c.doFinal(keyBytes)
                        val prefs = activity.getSharedPreferences("vk_android_prefs", Context.MODE_PRIVATE)
                        prefs.edit()
                            .putString("bio_data", VaultCrypto.toBase64(wrapped))
                            .putString("bio_iv", VaultCrypto.toBase64(c.iv))
                            .putString("bio_salt", VaultCrypto.toBase64(vaultSalt))
                            .apply()
                        onSuccess()
                    } catch (e: Exception) {
                        onError(e.message ?: "Biometric wrap error")
                    } finally {
                        keyBytes?.fill(0)
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(errString.toString())
                }
            })

            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setNegativeButtonText(cancelText)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .build()

            prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
        } catch (e: Exception) {
            onError(e.message ?: "Biometric unavailable")
        }
    }

    fun unlock(
        activity: FragmentActivity,
        title: String,
        cancelText: String,
        onSuccess: (SecretKey, ByteArray) -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            val prefs = activity.getSharedPreferences("vk_android_prefs", Context.MODE_PRIVATE)
            val dataB64 = prefs.getString("bio_data", null) ?: throw IllegalStateException("Not enrolled")
            val ivB64 = prefs.getString("bio_iv", null) ?: throw IllegalStateException("Not enrolled")
            val saltB64 = prefs.getString("bio_salt", null) ?: throw IllegalStateException("Not enrolled")

            val ksKey = getOrCreateKeystoreKey(recreate = false)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, ksKey, GCMParameterSpec(128, VaultCrypto.fromBase64(ivB64)))

            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    var rawKey: ByteArray? = null
                    try {
                        val c = result.cryptoObject?.cipher ?: throw IllegalStateException("Cipher missing")
                        rawKey = c.doFinal(VaultCrypto.fromBase64(dataB64))
                        val aesKey = VaultCrypto.importRawKey(rawKey)
                        val salt = VaultCrypto.fromBase64(saltB64)
                        onSuccess(aesKey, salt)
                    } catch (e: Exception) {
                        onError(e.message ?: "Decryption failed")
                    } finally {
                        rawKey?.fill(0)
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(errString.toString())
                }
            })

            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setNegativeButtonText(cancelText)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .build()

            prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
        } catch (e: Exception) {
            onError(e.message ?: "Biometric unlock failed")
        }
    }

    fun verifyPresence(
        activity: FragmentActivity,
        title: String,
        subtitle: String = "",
        cancelText: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(errString.toString())
                }
            })

            val infoBuilder = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setNegativeButtonText(cancelText)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            if (subtitle.isNotBlank()) {
                infoBuilder.setSubtitle(subtitle)
            }
            prompt.authenticate(infoBuilder.build())
        } catch (e: Exception) {
            onError(e.message ?: "Biometric prompt failed")
        }
    }
}
