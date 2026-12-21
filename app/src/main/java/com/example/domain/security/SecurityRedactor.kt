package com.example.domain.security

/**
 * Redacts API keys, bearer tokens, URL query secrets, JWTs, and email addresses
 * before any diagnostic line, error chain, crash trace, or Logcat entry is persisted or displayed.
 */
object SecurityRedactor {
    private val headerKeyRegex = Regex(
        pattern = "(?i)(x-api-key|x-goog-api-key|authorization|proxy-authorization)(\\s*[:=]\\s*)(?:Bearer\\s+)?([^\\s,;\"'&]+)"
    )
    private val bearerRegex = Regex(
        pattern = "(?i)\\bBearer\\s+[A-Za-z0-9._~+/=-]{12,}"
    )
    private val queryKeyRegex = Regex(
        pattern = "(?i)([?&](?:key|api_key|apikey|token|access_token|refresh_token|id_token)=)([^&\\s\"']+)"
    )
    private val googleApiKeyRegex = Regex(
        pattern = "\\bAIza[0-9A-Za-z_-]{20,}"
    )
    private val prefixedTokenRegex = Regex(
        pattern = "\\b(?:sk-ant-|sk-proj-|sk-or-v1-|sk-or-|sk-|gsk_|ghp_|gho_|xox[baprs]-)[A-Za-z0-9._-]{12,}"
    )
    private val jwtRegex = Regex(
        pattern = "\\beyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}"
    )
    private val emailRegex = Regex(
        pattern = "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"
    )

    fun redact(input: String?): String {
        if (input.isNullOrEmpty()) return ""
        var result = input
        result = headerKeyRegex.replace(result) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}[REDACTED]"
        }
        result = bearerRegex.replace(result, "Bearer [REDACTED]")
        result = queryKeyRegex.replace(result) { match ->
            "${match.groupValues[1]}[REDACTED]"
        }
        result = googleApiKeyRegex.replace(result, "AIza[REDACTED]")
        result = prefixedTokenRegex.replace(result, "[REDACTED_KEY]")
        result = jwtRegex.replace(result, "[REDACTED_JWT]")
        result = emailRegex.replace(result) { match ->
            maskEmail(match.value)
        }
        return result
    }

    fun truncateAndRedact(input: String?, maxChars: Int = 512): String {
        if (input.isNullOrEmpty()) return ""
        val redacted = redact(input)
        return if (redacted.length > maxChars) {
            redacted.take(maxChars) + "…"
        } else {
            redacted
        }
    }

    fun maskEmail(email: String): String {
        val trimmed = email.trim()
        val at = trimmed.indexOf('@')
        if (at <= 0 || at >= trimmed.lastIndex) return "[REDACTED_EMAIL]"
        val local = trimmed.substring(0, at)
        val domain = trimmed.substring(at + 1)
        val prefix = if (local.length <= 1) "*" else "${local.first()}***"
        return "$prefix@$domain"
    }
}
