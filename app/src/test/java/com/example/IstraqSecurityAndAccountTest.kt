package com.example

import com.example.data.account.AccountRepositoryImpl
import com.example.data.account.BackendAuthOutcome
import com.example.data.account.RemoteAuthBackend
import com.example.data.account.UnconfiguredRemoteAuthBackend
import com.example.data.security.SessionTokenStore
import com.example.domain.model.AccountUser
import com.example.domain.model.ActiveSessionInfo
import com.example.domain.model.AuthBackendMode
import com.example.domain.model.AuthError
import com.example.domain.model.AuthErrorCode
import com.example.domain.model.AuthOperationResult
import com.example.domain.model.MfaEnrollmentChallenge
import com.example.domain.model.SessionState
import com.example.domain.model.SessionTokens
import com.example.domain.model.TwoFactorMethod
import com.example.domain.model.UserErrorSanitizer
import com.example.domain.security.AuthAttemptLimiter
import com.example.domain.security.EndpointUrlValidator
import com.example.domain.security.InputValidation
import com.example.domain.security.RequestRateLimiter
import com.example.domain.security.SecurityRedactor
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

class IstraqSecurityAndAccountTest {

    // --- SecurityRedactor ---

    @Test
    fun securityRedactor_masksApiKeysHeadersQueryParamsJwtAndEmails() {
        val fakeGoogleKey1 = "AIza" + "SyTestFakeKeyValue12345678901234567"
        val fakeGoogleKey2 = "AIza" + "SyAnotherFakeKeyValue1234567890123"
        val fakeAnthropicKey = "sk-" + "ant-api03-FakeSecretValue1234567890"
        val fakeOpenAiKey = "sk-" + "proj-FakeOpenAiKeyValue1234567890"
        val fakeGroqKey = "gsk_" + "FakeGroqKeyValue1234567890"
        val fakeJwt = "eyJ" + "hbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV_adQssw5c"
        val sample = buildString {
            append("GET https://generativelanguage.googleapis.com/v1beta/models?key=$fakeGoogleKey1 ")
            append("Authorization: Bearer $fakeJwt ")
            append("x-api-key: $fakeAnthropicKey ")
            append("x-goog-api-key: $fakeGoogleKey2 ")
            append("openai=$fakeOpenAiKey ")
            append("groq=$fakeGroqKey ")
            append("user=ahmed.ali@example.com ")
            append("نتيجة عربية طبيعية: القاهرة")
        }

        val redacted = SecurityRedactor.redact(sample)

        assertFalse(redacted.contains(fakeGoogleKey1))
        assertFalse(redacted.contains(fakeGoogleKey2))
        assertFalse(redacted.contains(fakeAnthropicKey))
        assertFalse(redacted.contains(fakeOpenAiKey))
        assertFalse(redacted.contains(fakeGroqKey))
        assertFalse(redacted.contains("SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV"))
        assertFalse(redacted.contains("ahmed.ali@example.com"))
        assertTrue(redacted.contains("a***@example.com"))
        assertTrue(redacted.contains("نتيجة عربية طبيعية: القاهرة"))
    }

    @Test
    fun userErrorSanitizer_redactsKeysInsideHttpErrorDetails() {
        val fakeKey = "sk-" + "proj-VerySecretKey1234567890"
        val rawBody = """{"error":{"message":"Invalid key $fakeKey for user@domain.com"}}"""
        val sanitized = UserErrorSanitizer.fromHttpFailure(
            code = 401,
            responseBody = rawBody,
            providerLabel = "OpenAI",
            modelName = "gpt-4o-mini",
            elapsedMs = 450L,
        )
        assertTrue(sanitized.userMessage.contains("HTTP 401"))
        assertFalse(sanitized.technicalDetails.contains(fakeKey))
        assertFalse(sanitized.technicalDetails.contains("user@domain.com"))
    }

    // --- EndpointUrlValidator ---

