package com.example.data.account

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
import com.example.domain.repository.AccountRepository
import com.example.domain.security.AuthAttemptLimiter
import com.example.domain.security.InputValidation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class BackendAuthOutcome {
    data class Authenticated(
        val user: AccountUser,
        val tokens: SessionTokens,
    ) : BackendAuthOutcome()

    data class NeedsVerification(val email: String) : BackendAuthOutcome()

    data class NeedsMfa(
        val challengeId: String,
        val method: TwoFactorMethod,
        val maskedDestination: String,
    ) : BackendAuthOutcome()
}

/**
 * Pluggable remote authentication backend contract.
 * Replace [UnconfiguredRemoteAuthBackend] once Firebase Google Sign-In or a dedicated HTTPS BFF
 * is provisioned for this project.
 */
interface RemoteAuthBackend {
    val mode: AuthBackendMode
    suspend fun createAccount(email: String, password: String, displayName: String): AuthOperationResult<BackendAuthOutcome>
    suspend fun signIn(email: String, password: String): AuthOperationResult<BackendAuthOutcome>
    suspend fun signOut(tokens: SessionTokens): AuthOperationResult<Unit>
    suspend fun sendEmailVerification(tokens: SessionTokens): AuthOperationResult<Unit>
    suspend fun requestPasswordReset(email: String): AuthOperationResult<Unit>
    suspend fun refreshSession(refreshToken: String): AuthOperationResult<BackendAuthOutcome>
    suspend fun listActiveSessions(tokens: SessionTokens): AuthOperationResult<List<ActiveSessionInfo>>
    suspend fun revokeSession(tokens: SessionTokens, sessionId: String): AuthOperationResult<Unit>
    suspend fun revokeAllOtherSessions(tokens: SessionTokens): AuthOperationResult<Unit>
    suspend fun deleteAccount(tokens: SessionTokens, reAuthPassword: String?): AuthOperationResult<Unit>
    suspend fun beginMfaEnrollment(tokens: SessionTokens, method: TwoFactorMethod): AuthOperationResult<MfaEnrollmentChallenge>
    suspend fun verifyMfaChallenge(challengeId: String, code: String): AuthOperationResult<BackendAuthOutcome>
}

/**
 * Fail-closed backend used until remote authentication infrastructure is connected.
 * Never fabricates accounts, fake tokens, or simulated sign-in success.
 */
class UnconfiguredRemoteAuthBackend : RemoteAuthBackend {
    override val mode: AuthBackendMode = AuthBackendMode.UNCONFIGURED

    private fun notConfiguredError() = AuthOperationResult.Failure(
        AuthError(
            code = AuthErrorCode.BACKEND_NOT_CONFIGURED,
            arabicMessage = "خادم الحسابات غير مُعدّ بعد. جميع الميزات المحلية تعمل دون تسجيل دخول.",
        )
    )

    override suspend fun createAccount(email: String, password: String, displayName: String) = notConfiguredError()
    override suspend fun signIn(email: String, password: String) = notConfiguredError()
    override suspend fun signOut(tokens: SessionTokens) = AuthOperationResult.Success(Unit)
    override suspend fun sendEmailVerification(tokens: SessionTokens) = notConfiguredError()
    override suspend fun requestPasswordReset(email: String) = notConfiguredError()
    override suspend fun refreshSession(refreshToken: String) = notConfiguredError()
    override suspend fun listActiveSessions(tokens: SessionTokens) = notConfiguredError()
    override suspend fun revokeSession(tokens: SessionTokens, sessionId: String) = notConfiguredError()
    override suspend fun revokeAllOtherSessions(tokens: SessionTokens) = notConfiguredError()
    override suspend fun deleteAccount(tokens: SessionTokens, reAuthPassword: String?) = notConfiguredError()
    override suspend fun beginMfaEnrollment(tokens: SessionTokens, method: TwoFactorMethod) = notConfiguredError()
    override suspend fun verifyMfaChallenge(challengeId: String, code: String) = notConfiguredError()
}

/**
 * Local-first AccountRepository coordinator:
 * - Validates input strictly before hitting the network.
 * - Applies client-side brute-force lockout via [AuthAttemptLimiter].
 * - Persists tokens exclusively via encrypted [SessionTokenStore].
 * - Never blocks local app capabilities when signed out or unconfigured.
 * - Guarantees thorough local data wipe when requested on account deletion.
 */
