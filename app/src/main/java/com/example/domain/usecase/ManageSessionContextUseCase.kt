package com.example.domain.usecase

import com.example.domain.model.ArabicPuzzleCatalog
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.SessionTurn
import com.example.domain.model.TopicStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

class ManageSessionContextUseCase {
    private val lock = Any()
    private val recentTurns = ArrayDeque<SessionTurn>()

    private val _sessionTurns = MutableStateFlow<List<SessionTurn>>(emptyList())
    val sessionTurns: StateFlow<List<SessionTurn>> = _sessionTurns.asStateFlow()

    private val editorialAccents = listOf(
        0xFFD4AF37L, // Gold
        0xFF2DD4BFL, // Teal
        0xFF60A5FAL, // Sapphire
        0xFF34D399L, // Emerald
        0xFFFB923CL, // Amber
        0xFFA78BFAL, // Violet
    )

    fun styleFor(topic: String): TopicStyle {
        val clean = topic.trim().ifEmpty { "عام" }
        val idx = abs(clean.hashCode()) % editorialAccents.size
        return TopicStyle(topic = clean, accentHex = editorialAccents[idx])
    }

    fun recordTurn(topic: String, pattern: String, answer: String, heard: String = "") {
        if (answer.isBlank()) return
        synchronized(lock) {
            if (recentTurns.size >= MAX_SESSION_MEMORY) {
                recentTurns.removeFirst()
            }
            recentTurns.addLast(
                SessionTurn(
                    topic = ArabicPuzzleCatalog.normalizeTopicName(topic),
                    pattern = pattern.trim(),
                    answer = answer,
                    heard = heard.trim(),
                )
            )
            _sessionTurns.value = recentTurns.toList()
        }
    }

    fun getDominantTopic(): String {
        synchronized(lock) {
            val counts = recentTurns
                .map { it.topic.trim() }
                .filter { it.isNotEmpty() && it != "عام" && it != PreferencesSnapshot.MODE_AUTO }
                .groupingBy { it }
                .eachCount()
            return counts.maxByOrNull { it.value }?.key ?: "عام"
        }
    }

