package com.example.domain.model

/**
 * Pure-Kotlin bundled index of Arabic dialects (Iraqi, Gulf, Levantine, Egyptian),
 * Fusha core terms, normalization rules (أ إ آ ٱ <- ا), and rare/classical vocabulary.
 * Automatically merges `assets/lexicon/arabic_seed.json` at startup without requiring user setup.
 */
object ArabicRareLexiconIndex {

    data class RareAnswerEntry(
        val term: String,
        val termNorm: String,
        val root: String,
        val tag: String,
        val clue: String,
    )

    data class DialectGloss(
        val colloquialNorm: String,
        val dialectRegion: String,
        val fushaEquivalent: String,
    )

    private val defaultDialects: List<DialectGloss> = listOf(
        DialectGloss("شكو", "عراقية", "ماذا يوجد / ما الخبر"),
        DialectGloss("ماكو", "عراقية", "لا يوجد"),
        DialectGloss("اكو", "عراقية", "يوجد"),
        DialectGloss("شنو", "عراقية/خليجية", "ما هو / ماذا"),
        DialectGloss("هسه", "عراقية", "الآن"),
        DialectGloss("خوش", "عراقية", "جيد / حسن"),
        DialectGloss("شلون", "عراقية/خليجية", "كيف"),
        DialectGloss("ليش", "عراقية/شامية", "لماذا"),
        DialectGloss("يمعود", "عراقية", "يا صاحبي"),
        DialectGloss("چا", "عراقية", "إذن / فلماذا"),
        DialectGloss("دز", "عراقية/خليجية", "أرسل"),
        DialectGloss("ويش", "خليجية", "ماذا"),
        DialectGloss("وشلون", "خليجية", "وكيف"),
        DialectGloss("وشو", "خليجية/شامية", "ما هو"),
        DialectGloss("ابغي", "خليجية", "أريد"),
        DialectGloss("تبي", "خليجية", "تريد"),
        DialectGloss("حيل", "خليجية/عراقية", "جداً / بقوة"),
        DialectGloss("زين", "خليجية/عراقية", "حسن / جيد"),
        DialectGloss("صج", "خليجية", "حقاً / صدقاً"),
        DialectGloss("الحين", "خليجية", "الآن"),
        DialectGloss("چذي", "خليجية", "هكذا"),
        DialectGloss("كذي", "خليجية", "هكذا"),
        DialectGloss("شو", "شامية", "ماذا"),
        DialectGloss("هيك", "شامية", "هكذا"),
        DialectGloss("بدي", "شامية", "أريد"),
        DialectGloss("مشان", "شامية", "من أجل"),
        DialectGloss("كتير", "شامية", "كثير"),
        DialectGloss("هلق", "شامية", "الآن"),
        DialectGloss("ايه", "مصرية", "ماذا"),
        DialectGloss("ازاي", "مصرية", "كيف"),
        DialectGloss("عايز", "مصرية", "أريد / يريد"),
        DialectGloss("عاوز", "مصرية", "أريد / يريد"),
        DialectGloss("عشان", "مصرية", "من أجل / لأن"),
        DialectGloss("دلوقتي", "مصرية", "الآن"),
        DialectGloss("كده", "مصرية", "هكذا"),
        DialectGloss("ليه", "مصرية", "لماذا"),
        DialectGloss("مش", "مصرية/شامية", "ليس"),
        DialectGloss("بتاع", "مصرية", "الخاص بـ"),
    )

