package com.example.domain.model

enum class LetterConstraintKind {
    ANAGRAM_2,
    ANAGRAM_3,
    DELETE_ONE_LETTER,
    SUBSTITUTE_ONE_LETTER,
    INTERLEAVE,
}

/**
 * Utility that ONLY detects whether a dynamically active topic or custom JSON rule
 * expresses a formal Arabic letter transformation constraint (e.g., anagram, deletion,
 * substitution, or alternating interleave). It is never injected as a static menu
 * or hardcoded puzzle list into prompts or screens.
 */
object ArabicLetterRuleMatcher {

    fun detectConstraint(
        topic: String,
        ruleText: String = "",
        explicitRuleKey: String = "",
    ): LetterConstraintKind? {
        val explicit = explicitRuleKey.trim().lowercase()
        when (explicit) {
            "anagram_2", "anagram2" -> return LetterConstraintKind.ANAGRAM_2
            "anagram_3", "anagram3" -> return LetterConstraintKind.ANAGRAM_3
            "delete_1", "delete_one", "one_letter_deletion" -> return LetterConstraintKind.DELETE_ONE_LETTER
            "substitute_1", "substitute_one", "one_letter_substitution" -> return LetterConstraintKind.SUBSTITUTE_ONE_LETTER
            "interleave", "alternating_interleave" -> return LetterConstraintKind.INTERLEAVE
        }

        val topicKey = normalizeKey(topic)
        val combinedRuleKey = normalizeKey("$topic $ruleText")

        return when {
            topicKey == "بحرحربحبر" ||
                "ثلاثكلماتبنفسالحروف" in combinedRuleKey ||
                "ثلاثيالحروف" in combinedRuleKey -> LetterConstraintKind.ANAGRAM_3

            topicKey == "بحرحرب" ||
                "جناسالقلب" in combinedRuleKey ||
                "قلبالحروف" in combinedRuleKey ||
                "نفسيالحروف" in combinedRuleKey ||
                "تصحيفثناي" in combinedRuleKey ||
                "نفسالحروفتماما" in combinedRuleKey -> LetterConstraintKind.ANAGRAM_2

            topicKey == "بحرحب" -> LetterConstraintKind.DELETE_ONE_LETTER

            topicKey == "تنقيصحرف" ||
                topicKey == "حذفحرف" ||
                topicKey == "نقصحرف" ||
                "حذفحرفواحد" in combinedRuleKey ||
                "ينقصهاحرفواحد" in combinedRuleKey ||
                "الفرقحرفواحدمحذوف" in combinedRuleKey -> LetterConstraintKind.DELETE_ONE_LETTER

            topicKey == "تغييرحرف" ||
                topicKey == "تغيرحرف" ||
                topicKey == "ابدالحرف" ||
                "تغييرحرفواحد" in combinedRuleKey ||
                "تختلفانفيحرفواحد" in combinedRuleKey -> LetterConstraintKind.SUBSTITUTE_ONE_LETTER

            topicKey == "تشابك" ||
                "تداخلحروف" in combinedRuleKey ||
                "دمجبالتناوب" in combinedRuleKey -> LetterConstraintKind.INTERLEAVE

            else -> null
        }
    }

    fun normalizeTopicName(rawTopic: String): String {
        val trimmed = rawTopic.trim()
        return trimmed.ifEmpty { "عام" }
    }

    private fun normalizeKey(text: String): String {
        return text
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ٱ', 'ا')
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .replace(Regex("[\\u064B-\\u065F\\u0670\\s\\p{Punct}]"), "")
            .trim()
    }
}
