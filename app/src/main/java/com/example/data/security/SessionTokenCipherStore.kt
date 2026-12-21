package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import com.example.domain.model.SessionTokens
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SessionTokenStore {
    fun saveTokens(tokens: SessionTokens): Boolean
    fun readTokens(): SessionTokens?
    fun clear()
}

/**
 * Encrypts session access/refresh tokens with a dedicated AES-256-GCM key in AndroidKeyStore.
 * Never logs raw tokens and clears stored state cleanly if the keystore key is invalidated.
 */
class SessionTokenCipherStore(context: Context) : SessionTokenStore {
    private val prefs = context.applicationContext
        .getSharedPreferences(SESSION_PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var memoryCache: SessionTokens? = null

    init {
        memoryCache = loadFromDisk()
    }

    override fun saveTokens(tokens: SessionTokens): Boolean {
        val serialized = JSONObject()
            .put("access", tokens.accessToken)
            .put("refresh", tokens.refreshToken)
            .put("expiresAt", tokens.expiresAtEpochMs)
            .put("sessionId", tokens.sessionId)
            .toString()
        val encrypted = encrypt(serialized) ?: return false
        val saved = prefs.edit().putString(KEY_PAYLOAD, encrypted).commit()
        if (saved) {
            memoryCache = tokens
        }
        return saved
    }

    override fun readTokens(): SessionTokens? {
        return memoryCache ?: loadFromDisk().also { memoryCache = it }
    }

    override fun clear() {
        memoryCache = null
        prefs.edit().clear().commit()
    }

    private fun loadFromDisk(): SessionTokens? {
        val encoded = prefs.getString(KEY_PAYLOAD, null) ?: return null
        val jsonText = decrypt(encoded) ?: return null
        return try {
            val obj = JSONObject(jsonText)
            val access = obj.optString("access", "")
            val refresh = obj.optString("refresh", "")
            val sessionId = obj.optString("sessionId", "")
            val expiresAt = obj.optLong("expiresAt", 0L)
            if (access.isBlank() || sessionId.isBlank()) null
            else SessionTokens(
                accessToken = access,
                refreshToken = refresh,
                expiresAtEpochMs = expiresAt,
                sessionId = sessionId,
            )
        } catch (_: Exception) {
            clear()
            null
        }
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
        } catch (_: KeyPermanentlyInvalidatedException) {
            resetKeystoreEntry()
            null
        } catch (t: Throwable) {
            Log.e(TAG, "Session encryption failed (${t.javaClass.simpleName})")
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
        } catch (_: KeyPermanentlyInvalidatedException) {
            resetKeystoreEntry()
            null
        } catch (t: Throwable) {
            Log.e(TAG, "Session decryption failed (${t.javaClass.simpleName})")
            clear()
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
        clear()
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

    companion object {
        private const val TAG = "SessionTokenCipherStore"
        private const val SESSION_PREFS_NAME = "istraq_session_store"
        private const val KEY_PAYLOAD = "enc_session_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "istraq_session_aes_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val VERSION_PREFIX = "s1:"
    }
}
