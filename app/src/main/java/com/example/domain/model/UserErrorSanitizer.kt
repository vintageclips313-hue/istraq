package com.example.domain.model

/**
 * Maps raw technical/network/HTTP failures to concise, user-friendly Arabic messages,
 * while preserving the complete diagnostic details separately for the "نسخ الخطأ" action.
 */
object UserErrorSanitizer {

    data class SanitizedError(
        val userMessage: String,
        val technicalDetails: String,
    )

    fun fromThrowable(
        t: Throwable,
        providerLabel: String = "",
        modelName: String = "",
        fallbackMessage: String = "تعذر إتمام الطلب، أعد المحاولة",
    ): SanitizedError {
        val rawChain = collectThrowableChain(t)
        val details = buildString {
            if (providerLabel.isNotBlank()) append("المزود: $providerLabel\n")
            if (modelName.isNotBlank()) append("النموذج: $modelName\n")
            append("النوع: ${t::class.java.simpleName}\n")
            append("التفاصيل: $rawChain")
        }.trim()
        return SanitizedError(
            userMessage = classifyRawMessage(rawChain, fallbackMessage),
            technicalDetails = details,
        )
    }

    fun fromHttpFailure(
        code: Int,
        responseBody: String,
        providerLabel: String = "",
        modelName: String = "",
    ): SanitizedError {
        val trimmedBody = responseBody.trim().take(600)
        val details = buildString {
            if (providerLabel.isNotBlank()) append("المزود: $providerLabel\n")
            if (modelName.isNotBlank()) append("النموذج: $modelName\n")
            append("رمز HTTP: $code\n")
            if (trimmedBody.isNotEmpty()) append("الرد: $trimmedBody")
        }.trim()

        val userMessage = when (code) {
            401, 403 -> "تحقق من مفتاح الذكاء الاصطناعي"
            429, 503, 504 -> "الخدمة مشغولة الآن، أعد المحاولة"
            408 -> "انتهت مهلة الاتصال، أعد المحاولة"
            400, 404, 422 -> "تعذر قبول الطلب من الخادم، تحقق من اسم النموذج"
            in 500..599 -> "الخدمة مشغولة الآن، أعد المحاولة"
            else -> classifyRawMessage(trimmedBody, "تعذر إتمام الطلب، أعد المحاولة")
        }
        return SanitizedError(userMessage = userMessage, technicalDetails = details)
    }

    fun classifyRawMessage(rawMessage: String, fallback: String = "تعذر إتمام الطلب، أعد المحاولة"): String {
        val lower = rawMessage.lowercase()
        return when {
            NO_INTERNET_HINTS.any { it in lower } -> "فُقد الاتصال بالإنترنت"
            TIMEOUT_HINTS.any { it in lower } -> "انتهت مهلة الاتصال، أعد المحاولة"
            AUTH_HINTS.any { it in lower } -> "تحقق من مفتاح الذكاء الاصطناعي"
            BUSY_HINTS.any { it in lower } -> "الخدمة مشغولة الآن، أعد المحاولة"
            isCleanArabicUserMessage(rawMessage) -> rawMessage.trim()
            else -> fallback
        }
    }

    private fun collectThrowableChain(t: Throwable): String {
        val parts = mutableListOf<String>()
        var current: Throwable? = t
        var depth = 0
        while (current != null && depth < 5) {
            val name = current::class.java.simpleName
            val msg = current.localizedMessage?.trim().orEmpty()
            parts.add(if (msg.isNotEmpty()) "$name: $msg" else name)
            current = current.cause
            depth++
        }
        return parts.joinToString(" <- ")
    }

    private fun isCleanArabicUserMessage(msg: String): Boolean {
        val clean = msg.trim()
        if (clean.isEmpty() || clean.length > 110) return false
        val hasArabic = clean.any { it in '\u0600'..'\u06FF' }
        val looksTechnical = "exception" in clean.lowercase() ||
            "http " in clean.lowercase() ||
            "java." in clean.lowercase() ||
            "okhttp" in clean.lowercase()
        return hasArabic && !looksTechnical
    }

    private val NO_INTERNET_HINTS = listOf(
        "unknownhostexception",
        "unable to resolve host",
        "no address associated",
        "network is unreachable",
        "enetunreach",
        "econnrefused",
        "failed to connect",
        "connectexception",
        "software caused connection abort",
        "connection reset",
        "networkerror",
        "offline",
        "فُقد الاتصال",
    )

    private val TIMEOUT_HINTS = listOf(
        "timeout",
        "timed out",
        "sockettimeout",
        "deadline exceeded",
        "deadlineexceeded",
        "المهلة",
    )

    private val AUTH_HINTS = listOf(
        "api key",
        "api_key",
        "apikey",
        "invalid_api_key",
        "permission denied",
        "permission_denied",
        "unauthorized",
        "unauthenticated",
        "forbidden",
        "app check",
        "appcheck",
        "401",
        "403",
        "مفتاح",
    )

    private val BUSY_HINTS = listOf(
        "429",
        "503",
        "504",
        "502",
        "500",
        "rate limit",
        "ratelimit",
        "too many requests",
        "quota",
        "resource exhausted",
        "resource_exhausted",
        "unavailable",
        "overloaded",
        "high demand",
        "service unavailable",
        "مشغولة",
    )
}
