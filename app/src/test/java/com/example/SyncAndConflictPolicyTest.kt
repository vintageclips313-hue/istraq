package com.example

import com.example.data.account.AccountRepositoryImpl
import com.example.data.account.BackendAuthOutcome
import com.example.data.account.RemoteAuthBackend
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
import com.example.domain.sync.SyncMergeEngine
import com.example.domain.sync.SyncMeta
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncAndConflictPolicyTest {

    private class InMemoryTokenStore : SessionTokenStore {
        private var current: SessionTokens? = null
        override fun saveTokens(tokens: SessionTokens): Boolean {
            current = tokens
            return true
        }
        override fun readTokens(): SessionTokens? = current
        override fun clear() {
            current = null
        }
    }

    private class FakeDeleteBackend(
        private val deleteOutcome: AuthOperationResult<Unit>,
    ) : RemoteAuthBackend {
        override val mode: AuthBackendMode = AuthBackendMode.FIREBASE_GOOGLE
        override suspend fun deleteAccount(tokens: SessionTokens, reAuthPassword: String?) = deleteOutcome
        override suspend fun createAccount(email: String, password: String, displayName: String): AuthOperationResult<BackendAuthOutcome> = error("unused")
        override suspend fun signIn(email: String, password: String): AuthOperationResult<BackendAuthOutcome> = error("unused")
        override suspend fun signOut(tokens: SessionTokens) = AuthOperationResult.Success(Unit)
        override suspend fun sendEmailVerification(tokens: SessionTokens) = error("unused")
        override suspend fun requestPasswordReset(email: String) = error("unused")
        override suspend fun refreshSession(refreshToken: String): AuthOperationResult<BackendAuthOutcome> = error("unused")
        override suspend fun listActiveSessions(tokens: SessionTokens): AuthOperationResult<List<ActiveSessionInfo>> = error("unused")
        override suspend fun revokeSession(tokens: SessionTokens, sessionId: String) = error("unused")
        override suspend fun revokeAllOtherSessions(tokens: SessionTokens) = error("unused")
        override suspend fun beginMfaEnrollment(tokens: SessionTokens, method: TwoFactorMethod): AuthOperationResult<MfaEnrollmentChallenge> = error("unused")
        override suspend fun verifyMfaChallenge(challengeId: String, code: String): AuthOperationResult<BackendAuthOutcome> = error("unused")
    }

    @Test
    fun conflictResolution_newerTimestampWinsAndOlderNeverOverwrites() {
        val localNewer = SyncMeta(updatedAtClientMs = 2000L, version = 2L, deviceId = "dev_a", deleted = false)
        val remoteOlder = SyncMeta(updatedAtClientMs = 1500L, version = 5L, deviceId = "dev_b", deleted = false)
        assertFalse(SyncMergeEngine.shouldApplyRemote(localNewer, remoteOlder))

        val remoteNewer = SyncMeta(updatedAtClientMs = 2500L, version = 1L, deviceId = "dev_b", deleted = false)
        assertTrue(SyncMergeEngine.shouldApplyRemote(localNewer, remoteNewer))
    }

    @Test
    fun conflictResolution_tieBreaksByVersionThenTombstoneThenDeviceId() {
        val base = SyncMeta(updatedAtClientMs = 5000L, version = 2L, deviceId = "dev_a", deleted = false)
        assertTrue(SyncMergeEngine.shouldApplyRemote(base, base.copy(version = 3L)))
        assertFalse(SyncMergeEngine.shouldApplyRemote(base, base.copy(version = 1L)))

        // Exact timestamp + version tie: tombstone wins so deletions never resurrect.
        assertTrue(SyncMergeEngine.shouldApplyRemote(base, base.copy(deleted = true)))
        assertFalse(SyncMergeEngine.shouldApplyRemote(base.copy(deleted = true), base))

        // Identical deleted flag: deterministic lexicographical deviceId wins.
        assertTrue(SyncMergeEngine.shouldApplyRemote(base, base.copy(deviceId = "dev_z")))
        assertFalse(SyncMergeEngine.shouldApplyRemote(base, base.copy(deviceId = "dev_0")))
    }

    @Test
    fun stableDocId_generatesSafeFirestoreIdForArabicAndSpecialStrings() {
        val id1 = SyncMergeEngine.stableDocId("t", "عواصم العالم / جغرافيا")
        val id2 = SyncMergeEngine.stableDocId("t", "  عواصم العالم / جغرافيا  ")
        assertEquals(id1, id2)
        assertTrue(id1.matches(Regex("^[A-Za-z0-9_-]{1,128}$")))

        val safeExisting = SyncMergeEngine.sanitizeIdOrHash("h", "h_123456_abc")
        assertEquals("h_123456_abc", safeExisting)
        val unsafe = SyncMergeEngine.sanitizeIdOrHash("h", "bad/id.with spaces")
        assertTrue(unsafe.matches(Regex("^[A-Za-z0-9_-]{1,128}$")))
    }

    @Test
    fun deleteAccount_preservesLocalDataAndTokensWhenCloudOrReauthFails() = runTest {
        for (errorCode in listOf(
            AuthErrorCode.CLOUD_DELETE_FAILED,
            AuthErrorCode.NETWORK_OFFLINE,
            AuthErrorCode.REAUTH_REQUIRED,
        )) {
            val store = InMemoryTokenStore()
            var localWiped = false
            val repo = AccountRepositoryImpl(
                backend = FakeDeleteBackend(
                    AuthOperationResult.Failure(AuthError(errorCode, "فشل الحذف"))
                ),
                tokenStore = store,
                onLocalDataWipe = {
                    localWiped = true
                    true
                },
            )
            repo.restoreActiveSession(
                BackendAuthOutcome.Authenticated(
                    user = AccountUser("u1", "a***@example.com", "User", true),
                    tokens = SessionTokens("tok", "ref", System.currentTimeMillis() + 60_000L, "s1"),
                )
            )

            val res = repo.deleteAccountAndData(reAuthPassword = null, deleteLocalData = true)
            assertTrue(res is AuthOperationResult.Failure)
            assertEquals(errorCode, (res as AuthOperationResult.Failure).error.code)
            assertFalse("Local data must NOT be wiped when $errorCode occurs", localWiped)
            assertNotNull("Session tokens must remain until retry when $errorCode occurs", store.readTokens())
        }
    }

    @Test
    fun deleteAccount_wipesLocalDataAndReportsHonestlyIfLocalWipeFails() = runTest {
        val storeOk = InMemoryTokenStore()
        var wipedOk = false
        val repoOk = AccountRepositoryImpl(
            backend = FakeDeleteBackend(AuthOperationResult.Success(Unit)),
            tokenStore = storeOk,
            onLocalDataWipe = {
                wipedOk = true
                true
            },
        )
        repoOk.restoreActiveSession(
            BackendAuthOutcome.Authenticated(
                user = AccountUser("u1", "a***@example.com", "User", true),
                tokens = SessionTokens("tok", "ref", System.currentTimeMillis() + 60_000L, "s1"),
            )
        )
        val okRes = repoOk.deleteAccountAndData(null, deleteLocalData = true)
        assertTrue(okRes is AuthOperationResult.Success)
        assertTrue(wipedOk)
        assertNull(storeOk.readTokens())
        assertEquals(SessionState.SignedOut, repoOk.sessionState.value)

        // If local wipe returns false after remote deletion, must report LOCAL_WIPE_FAILED honestly.
        val storeFail = InMemoryTokenStore()
        val repoFail = AccountRepositoryImpl(
            backend = FakeDeleteBackend(AuthOperationResult.Success(Unit)),
            tokenStore = storeFail,
            onLocalDataWipe = { false },
        )
        repoFail.restoreActiveSession(
            BackendAuthOutcome.Authenticated(
                user = AccountUser("u2", "b***@example.com", "User2", true),
                tokens = SessionTokens("tok2", "ref2", System.currentTimeMillis() + 60_000L, "s2"),
            )
        )
        val failRes = repoFail.deleteAccountAndData(null, deleteLocalData = true)
        assertTrue(failRes is AuthOperationResult.Failure)
        assertEquals(AuthErrorCode.LOCAL_WIPE_FAILED, (failRes as AuthOperationResult.Failure).error.code)
    }

    @Test
    fun twoDeviceSimulation_mergesConcurrentEditsAndPropagatesTombstones() {
        val deviceA = SyncMeta(updatedAtClientMs = 1000L, version = 1L, deviceId = "dev_a", deleted = false)
        val deviceBEdit = SyncMeta(updatedAtClientMs = 2000L, version = 2L, deviceId = "dev_b", deleted = false)
        val deviceADelete = SyncMeta(updatedAtClientMs = 3000L, version = 3L, deviceId = "dev_a", deleted = true)

        assertTrue(SyncMergeEngine.shouldApplyRemote(deviceA, deviceBEdit))
        assertTrue(SyncMergeEngine.shouldApplyRemote(deviceBEdit, deviceADelete))
        // Stale device B edit arriving late must NEVER resurrect deleted item
        assertFalse(SyncMergeEngine.shouldApplyRemote(deviceADelete, deviceBEdit))
    }

    @Test
    fun clockSkewClamping_preventsFutureTimestampPoisoning() {
        val now = 1_750_000_000_000L
        val wayInFuture = now + 86_400_000L * 365L // +1 year
        assertEquals(now + SyncMergeEngine.MAX_FUTURE_CLOCK_SKEW_MS, SyncMergeEngine.sanitizeClientTimestamp(wayInFuture, now))
        assertEquals(0L, SyncMergeEngine.sanitizeClientTimestamp(-5000L, now))
        assertEquals(now - 2000L, SyncMergeEngine.sanitizeClientTimestamp(now - 2000L, now))
    }

    @Test
    fun nextRemoteVersion_alwaysStrictlyExceedsExistingRemoteVersion() {
        assertEquals(6L, SyncMergeEngine.nextRemoteVersion(localVersion = 1L, remoteVersion = 5L))
        assertEquals(6L, SyncMergeEngine.nextRemoteVersion(localVersion = 5L, remoteVersion = 5L))
        assertEquals(10L, SyncMergeEngine.nextRemoteVersion(localVersion = 10L, remoteVersion = 3L))
        assertEquals(1L, SyncMergeEngine.nextRemoteVersion(localVersion = 0L, remoteVersion = 0L))
    }

    @Test
    fun accountSwitchBarrier_blocksAutoPushAcrossDifferentAccounts() {
        assertTrue(SyncMergeEngine.canAutoPushForAccount(lastSyncedUid = "", currentUid = "uid_a"))
        assertTrue(SyncMergeEngine.canAutoPushForAccount(lastSyncedUid = "uid_a", currentUid = "uid_a"))
        assertFalse(SyncMergeEngine.canAutoPushForAccount(lastSyncedUid = "uid_a", currentUid = "uid_b"))
        assertFalse(SyncMergeEngine.canAutoPushForAccount(lastSyncedUid = "uid_a", currentUid = ""))
    }

    @Test
    fun deleteAccount_stillCallsBackendWhenLocalTokenCacheEmptyButCloudSessionExists() = runTest {
        var backendDeleteCalled = false
        val fakeBackend = object : RemoteAuthBackend {
            override val mode: AuthBackendMode = AuthBackendMode.FIREBASE_GOOGLE
            override suspend fun deleteAccount(tokens: SessionTokens, reAuthPassword: String?): AuthOperationResult<Unit> {
                backendDeleteCalled = true
                return AuthOperationResult.Failure(AuthError(AuthErrorCode.CLOUD_DELETE_FAILED, "فشل السحابة"))
            }
            override suspend fun createAccount(email: String, password: String, displayName: String): AuthOperationResult<BackendAuthOutcome> = error("unused")
            override suspend fun signIn(email: String, password: String): AuthOperationResult<BackendAuthOutcome> = error("unused")
            override suspend fun signOut(tokens: SessionTokens) = AuthOperationResult.Success(Unit)
            override suspend fun sendEmailVerification(tokens: SessionTokens) = error("unused")
            override suspend fun requestPasswordReset(email: String) = error("unused")
            override suspend fun refreshSession(refreshToken: String): AuthOperationResult<BackendAuthOutcome> = error("unused")
            override suspend fun listActiveSessions(tokens: SessionTokens): AuthOperationResult<List<ActiveSessionInfo>> = error("unused")
            override suspend fun revokeSession(tokens: SessionTokens, sessionId: String) = error("unused")
            override suspend fun revokeAllOtherSessions(tokens: SessionTokens) = error("unused")
            override suspend fun beginMfaEnrollment(tokens: SessionTokens, method: TwoFactorMethod): AuthOperationResult<MfaEnrollmentChallenge> = error("unused")
            override suspend fun verifyMfaChallenge(challengeId: String, code: String): AuthOperationResult<BackendAuthOutcome> = error("unused")
        }
        val emptyStore = InMemoryTokenStore()
        var localWiped = false
        val repo = AccountRepositoryImpl(
            backend = fakeBackend,
            tokenStore = emptyStore,
            onLocalDataWipe = {
                localWiped = true
                true
            },
            isCloudSessionPresent = { true },
        )

        val res = repo.deleteAccountAndData(reAuthPassword = null, deleteLocalData = true)
        assertTrue("Must invoke backend delete even if Keystore token store is empty", backendDeleteCalled)
        assertTrue(res is AuthOperationResult.Failure)
        assertEquals(AuthErrorCode.CLOUD_DELETE_FAILED, (res as AuthOperationResult.Failure).error.code)
        assertFalse("Local data must stay intact when remote delete fails", localWiped)
    }

    @Test
    fun deleteAccount_retryAfterReauthRequiredCompletesCleanlyOnce() = runTest {
        var attempt = 0
        var localWipeCount = 0
        val retryBackend = object : RemoteAuthBackend {
            override val mode: AuthBackendMode = AuthBackendMode.FIREBASE_GOOGLE
            override suspend fun deleteAccount(tokens: SessionTokens, reAuthPassword: String?): AuthOperationResult<Unit> {
                attempt++
                return if (attempt == 1) {
                    AuthOperationResult.Failure(AuthError(AuthErrorCode.REAUTH_REQUIRED, "أعد المصادقة"))
                } else {
                    AuthOperationResult.Success(Unit)
                }
            }
            override suspend fun createAccount(email: String, password: String, displayName: String): AuthOperationResult<BackendAuthOutcome> = error("unused")
            override suspend fun signIn(email: String, password: String): AuthOperationResult<BackendAuthOutcome> = error("unused")
            override suspend fun signOut(tokens: SessionTokens) = AuthOperationResult.Success(Unit)
            override suspend fun sendEmailVerification(tokens: SessionTokens) = error("unused")
            override suspend fun requestPasswordReset(email: String) = error("unused")
            override suspend fun refreshSession(refreshToken: String): AuthOperationResult<BackendAuthOutcome> = error("unused")
            override suspend fun listActiveSessions(tokens: SessionTokens): AuthOperationResult<List<ActiveSessionInfo>> = error("unused")
            override suspend fun revokeSession(tokens: SessionTokens, sessionId: String) = error("unused")
            override suspend fun revokeAllOtherSessions(tokens: SessionTokens) = error("unused")
            override suspend fun beginMfaEnrollment(tokens: SessionTokens, method: TwoFactorMethod): AuthOperationResult<MfaEnrollmentChallenge> = error("unused")
            override suspend fun verifyMfaChallenge(challengeId: String, code: String): AuthOperationResult<BackendAuthOutcome> = error("unused")
        }
        val store = InMemoryTokenStore()
        val repo = AccountRepositoryImpl(
            backend = retryBackend,
            tokenStore = store,
            onLocalDataWipe = {
                localWipeCount++
                true
            },
        )
        repo.restoreActiveSession(
            BackendAuthOutcome.Authenticated(
                user = AccountUser("u1", "a***@example.com", "User", true),
                tokens = SessionTokens("tok", "ref", System.currentTimeMillis() + 60_000L, "s1"),
            )
        )

        val first = repo.deleteAccountAndData(null, deleteLocalData = true)
        assertTrue(first is AuthOperationResult.Failure)
        assertEquals(AuthErrorCode.REAUTH_REQUIRED, (first as AuthOperationResult.Failure).error.code)
        assertEquals(0, localWipeCount)
        assertNotNull(store.readTokens())

        val second = repo.deleteAccountAndData(null, deleteLocalData = true)
        assertTrue(second is AuthOperationResult.Success)
        assertEquals(1, localWipeCount)
        assertNull(store.readTokens())
        assertEquals(SessionState.SignedOut, repo.sessionState.value)
    }
}
