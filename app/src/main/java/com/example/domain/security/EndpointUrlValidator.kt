package com.example.domain.security

import java.net.URI
import java.util.Locale

/**
 * Validates custom AI endpoint URLs to prevent cleartext HTTP leakage, credential embedding,
 * and SSRF against loopback, private, link-local, or cloud-metadata addresses.
 */
object EndpointUrlValidator {
    sealed class Result {
        data class Valid(val normalizedUrl: String) : Result()
        data class Invalid(val arabicReason: String) : Result()
    }

    private val ipv4Regex = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

    fun validateHttpsEndpoint(rawUrl: String): Result {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return Result.Invalid("عنوان الخادم المخصّص فارغ")
        }
        if (trimmed.length > MAX_URL_LENGTH) {
            return Result.Invalid("عنوان الخادم طويل جداً")
        }
        if (trimmed.any { it.isWhitespace() || it.code < 0x20 }) {
            return Result.Invalid("عنوان الخادم يحتوي على أحرف غير صالحة")
        }

        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return Result.Invalid("صيغة عنوان الخادم غير صالحة")
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "https") {
            return Result.Invalid("يجب أن يبدأ عنوان الخادم بـ https:// لحماية مفتاح API")
        }

        if (!uri.rawUserInfo.isNullOrEmpty()) {
            return Result.Invalid("لا يُسمح بتضمين بيانات الدخول داخل عنوان الخادم")
        }

        if (!uri.rawQuery.isNullOrEmpty() || !uri.rawFragment.isNullOrEmpty()) {
            return Result.Invalid("لا يُسمح بمعاملات استعلام داخل عنوان الخادم الأساسي")
        }

        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.')
        if (host.isNullOrEmpty()) {
            return Result.Invalid("اسم النطاق في عنوان الخادم غير صالح")
        }

        if (isDisallowedHost(host)) {
            return Result.Invalid("غير مسموح بالاتصال بعناوين محلية أو داخلية")
        }

        val port = uri.port
        if (port != -1 && port !in 1..65535) {
            return Result.Invalid("رقم المنفذ في عنوان الخادم غير صالح")
        }

        val normalized = trimmed.trimEnd('/')
        return Result.Valid(normalized)
    }

    internal fun isDisallowedHost(host: String): Boolean {
        val clean = host.removeSurrounding("[", "]").lowercase(Locale.ROOT)
        if (clean == "localhost" ||
            clean.endsWith(".localhost") ||
            clean.endsWith(".local") ||
            clean.endsWith(".internal") ||
            clean == "metadata.google.internal" ||
            clean == "metadata"
        ) {
            return true
        }

        val ipv4Match = ipv4Regex.matchEntire(clean)
        if (ipv4Match != null) {
            val octets = ipv4Match.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
            if (octets.size != 4 || octets.any { it !in 0..255 }) return true
            val a = octets[0]
            val b = octets[1]
            return a == 0 ||                          // 0.0.0.0/8
                a == 10 ||                            // 10.0.0.0/8
                a == 127 ||                           // 127.0.0.0/8 loopback
                (a == 169 && b == 254) ||             // 169.254.0.0/16 link-local / metadata
                (a == 172 && b in 16..31) ||          // 172.16.0.0/12 private
                (a == 192 && b == 168) ||             // 192.168.0.0/16 private
                (a == 100 && b in 64..127)            // 100.64.0.0/10 CGNAT
        }

        if (clean.contains(':')) {
            // IPv6 literal checks: loopback, unspecified, link-local, unique-local, mapped IPv4
            val isLoopback = clean == "::1" || clean == "0:0:0:0:0:0:0:1"
            val isUnspecified = clean == "::" || clean == "0:0:0:0:0:0:0:0"
            val isLinkLocal = clean.startsWith("fe8") || clean.startsWith("fe9") ||
                clean.startsWith("fea") || clean.startsWith("feb")
            val isUniqueLocal = clean.startsWith("fc") || clean.startsWith("fd")
            val isMappedIpv4 = clean.startsWith("::ffff:")
            if (isLoopback || isUnspecified || isLinkLocal || isUniqueLocal) return true
            if (isMappedIpv4) {
                val tail = clean.removePrefix("::ffff:")
                return isDisallowedHost(tail)
            }
        }

        return false
    }

    private const val MAX_URL_LENGTH = 512
}
