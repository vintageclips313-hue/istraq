package com.example

import com.example.data.account.AccountRepositoryImpl
import com.example.data.account.BackendAuthOutcome
import com.example.data.account.FirebaseAuthErrorMapper
import com.example.data.account.FirestoreErrorHandler
import com.example.data.account.FirestoreOperationType
import com.example.data.account.UnconfiguredRemoteAuthBackend
import com.example.data.account.UserSyncSettings
import com.example.data.security.SessionTokenStore
import com.example.domain.model.AccountUser
import com.example.domain.model.AuthBackendMode
import com.example.domain.model.AuthErrorCode
import com.example.domain.model.AuthOperationResult
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.SessionState
import com.example.domain.model.SessionTokens
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseAccountPolicyTest {

    private class InMemorySessionStore : SessionTokenStore {
        private var stored: SessionTokens? = null
        override fun saveTokens(tokens: SessionTokens): Boolean {
            stored = tokens
            return true
        }
        override fun readTokens(): SessionTokens? = stored
        override fun clear() {
            stored = null
        }
    }

    @Test
    fun errorMapper_classifiesAllKindsWithSafeArabicMessages() {
        val cancelled = FirebaseAuthErrorMapper.classify(FirebaseAuthErrorMapper.ErrorKind.CANCELLED)
        assertEquals(AuthErrorCode.UNAUTHORIZED, cancelled.code)
        assertTrue(cancelled.arabicMessage.contains("إلغاء"))

        val unavailable = FirebaseAuthErrorMapper.classify(
            FirebaseAuthErrorMapper.ErrorKind.PLAY_SERVICES_UNAVAILABLE
        )
        assertEquals(AuthErrorCode.BACKEND_NOT_CONFIGURED, unavailable.code)
        assertTrue(unavailable.arabicMessage.contains("المحلية"))

        val offline = FirebaseAuthErrorMapper.classify(FirebaseAuthErrorMapper.ErrorKind.OFFLINE)
        assertEquals(AuthErrorCode.NETWORK_OFFLINE, offline.code)

        val generic = FirebaseAuthErrorMapper.mapThrowable(
            RuntimeException("boom Bearer secret_token_123456 user@example.com")
        )
        assertEquals(AuthErrorCode.SERVER_ERROR, generic.code)
        assertFalse(generic.arabicMessage.contains("secret_token"))
        assertFalse(generic.arabicMessage.contains("user@example.com"))
    }

    @Test
    fun firestoreErrorHandler_redactsEmailTokensAndApiKeys() {
        val fakeKey = "AIza" + "SyABCDEFGH1234567890123456"
        val json = FirestoreErrorHandler.buildRedactedPayload(
            errorMessage = "Denied for alice@example.com with Bearer abcdefghijklmnop and key=$fakeKey",
            operationType = FirestoreOperationType.WRITE,
            path = "users/u123/settings/default",
            userId = "u123",
            providerId = "google.com",
        )
        assertFalse(json.contains("alice@example.com"))
        assertFalse(json.contains("abcdefghijklmnop"))
        assertFalse(json.contains(fakeKey))
        assertTrue(json.contains("\"authenticated\":true"))
        assertTrue(json.contains("\"operationType\":\"write\""))
    }

    @Test
    fun userSyncSettings_payloadMatchesStrictRulesSchemaAndContainsNoSecrets() {
        val raw = UserSyncSettings(
            userId = "alice_uid",
            removeHamza = true,
            riddlesModeEnabled = true,
            useGoogleSearch = false,
            useLocalOcrForImages = false,
            thinkingMode = "INVALID_VALUE",
            voiceInputMode = "INVALID_VOICE",
            screenCaptureMode = "INVALID_CAPTURE",
            autoStopOnSilence = false,
            manualTopic = "أ".repeat(120),
            totalQuestionsCount = 9_999_999L,
        )

        val createMap = raw.toCreatePayload("alice_uid")
        assertEquals(UserSyncSettings.ALLOWED_KEYS, createMap.keys)
        assertFalse(createMap.containsKey("id"))
        assertFalse(createMap.containsKey("apiKey"))
        assertFalse(createMap.containsKey("token"))
        assertFalse(createMap.containsKey("email"))
        assertEquals("AUTO_SMART", createMap["thinkingMode"])
        assertEquals("STT_FIRST", createMap["voiceInputMode"])
        assertEquals("MEDIA_PROJECTION_SINGLE_FRAME", createMap["screenCaptureMode"])
        assertEquals(60, (createMap["manualTopic"] as String).length)
        assertEquals(1_000_000L, createMap["totalQuestionsCount"])

        val updateMap = raw.toUpdatePayload()
        assertEquals(UserSyncSettings.MUTABLE_KEYS, updateMap.keys)
        assertFalse(updateMap.containsKey("userId"))
        assertFalse(updateMap.containsKey("createdAt"))
    }

    @Test
    fun userSyncSettings_fromSnapshotNeverCarriesApiKeysOrImportedFiles() {
        val snapshot = PreferencesSnapshot(
            removeHamza = true,
            riddlesModeEnabled = true,
            manualTopic = "  ",
        )
        val settings = UserSyncSettings.fromSnapshot(snapshot, "user_1")
        assertEquals(PreferencesSnapshot.MODE_AUTO, settings.manualTopic)
        assertTrue(settings.removeHamza)
        assertTrue(settings.riddlesModeEnabled)
        assertFalse(settings.useLocalOcrForImages)
        assertEquals("user_1", settings.userId)
    }

    @Test
    fun unconfiguredBackendRemainsFailClosedAndSignOutClearsRestoredSession() = runTest {
        val store = InMemorySessionStore()
        val repo = AccountRepositoryImpl(
            backend = UnconfiguredRemoteAuthBackend(),
            tokenStore = store,
        )
        assertEquals(AuthBackendMode.UNCONFIGURED, repo.backendMode)
        val signInRes = repo.signIn("test@example.com", "StrongPass!123")
        assertTrue(signInRes is AuthOperationResult.Failure)
        assertEquals(
            AuthErrorCode.BACKEND_NOT_CONFIGURED,
            (signInRes as AuthOperationResult.Failure).error.code,
        )

        val future = System.currentTimeMillis() + 60_000L
        repo.restoreActiveSession(
            BackendAuthOutcome.Authenticated(
                user = AccountUser(
                    userId = "u1",
                    email = "a***@example.com",
                    displayName = "Test",
                    emailVerified = true,
                ),
                tokens = SessionTokens(
                    accessToken = "firebase_managed_u1",
                    refreshToken = "firebase_sdk",
                    expiresAtEpochMs = future,
                    sessionId = "fb_u1",
                ),
            )
        )
        assertTrue(repo.sessionState.value is SessionState.Active)
        assertTrue(store.readTokens() != null)

        repo.signOut()
        assertEquals(SessionState.SignedOut, repo.sessionState.value)
        assertNull(store.readTokens())
    }
}
