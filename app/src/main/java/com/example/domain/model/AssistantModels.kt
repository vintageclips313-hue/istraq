package com.example.domain.model

enum class ThinkingMode(val prefValue: String, val labelAr: String) {
    FAST("FAST", "سريع"),
    BALANCED("BALANCED", "دقيق مع بحث"),
    DEEP("DEEP", "تفكير عميق");

    companion object {
        fun fromPref(value: String?): ThinkingMode =
            entries.firstOrNull { it.prefValue.equals(value?.trim(), ignoreCase = true) } ?: BALANCED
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
    val thinkingMode: ThinkingMode = ThinkingMode.BALANCED,
    val history: List<HistoryItem> = emptyList(),
    val learnedTopics: List<LearnedTopic> = emptyList(),
    val importedFileName: String = "",
) {
    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
        const val MODE_AUTO = "تلقائي"
        const val MAX_HISTORY = 5
    }
}

data class VoiceQueryResult(
    val answer: String,
    val topic: String,
    val questionPattern: String = "",
    val heard: String = "",
    val elapsedMs: Long,
    val isError: Boolean,
)

sealed interface AssistantOverlayState {
    data object Idle : AssistantOverlayState
    data object Recording : AssistantOverlayState
    data object Processing : AssistantOverlayState
    data class Result(
        val answer: String,
        val topic: String,
        val heard: String = "",
        val elapsedMs: Long,
        val isError: Boolean,
    ) : AssistantOverlayState
}
