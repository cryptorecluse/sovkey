package dev.sovkey.app.crypto

import android.util.Base64
import androidx.compose.runtime.Immutable
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.log2

@Immutable
data class KdfParams(
    val kdf: String = "Argon2id",
    val version: Int = 2,
    val iterations: Int = 3,
    val memoryKiB: Int = 65536,
    val parallelism: Int = 1
) {
    val isArgon2id: Boolean get() = kdf.equals("Argon2id", ignoreCase = true)
}

data class EncryptedBundle(
    val format: String = "sovkey-encrypted",
    val version: Int = 2,
    val kdf: String = "Argon2id",
    val iterations: Int = 3,
    val memoryKiB: Int? = 65536,
    val parallelism: Int? = 1,
    val salt: String,
    val iv: String,
    val data: String
) {
    fun kdfParams(): KdfParams {
        val params = if (kdf.equals("Argon2id", ignoreCase = true)) {
            KdfParams(
                kdf = "Argon2id",
                version = if (version >= 2) version else 2,
                iterations = iterations,
                memoryKiB = memoryKiB ?: VaultCrypto.ARGON2ID_DEFAULTS.memoryKiB,
                parallelism = parallelism ?: VaultCrypto.ARGON2ID_DEFAULTS.parallelism
            )
        } else {
            KdfParams(
                kdf = "PBKDF2-SHA256",
                version = 1,
                iterations = iterations,
                memoryKiB = 0,
                parallelism = 1
            )
        }
        VaultCrypto.validateKdfParams(params)
        return params
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("format", format)
        put("version", version)
        put("kdf", kdf)
        put("iterations", iterations)
        if (kdf.equals("Argon2id", ignoreCase = true)) {
            put("memoryKiB", memoryKiB ?: VaultCrypto.ARGON2ID_DEFAULTS.memoryKiB)
            put("parallelism", parallelism ?: VaultCrypto.ARGON2ID_DEFAULTS.parallelism)
        }
        put("salt", salt)
        put("iv", iv)
        put("data", data)
    }

    companion object {
        fun fromJson(obj: JSONObject): EncryptedBundle? {
            val fmt = obj.optString("format")
            if (fmt != "sovkey-encrypted" && fmt != "vaultkey-encrypted") return null
            val salt = obj.optString("salt")
            val iv = obj.optString("iv")
            val data = obj.optString("data")
            if (salt.isEmpty() || iv.isEmpty() || data.isEmpty()) return null
            val kdfName = obj.optString("kdf", "PBKDF2-SHA256")
            val isArgon = kdfName.equals("Argon2id", ignoreCase = true)
            val parsedIterations = if (obj.has("iterations") && !obj.isNull("iterations")) {
                obj.optInt("iterations", -1)
            } else {
                if (isArgon) VaultCrypto.ARGON2ID_DEFAULTS.iterations else VaultCrypto.PBKDF2_ITERATIONS
            }
            val parsedMemory = if (isArgon) {
                if (obj.has("memoryKiB") && !obj.isNull("memoryKiB")) obj.optInt("memoryKiB", -1)
                else VaultCrypto.ARGON2ID_DEFAULTS.memoryKiB
            } else null
            val parsedParallelism = if (isArgon) {
                if (obj.has("parallelism") && !obj.isNull("parallelism")) obj.optInt("parallelism", -1)
                else VaultCrypto.ARGON2ID_DEFAULTS.parallelism
            } else null

            val candidate = EncryptedBundle(
                format = fmt,
                version = obj.optInt("version", if (isArgon) 2 else 1),
                kdf = if (isArgon) "Argon2id" else "PBKDF2-SHA256",
                iterations = parsedIterations,
                memoryKiB = parsedMemory,
                parallelism = parsedParallelism,
                salt = salt,
                iv = iv,
                data = data
            )
            return try {
                candidate.kdfParams()
                candidate
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}

data class BundleUnlockResult(
    val json: JSONObject,
    val key: SecretKey,
    val salt: ByteArray,
    val kdfParams: KdfParams,
    val headerHealed: Boolean
)

data class PasswordStrength(val score: Int, val level: String, val isWeak: Boolean)

object VaultCrypto {
    const val PBKDF2_ITERATIONS = 600000
    const val MAX_PBKDF2_ITERATIONS = 5_000_000
    const val MAX_ARGON2_MEMORY_KIB = Argon2id.MAX_MEMORY_KIB
    const val MAX_ARGON2_ITERATIONS = Argon2id.MAX_ITERATIONS
    const val MAX_ARGON2_PARALLELISM = Argon2id.MAX_PARALLELISM
    const val SALT_LENGTH = 16
    const val IV_LENGTH = 12
    private const val GCM_TAG_BITS = 128

    fun validateKdfParams(params: KdfParams) {
        if (params.isArgon2id) {
            require(params.iterations in 1..MAX_ARGON2_ITERATIONS) {
                "Invalid Argon2id iterations: ${params.iterations}"
            }
            require(params.parallelism in 1..MAX_ARGON2_PARALLELISM) {
                "Invalid Argon2id parallelism: ${params.parallelism}"
            }
            val minMem = 8 * params.parallelism
            require(params.memoryKiB in minMem..MAX_ARGON2_MEMORY_KIB) {
                "Invalid Argon2id memoryKiB: ${params.memoryKiB}"
            }
        } else {
            require(params.iterations in 1..MAX_PBKDF2_ITERATIONS) {
                "Invalid PBKDF2 iterations: ${params.iterations}"
            }
        }
    }

    val ARGON2ID_DEFAULTS = KdfParams(
        kdf = "Argon2id",
        version = 2,
        iterations = 3,
        memoryKiB = 65536,
        parallelism = 1
    )

    val PBKDF2_DEFAULTS = KdfParams(
        kdf = "PBKDF2-SHA256",
        version = 1,
        iterations = PBKDF2_ITERATIONS,
        memoryKiB = 0,
        parallelism = 1
    )

    private val secureRandom = SecureRandom()

    private val PASSPHRASE_WORDS = listOf(
        "acorn", "amber", "anchor", "apple", "apron", "arch", "arrow", "atlas", "atom", "autumn",
        "badge", "baker", "bamboo", "banner", "basil", "beacon", "berry", "birch", "blade", "blaze",
        "bloom", "board", "boulder", "branch", "breeze", "brick", "bridge", "brook", "brush", "cabin",
        "cactus", "camel", "candle", "canyon", "canvas", "cargo", "carol", "castle", "cedar", "chalk",
        "charm", "cherry", "chime", "cider", "cipher", "circle", "citrus", "cliff", "cloak", "clock",
        "cloud", "clover", "cobalt", "coffee", "comet", "compass", "copper", "coral", "cotton", "crane",
        "crater", "creek", "crest", "crown", "crystal", "current", "cypress", "dagger", "daisy", "dawn",
        "delta", "desert", "diamond", "dolphin", "dragon", "drift", "drum", "dune", "eagle", "earth",
        "echo", "eclipse", "elder", "elm", "ember", "emerald", "engine", "epoch", "falcon", "feather",
        "fennel", "fern", "field", "fig", "finch", "fjord", "flame", "flint", "flora", "flute",
        "forest", "forge", "fossil", "fountain", "fox", "frost", "galaxy", "garden", "garnet", "geyser",
        "ginger", "glacier", "glade", "gleam", "globe", "granite", "grape", "gravel", "griffin", "grove",
        "harbor", "harvest", "hawk", "hazel", "hearth", "heather", "helium", "heron", "hill", "hollow",
        "honey", "horizon", "hunter", "icicle", "indigo", "iris", "iron", "island", "ivory", "ivy",
        "jackal", "jade", "jaguar", "jasper", "juniper", "kayak", "kernel", "kestrel", "kettle", "kindle",
        "kingdom", "kite", "knight", "lagoon", "lantern", "larch", "lark", "laurel", "lava", "lemon",
        "leopard", "lichen", "light", "lilac", "linden", "linen", "lion", "lizard", "lotus", "lunar",
        "lynx", "magnet", "magpie", "mango", "maple", "marble", "marina", "meadow", "melon", "mercury",
        "mesa", "meteor", "mica", "mint", "mirror", "mist", "monarch", "moon", "moss", "muffin",
        "mulberry", "nebula", "nectar", "needle", "nickel", "nimbus", "north", "nutmeg", "oak", "oasis",
        "obsidian", "ocean", "ochre", "olive", "onyx", "opal", "orange", "orbit", "orchid", "oriole",
        "osprey", "otter", "owl", "oyster", "paddle", "palm", "panda", "panther", "papaya", "parcel",
        "parrot", "pasture", "pebble", "pelican", "pepper", "pewter", "phoenix", "piano", "pillar", "pine",
        "pioneer", "planet", "plaza", "plum", "polar", "poplar", "portal", "prairie", "prism", "puffin",
        "pulse", "puma", "quartz", "quiver", "rabbit", "radar", "radish", "rain", "raven", "reef",
        "relic", "ridge", "river", "robin", "rocket"
    )

    private val COMMON_WEAK = setOf(
        "password", "123456", "12345678", "123456789", "1234567890", "qwerty", "qwerty123",
        "admin", "admin123", "welcome", "letmein", "iloveyou", "abc123", "monkey", "dragon",
        "passw0rd", "000000", "111111", "654321", "master", "football", "shadow", "sunshine",
        "trustno1", "test1234", "password1", "qwertyuiop", "zaq12wsx", "1q2w3e4r"
    )

    fun randomBytes(length: Int): ByteArray = ByteArray(length).also { secureRandom.nextBytes(it) }

    fun toBase64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    fun fromBase64(b64: String): ByteArray = Base64.decode(b64, Base64.DEFAULT)

    fun deriveKeyPbkdf2(password: String, salt: ByteArray, iterations: Int = PBKDF2_ITERATIONS): SecretKey {
        require(iterations in 1..MAX_PBKDF2_ITERATIONS) { "Invalid PBKDF2 iterations: $iterations" }
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        var raw: ByteArray? = null
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            raw = factory.generateSecret(spec).encoded
            SecretKeySpec(raw, "AES")
        } finally {
            spec.clearPassword()
            raw?.fill(0)
        }
    }

    fun deriveKeyArgon2id(password: String, salt: ByteArray, params: KdfParams = ARGON2ID_DEFAULTS): SecretKey {
        validateKdfParams(params)
        val pwdBytes = password.toByteArray(Charsets.UTF_8)
        var raw: ByteArray? = null
        return try {
            raw = Argon2id.hash(
                password = pwdBytes,
                salt = salt,
                iterations = params.iterations,
                memoryKiB = params.memoryKiB,
                parallelism = params.parallelism,
                outputLength = 32
            )
            SecretKeySpec(raw, "AES")
        } finally {
            pwdBytes.fill(0)
            raw?.fill(0)
        }
    }

    fun deriveKey(password: String, salt: ByteArray, kdfParams: KdfParams = ARGON2ID_DEFAULTS): SecretKey {
        return if (kdfParams.isArgon2id) {
            deriveKeyArgon2id(password, salt, kdfParams)
        } else {
            deriveKeyPbkdf2(password, salt, kdfParams.iterations)
        }
    }

    fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKey =
        deriveKeyPbkdf2(password, salt, iterations)

    fun deriveKeyForBundle(password: String, bundle: EncryptedBundle): SecretKey {
        val salt = fromBase64(bundle.salt)
        return deriveKey(password, salt, bundle.kdfParams())
    }

    fun decryptBundleWithPassword(bundle: EncryptedBundle, password: String): BundleUnlockResult {
        val salt = fromBase64(bundle.salt)
        val declared = bundle.kdfParams()
        return try {
            val key = deriveKey(password, salt, declared)
            val json = decryptJson(bundle, key)
            BundleUnlockResult(json, key, salt, declared, headerHealed = false)
        } catch (primary: Exception) {
            val alt = if (declared.isArgon2id) PBKDF2_DEFAULTS else ARGON2ID_DEFAULTS
            try {
                val altKey = deriveKey(password, salt, alt)
                val json = decryptJson(bundle, altKey)
                BundleUnlockResult(json, altKey, salt, alt, headerHealed = true)
            } catch (_: Exception) {
                throw primary
            }
        }
    }

    fun importRawKey(rawBytes: ByteArray): SecretKey = SecretKeySpec(rawBytes, "AES")

    fun encryptJson(
        vaultJson: JSONObject,
        key: SecretKey,
        salt: ByteArray,
        kdfParams: KdfParams = ARGON2ID_DEFAULTS
    ): EncryptedBundle {
        val iv = randomBytes(IV_LENGTH)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plaintext = vaultJson.toString().toByteArray(Charsets.UTF_8)
        val ciphertext = try {
            cipher.doFinal(plaintext)
        } finally {
            plaintext.fill(0)
        }
        return if (kdfParams.isArgon2id) {
            EncryptedBundle(
                format = "sovkey-encrypted",
                version = 2,
                kdf = "Argon2id",
                iterations = kdfParams.iterations,
                memoryKiB = kdfParams.memoryKiB,
                parallelism = kdfParams.parallelism,
                salt = toBase64(salt),
                iv = toBase64(iv),
                data = toBase64(ciphertext)
            )
        } else {
            EncryptedBundle(
                format = "sovkey-encrypted",
                version = 1,
                kdf = "PBKDF2-SHA256",
                iterations = kdfParams.iterations,
                memoryKiB = null,
                parallelism = null,
                salt = toBase64(salt),
                iv = toBase64(iv),
                data = toBase64(ciphertext)
            )
        }
    }

    fun decryptJson(bundle: EncryptedBundle, key: SecretKey): JSONObject {
        val iv = fromBase64(bundle.iv)
        val ciphertext = fromBase64(bundle.data)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plaintext = cipher.doFinal(ciphertext)
        return try {
            JSONObject(String(plaintext, Charsets.UTF_8))
        } finally {
            plaintext.fill(0)
        }
    }

    fun generatePassword(
        length: Int = 20,
        upper: Boolean = true,
        lower: Boolean = true,
        digits: Boolean = true,
        symbols: Boolean = true,
        excludeAmbiguous: Boolean = true
    ): String {
        val len = length.coerceIn(8, 64)
        val pools = mutableListOf<String>()
        if (lower) pools.add(if (excludeAmbiguous) "abcdefghjkmnpqrstuvwxyz" else "abcdefghijklmnopqrstuvwxyz")
        if (upper) pools.add(if (excludeAmbiguous) "ABCDEFGHJKLMNPQRSTUVWXYZ" else "ABCDEFGHIJKLMNOPQRSTUVWXYZ")
        if (digits) pools.add(if (excludeAmbiguous) "23456789" else "0123456789")
        if (symbols) pools.add("!@#\$%^&*()-_=+[]{}")
        if (pools.isEmpty()) {
            pools.add("abcdefghjkmnpqrstuvwxyz")
            pools.add("ABCDEFGHJKLMNPQRSTUVWXYZ")
            pools.add("23456789")
        }
        val all = pools.joinToString("")
        val chars = mutableListOf<Char>()
        for (p in pools) chars.add(p[secureRandom.nextInt(p.length)])
        while (chars.size < len) chars.add(all[secureRandom.nextInt(all.length)])
        for (i in chars.lastIndex downTo 1) {
            val j = secureRandom.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return chars.joinToString("")
    }

    fun generatePassphrase(
        words: Int = 4,
        separator: String = "-",
        capitalize: Boolean = true,
        includeNumber: Boolean = true
    ): String {
        val count = words.coerceIn(3, 8)
        val chosen = MutableList(count) {
            val w = PASSPHRASE_WORDS[secureRandom.nextInt(PASSPHRASE_WORDS.size)]
            if (capitalize) w.replaceFirstChar { it.uppercaseChar() } else w
        }
        if (includeNumber) {
            val idx = secureRandom.nextInt(chosen.size)
            val num = secureRandom.nextInt(90) + 10
            chosen[idx] = "${chosen[idx]}$num"
        }
        return chosen.joinToString(separator)
    }

    fun evaluateStrength(password: String): PasswordStrength {
        if (password.isEmpty()) return PasswordStrength(0, "weak", true)
        val lower = password.lowercase()
        if (COMMON_WEAK.contains(lower) || password.all { it == password[0] }) {
            return PasswordStrength(1, "weak", true)
        }
        var pool = 0
        if (password.any { it in 'a'..'z' }) pool += 26
        if (password.any { it in 'A'..'Z' }) pool += 26
        if (password.any { it in '0'..'9' }) pool += 10
        if (password.any { !it.isLetterOrDigit() }) pool += 32

        val uniqueChars = password.toSet().size
        var entropy = password.length * log2(pool.coerceAtLeast(2).toDouble())
        if (uniqueChars <= 4) entropy *= 0.45

        return when {
            password.length < 8 || entropy < 36.0 -> PasswordStrength(1, "weak", true)
            password.length < 10 || entropy < 52.0 -> PasswordStrength(2, "fair", password.length < 9)
            entropy < 72.0 -> PasswordStrength(3, "good", false)
            else -> PasswordStrength(4, "strong", false)
        }
    }
}