    private val defaultEntries: List<RareAnswerEntry> = listOf(
        entry("العسجد", "عسجد", "معادن", "الذهب أو الجوهر"),
        entry("النضار", "نضر", "معادن", "الذهب الخالص"),
        entry("اللجين", "لجن", "معادن", "الفضة"),
        entry("الورق", "ورق", "معادن", "الفضة المضروبة أو الدراهم"),
        entry("الزبرجد", "زبرجد", "أحجار", "حجر كريم أخضر أو مائل للصفرة"),
        entry("السندس", "سندس", "أنسجة", "رقيق الديباج والحرير"),
        entry("الإستبرق", "برق", "أنسجة", "غليظ الديباج المنسوج بالذهب"),
        entry("الفرقدان", "فرقد", "فلك", "نجمان قريبان من القطب الشمالي"),
        entry("الشعرى", "شعر", "فلك", "ألمع نجم في السماء اليمانية"),
        entry("سهيل", "سهل", "فلك", "ثاني ألمع نجوم السماء ليلاً"),
        entry("الجوزاء", "جوز", "فلك", "برج وكوكبة سماوية شهيرة"),
        entry("اليحموم", "حمم", "أدب", "الدخان الأسود أو اسم فرس النعمان"),
        entry("الغضنفر", "غضنفر", "حيوان", "الأسد الضخم"),
        entry("الضرغام", "ضرغم", "حيوان", "الأسد الشجاع"),
        entry("القسورة", "قسر", "حيوان", "الأسد أو الرامي"),
        entry("الهجرس", "هجرس", "حيوان", "الثعلب أو القرد أو ولد الثعلب"),
        entry("الصرد", "صرد", "طيور", "طائر ضخم الرأس يصطاد العصافير"),
        entry("الورشان", "ورشن", "طيور", "طائر بري يشبه الحمام"),
        entry("العندليب", "عندل", "طيور", "طائر الهزار المغرد"),
        entry("اليعسوب", "يعسب", "حشرات", "ملك أو أمير النحل"),
        entry("الخشرم", "خشرم", "حشرات", "جماعة النحل أو الدبابير وبيتها"),
        entry("السجنجل", "سجنجل", "ألفاظ نادرة", "المرآة في الشعر الجاهلي"),
        entry("الصمصام", "صمصم", "سيوف", "السيف القاطع الذي لا ينثني"),
        entry("المهند", "هند", "سيوف", "السيف المصنوع من حديد الهند"),
        entry("الحسام", "حسم", "سيوف", "طرف السيف القاطع"),
        entry("الأبلق", "بلق", "تاريخ", "حصن السموأل الشهير بتيماء"),
        entry("البسوس", "بسس", "تاريخ", "صاحبة الناقة التي أشعلت حرباً"),
        entry("الزباء", "زبب", "تاريخ", "ملكة تدمر زنوبيا"),
        entry("الشنفرى", "شنفر", "أدب", "صاحب لامية العرب"),
        entry("بحر", "بحر", "جناس", "ماء كثير واسع / حرب / حبر / ربح"),
        entry("حرب", "حرب", "جناس", "قتال وصراع / بحر / حبر / ربح"),
        entry("حبر", "حبر", "جناس", "مداد الكتابة / بحر / حرب"),
        entry("ربح", "ربح", "جناس", "كسب وفوز / بحر / حرب"),
        entry("مرج", "مرج", "جناس", "أرض ترعى فيها الدواب / جمر / رجم"),
        entry("جمر", "جمر", "جناس", "ما خمد لهبه وبقي حياً / مرج / رجم"),
        entry("رجم", "رجم", "جناس", "رمي بالحجارة / مرج / جمر"),
        entry("قلب", "قلب", "تغيير", "فؤاد / لقب / قلم / علم"),
        entry("لقب", "لقب", "تغيير", "اسم شهرة أو كنية / قلب"),
        entry("قلم", "قلم", "تغيير", "أداة كتابة / علم / حلم / ألم"),
        entry("علم", "علم", "تغيير", "معرفة وإدراك / قلم / حلم"),
        entry("سلم", "سلم", "حذف", "سلام وأمان / سالم"),
        entry("سالم", "سلم", "حذف", "آمن معافى / سلم"),
        entry("نهر", "نهر", "جناس", "مجرى ماء عذب / رهن"),
        entry("رهن", "رهن", "جناس", "ضمان أو وديعة / نهر"),
    )

    @Volatile
    private var dialectGlossary: List<DialectGloss> = defaultDialects

    @Volatile
    private var rareAnswersIndex: List<RareAnswerEntry> = defaultEntries

    @Volatile
    var isSeedAssetMerged: Boolean = false
        private set

    val entryCount: Int
        get() = dialectGlossary.size + rareAnswersIndex.size

    /**
     * Merges entries parsed from `assets/lexicon/arabic_seed.json` with the bundled fallback seed.
     * Pure Kotlin parser so it stays JVM-unit-test safe without Android/org.json dependencies.
     */
    fun loadSeedFromJson(rawJson: String): Int {
        val text = rawJson.trim()
        if (text.isEmpty()) return entryCount

        val parsedDialects = linkedMapOf<String, DialectGloss>().apply {
            defaultDialects.forEach { put("${it.colloquialNorm}::${it.dialectRegion}", it) }
        }
        val parsedEntries = linkedMapOf<String, RareAnswerEntry>().apply {
            defaultEntries.forEach { put(it.termNorm, it) }
        }

        val objRegex = Regex("\\{([^{}]*)\\}")
        val fieldRegex = Regex("\"([^\"]+)\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")

        objRegex.findAll(text).forEach { match ->
            val fields = linkedMapOf<String, String>()
            fieldRegex.findAll(match.groupValues[1]).forEach { f ->
                fields[f.groupValues[1]] = f.groupValues[2].replace("\\\"", "\"").trim()
            }
            val colloquial = fields["colloquial"].orEmpty()
            val region = fields["region"].orEmpty()
            val fusha = fields["fusha"].orEmpty()
            if (colloquial.isNotEmpty() && fusha.isNotEmpty()) {
                val gloss = DialectGloss(
                    colloquialNorm = normalizeArabic(colloquial),
                    dialectRegion = region.ifBlank { "عربية" },
                    fushaEquivalent = fusha,
                )
                parsedDialects["${gloss.colloquialNorm}::${gloss.dialectRegion}"] = gloss
            }

            val term = fields["term"].orEmpty()
            val root = fields["root"].orEmpty()
            val tag = fields["tag"].orEmpty()
            val clue = fields["clue"].orEmpty()
            if (term.isNotEmpty() && clue.isNotEmpty()) {
                val e = entry(
                    term = term,
                    root = root.ifBlank { normalizeArabic(term).take(3) },
                    tag = tag.ifBlank { "فصحى" },
                    clue = clue,
                )
                parsedEntries[e.termNorm] = e
            }
        }

        dialectGlossary = parsedDialects.values.toList()
        rareAnswersIndex = parsedEntries.values.toList()
        isSeedAssetMerged = true
        return entryCount
    }

