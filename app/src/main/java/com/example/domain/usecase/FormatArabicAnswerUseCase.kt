package com.example.domain.usecase

class FormatArabicAnswerUseCase {
    private val fenceRegex = Regex("^```(?:json)?\\s*|\\s*```$", RegexOption.IGNORE_CASE)
    private val trailingPunctRegex = Regex("[.،,!؟?]+$")

    fun removeAlifHamzas(text: String): String {
        return text
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ٱ', 'ا')
    }

    fun cleanAnswer(text: String): String {
        val noFences = text.replace(fenceRegex, "").trim()
        return noFences.replace(trailingPunctRegex, "").trim()
    }

    operator fun invoke(text: String, removeHamza: Boolean): String {
        val cleaned = cleanAnswer(text)
        return if (removeHamza) removeAlifHamzas(cleaned) else cleaned
    }
}