    fun buildContextHint(
        manualTopic: String,
        learnedTopics: List<LearnedTopic>,
        learnedExamples: List<LearnedExample> = emptyList(),
        detectedTopicHint: String = "",
    ): String {
        val sb = StringBuilder()

        val cleanedManual = manualTopic.trim()
        val isManualPinned = cleanedManual.isNotEmpty() && cleanedManual != PreferencesSnapshot.MODE_AUTO
        val cleanedDetected = detectedTopicHint.trim()
        val focusedTopic = when {
            isManualPinned -> ArabicPuzzleCatalog.normalizeTopicName(cleanedManual)
            cleanedDetected.isNotEmpty() && cleanedDetected != "عام" -> ArabicPuzzleCatalog.normalizeTopicName(cleanedDetected)
            else -> ""
        }

        if (focusedTopic.isNotEmpty()) {
            sb.appendLine("قاعدة إلزامية بأولوية قصوى: نوع الأسئلة النشط الآن هو ($focusedTopic).")
            sb.appendLine("فسّر السؤال المسموع وابحث عنه في Google وأجب عليه حصراً ضمن نوع ($focusedTopic) دون تشتت إلى أي نوع آخر، وضع ($focusedTopic) في حقل topic.")

            // Inject the COMPLETE rule and example for this specific type alone without truncation
            val catalogSpec = ArabicPuzzleCatalog.findByName(focusedTopic)
            if (catalogSpec != null) {
                sb.appendLine("القاعدة الكاملة لنوع (${catalogSpec.name}): ${catalogSpec.rule}")
                sb.appendLine("صيغة الإجابة المطلوبة: ${catalogSpec.answerFormat}")
                sb.appendLine("مثال مرجعي: ${catalogSpec.example}")
            }

            val matchingTopicGuide = learnedTopics.firstOrNull {
                ArabicPuzzleCatalog.normalizeTopicName(it.name) == focusedTopic || it.name.trim() == focusedTopic
            }
            if (matchingTopicGuide != null && matchingTopicGuide.patterns.isNotEmpty()) {
                sb.appendLine("قواعد وأمثلة الدليل المستورد الكاملة لنوع (${matchingTopicGuide.name}):")
                matchingTopicGuide.patterns.forEach { fullPattern ->
                    sb.append("- ").appendLine(fullPattern)
                }
            }

            val sameTopicExamples = selectFewShotExamplesForTopic(
                topic = focusedTopic,
                examples = learnedExamples,
            )
            if (sameTopicExamples.isNotEmpty()) {
                sb.appendLine("أمثلة وتصحيحات مرجعية مؤكدة لنفس النوع ($focusedTopic) — التزم بها لمنع تكرار الأخطاء:")
                sameTopicExamples.forEach { ex ->
                    appendExampleLine(sb, ex)
                }
            }
            sb.appendLine()
        } else {
            sb.appendLine("دليل أنواع الألغاز الـ 12 المعروفة (طابق بداية التسجيل الصوتي مع اسم النوع أو الدليل):")
            ArabicPuzzleCatalog.all.forEach { spec ->
                sb.append("- النوع: ").append(spec.name)
                sb.append(" | القاعدة: ").append(spec.rule)
                sb.append(" | الصيغة: ").append(spec.answerFormat)
                sb.append(" | ").appendLine(spec.example)
            }

            if (learnedTopics.isNotEmpty()) {
                sb.appendLine("دليل أنواع الأسئلة المستوردة والمتعلمة الكامل:")
                learnedTopics.forEach { entry ->
                    sb.append("- النوع: ").append(entry.name)
                    if (entry.patterns.isNotEmpty()) {
                        sb.append(" | القواعد والأمثلة: ").append(entry.patterns.joinToString(" ؛ "))
                    }
                    sb.appendLine()
                }
            }

            if (learnedExamples.isNotEmpty()) {
                val recentCorrectionsAndConfirmed = learnedExamples
                    .sortedWith(compareByDescending<LearnedExample> { it.isCorrection }.thenByDescending { it.timestamp })
                    .take(MAX_GENERAL_FEW_SHOT)
                sb.appendLine("أحدث الأمثلة والتصحيحات الصوتية المؤكدة (Few-Shot):")
                recentCorrectionsAndConfirmed.forEach { ex ->
                    appendExampleLine(sb, ex)
                }
            }
        }

        synchronized(lock) {
            if (recentTurns.isNotEmpty()) {
                val dominant = getDominantTopic()
                val lastThree = recentTurns.takeLast(3).joinToString(" ← ") { turn ->
                    if (turn.pattern.isNotBlank()) "${turn.topic} (${turn.pattern})" else turn.topic
                }
                sb.append("سياق الأسئلة الأخيرة في هذه الجلسة: ")
                if (dominant != "عام") {
                    sb.append("النوع الغالب ($dominant). ")
                }
                sb.append("التسلسل: [$lastThree].")
            }
        }

        return sb.toString().trim()
    }

    private fun selectFewShotExamplesForTopic(
        topic: String,
        examples: List<LearnedExample>,
    ): List<LearnedExample> {
        val target = ArabicPuzzleCatalog.normalizeTopicName(topic)
        return examples
            .filter { ArabicPuzzleCatalog.normalizeTopicName(it.topic) == target || it.topic.trim() == topic.trim() }
            .sortedWith(compareByDescending<LearnedExample> { it.isCorrection }.thenByDescending { it.timestamp })
            .take(MAX_FOCUSED_FEW_SHOT)
    }

    private fun appendExampleLine(sb: StringBuilder, ex: LearnedExample) {
        sb.append("• [").append(ex.topic).append("] السؤال: \"").append(ex.heard)
            .append("\" ← الإجابة الصحيحة: \"").append(ex.answer).append("\"")
        if (ex.isCorrection && ex.wrongAnswer.isNotBlank()) {
            sb.append(" (تجنّب الإجابة الخاطئة السابقة: \"").append(ex.wrongAnswer).append("\")")
        }
        sb.appendLine()
    }

    fun resetSession() {
        synchronized(lock) {
            recentTurns.clear()
            _sessionTurns.value = emptyList()
        }
    }

    companion object {
        private const val MAX_SESSION_MEMORY = 5
        private const val MAX_FOCUSED_FEW_SHOT = 8
        private const val MAX_GENERAL_FEW_SHOT = 8
    }
}
