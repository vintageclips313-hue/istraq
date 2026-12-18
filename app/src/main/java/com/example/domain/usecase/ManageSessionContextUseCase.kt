package com.example.domain.usecase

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
                    topic = topic.ifBlank { "عام" },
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
    ): String {
        val sb = StringBuilder()

        val cleanedManual = manualTopic.trim()
        if (cleanedManual.isNotEmpty() && cleanedManual != PreferencesSnapshot.MODE_AUTO) {
            sb.appendLine("قاعدة إلزامية بأولوية قصوى: نوع الأسئلة المثبّت حالياً هو ($cleanedManual).")
            sb.appendLine("فسّر السؤال المسموع وابحث عنه في Google وأجب عليه حصراً ضمن نوع ($cleanedManual) دون تشتت إلى مجالات أخرى، وضع ($cleanedManual) في حقل topic.")
            sb.appendLine()
        }

        if (learnedTopics.isNotEmpty()) {
            sb.appendLine("دليل أنواع الأسئلة المتعلمة والمستوردة (استخدم هذه الأسماء وأساليب الطرح عند التصنيف والفهم):")
            learnedTopics.take(25).forEach { entry ->
                sb.append("- النوع: ").append(entry.name)
                if (entry.patterns.isNotEmpty()) {
                    sb.append(" | كيف يُسأل: ").append(entry.patterns.take(4).joinToString(" ، "))
                }
                sb.appendLine()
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
                sb.append("التسلسل: [$lastThree]. ")
                sb.append("تعلّم نمط الأسئلة من هذا السياق لتحديد النوع والإجابة بدقة.")
            }
        }

        return sb.toString().trim()
    }

    fun resetSession() {
        synchronized(lock) {
            recentTurns.clear()
            _sessionTurns.value = emptyList()
        }
    }

    companion object {
        private const val MAX_SESSION_MEMORY = 5
    }
}
