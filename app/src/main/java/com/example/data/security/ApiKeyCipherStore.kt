package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import com.example.domain.model.AiProvider
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts per-provider API keys using an AES-256-GCM key backed by AndroidKeyStore
 * and persists ciphertexts inside an isolated preferences file excluded from backups.
 */
class ApiKeyCipherStore(context: Context) {
    private val securePrefs = context.applicationContext
        .getSharedPreferences(SECURE_PREFS_NAME, Context.MODE_PRIVATE)
    private val cache = ConcurrentHashMap<AiProvider, String>()

    init {
        AiProvider.entries.forEach { provider ->
            cache[provider] = readDecrypted(provider)
        }
    }

    fun getApiKey(provider: AiProvider): String = cache[provider].orEmpty()

    fun getAllKeys(): Map<AiProvider, String> = AiProvider.entries.associateWith { getApiKey(it) }

    fun saveApiKey(provider: AiProvider, rawKey: String): Boolean {
        val clean = rawKey.trim()
        if (clean.isEmpty()) {
            cache[provider] = ""
            return securePrefs.edit().remove(prefKeyFor(provider)).commit()
        }
        val encrypted = encrypt(clean) ?: return false
        val saved = securePrefs.edit().putString(prefKeyFor(provider), encrypted).commit()
        if (saved) {
            cache[provider] = clean
        }
        return saved
    }

    fun clearAll() {
        cache.clear()
        securePrefs.edit().clear().commit()
    }

    private fun readDecrypted(provider: AiProvider): String {
        val encoded = securePrefs.getString(prefKeyFor(provider), null) ?: return ""
        return decrypt(encoded).orEmpty().trim()
    }

    private fun encrypt(plainText: String): String? {
        return try {
            val secretKey = getOrCreateSecretKey() ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + cipherBytes.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
            VERSION_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: android.security.keystore.KeyPermanentlyInvalidatedException) {
            resetKeystoreEntry()
            null
        } catch (t: Throwable) {
            Log.e(TAG, "Failed encrypting API key (${t.javaClass.simpleName})")
            null
        }
    }

    private fun decrypt(stored: String): String? {
        if (!stored.startsWith(VERSION_PREFIX)) return null
        return try {
            val payload = Base64.decode(stored.removePrefix(VERSION_PREFIX), Base64.NO_WRAP)
            if (payload.size < 2) return null
            val ivLen = payload[0].toInt() and 0xFF
            if (payload.size <= 1 + ivLen) return null
            val iv = payload.copyOfRange(1, 1 + ivLen)
            val cipherBytes = payload.copyOfRange(1 + ivLen, payload.size)
            val secretKey = getOrCreateSecretKey() ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        } catch (_: android.security.keystore.KeyPermanentlyInvalidatedException) {
            resetKeystoreEntry()
            null
        } catch (t: Throwable) {
            Log.e(TAG, "Failed decrypting API key (${t.javaClass.simpleName})")
            null
        }
    }

    private fun resetKeystoreEntry() {
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS)
            }
        } catch (_: Throwable) {
            // Best-effort cleanup
        }
        clearAll()
    }

    private fun getOrCreateSecretKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (t: Throwable) {
            Log.e(TAG, "AndroidKeyStore unavailable (${t.javaClass.simpleName})")
            null
        }
    }

    private fun prefKeyFor(provider: AiProvider): String = "enc_key_${provider.prefValue}"

    companion object {
        private const val TAG = "ApiKeyCipherStore"
        private const val SECURE_PREFS_NAME = "istraq_secure_keys"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "istraq_api_key_aes_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val VERSION_PREFIX = "v1:"
    }
}
