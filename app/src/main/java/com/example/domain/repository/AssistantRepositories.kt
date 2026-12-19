package com.example.domain.repository

import com.example.domain.model.AiProvider
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import com.example.domain.model.VoiceQueryResult
import kotlinx.coroutines.flow.StateFlow

interface PreferencesRepository {
    val state: StateFlow<PreferencesSnapshot>
    fun currentSnapshot(): PreferencesSnapshot

    fun setRemoveHamza(removeHamza: Boolean)
    fun setManualTopic(topic: String)
    fun setUseGoogleSearch(enabled: Boolean)
    fun setThinkingMode(mode: ThinkingMode)
    fun setAutoStopOnSilence(enabled: Boolean)
    fun setVoiceInputMode(mode: VoiceInputMode)
    fun setShowScreenshotInPill(enabled: Boolean)
    fun setScreenCaptureMode(mode: ScreenCaptureMode)

    fun setSelectedProvider(provider: AiProvider)
    fun saveProviderConfig(
        provider: AiProvider,
        apiKey: String,
        modelName: String,
        customBaseUrl: String = "",
    )

    // Kept for backwards convenience with single-provider callers
    fun saveApiSettings(apiKey: String, modelName: String) {
        val current = currentSnapshot()
        saveProviderConfig(
            provider = current.selectedProvider,
            apiKey = apiKey,
            modelName = modelName,
            customBaseUrl = current.customBaseUrl,
        )
    }

    fun addHistoryItem(item: HistoryItem)
    fun clearHistory()

    fun mergeImportedTopics(
        topics: List<LearnedTopic>,
        fileName: String,
        guideInstruction: String = "",
    )

    fun recordLearnedQuestion(topic: String, pattern: String)
    fun clearLearnedTopics()

    fun addLearnedExample(example: LearnedExample)
    fun updateLearnedExample(example: LearnedExample)
    fun deleteLearnedExample(id: String)
    fun mergeLearnedExamples(examples: List<LearnedExample>)
    fun clearLearnedExamples()
}

data class AiRequestConfig(
    val provider: AiProvider = AiProvider.GEMINI,
    val apiKey: String = "",
    val modelName: String = AiProvider.GEMINI.defaultModel,
    val customBaseUrl: String = "",
    val useGoogleSearch: Boolean = true,
    val thinkingMode: ThinkingMode = ThinkingMode.HIGH,
    val voiceInputMode: VoiceInputMode = VoiceInputMode.DIRECT_AUDIO,
    val whisperProvider: AiProvider? = null,
    val whisperApiKey: String = "",
    val vocabularyHint: String = "",
    val activeTopicRuleText: String = "",
    val activeTopicLetterRule: String = "",
)

interface VoiceAssistantGateway {
    suspend fun askFromAudio(
        audioBytes: ByteArray,
        contextHint: String,
        config: AiRequestConfig,
    ): VoiceQueryResult

    suspend fun askFromText(
        spokenText: String,
        contextHint: String,
        config: AiRequestConfig,
    ): VoiceQueryResult

    suspend fun askFromImage(
        imageBytes: ByteArray,
        contextHint: String,
        config: AiRequestConfig,
    ): VoiceQueryResult

    suspend fun extractSpokenAnswerOnly(
        audioBytes: ByteArray,
        topic: String,
        heardQuestion: String,
        config: AiRequestConfig,
    ): VoiceQueryResult

    suspend fun fetchAvailableModels(
        provider: AiProvider,
        apiKey: String,
        customBaseUrl: String = "",
    ): Result<List<String>>

    suspend fun testConnection(
        provider: AiProvider,
        apiKey: String,
        modelName: String,
        customBaseUrl: String = "",
    ): Result<String>
}