    private fun entry(term: String, root: String, tag: String, clue: String): RareAnswerEntry {
        return RareAnswerEntry(
            term = term,
            termNorm = normalizeArabic(term),
            root = root,
            tag = tag,
            clue = clue,
        )
    }

    fun lookup(
        spokenOrTopicText: String,
        constraintKind: LetterConstraintKind? = null,
        seedWords: List<String> = emptyList(),
    ): LexiconQueryHint {
        val tokens = extractTokens("$spokenOrTopicText ${seedWords.joinToString(" ")}")
        if (tokens.isEmpty() && seedWords.isEmpty()) return LexiconQueryHint()

        val startNs = System.nanoTime()
        val candidates = linkedSetOf<String>()
        val definitions = linkedSetOf<String>()

        // 1. Dialect resolution
        for (gloss in dialectGlossary) {
            if (tokens.any { it == gloss.colloquialNorm || it.removePrefix("ال") == gloss.colloquialNorm }) {
                definitions.add("لهجة (${gloss.dialectRegion}): ${gloss.colloquialNorm} = ${gloss.fushaEquivalent}")
            }
        }

        // 2. Rare & Fusha entries index matching (meaning, root, tag, or term)
        val bareTokens = tokens.map { it.removePrefix("ال") }.filter { it.length >= 2 }
        for (item in rareAnswersIndex) {
            val itemBare = item.termNorm.removePrefix("ال")
            val clueNorm = normalizeArabic(item.clue)
            val tagNorm = normalizeArabic(item.tag)

            val directHit = bareTokens.any { tok ->
                tok == itemBare || tok == item.root || tok == tagNorm ||
                    (tok.length >= 3 && clueNorm.contains(tok))
            }
            if (directHit) {
                candidates.add(item.term)
                definitions.add("${item.term} [${item.tag} - جذر: ${item.root}]: ${item.clue}")
            }
        }

        // 3. Letter-constraint candidate expansion when a formal letter rule is active
        if (constraintKind != null) {
            val seedBare = (seedWords.map { normalizeArabic(it).removePrefix("ال") } + bareTokens)
                .filter { it.length >= 2 }
                .distinct()
                .take(4)

            for (seed in seedBare) {
                val seedSig = seed.toCharArray().sorted()
                for (item in rareAnswersIndex) {
                    val itemBare = item.termNorm.removePrefix("ال")
                    if (itemBare == seed) continue
                    val matchesConstraint = when (constraintKind) {
                        LetterConstraintKind.ANAGRAM_2,
                        LetterConstraintKind.ANAGRAM_3 -> itemBare.length == seed.length && itemBare.toCharArray().sorted() == seedSig
                        LetterConstraintKind.DELETE_ONE_LETTER -> isOneLetterDeletion(seed, itemBare)
                        LetterConstraintKind.SUBSTITUTE_ONE_LETTER -> itemBare.length == seed.length &&
                            seed.indices.count { seed[it] != itemBare[it] } == 1
                        LetterConstraintKind.INTERLEAVE -> false
                    }
                    if (matchesConstraint) {
                        candidates.add(item.term)
                        definitions.add("${item.term}: ${item.clue}")
                    }
                }
            }
        }

        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
        return LexiconQueryHint(
            candidates = candidates.take(8),
            matchedDefinitions = definitions.take(6),
            matchedCollocations = emptyList(),
            lookupElapsedMs = elapsedMs,
        )
    }

    private fun isOneLetterDeletion(a: String, b: String): Boolean {
        val (longer, shorter) = if (a.length >= b.length) a to b else b to a
        if (longer.length != shorter.length + 1) return false
        val remaining = longer.toMutableList()
        for (ch in shorter) {
            if (!remaining.remove(ch)) return false
        }
        return true
    }

    private fun extractTokens(text: String): List<String> {
        return text.split(Regex("[\\s/،,.:;!?؟()\\[\\]\"]+"))
            .map { normalizeArabic(it) }
            .filter { it.length >= 2 }
            .distinct()
    }

    fun normalizeArabic(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ى' -> sb.append('ي')
                in '\u064B'..'\u065F', '\u0670', in '\u06D6'..'\u06ED', '\u0640' -> Unit
                else -> if (ch in '\u0621'..'\u064A') sb.append(ch)
            }
        }
        return sb.toString()
    }
}
