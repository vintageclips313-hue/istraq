package com.example.domain.model

enum class AuthBackendMode(val arabicLabel: String) {
    /** No remote authentication backend is provisioned yet; local features remain fully available. */
    UNCONFIGURED("غير متصل بخادم حسابات"),
    /** Firebase Auth (Google Sign-In via Credential Manager) + Firestore user isolation. */
    FIREBASE_GOOGLE("Firebase / Google"),
    /** Custom HTTPS Backend-for-Frontend supporting email/password + TOTP 2FA. */
    CUSTOM_HTTPS_BFF("خادم حسابات HTTPS"),
}

enum class TwoFactorMethod(val arabicLabel: String) {
    NONE("غير مفعّل"),
    TOTP("تطبيق مصادقة (TOTP)"),
    PASSKEY("مفتاح مرور (Passkey)"),
    BACKUP_CODE("رمز استرداد"),
}

enum class AuthErrorCode {
    BACKEND_NOT_CONFIGURED,
    INVALID_EMAIL,
    WEAK_PASSWORD,
    INVALID_CREDENTIALS,
    EMAIL_NOT_VERIFIED,
    ACCOUNT_EXISTS,
    RATE_LIMITED,
    SESSION_EXPIRED,
    SESSION_REVOKED,
    UNAUTHORIZED,
    MFA_REQUIRED,
    INVALID_MFA_CODE,
    NETWORK_OFFLINE,
    SERVER_ERROR,
    REAUTH_REQUIRED,
    CLOUD_DELETE_FAILED,
    LOCAL_WIPE_FAILED,
}

data class AuthError(
    val code: AuthErrorCode,
    val arabicMessage: String,
    val retryAfterSeconds: Long = 0L,
)

data class AccountUser(
    val userId: String,
    val email: String,
    val displayName: String,
    val emailVerified: Boolean,
    val twoFactorMethod: TwoFactorMethod = TwoFactorMethod.NONE,
    val createdAtEpochMs: Long = 0L,
)

data class SessionTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochMs: Long,
    val sessionId: String,
) {
    fun isExpired(nowEpochMs: Long): Boolean = expiresAtEpochMs <= nowEpochMs
}

data class ActiveSessionInfo(
    val sessionId: String,
    val deviceLabel: String,
    val createdAtEpochMs: Long,
    val lastActiveAtEpochMs: Long,
    val isCurrent: Boolean,
)

sealed class SessionState {
    data object SignedOut : SessionState()
    data class VerificationPending(val email: String) : SessionState()
    data class MfaRequired(
        val challengeId: String,
        val method: TwoFactorMethod,
        val maskedDestination: String,
    ) : SessionState()
    data class Active(
        val user: AccountUser,
        val sessionId: String,
        val expiresAtEpochMs: Long,
    ) : SessionState()
    data class Expired(val message: String) : SessionState()
    data class Revoked(val message: String) : SessionState()
}

data class MfaEnrollmentChallenge(
    val enrollmentId: String,
    val method: TwoFactorMethod,
    val provisioningUri: String,
)

sealed class AuthOperationResult<out T> {
    data class Success<T>(val data: T) : AuthOperationResult<T>()
    data class Failure(val error: AuthError) : AuthOperationResult<Nothing>()
}
