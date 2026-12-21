package com.example.data.account

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.domain.model.AccountUser
import com.example.domain.model.ActiveSessionInfo
import com.example.domain.model.AuthBackendMode
import com.example.domain.model.AuthError
import com.example.domain.model.AuthErrorCode
import com.example.domain.model.AuthOperationResult
import com.example.domain.model.MfaEnrollmentChallenge
import com.example.domain.model.SessionTokens
import com.example.domain.model.TwoFactorMethod
import com.example.domain.security.SecurityRedactor
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Pure error-mapping helper so auth cancellation, missing Play Services, and offline/network
 * states can be unit-tested cleanly without leaking raw tokens, emails, or internal exceptions.
 */
object FirebaseAuthErrorMapper {
    enum class ErrorKind {
        CANCELLED,
        PLAY_SERVICES_UNAVAILABLE,
        NO_CREDENTIAL,
        OFFLINE,
        INVALID_CREDENTIAL,
        RATE_LIMITED,
        GENERIC,
    }

    fun classify(kind: ErrorKind): AuthError {
        return when (kind) {
            ErrorKind.CANCELLED -> AuthError(
                code = AuthErrorCode.UNAUTHORIZED,
                arabicMessage = "تم إلغاء تسجيل الدخول.",
            )
            ErrorKind.PLAY_SERVICES_UNAVAILABLE -> AuthError(
                code = AuthErrorCode.BACKEND_NOT_CONFIGURED,
                arabicMessage = "خدمات Google Play أو مدير بيانات الاعتماد غير متوفرة على هذا الجهاز. جميع الميزات المحلية تعمل بالكامل.",
            )
            ErrorKind.NO_CREDENTIAL -> AuthError(
                code = AuthErrorCode.UNAUTHORIZED,
                arabicMessage = "لا يوجد حساب Google متاح حالياً على هذا الجهاز.",
            )
            ErrorKind.OFFLINE -> AuthError(
                code = AuthErrorCode.NETWORK_OFFLINE,
                arabicMessage = "لا يوجد اتصال بالإنترنت. يمكنك متابعة استخدام جميع الميزات المحلية.",
            )
            ErrorKind.INVALID_CREDENTIAL -> AuthError(
                code = AuthErrorCode.INVALID_CREDENTIALS,
                arabicMessage = "تعذّر التحقق من بيانات تسجيل الدخول. أعد المحاولة.",
            )
            ErrorKind.RATE_LIMITED -> AuthError(
                code = AuthErrorCode.RATE_LIMITED,
                arabicMessage = "محاولات متكررة كثيرة. أعد المحاولة بعد قليل.",
            )
            ErrorKind.GENERIC -> AuthError(
                code = AuthErrorCode.SERVER_ERROR,
                arabicMessage = "تعذّر إتمام تسجيل الدخول حالياً. جميع الميزات المحلية تعمل دون حساب.",
            )
        }
    }

    fun mapThrowable(error: Throwable): AuthError {
        val kind = when (error) {
            is GetCredentialCancellationException -> ErrorKind.CANCELLED
            is GetCredentialUnsupportedException -> ErrorKind.PLAY_SERVICES_UNAVAILABLE
            is NoCredentialException -> ErrorKind.NO_CREDENTIAL
            is GoogleIdTokenParsingException -> ErrorKind.INVALID_CREDENTIAL
            is FirebaseNetworkException -> ErrorKind.OFFLINE
            is FirebaseAuthException -> when (error.errorCode) {
                "ERROR_NETWORK_REQUEST_FAILED" -> ErrorKind.OFFLINE
                "ERROR_TOO_MANY_REQUESTS" -> ErrorKind.RATE_LIMITED
                "ERROR_INVALID_CREDENTIAL",
                "ERROR_WRONG_PASSWORD",
                "ERROR_USER_DISABLED",
                -> ErrorKind.INVALID_CREDENTIAL
                else -> ErrorKind.GENERIC
            }
            is GetCredentialException -> {
                val msg = error.message.orEmpty().lowercase()
                when {
                    "network" in msg || "offline" in msg || "connect" in msg -> ErrorKind.OFFLINE
                    "provider" in msg || "play services" in msg || "unavailable" in msg -> ErrorKind.PLAY_SERVICES_UNAVAILABLE
                    "cancel" in msg -> ErrorKind.CANCELLED
                    else -> ErrorKind.GENERIC
                }
            }
            else -> {
                val msg = error.message.orEmpty().lowercase()
                if ("network" in msg || "timeout" in msg || "unreachable" in msg) {
                    ErrorKind.OFFLINE
                } else {
                    ErrorKind.GENERIC
                }
            }
        }
        return classify(kind)
    }
}

