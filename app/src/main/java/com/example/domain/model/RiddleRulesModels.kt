package com.example.domain.model

/**
 * Optional domain models for bundled riddles reference JSON (`riddles_reference.json`).
 * Loaded and used ONLY when the user explicitly enables `riddlesModeEnabled` in Settings.
 */
data class RiddleGlobalRules(
    val lengthHint: String = "",
    val numberAgreement: String = "",
    val dialectRule: String = "",
    val rareLexiconRule: String = "",
    val phoneticShifts: Map<String, String> = emptyMap(),
)

data class RiddleQuestionType(
    val id: String,
    val name: String,
    val answerCount: Int = 1,
    val rule: String = "",
    val exampleQuestion: String = "",
    val exampleAnswers: List<String> = emptyList(),
)

data class RiddleRulesPack(
    val globalRules: RiddleGlobalRules = RiddleGlobalRules(),
    val questionTypes: List<RiddleQuestionType> = emptyList(),
)

interface RiddleRulesProvider {
    fun buildCompactHint(queryText: String): String
}

/**
 * Parses `riddles_reference.json` with a tiny pure-Kotlin JSON reader (JVM unit-test safe)
 * and builds compact rule hints ONLY for matching `question_types` entries.
 * Fails silently (returns null / empty string) on malformed JSON or non-matching queries.
 */
class MatchRiddleRuleUseCase {