    @Test
    fun endpointUrlValidator_acceptsValidHttpsAndRejectsUnsafeUrls() {
        val valid = EndpointUrlValidator.validateHttpsEndpoint("https://api.openai.com/v1/")
        assertTrue(valid is EndpointUrlValidator.Result.Valid)
        assertEquals("https://api.openai.com/v1", (valid as EndpointUrlValidator.Result.Valid).normalizedUrl)

        val rejectedUrls = listOf(
            "",
            "http://api.openai.com/v1",
            "https://localhost/v1",
            "https://127.0.0.1:8080/v1",
            "https://169.254.169.254/latest/meta-data",
            "https://10.0.0.5/v1",
            "https://172.16.10.2/v1",
            "https://192.168.1.1/v1",
            "https://0.0.0.0/v1",
            "https://[::1]/v1",
            "https://[fe80::1]/v1",
            "https://[fc00::1]/v1",
            "https://[::ffff:127.0.0.1]/v1",
            "https://user:pass@api.openai.com/v1",
            "https://api.openai.com/v1?key=abc",
            "https://service.internal/v1",
            "not-a-url",
        )
        rejectedUrls.forEach { url ->
            val res = EndpointUrlValidator.validateHttpsEndpoint(url)
            assertTrue("Expected rejection for: $url", res is EndpointUrlValidator.Result.Invalid)
        }
    }

    // --- InputValidation ---

    @Test
    fun inputValidation_enforcesBoundedStreamReadsAndSanitization() {
        val small = ByteArrayInputStream("مرحباً".toByteArray(Charsets.UTF_8))
        assertEquals("مرحباً", InputValidation.readTextBounded(small, 100L))

        val oversized = ByteArrayInputStream(ByteArray(256) { 'a'.code.toByte() })
        var threwLimit = false
        try {
            InputValidation.readTextBounded(oversized, 128L)
        } catch (_: InputValidation.SizeLimitExceededException) {
            threwLimit = true
        }
        assertTrue(threwLimit)

        val out = ByteArrayOutputStream()
        var copyThrew = false
        try {
            InputValidation.copyStreamBounded(ByteArrayInputStream(ByteArray(50)), out, 20L)
        } catch (_: InputValidation.SizeLimitExceededException) {
            copyThrew = true
        }
        assertTrue(copyThrew)

        assertEquals("guide.json", InputValidation.sanitizeDisplayFileName("../../etc/../guide.json\n\u0000"))
        assertEquals("gemini-3.8-flash", InputValidation.sanitizeModelName("gemini-3.8-flash"))
        assertEquals("", InputValidation.sanitizeModelName("gemini;rm -rf /"))

        assertTrue(InputValidation.isValidEmail("User.Name+1@Example.COM"))
        assertFalse(InputValidation.isValidEmail("bad-email"))
        assertNotNull(InputValidation.validatePassword("short1"))
        assertNotNull(InputValidation.validatePassword("onlyletterslong"))
        assertNull(InputValidation.validatePassword("StrongPass2026!"))

        val base = File(System.getProperty("java.io.tmpdir"), "istraq_test_base").canonicalFile
        assertTrue(InputValidation.ensureInsideDirectory(base, File(base, "lexicon.db")))
        assertFalse(InputValidation.ensureInsideDirectory(base, File(base, "../escape.db")))
    }

    // --- RequestRateLimiter ---

    @Test
    fun requestRateLimiter_blocksBurstAndRecoversAfterWindow() {
        var clock = 1000L
        val limiter = RequestRateLimiter(maxRequests = 2, windowMs = 10_000L, nowMs = { clock })
        assertTrue(limiter.tryAcquire())
        assertTrue(limiter.tryAcquire())
        assertFalse(limiter.tryAcquire())
        assertTrue(limiter.retryAfterMs() > 0L)
        clock += 10_001L
        assertTrue(limiter.tryAcquire())
    }

    // --- AuthAttemptLimiter ---

    @Test
    fun authAttemptLimiter_locksAfterFiveFailuresWithExponentialBackoff() {
        var clock = 0L
        val limiter = AuthAttemptLimiter(maxFailuresBeforeLockout = 5, nowMs = { clock })
        repeat(4) {
            assertFalse(limiter.recordFailure("user@example.com").isLocked)
        }
        val firstLock = limiter.recordFailure("USER@example.com")
        assertTrue(firstLock.isLocked)
        assertEquals(30L, firstLock.retryAfterSeconds)

        // Independent per email
        assertFalse(limiter.check("other@example.com").isLocked)

        clock += 31_000L
        assertFalse(limiter.check("user@example.com").isLocked)

        val secondLock = limiter.recordFailure("user@example.com")
        assertTrue(secondLock.isLocked)
        assertEquals(120L, secondLock.retryAfterSeconds)

        limiter.recordSuccess("user@example.com")
        assertFalse(limiter.check("user@example.com").isLocked)
    }

