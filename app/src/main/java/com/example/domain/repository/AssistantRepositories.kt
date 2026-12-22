package com.example.domain.repository

import com.example.domain.model.AiProvider
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.LetterConstraintKind
import com.example.domain.model.LexiconQueryHint
import com.example.domain.model.LexiconStatus
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ProviderTier
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import com.example.domain.model.VoiceQueryResult
import kotlinx.coroutines.flow.StateFlow

interface PreferencesRepository {
    val state: StateFlow<PreferencesSnapshot>
    fun currentSnapshot(): PreferencesSnapshot

    fun setOnboardingCompleted(completed: Boolean)
    fun setDarkTheme(isDark: Boolean)
    fun setRemoveHamza(removeHamza: Boolean)
    fun setRiddlesModeEnabled(enabled: Boolean)
    fun setProviderTier(tier: ProviderTier)
    fun setManualTopic(topic: String)
    fun setUseGoogleSearch(enabled: Boolean)
    fun setThinkingMode(mode: ThinkingMode)
    fun setAutoStopOnSilence(enabled: Boolean)
    fun setVoiceInputMode(mode: VoiceInputMode)
    fun setScreenCaptureMode(mode: ScreenCaptureMode)
    fun setUseLocalOcrForImages(enabled: Boolean)
    fun setShowScreenshotInPill(enabled: Boolean)
    fun setPillScale(scale: Float)
    fun setPillAlpha(alpha: Float)

    fun setSelectedProvider(provider: AiProvider)
    fun saveProviderConfig(
        provider: AiProvider,
        apiKey: String,
        modelName: String,
        customBaseUrl: String = "",
    )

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
    suspend fun clearAllLocalData(): Boolean = true
}

interface ArabicLexiconRepository {
    val status: StateFlow<LexiconStatus>

    fun queryForHint(
        spokenOrTopicText: String,
        constraintKind: LetterConstraintKind? = null,
        seedWords: List<String> = emptyList(),
    ): LexiconQueryHint

    fun deleteLexicon()
}

interface OcrTextExtractor {
    fun isReady(): Boolean
    fun extractArabicText(imageBytes: ByteArray): Result<String>
}

data class AiRequestConfig(
    val provider: AiProvider = AiProvider.GEMINI,
    val apiKey: String = "",
    val modelName: String = AiProvider.GEMINI.defaultModel,
    val customBaseUrl: String = "",
    val useGoogleSearch: Boolean = true,
    val useLocalOcr: Boolean = false,
    val thinkingMode: ThinkingMode = ThinkingMode.AUTO_SMART,
    val voiceInputMode: VoiceInputMode = VoiceInputMode.STT_FIRST,
    val whisperProvider: AiProvider? = null,
    val whisperApiKey: String = "",
    val vocabularyHint: String = "",
    val activeTopicRuleText: String = "",
    val activeTopicLetterRule: String = "",
    val riddlesModeEnabled: Boolean = false,
    val matchedRiddleType: String = "disabled",
    val matchedRiddleFile: String = "disabled",
    val riddleHint: String = "",
    val systemInstruction: String = "",
    val lexiconCandidates: List<String> = emptyList(),
    val lexiconDefinitions: List<String> = emptyList(),
    val lexiconCollocations: List<String> = emptyList(),
)

interface VoiceAssistantGateway {
    suspend fun askFromAudio(
        audioBytes: ByteArray,
        contextHint: String,
        config: AiRequestConfig,
        onPartialAnswer: ((String) -> Unit)? = null,
    ): VoiceQueryResult

    suspend fun askFromText(
        spokenText: String,
        contextHint: String,
        config: AiRequestConfig,
        onPartialAnswer: ((String) -> Unit)? = null,
    ): VoiceQueryResult

    suspend fun askFromImage(
        imageBytes: ByteArray,
        contextHint: String,
        config: AiRequestConfig,
        onPartialAnswer: ((String) -> Unit)? = null,
    ): VoiceQueryResult

    suspend fun askMultiModal(
        images: List<ByteArray>,
        audioBytes: ByteArray? = null,
        contextHint: String,
        config: AiRequestConfig,
        onPartialAnswer: ((String) -> Unit)? = null,
    ): VoiceQueryResult {
        val validImages = images.filter { it.isNotEmpty() }
        return when {
            validImages.isNotEmpty() -> askFromImage(validImages.first(), contextHint, config, onPartialAnswer)
            audioBytes != null && audioBytes.isNotEmpty() -> askFromAudio(audioBytes, contextHint, config, onPartialAnswer)
            else -> askFromText(contextHint.ifBlank { "حلّل الطلب" }, contextHint, config, onPartialAnswer)
        }
    }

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