class AccountRepositoryImpl(
    private val backend: RemoteAuthBackend,
    private val tokenStore: SessionTokenStore,
    private val attemptLimiter: AuthAttemptLimiter = AuthAttemptLimiter(),
    private val onLocalDataWipe: suspend () -> Boolean = { true },
    private val isCloudSessionPresent: () -> Boolean = { false },
    private val nowEpochMs: () -> Long = { System.currentTimeMillis() },
) : AccountRepository {

    override val backendMode: AuthBackendMode get() = backend.mode

    private val _sessionState = MutableStateFlow<SessionState>(SessionState.SignedOut)
    override val sessionState: StateFlow<SessionState> = _sessionState.asStateFlow()

    init {
        val stored = tokenStore.readTokens()
        if (stored != null && stored.isExpired(nowEpochMs())) {
            _sessionState.value = SessionState.Expired("انتهت صلاحية الجلسة، يرجى إعادة تسجيل الدخول.")
        }
    }

    fun restoreActiveSession(authenticated: BackendAuthOutcome.Authenticated) {
        if (tokenStore.saveTokens(authenticated.tokens)) {
            _sessionState.value = SessionState.Active(
                user = authenticated.user,
                sessionId = authenticated.tokens.sessionId,
                expiresAtEpochMs = authenticated.tokens.expiresAtEpochMs,
            )
        }
    }

    fun applyExternalOutcome(
        result: AuthOperationResult<BackendAuthOutcome>,
    ): AuthOperationResult<SessionState> {
        return applyOutcome(
            normalizedEmail = "",
            result = result,
            countFailures = false,
        )
    }

    override suspend fun createAccount(
        email: String,
        password: String,
        displayName: String,
    ): AuthOperationResult<SessionState> {
        val normalizedEmail = InputValidation.normalizeEmail(email)
        if (!InputValidation.isValidEmail(normalizedEmail)) {
            return invalidEmail()
        }
        val passwordError = InputValidation.validatePassword(password)
        if (passwordError != null) {
            return AuthOperationResult.Failure(AuthError(AuthErrorCode.WEAK_PASSWORD, passwordError))
        }
        val safeName = displayName.trim().take(InputValidation.MAX_DISPLAY_NAME_CHARS)
        return applyOutcome(
            normalizedEmail = normalizedEmail,
            result = backend.createAccount(normalizedEmail, password, safeName),
            countFailures = false,
        )
    }

    override suspend fun signIn(
        email: String,
        password: String,
    ): AuthOperationResult<SessionState> {
        val normalizedEmail = InputValidation.normalizeEmail(email)
        if (!InputValidation.isValidEmail(normalizedEmail)) {
            return invalidEmail()
        }
        if (password.isBlank()) {
            return AuthOperationResult.Failure(
                AuthError(AuthErrorCode.INVALID_CREDENTIALS, "أدخل كلمة المرور للمتابعة.")
            )
        }
        val lock = attemptLimiter.check(normalizedEmail)
        if (lock.isLocked) {
            return AuthOperationResult.Failure(
                AuthError(
                    code = AuthErrorCode.RATE_LIMITED,
                    arabicMessage = "محاولات كثيرة فاشلة. أعد المحاولة بعد ${lock.retryAfterSeconds} ثانية.",
                    retryAfterSeconds = lock.retryAfterSeconds,
                )
            )
        }
        return applyOutcome(
            normalizedEmail = normalizedEmail,
            result = backend.signIn(normalizedEmail, password),
            countFailures = true,
        )
    }

    override suspend fun signOut(): AuthOperationResult<Unit> {
        val current = tokenStore.readTokens()
        if (current != null) {
            backend.signOut(current)
        }
        tokenStore.clear()
        _sessionState.value = SessionState.SignedOut
        return AuthOperationResult.Success(Unit)
    }

    override suspend fun sendEmailVerification(): AuthOperationResult<Unit> {
        val tokens = requireValidTokens() ?: return unauthorized()
        return handleSessionError(backend.sendEmailVerification(tokens))
    }

    override suspend fun requestPasswordReset(email: String): AuthOperationResult<Unit> {
        val normalizedEmail = InputValidation.normalizeEmail(email)
        if (!InputValidation.isValidEmail(normalizedEmail)) {
            return invalidEmail()
        }
        return backend.requestPasswordReset(normalizedEmail)
    }

    override suspend fun refreshSession(): AuthOperationResult<SessionState> {
        val existing = tokenStore.readTokens()
            ?: return AuthOperationResult.Failure(
                AuthError(AuthErrorCode.SESSION_EXPIRED, "لا توجد جلسة نشطة لتحديثها.")
            )
        if (existing.refreshToken.isBlank()) {
            tokenStore.clear()
            val expired = SessionState.Expired("انتهت صلاحية الجلسة، يرجى إعادة تسجيل الدخول.")
            _sessionState.value = expired
            return AuthOperationResult.Failure(
                AuthError(AuthErrorCode.SESSION_EXPIRED, expired.message)
            )
        }
        return applyOutcome(
            normalizedEmail = "",
            result = backend.refreshSession(existing.refreshToken),
            countFailures = false,
        )
    }

    override suspend fun listActiveSessions(): AuthOperationResult<List<ActiveSessionInfo>> {
        val tokens = requireValidTokens() ?: return unauthorized()
        return handleSessionError(backend.listActiveSessions(tokens))
    }

    override suspend fun revokeSession(sessionId: String): AuthOperationResult<Unit> {
        val tokens = requireValidTokens() ?: return unauthorized()
        val cleanId = sessionId.trim()
        if (cleanId.isEmpty()) {
            return AuthOperationResult.Failure(
                AuthError(AuthErrorCode.UNAUTHORIZED, "معرّف الجلسة غير صالح.")
            )
        }
        val result = handleSessionError(backend.revokeSession(tokens, cleanId))
        if (result is AuthOperationResult.Success && cleanId == tokens.sessionId) {
            tokenStore.clear()
            _sessionState.value = SessionState.Revoked("تم إنهاء الجلسة الحالية.")
        }
        return result
    }

    override suspend fun revokeAllOtherSessions(): AuthOperationResult<Unit> {
        val tokens = requireValidTokens() ?: return unauthorized()
        return handleSessionError(backend.revokeAllOtherSessions(tokens))
    }

    override suspend fun deleteAccountAndData(
        reAuthPassword: String?,
        deleteLocalData: Boolean,
    ): AuthOperationResult<Unit> {
        val tokens = tokenStore.readTokens()
        val hasCloudSession = runCatching { isCloudSessionPresent() }.getOrDefault(false)
        if (tokens != null || hasCloudSession) {
            val effectiveTokens = tokens ?: SessionTokens(
                accessToken = "",
                refreshToken = "",
                expiresAtEpochMs = 0L,
                sessionId = "recovered",
            )
            val remote = backend.deleteAccount(effectiveTokens, reAuthPassword)
            if (remote is AuthOperationResult.Failure &&
                remote.error.code != AuthErrorCode.BACKEND_NOT_CONFIGURED
            ) {
                return handleSessionError(remote)
            }
            if (remote is AuthOperationResult.Failure && !deleteLocalData) {
                return remote
            }
        } else if (!deleteLocalData) {
            return AuthOperationResult.Failure(
                AuthError(
                    code = if (backendMode == AuthBackendMode.UNCONFIGURED) {
                        AuthErrorCode.BACKEND_NOT_CONFIGURED
                    } else {
                        AuthErrorCode.UNAUTHORIZED
                    },
                    arabicMessage = if (backendMode == AuthBackendMode.UNCONFIGURED) {
                        "لا يوجد حساب خادم متصل حالياً. يمكنك حذف البيانات المحلية فقط."
                    } else {
                        "يرجى تسجيل الدخول أولاً لحذف الحساب."
                    },
                )
            )
        }

        tokenStore.clear()
        attemptLimiter.clear()
        _sessionState.value = SessionState.SignedOut

        if (deleteLocalData) {
            val wiped = onLocalDataWipe()
            if (!wiped) {
                return AuthOperationResult.Failure(
                    AuthError(
                        code = AuthErrorCode.LOCAL_WIPE_FAILED,
                        arabicMessage = "تعذّر حذف جزء من البيانات المحلية. أعد المحاولة.",
                    )
                )
            }
        }
        return AuthOperationResult.Success(Unit)
    }

    override suspend fun beginMfaEnrollment(
        method: TwoFactorMethod,
    ): AuthOperationResult<MfaEnrollmentChallenge> {
        val tokens = requireValidTokens() ?: return unauthorized()
        return handleSessionError(backend.beginMfaEnrollment(tokens, method))
    }

    override suspend fun verifyMfaChallenge(
        challengeId: String,
        code: String,
    ): AuthOperationResult<SessionState> {
        val cleanCode = code.trim()
        if (challengeId.isBlank() || cleanCode.length !in 6..12) {
            return AuthOperationResult.Failure(
                AuthError(AuthErrorCode.INVALID_MFA_CODE, "رمز التحقق غير صالح.")
            )
        }
        return applyOutcome(
            normalizedEmail = "",
            result = backend.verifyMfaChallenge(challengeId.trim(), cleanCode),
            countFailures = false,
        )
    }

    private fun applyOutcome(
        normalizedEmail: String,
        result: AuthOperationResult<BackendAuthOutcome>,
        countFailures: Boolean,
    ): AuthOperationResult<SessionState> {
        return when (result) {
            is AuthOperationResult.Failure -> {
                if (countFailures && normalizedEmail.isNotEmpty() &&
                    result.error.code == AuthErrorCode.INVALID_CREDENTIALS
                ) {
                    attemptLimiter.recordFailure(normalizedEmail)
                }
                if (result.error.code == AuthErrorCode.SESSION_REVOKED) {
                    tokenStore.clear()
                    _sessionState.value = SessionState.Revoked(result.error.arabicMessage)
                } else if (result.error.code == AuthErrorCode.SESSION_EXPIRED) {
                    tokenStore.clear()
                    _sessionState.value = SessionState.Expired(result.error.arabicMessage)
                }
                result
            }
            is AuthOperationResult.Success -> {
                val state = when (val outcome = result.data) {
                    is BackendAuthOutcome.Authenticated -> {
                        if (normalizedEmail.isNotEmpty()) {
                            attemptLimiter.recordSuccess(normalizedEmail)
                        }
                        if (!tokenStore.saveTokens(outcome.tokens)) {
                            return AuthOperationResult.Failure(
                                AuthError(
                                    code = AuthErrorCode.SERVER_ERROR,
                                    arabicMessage = "تعذّر حفظ الجلسة بشكل مشفّر على الجهاز.",
                                )
                            )
                        }
                        SessionState.Active(
                            user = outcome.user,
                            sessionId = outcome.tokens.sessionId,
                            expiresAtEpochMs = outcome.tokens.expiresAtEpochMs,
                        )
                    }
                    is BackendAuthOutcome.NeedsVerification -> {
                        SessionState.VerificationPending(outcome.email)
                    }
                    is BackendAuthOutcome.NeedsMfa -> {
                        SessionState.MfaRequired(
                            challengeId = outcome.challengeId,
                            method = outcome.method,
                            maskedDestination = outcome.maskedDestination,
                        )
                    }
                }
                _sessionState.value = state
                AuthOperationResult.Success(state)
            }
        }
    }

    private fun requireValidTokens(): SessionTokens? {
        val tokens = tokenStore.readTokens() ?: return null
        if (tokens.isExpired(nowEpochMs())) {
            _sessionState.value = SessionState.Expired("انتهت صلاحية الجلسة، يرجى إعادة تسجيل الدخول.")
            return null
        }
        return tokens
    }

    private fun <T> handleSessionError(result: AuthOperationResult<T>): AuthOperationResult<T> {
        if (result is AuthOperationResult.Failure) {
            when (result.error.code) {
                AuthErrorCode.SESSION_REVOKED -> {
                    tokenStore.clear()
                    _sessionState.value = SessionState.Revoked(result.error.arabicMessage)
                }
                AuthErrorCode.SESSION_EXPIRED -> {
                    tokenStore.clear()
                    _sessionState.value = SessionState.Expired(result.error.arabicMessage)
                }
                else -> Unit
            }
        }
        return result
    }

    private fun invalidEmail() = AuthOperationResult.Failure(
        AuthError(AuthErrorCode.INVALID_EMAIL, "صيغة البريد الإلكتروني غير صالحة.")
    )

    private fun unauthorized() = AuthOperationResult.Failure(
        AuthError(AuthErrorCode.UNAUTHORIZED, "الجلسة غير نشطة أو انتهت صلاحيتها.")
    )
}
