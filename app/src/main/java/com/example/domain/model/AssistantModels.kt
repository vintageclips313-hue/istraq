package com.example.domain.model

import java.util.Locale

object ElapsedTimeFormatter {
    const val MAX_VALID_ELAPSED_MS = 300_000L

    fun sanitizeElapsedMs(elapsedMs: Long): Long {
        return if (elapsedMs in 0L..MAX_VALID_ELAPSED_MS) elapsedMs else -1L
    }

    fun formatSeconds(elapsedMs: Long, suffix: String = "ث"): String {
        if (elapsedMs < 0L || elapsedMs > MAX_VALID_ELAPSED_MS) return "—"
        return String.format(Locale.US, "%.1f %s", elapsedMs / 1000.0, suffix)
    }
}

enum class ProviderTier(
    val prefValue: String,
    val labelAr: String,
) {
    FREE("FREE", "مجاني"),
    PAID("PAID", "مدفوع");

    companion object {
        fun fromPref(value: String?): ProviderTier {
            val clean = value?.trim().orEmpty()
            return entries.firstOrNull { it.prefValue.equals(clean, ignoreCase = true) } ?: FREE
        }
    }
}

enum class AiProvider(
    val prefValue: String,
    val displayNameAr: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val suggestedModels: List<String>,
    val supportsDirectAudio: Boolean,
    val supportsVision: Boolean,
    val supportsWebSearch: Boolean,
    val supportsModelsFetch: Boolean,
    val isFreeTier: Boolean,
) {
    GEMINI(
        prefValue = "GEMINI",
        displayNameAr = "Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultModel = "gemini-4-hydrogen",
        suggestedModels = listOf(
            "gemini-4-hydrogen",
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
        ),
        supportsDirectAudio = true,
        supportsVision = true,
        supportsWebSearch = true,
        supportsModelsFetch = true,
        isFreeTier = true,
    ),
    OPENAI(
        prefValue = "OPENAI",
        displayNameAr = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        suggestedModels = listOf(
            "gpt-4o-mini",
            "gpt-4o",
            "gpt-4.1-mini",
            "gpt-4.1",
            "o4-mini",
        ),
        supportsDirectAudio = false,
        supportsVision = true,
        supportsWebSearch = false,
        supportsModelsFetch = true,
        isFreeTier = false,
    ),
    OPENROUTER(
        prefValue = "OPENROUTER",
        displayNameAr = "OpenRouter",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "openai/gpt-4o-mini",
        suggestedModels = listOf(
            "openai/gpt-4o-mini",
            "anthropic/claude-sonnet-4",
            "google/gemini-3.5-flash-lite",
            "meta-llama/llama-4-scout",
        ),
        supportsDirectAudio = false,
        supportsVision = true,
        supportsWebSearch = false,
        supportsModelsFetch = true,
        isFreeTier = true,
    ),
    GROQ(
        prefValue = "GROQ",
        displayNameAr = "Groq",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile",
        suggestedModels = listOf(
            "llama-3.3-70b-versatile",
            "meta-llama/llama-4-scout-17b-16e-instruct",
            "qwen/qwen3-32b",
            "openai/gpt-oss-120b",
        ),
        supportsDirectAudio = false,
        supportsVision = true,
        supportsWebSearch = false,
        supportsModelsFetch = true,
        isFreeTier = true,
    ),
    ANTHROPIC(
        prefValue = "ANTHROPIC",
        displayNameAr = "Anthropic",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        defaultModel = "claude-sonnet-4-20250514",
        suggestedModels = listOf(
            "claude-sonnet-4-20250514",
            "claude-3-7-sonnet-latest",
            "claude-3-5-haiku-latest",
        ),
        supportsDirectAudio = false,
        supportsVision = true,
        supportsWebSearch = false,
        supportsModelsFetch = false,
        isFreeTier = false,
    ),
    CUSTOM(
        prefValue = "CUSTOM",
        displayNameAr = "مخصّص",
        defaultBaseUrl = "",
        defaultModel = "gpt-4o-mini",
        suggestedModels = listOf("gpt-4o-mini", "llama-3.3-70b-instruct"),
        supportsDirectAudio = false,
        supportsVision = true,
        supportsWebSearch = false,
        supportsModelsFetch = true,
        isFreeTier = false,
    );

    companion object {
        fun fromPref(value: String?): AiProvider {
            val clean = value?.trim().orEmpty()
            return entries.firstOrNull { it.prefValue.equals(clean, ignoreCase = true) } ?: GEMINI
        }
    }
}

