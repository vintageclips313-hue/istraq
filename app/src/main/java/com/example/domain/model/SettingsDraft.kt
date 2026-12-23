package com.example.domain.model

/**
 * Immutable snapshot of editable user settings submitted from SettingsScreen.
 * Replaces fragile 17-parameter callbacks with a single type-safe payload.
 */
data class SettingsDraft(
    val providerTier: ProviderTier = ProviderTier.FREE,
    val provider: AiProvider = AiProvider.OPENROUTER,
    val apiKey: String = "",
    val modelName: String = "",
    val customBaseUrl: String = "",
    val voiceInputMode: VoiceInputMode = VoiceInputMode.STT_FIRST,
    val screenCaptureMode: ScreenCaptureMode = ScreenCaptureMode.MEDIA_PROJECTION_SINGLE_FRAME,
    val showScreenshotInPill: Boolean = true,
    val pillScale: Float = 1f,
    val pillAlpha: Float = 0.96f,
    val removeHamza: Boolean = false,
    val riddlesModeEnabled: Boolean = false,
    val multiAnswerModeEnabled: Boolean = false,
    val useGoogleSearch: Boolean = true,
    val thinkingMode: ThinkingMode = ThinkingMode.AUTO_SMART,
    val autoStopOnSilence: Boolean = true,
    val manualTopic: String = "عام",
)
