package com.example.domain.repository

import com.example.domain.model.ActiveSessionInfo
import com.example.domain.model.AuthBackendMode
import com.example.domain.model.AuthOperationResult
import com.example.domain.model.MfaEnrollmentChallenge
import com.example.domain.model.SessionState
import com.example.domain.model.TwoFactorMethod
import kotlinx.coroutines.flow.StateFlow

/**
 * Contract for optional user accounts and session lifecycle.
 * All local assistant features (overlay, OCR, STT, AI keys, lexicon, memory) must remain usable
 * while [sessionState] is [SessionState.SignedOut] or [backendMode] is [AuthBackendMode.UNCONFIGURED].
 */
interface AccountRepository {
    val backendMode: AuthBackendMode
    val sessionState: StateFlow<SessionState>

    suspend fun createAccount(
        email: String,
        password: String,
        displayName: String,
    ): AuthOperationResult<SessionState>

    suspend fun signIn(
        email: String,
        password: String,
    ): AuthOperationResult<SessionState>

    suspend fun signOut(): AuthOperationResult<Unit>

    suspend fun sendEmailVerification(): AuthOperationResult<Unit>

    suspend fun requestPasswordReset(email: String): AuthOperationResult<Unit>

    suspend fun refreshSession(): AuthOperationResult<SessionState>

    suspend fun listActiveSessions(): AuthOperationResult<List<ActiveSessionInfo>>

    suspend fun revokeSession(sessionId: String): AuthOperationResult<Unit>

    suspend fun revokeAllOtherSessions(): AuthOperationResult<Unit>

    suspend fun deleteAccountAndData(
        reAuthPassword: String?,
        deleteLocalData: Boolean,
    ): AuthOperationResult<Unit>

    suspend fun beginMfaEnrollment(method: TwoFactorMethod): AuthOperationResult<MfaEnrollmentChallenge>

    suspend fun verifyMfaChallenge(
        challengeId: String,
        code: String,
    ): AuthOperationResult<SessionState>
}