enum class VoiceInputMode(
    val prefValue: String,
    val labelAr: String,
    val subtitleAr: String,
) {
    STT_FIRST(
        prefValue = "STT_FIRST",
        labelAr = "تحويل الصوت إلى نص أولاً (STT)",
        subtitleAr = "تفريغ الكلام بالعربية ثم إرساله نصياً لأي مزوّد",
    ),
    DIRECT_AUDIO(
        prefValue = "DIRECT_AUDIO",
        labelAr = "إرسال الصوت مباشرة",
        subtitleAr = "إرسال الملف الصوتي مباشرة للمزوّدين الداعمين كـ Gemini",
    );

    companion object {
        fun fromPref(value: String?): VoiceInputMode {
            val clean = value?.trim().orEmpty()
            return entries.firstOrNull { it.prefValue.equals(clean, ignoreCase = true) } ?: STT_FIRST
        }
    }
}

data class LexiconStatus(
    val isLoaded: Boolean = false,
    val wordCount: Int = 0,
    val fileName: String = "",
    val isSeedLoaded: Boolean = true,
    val bundledEntryCount: Int = ArabicRareLexiconIndex.entryCount,
)

data class LexiconQueryHint(
    val candidates: List<String> = emptyList(),
    val matchedDefinitions: List<String> = emptyList(),
    val matchedCollocations: List<String> = emptyList(),
    val lookupElapsedMs: Long = 0L,
) {
    val isEmpty: Boolean
        get() = candidates.isEmpty() && matchedDefinitions.isEmpty() && matchedCollocations.isEmpty()
}

enum class ScreenCaptureMode(
    val prefValue: String,
    val labelAr: String,
    val subtitleAr: String,
) {
    ACCESSIBILITY_FIRST(
        prefValue = "ACCESSIBILITY_FIRST",
        labelAr = "تلقائي ذكي (إمكانية الوصول أولاً)",
        subtitleAr = "يستخدم إمكانية الوصول مباشرة، وإن لم تكن مفعّلة يطلب لقطة واحدة بمشاركة الشاشة",
    ),
    ACCESSIBILITY_ONLY(
        prefValue = "ACCESSIBILITY_ONLY",
        labelAr = "إمكانية الوصول فقط",
        subtitleAr = "يلتقط بضغطة واحدة عبر خدمة تسهيل الوصول دون نافذة مشاركة الشاشة",
    ),
    MEDIA_PROJECTION_SINGLE_FRAME(
        prefValue = "MEDIA_PROJECTION_SINGLE_FRAME",
        labelAr = "مشاركة الشاشة لمرة واحدة",
        subtitleAr = "يلتقط إطاراً واحداً ويحرر الجلسة فوراً دون إبقاء أيقونة تسجيل",
    );

    companion object {
        fun fromPref(value: String?): ScreenCaptureMode {
            val clean = value?.trim().orEmpty()
            return entries.firstOrNull { it.prefValue.equals(clean, ignoreCase = true) }
                ?: ACCESSIBILITY_FIRST
        }
    }
}

enum class ThinkingMode(val prefValue: String, val labelAr: String) {
    AUTO_SMART("AUTO_SMART", "تلقائي ذكي"),
    FAST("FAST", "سريع LOW"),
    MEDIUM("MEDIUM", "دقيق MEDIUM"),
    HIGH("HIGH", "عميق HIGH");