    // --- AccountRepositoryImpl ---

    private class InMemoryTokenStore : SessionTokenStore {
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

    private class FakeRemoteAuthBackend : RemoteAuthBackend {
        override val mode = AuthBackendMode.CUSTOM_HTTPS_BFF
        var signInResult: AuthOperationResult<BackendAuthOutcome> = AuthOperationResult.Failure(
            AuthError(AuthErrorCode.INVALID_CREDENTIALS, "بيانات الدخول غير صحيحة")
        )
        var refreshResult: AuthOperationResult<BackendAuthOutcome> = AuthOperationResult.Failure(
            AuthError(AuthErrorCode.SESSION_EXPIRED, "انتهت الجلسة")
        )
        var sessions: List<ActiveSessionInfo> = emptyList()
        var revokedSessionId: String? = null
        var deleteCalled = false
        var signOutCalled = false
        var mfaResult: AuthOperationResult<BackendAuthOutcome> = AuthOperationResult.Failure(
            AuthError(AuthErrorCode.INVALID_MFA_CODE, "رمز خاطئ")
        )

        override suspend fun createAccount(email: String, password: String, displayName: String) =
            AuthOperationResult.Success(BackendAuthOutcome.NeedsVerification(email))

        override suspend fun signIn(email: String, password: String) = signInResult

        override suspend fun signOut(tokens: SessionTokens): AuthOperationResult<Unit> {
            signOutCalled = true
            return AuthOperationResult.Success(Unit)
        }

        override suspend fun sendEmailVerification(tokens: SessionTokens) = AuthOperationResult.Success(Unit)
        override suspend fun requestPasswordReset(email: String) = AuthOperationResult.Success(Unit)
        override suspend fun refreshSession(refreshToken: String) = refreshResult
        override suspend fun listActiveSessions(tokens: SessionTokens) = AuthOperationResult.Success(sessions)

        override suspend fun revokeSession(tokens: SessionTokens, sessionId: String): AuthOperationResult<Unit> {
            revokedSessionId = sessionId
            return AuthOperationResult.Success(Unit)
        }

        override suspend fun revokeAllOtherSessions(tokens: SessionTokens) = AuthOperationResult.Success(Unit)

        override suspend fun deleteAccount(tokens: SessionTokens, reAuthPassword: String?): AuthOperationResult<Unit> {
            deleteCalled = true
            return AuthOperationResult.Success(Unit)
        }

        override suspend fun beginMfaEnrollment(tokens: SessionTokens, method: TwoFactorMethod) =
            AuthOperationResult.Success(
                MfaEnrollmentChallenge("enr_1", method, "otpauth://totp/Istraq:user@example.com?secret=TEST")
            )

        override suspend fun verifyMfaChallenge(challengeId: String, code: String) = mfaResult
    }

    @Test
    fun accountRepo_unconfiguredBackendFailsClosedWithoutFakeSession() = runTest {
        val store = InMemoryTokenStore()
        var wiped = false
        val repo = AccountRepositoryImpl(
            backend = UnconfiguredRemoteAuthBackend(),
            tokenStore = store,
            onLocalDataWipe = {
                wiped = true
                true
            },
        )
        assertEquals(AuthBackendMode.UNCONFIGURED, repo.backendMode)
        val res = repo.signIn("test@example.com", "StrongPass2026!")
        assertTrue(res is AuthOperationResult.Failure)
        assertEquals(AuthErrorCode.BACKEND_NOT_CONFIGURED, (res as AuthOperationResult.Failure).error.code)
        assertEquals(SessionState.SignedOut, repo.sessionState.value)
        assertNull(store.readTokens())

        // Local-only data deletion still succeeds even when backend is unconfigured
        val wipeRes = repo.deleteAccountAndData(reAuthPassword = null, deleteLocalData = true)
        assertTrue(wipeRes is AuthOperationResult.Success)
        assertTrue(wiped)
    }

