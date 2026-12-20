package com.example.domain.model

/**
 * Domain models for bundled/imported riddles reference JSON (`riddles_reference.json`).
 * Loaded and applied whenever `riddlesModeEnabled` is true in Settings.
 */
data class RiddleGlobalRules(
    val lengthHint: String = "",
    val numberAgreement: String = "",
    val dialectRule: String = "",
    val synonymFallback: String = "",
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

data class RiddleTypeProfile(
    val id: String,
    val name: String,
    val aliases: List<String> = emptyList(),
    val answerCount: Int = 1,
    val rule: String = "",
    val solvingSteps: List<String> = emptyList(),
    val constraints: List<String> = emptyList(),
    val outputFormat: String = "",
    val exampleQuestion: String = "",
    val exampleAnswers: List<String> = emptyList(),
    val globalRuleKeys: List<String> = emptyList(),
)

data class RiddleMatchResult(
    val hint: String,
    val matchedTypeName: String,
    val status: String,
    val matchedFileName: String = "",
) {
    companion object {
        const val STATUS_DISABLED = "disabled"
        const val STATUS_MATCHED = "matched"
        const val STATUS_FALLBACK_CATALOG = "fallback_catalog"
        const val STATUS_LOAD_FAILED = "load_failed"

        val DISABLED = RiddleMatchResult(
            hint = "",
            matchedTypeName = STATUS_DISABLED,
            status = STATUS_DISABLED,
            matchedFileName = STATUS_DISABLED,
        )
    }
}

interface RiddleRulesProvider {
    fun buildCompactHint(queryText: String): String

    fun matchWithDiagnostics(queryText: String): RiddleMatchResult {
        val hint = buildCompactHint(queryText)
        return if (hint.isNotBlank()) {
            RiddleMatchResult(
                hint = hint,
                matchedTypeName = "matched",
                status = RiddleMatchResult.STATUS_MATCHED,
                matchedFileName = "riddles_reference.json",
            )
        } else {
            RiddleMatchResult(
                hint = "",
                matchedTypeName = "none",
                status = RiddleMatchResult.STATUS_FALLBACK_CATALOG,
                matchedFileName = "riddles_reference.json",
            )
        }
    }
}

/**
 * Parses `riddles_reference.json` with a pure-Kotlin JSON reader (JVM unit-test safe).
 * Uses flexible matching (exact longest name, structural symbols like `--` / `+`, dialect cues,
 * and rule keyword scoring). When no single type matches precisely, falls back to global rules +
 * a compact catalog of all types so riddles mode is NEVER silently dropped.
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
                synonymFallback = (globalMap?.get("synonym_fallback") as? String)?.trim().orEmpty(),
                rareLexiconRule = (globalMap?.get("rare_lexicon_rule") as? String)?.trim().orEmpty(),
                phoneticShifts = shiftsMap,
            )

            val rawTypes = (root["question_types"] ?: root["types"]) as? List<*> ?: emptyList<Any>()
            val types = rawTypes.mapNotNull { item ->
                val obj = item as? Map<*, *> ?: return@mapNotNull null
                val name = ((obj["name"] ?: obj["type"]) as? String)?.trim().orEmpty()
                val rule = ((obj["rule"] ?: obj["description"] ?: obj["explanation"]) as? String)?.trim().orEmpty()
                val id = (obj["id"] as? String)?.trim()?.takeIf(String::isNotEmpty) ?: name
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

    fun parseTypeProfileJson(rawJson: String): RiddleTypeProfile? {
        if (rawJson.isBlank()) return null
        return runCatching {
            val obj = MiniJsonReader(rawJson).parseValue() as? Map<*, *> ?: return null
            val name = ((obj["name"] ?: obj["type"]) as? String)?.trim().orEmpty()
            val rule = ((obj["rule"] ?: obj["description"] ?: obj["explanation"]) as? String)?.trim().orEmpty()
            val id = (obj["id"] as? String)?.trim()?.takeIf(String::isNotEmpty) ?: name
            if (id.isEmpty() || name.isEmpty() || rule.isEmpty()) return null
            val count = (obj["answer_count"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1
            val aliases = (obj["aliases"] as? List<*>)
                ?.mapNotNull { (it as? String)?.trim()?.takeIf(String::isNotEmpty) }
                .orEmpty()
            val steps = (obj["solving_steps"] as? List<*>)
                ?.mapNotNull { (it as? String)?.trim()?.takeIf(String::isNotEmpty) }
                .orEmpty()
            val constraints = (obj["constraints"] as? List<*>)
                ?.mapNotNull { (it as? String)?.trim()?.takeIf(String::isNotEmpty) }
                .orEmpty()
            val outputFormat = (obj["output_format"] as? String)?.trim().orEmpty()
            val globalRuleKeys = (obj["global_rule_keys"] as? List<*>)
                ?.mapNotNull { (it as? String)?.trim()?.takeIf(String::isNotEmpty) }
                .orEmpty()
            val exObj = obj["example"] as? Map<*, *>
            val exQ = (exObj?.get("question") as? String)?.trim().orEmpty()
            val exAns = (exObj?.get("answer") as? List<*>)
                ?.mapNotNull { (it as? String)?.trim()?.takeIf(String::isNotEmpty) }
                .orEmpty()
            RiddleTypeProfile(
                id = id,
                name = name,
                aliases = aliases,
                answerCount = count,
                rule = rule,
                solvingSteps = steps,
                constraints = constraints,
                outputFormat = outputFormat,
                exampleQuestion = exQ,
                exampleAnswers = exAns,
                globalRuleKeys = globalRuleKeys,
            )
        }.getOrNull()
    }

    fun buildSpecializedMatchResult(
        profile: RiddleTypeProfile,
        globalRules: RiddleGlobalRules,
        queryText: String,
        sourceFile: String = "types/${profile.id}.json",
    ): RiddleMatchResult {
        val normalizedQuery = normalizeArabicForMatch(queryText)
        val sb = StringBuilder()
        sb.appendLine(MANDATORY_HEADER)
        sb.appendLine("ملف التخصيص النشط: $sourceFile")
        sb.appendLine("نوع السؤال: ${profile.name}")
        sb.appendLine("عدد الإجابات: ${profile.answerCount}")
        sb.appendLine("القاعدة: ${profile.rule}")
        if (profile.solvingSteps.isNotEmpty()) {
            sb.appendLine("خطوات الحل الدقيقة (داخلياً):")
            profile.solvingSteps.forEachIndexed { idx, step ->
                sb.appendLine("${idx + 1}. $step")
            }
        }
        if (profile.constraints.isNotEmpty()) {
            sb.appendLine("قيود التحقق الإلزامية:")
            profile.constraints.forEach { sb.appendLine("- $it") }
        }
        if (profile.outputFormat.isNotBlank()) {
            sb.appendLine("صيغة الإخراج المطلوبة: ${profile.outputFormat}")
        }
        if (profile.exampleQuestion.isNotBlank() && profile.exampleAnswers.isNotEmpty()) {
            sb.appendLine("مثال: ${profile.exampleQuestion} => ${profile.exampleAnswers.joinToString("، ")}")
        }
        appendRelevantGlobalRules(
            sb = sb,
            g = globalRules,
            rawQuery = queryText,
            normalizedQuery = normalizedQuery,
            includeAllOnFallback = false,
            allowedKeys = profile.globalRuleKeys.toSet().takeIf { it.isNotEmpty() },
        )
        return RiddleMatchResult(
            hint = sb.toString().trim().take(MAX_RIDDLE_HINT_CHARS),
            matchedTypeName = profile.name,
            status = RiddleMatchResult.STATUS_MATCHED,
            matchedFileName = sourceFile,
        )
    }

    fun matchQuestionType(pack: RiddleRulesPack, queryText: String): RiddleQuestionType? {
        val normalizedQuery = normalizeArabicForMatch(queryText)
        if (normalizedQuery.isEmpty()) return null

        // 1. Exact normalized type name match (longest first so "مرايا مبهم" beats "مرايا")
        val sortedByLen = pack.questionTypes.sortedByDescending { it.name.length }
        sortedByLen.firstOrNull { type ->
            val normalizedName = normalizeArabicForMatch(type.name)
            normalizedName.isNotEmpty() && normalizedQuery.contains(normalizedName)
        }?.let { return it }

        // 2. Structural / symbol / keyword heuristics for queries that omit the literal label
        detectByPatternOrKeywords(pack, queryText, normalizedQuery)?.let { return it }

        // 3. Flexible token overlap across type name + rule description
        val queryTokens = tokenize(normalizedQuery)
        if (queryTokens.isEmpty()) return null

        var bestType: RiddleQuestionType? = null
        var bestScore = 0
        for (type in pack.questionTypes) {
            val nameTokens = tokenize(normalizeArabicForMatch(type.name))
            val ruleTokens = tokenize(normalizeArabicForMatch(type.rule))
            var score = 0
            for (qt in queryTokens) {
                if (qt.length < 3) continue
                if (qt in nameTokens) score += 4
                else if (qt in ruleTokens) score += 1
            }
            if (score > bestScore && score >= 4) {
                bestScore = score
                bestType = type
            }
        }
        return bestType
    }

    fun buildMatchResult(pack: RiddleRulesPack?, queryText: String): RiddleMatchResult {
        if (pack == null) {
            return RiddleMatchResult(
                hint = "",
                matchedTypeName = RiddleMatchResult.STATUS_LOAD_FAILED,
                status = RiddleMatchResult.STATUS_LOAD_FAILED,
                matchedFileName = RiddleMatchResult.STATUS_LOAD_FAILED,
            )
        }

        val matched = matchQuestionType(pack, queryText)
        val g = pack.globalRules
        val normalizedQuery = normalizeArabicForMatch(queryText)

        if (matched != null) {
            val sb = StringBuilder()
            sb.appendLine(MANDATORY_HEADER)
            sb.appendLine("نوع السؤال: ${matched.name}")
            sb.appendLine("عدد الإجابات: ${matched.answerCount}")
            sb.appendLine("القاعدة: ${matched.rule}")
            if (matched.exampleQuestion.isNotBlank() && matched.exampleAnswers.isNotEmpty()) {
                sb.appendLine("مثال: ${matched.exampleQuestion} => ${matched.exampleAnswers.joinToString("، ")}")
            }
            appendRelevantGlobalRules(sb, g, queryText, normalizedQuery, includeAllOnFallback = false)
            return RiddleMatchResult(
                hint = sb.toString().trim().take(MAX_RIDDLE_HINT_CHARS),
                matchedTypeName = matched.name,
                status = RiddleMatchResult.STATUS_MATCHED,
                matchedFileName = "riddles_reference.json",
            )
        }

        // Fallback: NEVER lose riddles mode — supply compact catalog + global rules
        val sb = StringBuilder()
        sb.appendLine(MANDATORY_FALLBACK_HEADER)
        appendRelevantGlobalRules(sb, g, queryText, normalizedQuery, includeAllOnFallback = true)
        sb.appendLine("الأنواع المحتملة (اختر الأنسب وطبّقه حرفياً):")
        pack.questionTypes.forEach { type ->
            val exampleSuffix = if (type.exampleQuestion.isNotBlank() && type.exampleAnswers.isNotEmpty()) {
                " [مثال: ${type.exampleQuestion} => ${type.exampleAnswers.joinToString("، ")}]"
            } else {
                ""
            }
            sb.appendLine("- ${type.name} (عدد ${type.answerCount}): ${type.rule}$exampleSuffix")
        }
        return RiddleMatchResult(
            hint = sb.toString().trim().take(MAX_RIDDLE_HINT_CHARS),
            matchedTypeName = "catalog_fallback",
            status = RiddleMatchResult.STATUS_FALLBACK_CATALOG,
            matchedFileName = "riddles_reference.json",
        )
    }

    fun buildCompactHint(pack: RiddleRulesPack?, queryText: String): String {
        return buildMatchResult(pack, queryText).hint
    }

    private fun detectByPatternOrKeywords(
        pack: RiddleRulesPack,
        rawQuery: String,
        normalizedQuery: String,
    ): RiddleQuestionType? {
        fun byIdOrName(id: String, nameContains: String): RiddleQuestionType? {
            return pack.questionTypes.firstOrNull {
                it.id.equals(id, ignoreCase = true) ||
                    normalizeArabicForMatch(it.name).contains(normalizeArabicForMatch(nameContains))
            }
        }

        // Dashed blanks pattern like "--س -ا-ل" -> ناقص حرفين
        if (Regex("[-_]{1,}[ء-ي]|[ء-ي][-_]{1,}").containsMatchIn(rawQuery)) {
            byIdOrName("naqis_harfayn", "ناقص حرفين")?.let { return it }
        }

        // Equation / alternating blend pattern with '+'
        if (rawQuery.contains("+")) {
            if (normalizedQuery.contains("تشابك") || normalizedQuery.contains("تناوب")) {
                byIdOrName("tashabuk", "تشابك")?.let { return it }
            }
            byIdOrName("muadala", "معادلة")?.let { return it }
        }

        // Explicit cue keywords mapped to known riddle families
        val keywordMap = listOf(
            listOf("مقلوب", "شقلبه", "شقلبة", "عكس الكلمه", "اعكس الحروف") to ("bahr_harb" to "بحر حرب"),
            listOf("حذف حرف ثم قلب", "احذف حرف ثم اقلب") to ("bahr_hub" to "بحر حب"),
            listOf("تغيير حرف ثم قلب", "بدل حرف واقلب") to ("bahr_arab" to "بحر عرب"),
            listOf("حذف حرف", "انقص حرف", "ناقص حرف واحد", "بدون حرف") to ("naqis_harf" to "ناقص حرف"),
            listOf("تغيير حرف واحد", "تبديل حرف", "غير حرف") to ("taghyeer_harf" to "تغيير حرف"),
            listOf("مسمى واحد", "شيء واحد") to ("maraya_mubham" to "مرايا مبهم"),
            listOf("مرادف لكل كلمه", "عبارة معروفه") to ("maraya" to "مرايا"),
            listOf("دمج حروف", "بالتناوب") to ("tashabuk" to "تشابك"),
            listOf("دمج الكلمات", "اجمع المرادفات") to ("muadala" to "معادلة"),
            listOf("في البدايه والحرف", "تجر") to ("al_ayn_tajur" to "العين تجر"),
            listOf("داخلها فقط", "لولا الحرف") to ("lawla_al_ayn" to "لولا العين"),
            listOf("تبدا بالحرف", "اول حرف") to ("fi_ayniha" to "في عينها"),
        )
        for ((cues, target) in keywordMap) {
            if (cues.any { normalizedQuery.contains(normalizeArabicForMatch(it)) }) {
                byIdOrName(target.first, target.second)?.let { return it }
            }
        }
        return null
    }

    private fun appendRelevantGlobalRules(
        sb: StringBuilder,
        g: RiddleGlobalRules,
        rawQuery: String,
        normalizedQuery: String,
        includeAllOnFallback: Boolean,
        allowedKeys: Set<String>? = null,
    ) {
        fun allowed(key: String): Boolean = allowedKeys == null || key in allowedKeys
        val globals = mutableListOf<String>()
        val hasDigits = rawQuery.any { it.isDigit() || it in '٠'..'٩' || it in '۰'..'۹' }
        if (allowed("length_hint") && g.lengthHint.isNotBlank() && (hasDigits || includeAllOnFallback)) {
            globals.add(g.lengthHint)
        }
        if (allowed("number_agreement") && g.numberAgreement.isNotBlank()) {
            globals.add(g.numberAgreement)
        }
        val matchedShifts = g.phoneticShifts.entries.filter { (dialect, _) ->
            val cleanDialect = normalizeArabicForMatch(dialect)
            cleanDialect.isNotEmpty() && normalizedQuery.contains(cleanDialect)
        }
        val mentionsDialect = matchedShifts.isNotEmpty() || normalizedQuery.contains("لهج") || normalizedQuery.contains("نطق")
        if (allowed("dialect_rule") && g.dialectRule.isNotBlank() && (mentionsDialect || includeAllOnFallback)) {
            globals.add(g.dialectRule)
        }
        if (allowed("phonetic_shifts")) {
            if (matchedShifts.isNotEmpty()) {
                globals.add("تحويل صوتي: ${matchedShifts.joinToString("؛ ") { "${it.key}: ${it.value}" }}")
            } else if (includeAllOnFallback && g.phoneticShifts.isNotEmpty()) {
                globals.add("التحويلات الصوتية: ${g.phoneticShifts.entries.joinToString("؛ ") { "${it.key}: ${it.value}" }}")
            }
        }
        if (allowed("synonym_fallback") && g.synonymFallback.isNotBlank()) {
            globals.add(g.synonymFallback)
        }
        if (allowed("rare_lexicon_rule") && g.rareLexiconRule.isNotBlank() && (includeAllOnFallback || normalizedQuery.contains("معجم") || normalizedQuery.contains("نادر") || normalizedQuery.contains("فصحى"))) {
            globals.add(g.rareLexiconRule)
        }
        if (globals.isNotEmpty()) {
            sb.appendLine("قواعد عامة: ${globals.joinToString(" | ")}")
        }
    }

    private fun tokenize(normalized: String): Set<String> {
        return normalized
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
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

    companion object {
        const val MAX_RIDDLE_HINT_CHARS = 2200
        const val MANDATORY_HEADER =
            "وضع الألغاز مُفعّل: طبّق هذه القاعدة حرفياً مع جميع قيودها وأمثلتها قبل استخراج أقصر جواب مباشر."
        const val MANDATORY_FALLBACK_HEADER =
            "وضع الألغاز مُفعّل: حدّد نوع اللغز من القائمة التالية وطبّق قاعدته حرفياً مع جميع قيودها وأمثلتها قبل استخراج أقصر جواب مباشر."
    }
}
