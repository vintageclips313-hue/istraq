package com.example.domain.usecase

class FormatArabicAnswerUseCase {
    private val fenceRegex = Regex("^```(?:json)?\\s*|\\s*```$", RegexOption.IGNORE_CASE)
    private val trailingPunctRegex = Regex("[.،,!؟?:؛]+$")
    private val leadingIntroRegex = Regex(
        "^(?:بالتأكيد|بكل تأكيد|الإجابة الصحيحة هي|الإجابة هي|الجواب الصحيح هو|الجواب هو|الإجابة|الجواب|الحل هو|الحل)\\s*[:\\-–—]?\\s*"
    )
    private val slashSeparatorRegex = Regex("(?<!\\d)(?<!:)\\s*[/／]\\s*(?!\\d)(?!/)")
    private val repeatedCommaRegex = Regex("\\s*[،,]\\s*(?:[،,]\\s*)+")
    private val commaSpacingRegex = Regex("\\s*([،,])\\s*")
    private val multiSpaceRegex = Regex("\\s{2,}")

    fun removeAlifHamzas(text: String): String {
        return text
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ٱ', 'ا')
    }

    fun toEnglishDigits(text: String): String {
        if (text.isEmpty()) return text
        var changed = false
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                in '\u0660'..'\u0669' -> {
                    sb.append(('0' + (ch - '\u0660')))
                    changed = true
                }
                in '\u06F0'..'\u06F9' -> {
                    sb.append(('0' + (ch - '\u06F0')))
                    changed = true
                }
                else -> sb.append(ch)
            }
        }
        return if (changed) sb.toString() else text
    }

    fun replaceSlashesWithComma(text: String): String {
        if (!text.contains('/') && !text.contains('／') && !text.contains('،') && !text.contains(',')) {
            return text
        }
        val replaced = slashSeparatorRegex.replace(text, "، ")
        val collapsed = repeatedCommaRegex.replace(replaced, "، ")
        return commaSpacingRegex.replace(collapsed) { match ->
            val comma = match.groupValues[1]
            if (comma == ",") ", " else "، "
        }.trim()
    }

    fun cleanAnswer(text: String): String {
        val noFences = text.replace(fenceRegex, "").trim()
        val firstDirectLine = noFences
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()
        val noIntro = firstDirectLine.replace(leadingIntroRegex, "").trim()
            .ifEmpty { firstDirectLine }
        val englishDigits = toEnglishDigits(noIntro)
        val commaSeparated = replaceSlashesWithComma(englishDigits)
        val normalizedSpaces = multiSpaceRegex.replace(commaSeparated, " ").trim()
        return normalizedSpaces.replace(trailingPunctRegex, "").trim()
    }

    operator fun invoke(text: String, removeHamza: Boolean): String {
        val cleaned = cleanAnswer(text)
        return if (removeHamza) removeAlifHamzas(cleaned) else cleaned
    }
}

