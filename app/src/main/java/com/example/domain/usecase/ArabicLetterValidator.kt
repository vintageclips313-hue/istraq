package com.example.domain.usecase

import com.example.domain.model.ArabicLetterRuleMatcher
import com.example.domain.model.LetterConstraintKind

data class LetterValidationResult(
    val isValid: Boolean,
    val reason: String = "",
    val applied: Boolean = false,
)

class ArabicLetterValidator {

    fun normalizeArabicForLetterMath(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ى' -> sb.append('ي')
                in '\u064B'..'\u065F', '\u0670', in '\u06D6'..'\u06ED', '\u0640' -> Unit
                else -> if (ch in '\u0621'..'\u064A' || ch.isLetterOrDigit()) {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    fun shouldValidate(
        topic: String,
        topicRuleText: String = "",
        explicitRuleKey: String = "",
    ): Boolean {
        return ArabicLetterRuleMatcher.detectConstraint(topic, topicRuleText, explicitRuleKey) != null
    }

    fun validate(
        topic: String,
        answer: String,
        checkField: String = "",
        topicRuleText: String = "",
        explicitRuleKey: String = "",
    ): LetterValidationResult {
        val constraint = ArabicLetterRuleMatcher.detectConstraint(
            topic = topic,
            ruleText = topicRuleText,
            explicitRuleKey = explicitRuleKey,
        ) ?: return LetterValidationResult(isValid = true, applied = false)

        val rawAnswer = answer.trim()
        if (rawAnswer.isEmpty()) {
            return LetterValidationResult(isValid = false, reason = "الإجابة فارغة", applied = true)
        }

        val strictPair = topic.contains("بحر حب") || topicRuleText.contains("كلمتين")
        return when (constraint) {
            LetterConstraintKind.ANAGRAM_2 -> validateAnagram(rawAnswer, expectedWordCount = 2)
            LetterConstraintKind.ANAGRAM_3 -> validateAnagram(rawAnswer, expectedWordCount = 3)
            LetterConstraintKind.DELETE_ONE_LETTER -> validateOneLetterDeletion(rawAnswer, strictWordPair = strictPair)
            LetterConstraintKind.SUBSTITUTE_ONE_LETTER -> validateOneLetterSubstitution(rawAnswer)
            LetterConstraintKind.INTERLEAVE -> validateInterleave(rawAnswer, checkField)
        }
    }

    private fun splitCandidateWords(answer: String): List<String> {
        val bySlash = answer.split('/', '／', '|', '،', ',')
            .map { normalizeArabicForLetterMath(it) }
            .filter { it.isNotEmpty() }
        if (bySlash.size >= 2) return bySlash
        return answer.trim()
            .split(Regex("\\s+"))
            .map { normalizeArabicForLetterMath(it) }
            .filter { it.isNotEmpty() }
    }

    private fun validateAnagram(answer: String, expectedWordCount: Int): LetterValidationResult {
        val words = splitCandidateWords(answer)
        if (words.size != expectedWordCount) {
            return LetterValidationResult(
                isValid = false,
                reason = "يتطلب هذا النوع $expectedWordCount كلمات مفصولة بفاصلة (،)، والمُرجع يحتوي على ${words.size}",
                applied = true,
            )
        }
        if (words.distinct().size != words.size) {
            return LetterValidationResult(
                isValid = false,
                reason = "يجب أن يختلف ترتيب الحروف بين الكلمات دون تكرار نفس الكلمة",
                applied = true,
            )
        }
        val baseSignature = words[0].toCharArray().sorted()
        for (i in 1 until words.size) {
            if (words[i].toCharArray().sorted() != baseSignature) {
                return LetterValidationResult(
                    isValid = false,
                    reason = "عدم تطابق عدد أو نوع الحروف بين (${words[0]}) و(${words[i]})",
                    applied = true,
                )
            }
        }
        return LetterValidationResult(isValid = true, applied = true)
    }

    private fun validateOneLetterDeletion(answer: String, strictWordPair: Boolean): LetterValidationResult {
        val words = splitCandidateWords(answer)
        if (words.size < 2) {
            return if (strictWordPair) {
                LetterValidationResult(
                    isValid = false,
                    reason = "يتطلب هذا النوع كلمتين مفصولتين بفاصلة (،)",
                    applied = true,
                )
            } else {
                LetterValidationResult(isValid = true, applied = true)
            }
        }
        if (words.size > 2) {
            return LetterValidationResult(
                isValid = false,
                reason = "يتطلب هذا النوع كلمتين فقط والفرق بينهما حرف واحد محذوف",
                applied = true,
            )
        }
        val first = words[0]
        val second = words[1]
        val (longer, shorter) = if (first.length >= second.length) first to second else second to first
        if (longer.length != shorter.length + 1) {
            return LetterValidationResult(
                isValid = false,
                reason = "طول (${longer})=${longer.length} وطول (${shorter})=${shorter.length}؛ يجب أن يكون الفرق حرفاً واحداً محذوفاً فقط",
                applied = true,
            )
        }
        val remaining = longer.toMutableList()
        for (ch in shorter) {
            if (!remaining.remove(ch)) {
                return LetterValidationResult(
                    isValid = false,
                    reason = "الكلمة (${shorter}) لا تتكون من حروف (${longer}) بعد حذف حرف واحد فقط",
                    applied = true,
                )
            }
        }
        return LetterValidationResult(isValid = true, applied = true)
    }

    private fun validateOneLetterSubstitution(answer: String): LetterValidationResult {
        val words = splitCandidateWords(answer)
        if (words.size != 2) {
            return LetterValidationResult(
                isValid = false,
                reason = "يتطلب هذا النوع كلمتين مفصولتين بفاصلة (،)",
                applied = true,
            )
        }
        val first = words[0]
        val second = words[1]
        if (first.length != second.length) {
            return LetterValidationResult(
                isValid = false,
                reason = "يجب أن يتطابق طول الكلمتين تماماً (${first.length} مقابل ${second.length})",
                applied = true,
            )
        }
        val diffCount = first.indices.count { first[it] != second[it] }
        if (diffCount != 1) {
            return LetterValidationResult(
                isValid = false,
                reason = "عدد الحروف المختلفة بين (${first}) و(${second}) هو $diffCount، ويجب أن يختلف حرف واحد فقط",
                applied = true,
            )
        }
        return LetterValidationResult(isValid = true, applied = true)
    }

    private fun validateInterleave(answer: String, checkField: String): LetterValidationResult {
        val cleanAnswer = normalizeArabicForLetterMath(answer)
        if (cleanAnswer.isEmpty()) {
            return LetterValidationResult(isValid = false, reason = "إجابة تشابك فارغة", applied = true)
        }
        val intermediatePair = extractIntermediatePair(checkField) ?: return LetterValidationResult(isValid = true, applied = true)
        val (wordA, wordB) = intermediatePair
        if (wordA.length + wordB.length != cleanAnswer.length) {
            return LetterValidationResult(
                isValid = false,
                reason = "طول ناتج تشابك (${cleanAnswer}) لا يساوي مجموع طولي الوسيطتين (${wordA} + ${wordB})",
                applied = true,
            )
        }

        val interleaveAB = interleaveStrings(wordA, wordB)
        val interleaveBA = interleaveStrings(wordB, wordA)
        if (cleanAnswer != interleaveAB && cleanAnswer != interleaveBA) {
            return LetterValidationResult(
                isValid = false,
                reason = "دمج (${wordA}) و(${wordB}) بالتناوب يعطي ($interleaveAB) أو ($interleaveBA) وليس ($cleanAnswer)",
                applied = true,
            )
        }
        return LetterValidationResult(isValid = true, applied = true)
    }

    private fun extractIntermediatePair(checkField: String): Pair<String, String>? {
        val raw = checkField.trim()
        if (raw.isEmpty()) return null
        val match = Regex("([\\u0621-\\u064A\\u064B-\\u065F]+)\\s*[+/&و،,]\\s*([\\u0621-\\u064A\\u064B-\\u065F]+)")
            .find(raw)
        if (match != null) {
            val a = normalizeArabicForLetterMath(match.groupValues[1])
            val b = normalizeArabicForLetterMath(match.groupValues[2])
            if (a.length >= 2 && b.length >= 2) return a to b
        }
        return null
    }

    private fun interleaveStrings(first: String, second: String): String {
        val sb = StringBuilder(first.length + second.length)
        val maxLen = maxOf(first.length, second.length)
        for (i in 0 until maxLen) {
            if (i < first.length) sb.append(first[i])
            if (i < second.length) sb.append(second[i])
        }
        return sb.toString()
    }
}
