package com.example.core

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed local encryption helper for user-supplied secrets (such as the custom Gemini API key)
 * using Android Keystore AES-256-GCM.
 *
 * Storage format: `enc_v1:<base64_iv>:<base64_ciphertext>`
 *
 * Backward compatibility:
 * - Existing legacy plaintext values stored prior to this upgrade are read transparently by
 *   [decryptOrPlaintext] and seamlessly re-encrypted on next save or via migration without losing
 *   the user's API key.
 */
object SecureLocalKeyCipher {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "scholarai_local_secret_aes_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val IV_LENGTH_BYTES = 12
    const val ENCRYPTED_PREFIX = "enc_v1:"

    interface SecretKeyProvider {
        fun getOrCreateSecretKey(): SecretKey
    }

    private val defaultKeyProvider = object : SecretKeyProvider {
        override fun getOrCreateSecretKey(): SecretKey {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                KEYSTORE_PROVIDER
            )
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
            keyGenerator.init(spec)
            return keyGenerator.generateKey()
        }
    }

    @Volatile
    private var keyProvider: SecretKeyProvider = defaultKeyProvider

    @Volatile
    private var cachedSecretKey: SecretKey? = null

    private const val MAX_DECRYPT_CACHE_ENTRIES = 32
    private val decryptCacheLock = Any()
    private val decryptedCache = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_DECRYPT_CACHE_ENTRIES
    }

    private fun getCachedOrCreateSecretKey(): SecretKey {
        cachedSecretKey?.let { return it }
        synchronized(decryptCacheLock) {
            cachedSecretKey?.let { return it }
            val created = keyProvider.getOrCreateSecretKey()
            cachedSecretKey = created
            return created
        }
    }

    internal fun setKeyProviderForTesting(provider: SecretKeyProvider?) {
        synchronized(decryptCacheLock) {
            keyProvider = provider ?: defaultKeyProvider
            cachedSecretKey = null
            decryptedCache.clear()
        }
    }

    fun isEncrypted(storedValue: String): Boolean =
        storedValue.trim().startsWith(ENCRYPTED_PREFIX)

    fun encrypt(plaintext: String): String {
        val clean = plaintext.trim()
        if (clean.isEmpty()) return ""
        if (isEncrypted(clean)) return clean
        return runCatching {
            val secretKey = getCachedOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
            val ivB64 = encodeBase64(iv)
            val ctB64 = encodeBase64(cipherBytes)
            val encoded = "$ENCRYPTED_PREFIX$ivB64:$ctB64"
            synchronized(decryptCacheLock) {
                decryptedCache[encoded] = clean
            }
            encoded
        }.getOrElse { err ->
            // Fail closed: never silently downgrade API key storage to unencrypted plaintext.
            throw SecurityException(
                "Secure Android Keystore encryption failed; refusing to store API key in plaintext.",
                err
            )
        }
    }

    /**
     * Encrypts with an explicit [SecretKey] and random 12-byte IV (used directly in JVM unit tests
     * where AndroidKeyStore does not exist).
     */
    internal fun encryptWithKey(plaintext: String, secretKey: SecretKey): String {
        val clean = plaintext.trim()
        if (clean.isEmpty()) return ""
        val iv = ByteArray(IV_LENGTH_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        val cipherBytes = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
        return "$ENCRYPTED_PREFIX${encodeBase64(iv)}:${encodeBase64(cipherBytes)}"
    }

    fun decryptOrPlaintext(storedValue: String): String {
        val trimmed = storedValue.trim()
        if (trimmed.isEmpty()) return ""
        if (!isEncrypted(trimmed)) {
            // Legacy plaintext value — return intact so caller can use and transparently migrate it.
            return trimmed
        }
        synchronized(decryptCacheLock) {
            decryptedCache[trimmed]?.let { return it }
        }
        val decrypted = runCatching {
            val secretKey = getCachedOrCreateSecretKey()
            decryptWithKey(trimmed, secretKey)
        }.getOrDefault("")
        if (decrypted.isNotEmpty()) {
            synchronized(decryptCacheLock) {
                decryptedCache[trimmed] = decrypted
            }
        }
        return decrypted
    }

    internal fun decryptWithKey(encryptedValue: String, secretKey: SecretKey): String {
        val trimmed = encryptedValue.trim()
        if (!isEncrypted(trimmed)) return trimmed
        return runCatching {
            val payload = trimmed.removePrefix(ENCRYPTED_PREFIX)
            val sep = payload.indexOf(':')
            if (sep <= 0 || sep >= payload.lastIndex) return ""
            val iv = decodeBase64(payload.substring(0, sep))
            val cipherBytes = decodeBase64(payload.substring(sep + 1))
            if (iv.size != IV_LENGTH_BYTES || cipherBytes.isEmpty()) return ""
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8).trim()
        }.getOrDefault("")
    }

    private fun encodeBase64(bytes: ByteArray): String =
        runCatching { android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP) }
            .getOrElse { encodeBase64Pure(bytes) }

    private fun decodeBase64(input: String): ByteArray =
        runCatching { android.util.Base64.decode(input, android.util.Base64.DEFAULT) }
            .getOrElse { decodeBase64Pure(input) }

    private const val BASE64_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    private fun encodeBase64Pure(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val out = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(BASE64_ALPHABET[(triple ushr 18) and 0x3F])
            out.append(BASE64_ALPHABET[(triple ushr 12) and 0x3F])
            out.append(if (hasB1) BASE64_ALPHABET[(triple ushr 6) and 0x3F] else '=')
            out.append(if (hasB2) BASE64_ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    private fun decodeBase64Pure(input: String): ByteArray {
        val cleaned = buildString(input.length) {
            for (ch in input) {
                if (!ch.isWhitespace()) append(ch)
            }
        }
        if (cleaned.isEmpty()) return ByteArray(0)
        require(cleaned.length % 4 == 0) { "Invalid Base64 length" }
        val padding = when {
            cleaned.endsWith("==") -> 2
            cleaned.endsWith("=") -> 1
            else -> 0
        }
        val out = ByteArray((cleaned.length / 4) * 3 - padding)
        var outIndex = 0
        var i = 0
        while (i < cleaned.length) {
            val v0 = decodeBase64Char(cleaned[i])
            val v1 = decodeBase64Char(cleaned[i + 1])
            val c2 = cleaned[i + 2]
            val c3 = cleaned[i + 3]
            val v2 = if (c2 == '=') 0 else decodeBase64Char(c2)
            val v3 = if (c3 == '=') 0 else decodeBase64Char(c3)
            val triple = (v0 shl 18) or (v1 shl 12) or (v2 shl 6) or v3
            out[outIndex++] = ((triple ushr 16) and 0xFF).toByte()
            if (c2 != '=') out[outIndex++] = ((triple ushr 8) and 0xFF).toByte()
            if (c3 != '=') out[outIndex++] = (triple and 0xFF).toByte()
            i += 4
        }
        return out
    }

    private fun decodeBase64Char(ch: Char): Int = when (ch) {
        in 'A'..'Z' -> ch - 'A'
        in 'a'..'z' -> ch - 'a' + 26
        in '0'..'9' -> ch - '0' + 52
        '+' -> 62
        '/' -> 63
        else -> throw IllegalArgumentException("Invalid Base64 character: $ch")
    }
}
