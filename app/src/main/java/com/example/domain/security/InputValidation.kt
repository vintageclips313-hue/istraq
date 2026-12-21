package com.example.domain.security

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Shared input bounds, stream caps, filename sanitizers, and account credential validators.
 */
object InputValidation {
    const val MAX_GUIDE_JSON_BYTES: Long = 2L * 1024L * 1024L          // 2 MB
    const val MAX_MEMORY_JSON_BYTES: Long = 5L * 1024L * 1024L         // 5 MB
    const val MAX_LEXICON_DB_BYTES: Long = 80L * 1024L * 1024L         // 80 MB
    const val MAX_TRAINEDDATA_BYTES: Long = 40L * 1024L * 1024L        // 40 MB
    const val MAX_AUDIO_UPLOAD_BYTES: Long = 15L * 1024L * 1024L       // 15 MB
    const val MAX_DISCUSSION_NOTE_CHARS: Int = 2000
    const val MAX_MODEL_NAME_CHARS: Int = 128
    const val MAX_DISPLAY_NAME_CHARS: Int = 80
    const val MIN_PASSWORD_CHARS: Int = 10
    const val MAX_PASSWORD_CHARS: Int = 128

    private val emailRegex = Regex(
        "^[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9.-]{1,253}\\.[A-Za-z]{2,24}$"
    )
    private val safeModelRegex = Regex("^[A-Za-z0-9._:/-]{1,128}$")
    private val controlCharsRegex = Regex("[\\p{Cntrl}]")

    class SizeLimitExceededException(val limitBytes: Long) :
        IllegalArgumentException("تجاوز الملف الحد الأقصى المسموح (${limitBytes / (1024 * 1024)} MB)")

    fun readTextBounded(input: InputStream, maxBytes: Long): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw SizeLimitExceededException(maxBytes)
            }
            output.write(buffer, 0, read)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    fun copyStreamBounded(input: InputStream, output: OutputStream, maxBytes: Long): Long {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw SizeLimitExceededException(maxBytes)
            }
            output.write(buffer, 0, read)
        }
        output.flush()
        return total
    }

    fun ensureInsideDirectory(baseDir: File, targetFile: File): Boolean {
        val basePath = baseDir.canonicalPath.let {
            if (it.endsWith(File.separator)) it else it + File.separator
        }
        return targetFile.canonicalPath.startsWith(basePath)
    }

    fun sanitizeDisplayFileName(raw: String?, fallback: String = "imported_file"): String {
        val stripped = raw.orEmpty()
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace(controlCharsRegex, "")
            .replace("..", "")
            .trim()
        return if (stripped.isEmpty()) fallback else stripped.take(120)
    }

    fun sanitizeModelName(raw: String): String {
        val trimmed = raw.trim().take(MAX_MODEL_NAME_CHARS)
        return if (safeModelRegex.matches(trimmed)) trimmed else ""
    }

    fun normalizeEmail(raw: String): String = raw.trim().lowercase()

    fun isValidEmail(raw: String): Boolean {
        val normalized = normalizeEmail(raw)
        return normalized.length in 5..254 && emailRegex.matches(normalized)
    }

    fun validatePassword(password: String): String? {
        if (password.length < MIN_PASSWORD_CHARS) {
            return "يجب أن تتكوّن كلمة المرور من $MIN_PASSWORD_CHARS أحرف على الأقل"
        }
        if (password.length > MAX_PASSWORD_CHARS) {
            return "كلمة المرور طويلة جداً"
        }
        if (password.isBlank()) {
            return "كلمة المرور لا يمكن أن تكون فارغة"
        }
        val hasLetter = password.any { it.isLetter() }
        val hasDigitOrSymbol = password.any { it.isDigit() || !it.isLetterOrDigit() }
        if (!hasLetter || !hasDigitOrSymbol) {
            return "استخدم مزيجاً من الأحرف والأرقام أو الرموز"
        }
        return null
    }
}