    fun parseJson(rawJson: String): RiddleRulesPack? {
        if (rawJson.isBlank()) return null
        return runCatching {
            val root = MiniJsonReader(rawJson).parseValue() as? Map<*, *> ?: return null
            val globalMap = root["global_rules"] as? Map<*, *>
            val shiftsMap = (globalMap?.get("phonetic_shifts") as? Map<*, *>)
                ?.entries
                ?.mapNotNull { (k, v) ->
                    val key = (k as? String)?.trim().orEmpty()
                    val value = (v as? String)?.trim().orEmpty()
                    if (key.isNotEmpty() && value.isNotEmpty()) key to value else null
                }
                ?.toMap()
                .orEmpty()

            val globalRules = RiddleGlobalRules(
                lengthHint = (globalMap?.get("length_hint") as? String)?.trim().orEmpty(),
                numberAgreement = (globalMap?.get("number_agreement") as? String)?.trim().orEmpty(),
                dialectRule = (globalMap?.get("dialect_rule") as? String)?.trim().orEmpty(),
                rareLexiconRule = (globalMap?.get("rare_lexicon_rule") as? String)?.trim().orEmpty(),
                phoneticShifts = shiftsMap,
            )

            val rawTypes = root["question_types"] as? List<*> ?: emptyList<Any>()
            val types = rawTypes.mapNotNull { item ->
                val obj = item as? Map<*, *> ?: return@mapNotNull null
                val id = (obj["id"] as? String)?.trim().orEmpty()
                val name = (obj["name"] as? String)?.trim().orEmpty()
                val rule = (obj["rule"] as? String)?.trim().orEmpty()
                if (id.isEmpty() || name.isEmpty() || rule.isEmpty()) return@mapNotNull null
                val count = (obj["answer_count"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1
                val exObj = obj["example"] as? Map<*, *>
                val exQ = (exObj?.get("question") as? String)?.trim().orEmpty()
                val exAns = (exObj?.get("answer") as? List<*>)
                    ?.mapNotNull { (it as? String)?.trim()?.takeIf(String::isNotEmpty) }
                    .orEmpty()
                RiddleQuestionType(
                    id = id,
                    name = name,
                    answerCount = count,
                    rule = rule,
                    exampleQuestion = exQ,
                    exampleAnswers = exAns,
                )
            }
            if (types.isEmpty()) null else RiddleRulesPack(globalRules = globalRules, questionTypes = types)
        }.getOrNull()
    }

    fun matchQuestionType(pack: RiddleRulesPack, queryText: String): RiddleQuestionType? {
        val normalizedQuery = normalizeArabicForMatch(queryText)
        if (normalizedQuery.isEmpty()) return null
        // Match longer names first (e.g., "مرايا مبهم" before "مرايا", "ناقص حرفين" before "ناقص حرف")
        val sorted = pack.questionTypes.sortedByDescending { it.name.length }
        return sorted.firstOrNull { type ->
            val normalizedName = normalizeArabicForMatch(type.name)
            normalizedName.isNotEmpty() && normalizedQuery.contains(normalizedName)
        }
    }

    fun buildCompactHint(pack: RiddleRulesPack?, queryText: String): String {
        if (pack == null) return ""
        val matched = matchQuestionType(pack, queryText) ?: return ""
        val parts = mutableListOf<String>()
        val exampleText = if (matched.exampleQuestion.isNotBlank() && matched.exampleAnswers.isNotEmpty()) {
            " | مثال: ${matched.exampleQuestion} => ${matched.exampleAnswers.joinToString("، ")}"
        } else {
            ""
        }
        parts.add("قاعدة(${matched.name}, عدد=${matched.answerCount}): ${matched.rule}$exampleText")

        val g = pack.globalRules
        val normalizedQuery = normalizeArabicForMatch(queryText)

        if (g.lengthHint.isNotBlank() && queryText.any { it.isDigit() || it in '٠'..'٩' || it in '۰'..'۹' }) {
            parts.add(g.lengthHint)
        }
        if (g.numberAgreement.isNotBlank()) {
            parts.add(g.numberAgreement)
        }

        val matchedShifts = g.phoneticShifts.entries.filter { (dialect, _) ->
            val cleanDialect = normalizeArabicForMatch(dialect)
            cleanDialect.isNotEmpty() && normalizedQuery.contains(cleanDialect)
        }
        if (g.dialectRule.isNotBlank() && (matchedShifts.isNotEmpty() || normalizedQuery.contains("لهج"))) {
            parts.add(g.dialectRule)
        }
        if (matchedShifts.isNotEmpty()) {
            val shiftsSummary = matchedShifts.joinToString("؛ ") { "${it.key}: ${it.value}" }
            parts.add("تحويل صوتي: $shiftsSummary")
        }
        if (g.rareLexiconRule.isNotBlank() && (normalizedQuery.contains("معجم") || normalizedQuery.contains("نادر") || normalizedQuery.contains("فصحى"))) {
            parts.add(g.rareLexiconRule)
        }

        return parts.joinToString("\n")
    }

    private fun normalizeArabicForMatch(input: String): String {
        return input
            .replace(Regex("[\\u064B-\\u065F\\u0670\\u0640]"), "")
            .replace(Regex("[أإآٱ]"), "ا")
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .replace(Regex("\\s+"), " ")
            .trim()
            .lowercase()
    }

    private class MiniJsonReader(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> consumeLiteral("true", true)
                'f' -> consumeLiteral("false", false)
                'n' -> consumeLiteral("null", null)
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val map = linkedMapOf<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                return map
            }
            while (pos < src.length) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
            return map
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val list = mutableListOf<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                list.add(parseValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
            return list
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val hex = src.substring(pos, (pos + 4).coerceAtMost(src.length))
                                pos += 4
                                sb.append(hex.toInt(16).toChar())
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek() == '-') pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            var isDouble = false
            if (peek() == '.') {
                isDouble = true
                pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (peek() == 'e' || peek() == 'E') {
                isDouble = true
                pos++
                if (peek() == '+' || peek() == '-') pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            val token = src.substring(start, pos)
            return if (isDouble) token.toDouble() else token.toLong()
        }

        private fun consumeLiteral(lit: String, result: Any?): Any? {
            if (!src.startsWith(lit, pos)) throw IllegalArgumentException("Expected $lit at $pos")
            pos += lit.length
            return result
        }

        private fun expect(ch: Char) {
            skipWhitespace()
            if (pos >= src.length || src[pos] != ch) {
                throw IllegalArgumentException("Expected '$ch' at $pos")
            }
            pos++
        }

        private fun peek(): Char = if (pos < src.length) src[pos] else '\u0000'

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }
}
