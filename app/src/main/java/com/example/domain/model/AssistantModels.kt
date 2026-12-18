package com.example.domain.model

enum class ThinkingMode(val prefValue: String, val labelAr: String) {
    FAST("FAST", "سريع LOW"),
    MEDIUM("MEDIUM", "دقيق MEDIUM"),
    HIGH("HIGH", "عميق HIGH");

    companion object {
        fun fromPref(value: String?): ThinkingMode {
            val clean = value?.trim().orEmpty()
            return when {
                clean.equals("FAST", ignoreCase = true) -> FAST
                clean.equals("MEDIUM", ignoreCase = true) || clean.equals("BALANCED", ignoreCase = true) -> MEDIUM
                clean.equals("HIGH", ignoreCase = true) || clean.equals("DEEP", ignoreCase = true) -> HIGH
                else -> HIGH
            }
        }
    }
}

data class HistoryItem(
    val topic: String,
    val answer: String,
    val elapsedMs: Long,
    val heard: String = "",
)

data class SessionTurn(
    val topic: String,
    val pattern: String,
    val answer: String,
    val heard: String = "",
)

data class LearnedTopic(
    val name: String,
    val patterns: List<String> = emptyList(),
    val hitCount: Int = 0,
    val fromFile: Boolean = false,
)

data class LearnedExample(
    val id: String,
    val heard: String,
    val topic: String,
    val answer: String,
    val wrongAnswer: String = "",
    val isCorrection: Boolean = false,
    val timestamp: Long = 0L,
)

data class TopicStyle(
    val topic: String,
    val accentHex: Long,
)

data class PreferencesSnapshot(
    val removeHamza: Boolean = false,
    val apiKey: String = "",
    val modelName: String = DEFAULT_MODEL,
    val manualTopic: String = MODE_AUTO,
    val useGoogleSearch: Boolean = true,
    val thinkingMode: ThinkingMode = ThinkingMode.HIGH,
    val autoStopOnSilence: Boolean = true,
    val history: List<HistoryItem> = emptyList(),
    val learnedTopics: List<LearnedTopic> = emptyList(),
    val learnedExamples: List<LearnedExample> = emptyList(),
    val importedFileName: String = "",
) {
    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
        const val MODE_AUTO = "تلقائي"
        const val MAX_HISTORY = 10
    }
}

data class VoiceQueryResult(
    val answer: String,
    val topic: String,
    val questionPattern: String = "",
    val heard: String = "",
    val check: String = "",
    val elapsedMs: Long,
    val isError: Boolean,
)

sealed interface AssistantOverlayState {
    data object Idle : AssistantOverlayState
    data object Recording : AssistantOverlayState
    data object CorrectionRecording : AssistantOverlayState
    data object Processing : AssistantOverlayState
    data class Result(
        val answer: String,
        val topic: String,
        val heard: String = "",
        val elapsedMs: Long,
        val isError: Boolean,
    ) : AssistantOverlayState
}
