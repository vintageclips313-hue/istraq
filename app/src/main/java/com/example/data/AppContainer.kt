package com.example.data

import android.content.Context
import com.example.domain.model.AssistantOverlayState
import com.example.domain.repository.PreferencesRepository
import com.example.domain.repository.VoiceAssistantGateway
import com.example.domain.usecase.ArabicLetterValidator
import com.example.domain.usecase.FormatArabicAnswerUseCase
import com.example.domain.usecase.ImportQuestionGuideUseCase
import com.example.domain.usecase.LearnedMemoryJsonUseCase
import com.example.domain.usecase.ManageSessionContextUseCase
import com.example.domain.usecase.ProcessVoiceQuestionUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AppContainer {
    @Volatile
    private var initialized = false

    lateinit var preferencesRepository: PreferencesRepository
        private set

    val sessionContextUseCase: ManageSessionContextUseCase = ManageSessionContextUseCase()
    val formatArabicAnswerUseCase: FormatArabicAnswerUseCase = FormatArabicAnswerUseCase()
    val importQuestionGuideUseCase: ImportQuestionGuideUseCase = ImportQuestionGuideUseCase()
    val learnedMemoryJsonUseCase: LearnedMemoryJsonUseCase = LearnedMemoryJsonUseCase()
    val arabicLetterValidator: ArabicLetterValidator = ArabicLetterValidator()
    val voiceAssistantGateway: VoiceAssistantGateway by lazy {
        HybridVoiceAssistantGateway(arabicLetterValidator)
    }

    lateinit var processVoiceQuestionUseCase: ProcessVoiceQuestionUseCase
        private set

    private val _overlayState = MutableStateFlow<AssistantOverlayState>(AssistantOverlayState.Idle)
    val overlayState: StateFlow<AssistantOverlayState> = _overlayState.asStateFlow()

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val repo = PreferencesRepositoryImpl(context.applicationContext)
            preferencesRepository = repo
            processVoiceQuestionUseCase = ProcessVoiceQuestionUseCase(
                preferencesRepository = repo,
                voiceAssistantGateway = voiceAssistantGateway,
                sessionContextUseCase = sessionContextUseCase,
                formatArabicAnswerUseCase = formatArabicAnswerUseCase,
            )
            initialized = true
        }
    }

    fun updateOverlayState(state: AssistantOverlayState) {
        _overlayState.value = state
    }
}