    @Test
    fun accountRepo_fullLifecycle_mfa_lockout_revocation_and_deletion() = runTest {
        var now = 1_000_000L
        val store = InMemoryTokenStore()
        val backend = FakeRemoteAuthBackend()
        val limiter = AuthAttemptLimiter(maxFailuresBeforeLockout = 5, nowMs = { now })
        var localWiped = false
        val repo = AccountRepositoryImpl(
            backend = backend,
            tokenStore = store,
            attemptLimiter = limiter,
            onLocalDataWipe = {
                localWiped = true
                true
            },
            nowEpochMs = { now },
        )

        // 1. Weak password rejected locally
        val weak = repo.createAccount("user@example.com", "1234", "أحمد")
        assertTrue(weak is AuthOperationResult.Failure)
        assertEquals(AuthErrorCode.WEAK_PASSWORD, (weak as AuthOperationResult.Failure).error.code)

        // 2. Create valid account -> verification pending
        val created = repo.createAccount("user@example.com", "StrongPass2026!", "أحمد")
        assertTrue(created is AuthOperationResult.Success)
        assertTrue(repo.sessionState.value is SessionState.VerificationPending)

        // 3. Brute-force lockout after 5 invalid logins
        repeat(5) {
            repo.signIn("user@example.com", "WrongPass999")
        }
        val locked = repo.signIn("user@example.com", "StrongPass2026!")
        assertTrue(locked is AuthOperationResult.Failure)
        assertEquals(AuthErrorCode.RATE_LIMITED, (locked as AuthOperationResult.Failure).error.code)

        // 4. Advance clock past lockout -> MFA required -> verify challenge -> Active
        now += 31_000L
        backend.signInResult = AuthOperationResult.Success(
            BackendAuthOutcome.NeedsMfa("chg_1", TwoFactorMethod.TOTP, "u***@example.com")
        )
        val mfaReq = repo.signIn("user@example.com", "StrongPass2026!")
        assertTrue(mfaReq is AuthOperationResult.Success)
        assertTrue(repo.sessionState.value is SessionState.MfaRequired)

        val user = AccountUser("uid_1", "user@example.com", "أحمد", emailVerified = true, twoFactorMethod = TwoFactorMethod.TOTP)
        val tokens = SessionTokens("acc_1", "ref_1", expiresAtEpochMs = now + 60_000L, sessionId = "sess_current")
        backend.mfaResult = AuthOperationResult.Success(BackendAuthOutcome.Authenticated(user, tokens))
        val activated = repo.verifyMfaChallenge("chg_1", "123456")
        assertTrue(activated is AuthOperationResult.Success)
        assertTrue(repo.sessionState.value is SessionState.Active)
        assertNotNull(store.readTokens())

        // 5. Revoke current session clears token store and marks state Revoked
        val revoked = repo.revokeSession("sess_current")
        assertTrue(revoked is AuthOperationResult.Success)
        assertEquals("sess_current", backend.revokedSessionId)
        assertNull(store.readTokens())
        assertTrue(repo.sessionState.value is SessionState.Revoked)

        // 6. Unauthorized call when signed out
        val unauth = repo.listActiveSessions()
        assertTrue(unauth is AuthOperationResult.Failure)
        assertEquals(AuthErrorCode.UNAUTHORIZED, (unauth as AuthOperationResult.Failure).error.code)

        // 7. Expired session blocks protected actions and refresh recovers or fails cleanly
        store.saveTokens(tokens.copy(expiresAtEpochMs = now - 1000L))
        val expCheck = repo.listActiveSessions()
        assertTrue(expCheck is AuthOperationResult.Failure)
        assertTrue(repo.sessionState.value is SessionState.Expired)

        backend.refreshResult = AuthOperationResult.Success(
            BackendAuthOutcome.Authenticated(user, tokens.copy(sessionId = "sess_2", expiresAtEpochMs = now + 120_000L))
        )
        val refreshed = repo.refreshSession()
        assertTrue(refreshed is AuthOperationResult.Success)
        assertTrue(repo.sessionState.value is SessionState.Active)

        // 8. Delete account & local data
        val deleted = repo.deleteAccountAndData("StrongPass2026!", deleteLocalData = true)
        assertTrue(deleted is AuthOperationResult.Success)
        assertTrue(backend.deleteCalled)
        assertTrue(localWiped)
        assertNull(store.readTokens())
        assertEquals(SessionState.SignedOut, repo.sessionState.value)
    }
}
