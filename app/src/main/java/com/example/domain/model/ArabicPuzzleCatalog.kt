package com.example.domain.model

data class PuzzleTypeSpec(
    val name: String,
    val aliases: List<String> = emptyList(),
    val rule: String,
    val answerFormat: String,
    val example: String,
)

object ArabicPuzzleCatalog {
    val all: List<PuzzleTypeSpec> = listOf(
        PuzzleTypeSpec(
            name = "بحر بحر",
            aliases = listOf("بحر وبحر", "جناس بحر"),
            rule = "كلمتان متطابقتان في اللفظ أو القراءة مع اختلاف المعنى تماماً حسب السياق المذكور في شطري السؤال.",
            answerFormat = "كلمة1 / كلمة2",
            example = "مثال: اسم نبات / عضو في الجسم ← ساق / ساق (أو الكلمتان المتجانستان المطابقتان للشطرين).",
        ),
        PuzzleTypeSpec(
            name = "بحر حرب",
            aliases = listOf("بحر وحرب", "تصحيف ثنائي", "قلب الحروف"),
            rule = "كلمتان مختلفتا الترتيب تتكونان من نفس الحروف تماماً (نفس عدد ونوع الحروف في الكلمتين دون زيادة أو نقصان).",
            answerFormat = "كلمة1 / كلمة2",
            example = "مثال: ما خمد لهبه وبقي حياً / أرض ترعى فيها الدواب ← رماد / مدار (أو بحر / حرب).",
        ),
        PuzzleTypeSpec(
            name = "بحر حرب حبر",
            aliases = listOf("بحر وحرب وحبر", "ثلاثي الحروف"),
            rule = "ثلاث كلمات مختلفة الترتيب تشترك في نفس الحروف تماماً عدداً ونوعاً لكل تعريف من التعريفات الثلاثة.",
            answerFormat = "كلمة1 / كلمة2 / كلمة3",
            example = "مثال: بحر / حرب / حبر.",
        ),
        PuzzleTypeSpec(
            name = "بحر حب",
            aliases = listOf("بحر وحب"),
            rule = "كلمتان الفرق بينهما حرف واحد محذوف فقط (مع إمكانية اختلاف الترتيب أو بقائه)، بحيث إذا أزلت حرفاً واحداً من الكلمة الكبرى تطابقت حروفها مع الصغرى.",
            answerFormat = "كلمة1 / كلمة2",
            example = "مثال: بحر / حب (بحذف حرف الراء من بحر).",
        ),
        PuzzleTypeSpec(
            name = "نادل حمام",
            aliases = listOf("نادل وحمام", "عبارة مقلوبة"),
            rule = "استبدال أو قلب موضع الحروف أو الكلمات بين صفتين أو تركيب من كلمتين لتكوين العبارة المطلوبة أو الكلمتين المتقابلتين.",
            answerFormat = "عبارة من كلمتين أو كلمة1 / كلمة2",
            example = "مثال: نادل حمام.",
        ),
        PuzzleTypeSpec(
            name = "تغيير حرف",
            aliases = listOf("تغير حرف", "ابدال حرف"),
            rule = "كلمتان بنفس الطول وعدد الحروف تماماً وتختلفان في حرف واحد فقط في نفس الموضع.",
            answerFormat = "كلمة1 / كلمة2",
            example = "مثال: نور / نار، أو حبر / خبر.",
        ),
        PuzzleTypeSpec(
            name = "متلازمة",
            aliases = listOf("متلازمه", "متلازمات", "متلازمة لفظية"),
            rule = "عبارة شائعة أو متلازمة لفظية مألوفة من كلمتين مترابطتين تقترنان ببعضهما في الاستعمال العربي أو الأمثال.",
            answerFormat = "عبارة من كلمتين",
            example = "مثال: بيت القصيد، أو حجر الأساس.",
        ),
        PuzzleTypeSpec(
            name = "تنقيص حرف",
            aliases = listOf("نقص حرف", "حذف حرف", "تنقيص"),
            rule = "كلمة يُحذف منها حرف واحد فقط لتكوين الكلمة الثانية المطلوبة (أو استنتاج الحرف/الكلمة الناقصة في المربعات المخفية عند الإرسال البصري).",
            answerFormat = "كلمة1 / كلمة2 أو الكلمة المطلوبة فقط",
            example = "مثال: سماء / ماء، أو الكلمة المستنتجة من مربعات الحروف.",
        ),
        PuzzleTypeSpec(
            name = "مرايا",
            aliases = listOf("مرآة", "مرايه", "قلب كامل"),
            rule = "قراءة الكلمة أو العبارة معكوسة الحروف تماماً من اليمين إلى اليسار كما تبدو في المرآة.",
            answerFormat = "كلمة واحدة أو كلمة1 / كلمة2",
            example = "مثال: ليبيا / ابيل، أو رام / مار.",
        ),
        PuzzleTypeSpec(
            name = "تشابك",
            aliases = listOf("تداخل الحروف", "دمج بالتناوب"),
            rule = "استنتاج كلمتين وسيطتين لمعنيين مذكورين ثم دمجهما بالتناوب الحرفي (الحرف الأول من الأولى ثم الأول من الثانية ثم الثاني من الأولى...) لإنتاج كلمة واحدة جديدة، واذكر الكلمتين الوسيطتين في حقل check بصيغة (وسيط1 + وسيط2).",
            answerFormat = "كلمة واحدة ناتجة عن الدمج",
            example = "مثال: check=\"بحر + نور\" ، answer=\"بنحور\" (حرف من الأولى يليه حرف من الثانية بالتناوب).",
        ),
        PuzzleTypeSpec(
            name = "مرايا مبهم",
            aliases = listOf("مرايه مبهم", "مرايا غامض"),
            rule = "لغز يعتمد على وصف تورية أو دلالة مبهمة لكلمة تنعكس حروفها (مرآة) لتعطي الكلمة المطلوبة أو الكلمتين المتعاكستين.",
            answerFormat = "كلمة واحدة أو كلمة1 / كلمة2",
            example = "مثال: استخراج المعنى الخفي ثم تطبيق القراءة العكسية بدقة.",
        ),
        PuzzleTypeSpec(
            name = "معاكاسات",
            aliases = listOf("معاكسات", "تضاد", "ضد الكلمة"),
            rule = "كلمتان متضادتان في المعنى تماماً أو إيجاد الضد المباشر للكلمة الموصوفة في السؤال.",
            answerFormat = "كلمة1 / كلمة2 أو الكلمة المضادة",
            example = "مثال: شجاعة / جبن، أو ليل / نهار.",
        ),
    )

    val canonicalNames: List<String> = all.map { it.name }

    fun findByName(rawTopic: String): PuzzleTypeSpec? {
        val normalizedInput = normalizeTopicKey(rawTopic)
        if (normalizedInput.isEmpty()) return null
        return all.firstOrNull { spec ->
            normalizeTopicKey(spec.name) == normalizedInput ||
                spec.aliases.any { normalizeTopicKey(it) == normalizedInput }
        } ?: all.firstOrNull { spec ->
            normalizeTopicKey(spec.name) in normalizedInput ||
                spec.aliases.any { normalizeTopicKey(it) in normalizedInput }
        }
    }

    fun normalizeTopicName(rawTopic: String): String {
        val trimmed = rawTopic.trim()
        return findByName(trimmed)?.name ?: trimmed.ifEmpty { "عام" }
    }

    private fun normalizeTopicKey(text: String): String {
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
