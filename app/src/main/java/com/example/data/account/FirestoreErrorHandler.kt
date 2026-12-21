package com.example.data.account

import android.util.Log
import com.example.domain.security.SecurityRedactor
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

enum class FirestoreOperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

/**
 * Redacts all sensitive fields (tokens, API keys, emails) before writing any Firestore diagnostic
 * record to Logcat. Never logs raw email addresses or credentials.
 */
object FirestoreErrorHandler {
    private const val TAG = "FirestoreError"

    private fun jsonQuote(value: String?): String {
        if (value == null) return "null"
        val escaped = buildString(value.length + 2) {
            append('"')
            for (ch in value) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (ch.code < 0x20) append(' ') else append(ch)
                }
            }
            append('"')
        }
        return escaped
    }

    fun buildRedactedPayload(
        errorMessage: String?,
        operationType: FirestoreOperationType,
        path: String?,
        userId: String?,
        providerId: String?,
    ): String {
        val safePath = path?.let { SecurityRedactor.truncateAndRedact(it, maxChars = 160) }
        val safeError = SecurityRedactor.truncateAndRedact(errorMessage ?: "unknown", maxChars = 320)
        val safeProvider = providerId?.let { SecurityRedactor.redact(it) }
        val authenticated = !userId.isNullOrBlank()
        return "{\"error\":${jsonQuote(safeError)},\"operationType\":${jsonQuote(operationType.value)},\"path\":${jsonQuote(safePath)},\"authenticated\":$authenticated,\"provider\":${jsonQuote(safeProvider)}}"
    }

    fun handle(
        error: Throwable,
        operationType: FirestoreOperationType,
        path: String?,
    ): RuntimeException {
        val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        val providerId = currentUser?.providerData?.firstOrNull()?.providerId
        val payload = buildRedactedPayload(
            errorMessage = error.message ?: error.javaClass.simpleName,
            operationType = operationType,
            path = path,
            userId = currentUser?.uid,
            providerId = providerId,
        )
        Log.e(TAG, SecurityRedactor.redact(payload))
        return RuntimeException("تعذّر إتمام عملية المزامنة السحابية.", error)
    }
}
