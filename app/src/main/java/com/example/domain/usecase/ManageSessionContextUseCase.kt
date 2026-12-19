package com.example.domain.usecase

import com.example.domain.model.ArabicLetterRuleMatcher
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
                    topic = ArabicLetterRuleMatcher.normalizeTopicName(topic),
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

    fun buildVocabularyHint(
        learnedTopics: List<LearnedTopic>,
        learnedExamples: List<LearnedExample> = emptyList(),
        guidePackName: String = "",
    ): String {
        val terms = linkedSetOf<String>()
        if (guidePackName.isNotBlank()) terms.add(guidePackName.trim())
        learnedTopics.forEach { topic ->
            if (topic.name.isNotBlank()) terms.add(topic.name.trim())
            topic.patterns.take(3).forEach { p ->
                val shortTerm = p.trim().take(40)
                if (shortTerm.isNotEmpty()) terms.add(shortTerm)
            }
        }
        learnedExamples.take(8).forEach { ex ->
            if (ex.topic.isNotBlank() && ex.topic != "عام") terms.add(ex.topic.trim())
            if (ex.answer.isNotBlank()) terms.add(ex.answer.trim())
        }
        return terms.joinToString("، ").take(650)
    }

    fun buildContextHint(
        manualTopic: String,
        learnedTopics: List<LearnedTopic>,
        learnedExamples: List<LearnedExample> = emptyList(),
        guidePackName: String = "",
        guideInstruction: String = "",
        detectedTopicHint: String = "",
    ): String {
        val sb = StringBuilder()

        val cleanedManual = manualTopic.trim()
        val isManualPinned = cleanedManual.isNotEmpty() && cleanedManual != PreferencesSnapshot.MODE_AUTO
        val cleanedDetected = detectedTopicHint.trim()
        val focusedTopic = when {
            isManualPinned -> cleanedManual
            cleanedDetected.isNotEmpty() && cleanedDetected != "عام" -> cleanedDetected
            else -> ""
        }

        if (guidePackName.isNotBlank()) {
            sb.appendLine("الحزمة: $guidePackName")
        }
        if (guideInstruction.isNotBlank()) {
            sb.appendLine("تعليمات: $guideInstruction")
        }

        if (focusedTopic.isNotEmpty()) {
            sb.appendLine("التصنيف النشط: ($focusedTopic) — التزم به.")

            val matchingTopicGuide = learnedTopics.firstOrNull {
                it.name.trim().equals(focusedTopic, ignoreCase = true)
            }
            if (matchingTopicGuide != null) {
                if (matchingTopicGuide.description.isNotBlank()) {
                    sb.appendLine("القاعدة: ${matchingTopicGuide.description}")
                }
                if (matchingTopicGuide.answerFormat.isNotBlank()) {
                    sb.appendLine("الصيغة: ${matchingTopicGuide.answerFormat}")
                }
                if (matchingTopicGuide.patterns.isNotEmpty()) {
                    sb.appendLine("أنماط (${matchingTopicGuide.name}): ${matchingTopicGuide.patterns.take(4).joinToString("؛ ")}")
                }
            }

            val sameTopicExamples = selectFewShotExamplesForTopic(
                topic = focusedTopic,
                examples = learnedExamples,
            )
            if (sameTopicExamples.isNotEmpty()) {
                sb.appendLine("أمثلة مؤكدة ($focusedTopic):")
                sameTopicExamples.forEach { ex ->
                    appendExampleLine(sb, ex)
                }
            }
        } else {
            val fileTopics = learnedTopics.filter { it.fromFile }
            val runtimeTopics = learnedTopics.filterNot { it.fromFile }

            if (fileTopics.isNotEmpty()) {
                sb.appendLine("دليل مخصّص (إن خرج السؤال عن مجاله، تجاوزه وأجب في المجال الجديد واكتبه في topic):")
                fileTopics.forEach { entry ->
                    sb.append("- ").append(entry.name)
                    if (entry.description.isNotBlank()) {
                        sb.append(": ").append(entry.description)
                    }
                    if (entry.answerFormat.isNotBlank()) {
                        sb.append(" | صيغة: ").append(entry.answerFormat)
                    }
                    if (entry.patterns.isNotEmpty()) {
                        sb.append(" | ").append(entry.patterns.take(3).joinToString("؛ "))
                    }
                    sb.appendLine()
                }
            }

            if (runtimeTopics.isNotEmpty()) {
                sb.appendLine("تصنيفات متعلّمة: ${runtimeTopics.take(5).joinToString("، ") { it.name }}")
            }

            if (learnedExamples.isNotEmpty()) {
                val recentCorrectionsAndConfirmed = learnedExamples
                    .sortedWith(compareByDescending<LearnedExample> { it.isCorrection }.thenByDescending { it.timestamp })
                    .take(MAX_GENERAL_FEW_SHOT)
                sb.appendLine("أمثلة مؤكدة:")
                recentCorrectionsAndConfirmed.forEach { ex ->
                    appendExampleLine(sb, ex)
                }
            }
        }

        synchronized(lock) {
            if (recentTurns.isNotEmpty()) {
                val dominant = getDominantTopic()
                val lastTwo = recentTurns.takeLast(2).joinToString(" ← ") { turn ->
                    if (turn.pattern.isNotBlank()) "${turn.topic} (${turn.pattern})" else turn.topic
                }
                sb.append("جلسة: ")
                if (dominant != "عام") {
                    sb.append("($dominant) ")
                }
                sb.append("[$lastTwo]")
            }
        }

        return sb.toString().trim()
    }

    private fun selectFewShotExamplesForTopic(
        topic: String,
        examples: List<LearnedExample>,
    ): List<LearnedExample> {
        val target = topic.trim()
        return examples
            .filter { it.topic.trim().equals(target, ignoreCase = true) }
            .sortedWith(compareByDescending<LearnedExample> { it.isCorrection }.thenByDescending { it.timestamp })
            .take(MAX_FOCUSED_FEW_SHOT)
    }

    private fun appendExampleLine(sb: StringBuilder, ex: LearnedExample) {
        sb.append("• [").append(ex.topic).append("] \"").append(ex.heard)
            .append("\" ← \"").append(ex.answer).append("\"")
        val rejected = ex.allRejected
        if (rejected.isNotEmpty()) {
            sb.append(" (مرفوض: ").append(rejected.joinToString("، ")).append(")")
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
        private const val MAX_SESSION_MEMORY = 3
        private const val MAX_FOCUSED_FEW_SHOT = 4
        private const val MAX_GENERAL_FEW_SHOT = 4
    }
}
