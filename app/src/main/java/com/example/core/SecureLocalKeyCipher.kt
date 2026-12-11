package com.example.core

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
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
            .getOrElse { Base64.getEncoder().encodeToString(bytes) }

    private fun decodeBase64(input: String): ByteArray =
        runCatching { android.util.Base64.decode(input, android.util.Base64.DEFAULT) }
            .getOrElse { Base64.getDecoder().decode(input) }
}