    companion object {
        fun fromPref(value: String?): ThinkingMode {
            val clean = value?.trim().orEmpty()
            return when {
                clean.equals("AUTO_SMART", ignoreCase = true) || clean.equals("AUTO", ignoreCase = true) -> AUTO_SMART
                clean.equals("FAST", ignoreCase = true) -> FAST
                clean.equals("MEDIUM", ignoreCase = true) || clean.equals("BALANCED", ignoreCase = true) -> MEDIUM
                clean.equals("HIGH", ignoreCase = true) || clean.equals("DEEP", ignoreCase = true) -> HIGH
                else -> AUTO_SMART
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
    val description: String = "",
    val answerFormat: String = "",
    val letterRule: String = "",
)

data class LearnedExample(
    val id: String,
    val heard: String,
    val topic: String,
    val answer: String,
    val wrongAnswer: String = "",
    val rejectedAnswers: List<String> = emptyList(),
    val isCorrection: Boolean = false,
    val timestamp: Long = 0L,
) {
    val allRejected: List<String>
        get() = (rejectedAnswers + wrongAnswer)
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != answer.trim() }
            .distinct()
}

data class TopicStyle(
    val topic: String,
    val accentHex: Long,
)

data class PreferencesSnapshot(
    val isOnboardingCompleted: Boolean = false,
    val isDarkTheme: Boolean = true,
    val removeHamza: Boolean = false,
    val riddlesModeEnabled: Boolean = false,
    val providerTier: ProviderTier = ProviderTier.FREE,
    val selectedProvider: AiProvider = AiProvider.GEMINI,
    val providerApiKeys: Map<AiProvider, String> = emptyMap(),
    val providerModels: Map<AiProvider, String> = emptyMap(),
    val customBaseUrl: String = "",
    val voiceInputMode: VoiceInputMode = VoiceInputMode.STT_FIRST,
    val screenCaptureMode: ScreenCaptureMode = ScreenCaptureMode.ACCESSIBILITY_FIRST,
    val showScreenshotInPill: Boolean = true,
    val pillScale: Float = 1.0f,
    val pillAlpha: Float = 0.94f,
    val manualTopic: String = MODE_AUTO,
    val useGoogleSearch: Boolean = true,
    val useLocalOcrForImages: Boolean = false,
    val thinkingMode: ThinkingMode = ThinkingMode.AUTO_SMART,
    val autoStopOnSilence: Boolean = true,
    val history: List<HistoryItem> = emptyList(),
    val learnedTopics: List<LearnedTopic> = emptyList(),
    val learnedExamples: List<LearnedExample> = emptyList(),
    val importedFileName: String = "",
    val importedGuideInstruction: String = "",
) {
    val activeApiKey: String
        get() = providerApiKeys[selectedProvider]?.trim().orEmpty()

    val activeModelName: String
        get() = providerModels[selectedProvider]?.trim().orEmpty().ifEmpty { selectedProvider.defaultModel }

    val activeBaseUrl: String
        get() = if (selectedProvider == AiProvider.CUSTOM) customBaseUrl.trim() else selectedProvider.defaultBaseUrl

    val hasImportedGuide: Boolean
        get() = importedFileName.isNotBlank() || learnedTopics.any { it.fromFile }

    val activeGuidePackLabel: String
        get() = importedFileName.substringBeforeLast('.').trim()

    fun whisperCredentials(): Pair<AiProvider, String>? {
        val groqKey = providerApiKeys[AiProvider.GROQ]?.trim().orEmpty()
        if (groqKey.isNotEmpty()) return AiProvider.GROQ to groqKey
        val openAiKey = providerApiKeys[AiProvider.OPENAI]?.trim().orEmpty()
        if (openAiKey.isNotEmpty()) return AiProvider.OPENAI to openAiKey
        return null
    }

    companion object {
        const val DEFAULT_MODEL = "gemini-4-hydrogen"
        const val FALLBACK_GEMINI_MODEL = "gemini-3.5-flash-lite"
        const val MODE_AUTO = "تلقائي"
        const val MAX_HISTORY = 10
        const val MAX_LEARNED_EXAMPLES = 200
    }
}

data class VoiceQueryResult(
    val answer: String,
    val topic: String,
    val questionPattern: String = "",
    val heard: String = "",
    val check: String = "",
    val alternatives: List<String> = emptyList(),
    val rejectedAnswers: List<String> = emptyList(),
    val elapsedMs: Long,
    val isError: Boolean,
    val technicalDetails: String = "",
    val modelUsed: String = "",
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
        val alternatives: List<String> = emptyList(),
        val elapsedMs: Long,
        val isError: Boolean,
        val technicalDetails: String = "",
    ) : AssistantOverlayState
}
