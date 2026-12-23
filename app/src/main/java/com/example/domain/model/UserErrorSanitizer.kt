package com.example.domain.model

import com.example.domain.security.SecurityRedactor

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
        elapsedMs: Long = -1L,
    ): SanitizedError {
        val rawChain = SecurityRedactor.redact(collectThrowableChain(t))
        val details = buildString {
            if (providerLabel.isNotBlank()) append("المزود: $providerLabel\n")
            if (modelName.isNotBlank()) append("النموذج: $modelName\n")
            if (elapsedMs >= 0L) append("الزمن: ${ElapsedTimeFormatter.formatSeconds(elapsedMs, suffix = "s")} (${elapsedMs} ms)\n")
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
        elapsedMs: Long = -1L,
    ): SanitizedError {
        val trimmedBody = SecurityRedactor.truncateAndRedact(responseBody.trim(), maxChars = 600)
        val details = buildString {
            if (providerLabel.isNotBlank()) append("المزود: $providerLabel\n")
            if (modelName.isNotBlank()) append("النموذج: $modelName\n")
            append("رمز HTTP: $code\n")
            if (elapsedMs >= 0L) append("الزمن: ${ElapsedTimeFormatter.formatSeconds(elapsedMs, suffix = "s")} (${elapsedMs} ms)\n")
            if (trimmedBody.isNotEmpty()) append("الرد: $trimmedBody")
        }.trim()

        val userMessage = when (code) {
            401, 403 -> "مفتاح API غير صالح أو بلا صلاحية (HTTP $code)"
            402 -> "نفد الرصيد في المزوّد (HTTP 402)، اختر نموذجاً مجانياً (:free) أو اشحن الرصيد"
            429 -> "تم بلوغ حد الطلبات مؤقتاً (HTTP 429)، أعد المحاولة"
            503 -> "الخدمة تحت ضغط مؤقت (HTTP 503)، أعد المحاولة"
            502, 504 -> "تعذر رد الخادم/البوابة (HTTP $code)، أعد المحاولة"
            408 -> "انتهت مهلة الاتصال (HTTP 408)، أعد المحاولة"
            404 -> "النموذج غير متاح أو رابط الخدمة غير صحيح (HTTP 404)"
            400, 422 -> "تعذر قبول الطلب (HTTP $code)، تحقق من اسم النموذج"
            in 500..599 -> "خطأ في خادم المزوّد (HTTP $code)، أعد المحاولة"
            else -> classifyRawMessage(trimmedBody, "تعذر إتمام الطلب (HTTP $code)")
        }
        return SanitizedError(userMessage = userMessage, technicalDetails = details)
    }

    fun classifyRawMessage(rawMessage: String, fallback: String = "تعذر إتمام الطلب، أعد المحاولة"): String {
        val lower = rawMessage.lowercase()
        return when {
            NO_INTERNET_HINTS.any { it in lower } -> "فُقد الاتصال بالإنترنت"
            TIMEOUT_HINTS.any { it in lower } -> "انتهت مهلة الاتصال، أعد المحاولة"
            AUTH_STATUS_REGEX.containsMatchIn(lower) || AUTH_HINTS.any { it in lower } -> "تحقق من مفتاح الذكاء الاصطناعي"
            RATE_LIMIT_STATUS_REGEX.containsMatchIn(lower) || RATE_LIMIT_HINTS.any { it in lower } ->
                "تم بلوغ حد الطلبات مؤقتاً، أعد المحاولة"
            GATEWAY_STATUS_REGEX.containsMatchIn(lower) -> "تعذر رد الخادم/البوابة، أعد المحاولة"
            BUSY_STATUS_REGEX.containsMatchIn(lower) || BUSY_HINTS.any { it in lower } ->
                "الخدمة مشغولة الآن، أعد المحاولة"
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
            "java." in clean.lowercase() ||
            "okhttp" in clean.lowercase()
        return hasArabic && !looksTechnical
    }

    private val AUTH_STATUS_REGEX = Regex("(?:^|[^\\p{L}\\p{N}])(?:http|status|code|error|رمز|خطأ)[:\\s=/]*(?:401|403)(?![0-9])")
    private val RATE_LIMIT_STATUS_REGEX = Regex("(?:^|[^\\p{L}\\p{N}])(?:http|status|code|error|رمز|خطأ)[:\\s=/]*429(?![0-9])")
    private val GATEWAY_STATUS_REGEX = Regex("(?:^|[^\\p{L}\\p{N}])(?:http|status|code|error|رمز|خطأ)[:\\s=/]*(?:502|504)(?![0-9])")
    private val BUSY_STATUS_REGEX = Regex("(?:^|[^\\p{L}\\p{N}])(?:http|status|code|error|رمز|خطأ)[:\\s=/]*(?:500|503)(?![0-9])")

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
        "مفتاح",
    )

    private val RATE_LIMIT_HINTS = listOf(
        "rate limit",
        "ratelimit",
        "too many requests",
        "quota",
        "resource exhausted",
        "resource_exhausted",
        "حد الطلبات",
    )

    private val BUSY_HINTS = listOf(
        "unavailable",
        "overloaded",
        "high demand",
        "service unavailable",
        "مشغولة",
        "ضغط مؤقت",
    )
}