/**
 * Optional Firebase Auth backend using Jetpack Credential Manager (Google Sign-In).
 * - Never calls anonymous auth or email/password auth.
 * - Never logs API keys, ID tokens, or raw email addresses.
 * - Keeps all local app features usable when signed out or unavailable.
 */
class FirebaseCredentialAuthBackend(
    private val appContext: Context,
    private val authProvider: () -> FirebaseAuth = { Firebase.auth },
    private val onCloudWipe: suspend (userId: String) -> Result<Unit> = {
        Result.failure(IllegalStateException("Cloud wipe handler not configured"))
    },
) : RemoteAuthBackend {

    override val mode: AuthBackendMode = AuthBackendMode.FIREBASE_GOOGLE

    private val credentialManager: CredentialManager by lazy {
        CredentialManager.create(appContext)
    }

    /**
     * Interactive Google Sign-In flow via Jetpack Credential Manager.
     * Requires an Activity context unwrapped safely from [ContextWrapper].
     */
    suspend fun signInWithGoogle(activityContext: Context): AuthOperationResult<BackendAuthOutcome> {
        val activity = activityContext.findActivity()
            ?: return AuthOperationResult.Failure(
                FirebaseAuthErrorMapper.classify(FirebaseAuthErrorMapper.ErrorKind.GENERIC)
            )
        val serverClientId = resolveWebClientId(appContext)
            ?: return AuthOperationResult.Failure(
                FirebaseAuthErrorMapper.classify(FirebaseAuthErrorMapper.ErrorKind.PLAY_SERVICES_UNAVAILABLE)
            )

        val googleOption = GetSignInWithGoogleOption.Builder(serverClientId)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleOption)
            .build()

        return try {
            val response = credentialManager.getCredential(
                request = request,
                context = activity,
            )
            val credential = response.credential
            if (credential !is CustomCredential ||
                credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                Log.w(TAG, SecurityRedactor.redact("Unexpected credential type received"))
                return AuthOperationResult.Failure(
                    FirebaseAuthErrorMapper.classify(FirebaseAuthErrorMapper.ErrorKind.INVALID_CREDENTIAL)
                )
            }
            val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
            val firebaseCredential = GoogleAuthProvider.getCredential(googleIdToken, null)
            val authResult = authProvider().signInWithCredential(firebaseCredential).await()
            val user = authResult.user
                ?: return AuthOperationResult.Failure(
                    FirebaseAuthErrorMapper.classify(FirebaseAuthErrorMapper.ErrorKind.GENERIC)
                )
            AuthOperationResult.Success(buildOutcome(user))
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.i(TAG, "Google sign-in cancelled by user")
            AuthOperationResult.Failure(
                FirebaseAuthErrorMapper.classify(FirebaseAuthErrorMapper.ErrorKind.CANCELLED)
            )
        } catch (t: Throwable) {
            Log.w(TAG, SecurityRedactor.redact("Google sign-in failed (${t.javaClass.simpleName})"))
            AuthOperationResult.Failure(FirebaseAuthErrorMapper.mapThrowable(t))
        }
    }

    /**
     * Reads current Firebase session if already signed in (never creates or fabricates a session).
     */
    fun currentAuthenticatedOutcome(): BackendAuthOutcome.Authenticated? {
        val user = runCatching { authProvider().currentUser }.getOrNull() ?: return null
        return buildOutcome(user)
    }

    /**
     * Full sign-out: clears Credential Manager state and Firebase Auth session inside [NonCancellable].
     */
    override suspend fun signOut(tokens: SessionTokens): AuthOperationResult<Unit> {
        return withContext(NonCancellable) {
            runCatching {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            }.onFailure { t ->
                Log.w(TAG, SecurityRedactor.redact("Credential clear skipped (${t.javaClass.simpleName})"))
            }
            runCatching {
                authProvider().signOut()
            }.onFailure { t ->
                Log.w(TAG, SecurityRedactor.redact("Firebase signOut failed (${t.javaClass.simpleName})"))
            }
            AuthOperationResult.Success(Unit)
        }
    }

    override suspend fun refreshSession(refreshToken: String): AuthOperationResult<BackendAuthOutcome> {
        val user = runCatching { authProvider().currentUser }.getOrNull()
            ?: return AuthOperationResult.Failure(
                AuthError(AuthErrorCode.SESSION_EXPIRED, "انتهت صلاحية الجلسة، يرجى إعادة تسجيل الدخول.")
            )
        return try {
            user.reload().await()
            val refreshed = authProvider().currentUser
                ?: return AuthOperationResult.Failure(
                    AuthError(AuthErrorCode.SESSION_EXPIRED, "انتهت صلاحية الجلسة، يرجى إعادة تسجيل الدخول.")
                )
            AuthOperationResult.Success(buildOutcome(refreshed))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, SecurityRedactor.redact("Session reload failed (${t.javaClass.simpleName})"))
            AuthOperationResult.Failure(FirebaseAuthErrorMapper.mapThrowable(t))
        }
    }

    /**
     * Re-authenticates the currently signed-in Google user via Jetpack Credential Manager
     * so sensitive operations like account deletion can proceed safely.
     */
    suspend fun reauthenticateWithGoogle(activityContext: Context): AuthOperationResult<Unit> {
        val currentUser = runCatching { authProvider().currentUser }.getOrNull()
            ?: return AuthOperationResult.Failure(
                AuthError(AuthErrorCode.UNAUTHORIZED, "لا توجد جلسة نشطة لإعادة المصادقة.")
            )
        val activity = activityContext.findActivity()
            ?: return AuthOperationResult.Failure(
                FirebaseAuthErrorMapper.classify(FirebaseAuthErrorMapper.ErrorKind.GENERIC)
            )
        val serverClientId = resolveWebClientId(appContext)
            ?: return AuthOperationResult.Failure(
                FirebaseAuthErrorMapper.classify(FirebaseAuthErrorMapper.ErrorKind.PLAY_SERVICES_UNAVAILABLE)
            )

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(serverClientId).build())
            .build()

        return try {
            val response = credentialManager.getCredential(request = request, context = activity)
            val credential = response.credential
            if (credential !is CustomCredential ||
                credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                return AuthOperationResult.Failure(
                    FirebaseAuthErrorMapper.classify(FirebaseAuthErrorMapper.ErrorKind.INVALID_CREDENTIAL)
                )
            }
            val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
            val firebaseCredential = GoogleAuthProvider.getCredential(googleIdToken, null)
            currentUser.reauthenticate(firebaseCredential).await()
            AuthOperationResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            AuthOperationResult.Failure(
                FirebaseAuthErrorMapper.classify(FirebaseAuthErrorMapper.ErrorKind.CANCELLED)
            )
        } catch (t: Throwable) {
            Log.w(TAG, SecurityRedactor.redact("Reauth failed (${t.javaClass.simpleName})"))
            AuthOperationResult.Failure(FirebaseAuthErrorMapper.mapThrowable(t))
        }
    }

    /**
     * Real fail-closed account deletion:
     * 1) Deletes ALL user cloud documents under /users/{uid}/... first.
     *    If cloud deletion fails, stops immediately without deleting Auth user or local data.
     * 2) Deletes the Firebase Auth user account.
     *    If recent re-auth is required, returns REAUTH_REQUIRED without wiping local data.
     * 3) Clears Credential Manager state and signs out inside NonCancellable only after both succeed.
     */
    override suspend fun deleteAccount(
        tokens: SessionTokens,
        reAuthPassword: String?,
    ): AuthOperationResult<Unit> {
        val currentUser = runCatching { authProvider().currentUser }.getOrNull()
            ?: return AuthOperationResult.Failure(
                AuthError(AuthErrorCode.UNAUTHORIZED, "يلزم تسجيل الدخول أولاً لحذف الحساب السحابي.")
            )
        val uid = currentUser.uid

        // Step 1: Delete all Firestore user documents first.
        val cloudWipeResult = try {
            onCloudWipe(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
        if (cloudWipeResult.isFailure) {
            val err = cloudWipeResult.exceptionOrNull()
            val offline = err is FirebaseNetworkException ||
                err?.cause is FirebaseNetworkException ||
                (err?.cause is com.google.firebase.firestore.FirebaseFirestoreException &&
                    (err.cause as com.google.firebase.firestore.FirebaseFirestoreException).code ==
                    com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAVAILABLE)
            Log.w(TAG, SecurityRedactor.redact("Cloud wipe failed before auth delete (${err?.javaClass?.simpleName})"))
            return AuthOperationResult.Failure(
                AuthError(
                    code = if (offline) AuthErrorCode.NETWORK_OFFLINE else AuthErrorCode.CLOUD_DELETE_FAILED,
                    arabicMessage = if (offline) {
                        "لا يوجد اتصال بالإنترنت. لم يُحذف الحساب ولم تُمسّ بياناتك المحلية."
                    } else {
                        "تعذّر حذف البيانات السحابية. لم يُحذف الحساب ولم تُمسّ بياناتك المحلية؛ أعد المحاولة."
                    },
                )
            )
        }

        // Step 2: Delete Firebase Auth user record.
        return try {
            currentUser.delete().await()
            withContext(NonCancellable) {
                runCatching { credentialManager.clearCredentialState(ClearCredentialStateRequest()) }
                runCatching { authProvider().signOut() }
            }
            AuthOperationResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (_: FirebaseAuthRecentLoginRequiredException) {
            Log.i(TAG, "Account deletion requires recent re-authentication")
            AuthOperationResult.Failure(
                AuthError(
                    code = AuthErrorCode.REAUTH_REQUIRED,
                    arabicMessage = "حُذفت البيانات السحابية، لكن حذف الحساب يتطلب إعادة تسجيل الدخول الحديثة. أعد المصادقة بـ Google لإكمال الحذف (بياناتك المحلية محفوظة).",
                )
            )
        } catch (t: Throwable) {
            Log.w(TAG, SecurityRedactor.redact("Firebase user.delete failed (${t.javaClass.simpleName})"))
            AuthOperationResult.Failure(
                AuthError(
                    code = if (t is FirebaseNetworkException) AuthErrorCode.NETWORK_OFFLINE else AuthErrorCode.SERVER_ERROR,
                    arabicMessage = "حُذفت البيانات السحابية، لكن تعذّر حذف حساب المصادقة حالياً. تم الإبقاء على بياناتك المحلية؛ أعد المحاولة لاحقاً.",
                )
            )
        }
    }

    private fun unsupportedForGoogleOnly() = AuthOperationResult.Failure(
        AuthError(
            code = AuthErrorCode.BACKEND_NOT_CONFIGURED,
            arabicMessage = "تسجيل الدخول يتم عبر حساب Google فقط في هذا الإعداد.",
        )
    )

    override suspend fun createAccount(email: String, password: String, displayName: String) =
        unsupportedForGoogleOnly()

    override suspend fun signIn(email: String, password: String) =
        unsupportedForGoogleOnly()

    override suspend fun sendEmailVerification(tokens: SessionTokens) = unsupportedForGoogleOnly()
    override suspend fun requestPasswordReset(email: String) = unsupportedForGoogleOnly()
    override suspend fun listActiveSessions(tokens: SessionTokens) = unsupportedForGoogleOnly()
    override suspend fun revokeSession(tokens: SessionTokens, sessionId: String) = unsupportedForGoogleOnly()
    override suspend fun revokeAllOtherSessions(tokens: SessionTokens) = unsupportedForGoogleOnly()
    override suspend fun beginMfaEnrollment(tokens: SessionTokens, method: TwoFactorMethod) = unsupportedForGoogleOnly()
    override suspend fun verifyMfaChallenge(challengeId: String, code: String) = unsupportedForGoogleOnly()

    private fun buildOutcome(user: FirebaseUser): BackendAuthOutcome.Authenticated {
        val maskedEmail = user.email?.let { SecurityRedactor.maskEmail(it) }.orEmpty()
        val displayName = user.displayName?.trim()?.take(40).orEmpty().ifEmpty { "حساب Google" }
        val nowMs = System.currentTimeMillis()
        val expiresAt = nowMs + SESSION_TTL_MS
        val accountUser = AccountUser(
            userId = user.uid,
            email = maskedEmail,
            displayName = displayName,
            emailVerified = user.isEmailVerified,
            twoFactorMethod = TwoFactorMethod.NONE,
            createdAtEpochMs = user.metadata?.creationTimestamp ?: 0L,
        )
        // Store only non-secret opaque session marker in local encrypted store; Firebase Auth SDK manages actual tokens.
        val tokens = SessionTokens(
            accessToken = "firebase_managed_${user.uid.take(8)}",
            refreshToken = "firebase_sdk",
            expiresAtEpochMs = expiresAt,
            sessionId = "fb_${user.uid.take(12)}",
        )
        return BackendAuthOutcome.Authenticated(user = accountUser, tokens = tokens)
    }

    companion object {
        private const val TAG = "FirebaseAuthBackend"
        private const val SESSION_TTL_MS = 24 * 60 * 60 * 1000L

        fun resolveWebClientId(context: Context): String? {
            return runCatching {
                val id = context.resources.getIdentifier(
                    "default_web_client_id",
                    "string",
                    context.packageName,
                )
                if (id == 0) return null
                context.getString(id).trim().takeIf { it.isNotEmpty() }
            }.getOrNull()
        }

        fun isAvailable(context: Context): Boolean {
            val hasClientId = resolveWebClientId(context) != null
            val hasFirebaseApp = runCatching {
                FirebaseApp.getApps(context.applicationContext).isNotEmpty()
            }.getOrDefault(false)
            return hasClientId && hasFirebaseApp
        }
    }
}

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
