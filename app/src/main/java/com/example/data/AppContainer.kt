package com.example.data

import android.content.Context
import android.os.SystemClock
import com.example.data.ai.AnthropicClient
import com.example.data.ai.GatewayRouter
import com.example.data.ai.GeminiClient
import com.example.data.ai.OpenAiCompatibleClient
import com.example.data.ai.WhisperAndGeminiSttEngine
import com.example.data.lexicon.ArabicLexiconRepositoryImpl
import com.example.data.riddles.RiddleRulesRepository
import com.example.domain.repository.PreferencesRepository
import com.example.domain.repository.VoiceAssistantGateway
import com.example.domain.usecase.ArabicLetterValidator
import com.example.domain.usecase.FormatArabicAnswerUseCase
import com.example.domain.usecase.ImportQuestionGuideUseCase
import com.example.domain.usecase.LearnedMemoryJsonUseCase
import com.example.domain.usecase.ManageSessionContextUseCase
import com.example.domain.usecase.ProcessVoiceQuestionUseCase
import com.example.media.ArabicOcrEngine
import com.example.media.OfflineArabicSttEngine
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object AppContainer {
    @Volatile
    private var initialized = false

    val overlayStateHolder: OverlayStateHolder = OverlayStateHolder()
    val sessionContextUseCase: ManageSessionContextUseCase = ManageSessionContextUseCase()
    val formatArabicAnswerUseCase: FormatArabicAnswerUseCase = FormatArabicAnswerUseCase()
    val importQuestionGuideUseCase: ImportQuestionGuideUseCase = ImportQuestionGuideUseCase()
    val learnedMemoryJsonUseCase: LearnedMemoryJsonUseCase = LearnedMemoryJsonUseCase()
    val arabicLetterValidator: ArabicLetterValidator = ArabicLetterValidator()

    private val sharedHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(28, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    lateinit var crashLogManager: CrashLogManager
        private set

    lateinit var preferencesRepository: PreferencesRepository
        private set

    lateinit var lexiconRepository: ArabicLexiconRepositoryImpl
        private set

    lateinit var arabicOcrEngine: ArabicOcrEngine
        private set

    lateinit var riddleRulesRepository: RiddleRulesRepository
        private set

    lateinit var offlineSttChecker: OfflineArabicSttEngine
        private set

    lateinit var voiceAssistantGateway: VoiceAssistantGateway
        private set

    lateinit var processVoiceQuestionUseCase: ProcessVoiceQuestionUseCase
        private set

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appCtx = context.applicationContext
            crashLogManager = CrashLogManager(appCtx).also {
                it.installUncaughtExceptionHandler()
            }
            val diagnosticLogger: (String) -> Unit = { entry ->
                crashLogManager.recordDiagnosticLine(entry)
            }
            lexiconRepository = ArabicLexiconRepositoryImpl(appCtx)
            arabicOcrEngine = ArabicOcrEngine(appCtx)
            riddleRulesRepository = RiddleRulesRepository(appCtx, onDiagnosticLog = diagnosticLogger)
            offlineSttChecker = OfflineArabicSttEngine(appCtx)
            val repo = PreferencesRepositoryImpl(appCtx)
            preferencesRepository = repo

            val geminiClient = GeminiClient(sharedHttpClient, onAttemptLog = diagnosticLogger)
            val openAiClient = OpenAiCompatibleClient(sharedHttpClient, onAttemptLog = diagnosticLogger)
            val anthropicClient = AnthropicClient(sharedHttpClient, onAttemptLog = diagnosticLogger)
            val sttEngine = WhisperAndGeminiSttEngine(
                whisperSttClient = WhisperSttClient(sharedHttpClient),
                geminiClient = geminiClient,
            )

            voiceAssistantGateway = GatewayRouter(
                geminiClient = geminiClient,
                openAiClient = openAiClient,
                anthropicClient = anthropicClient,
                sttEngine = sttEngine,
                letterValidator = arabicLetterValidator,
                lexiconLookup = { text, kind ->
                    lexiconRepository.queryForHint(spokenOrTopicText = text, constraintKind = kind)
                },
                onDiagnosticLog = diagnosticLogger,
                nowMs = { SystemClock.elapsedRealtime() },
            )

            processVoiceQuestionUseCase = ProcessVoiceQuestionUseCase(
                preferencesRepository = repo,
                voiceAssistantGateway = voiceAssistantGateway,
                sessionContextUseCase = sessionContextUseCase,
                formatArabicAnswerUseCase = formatArabicAnswerUseCase,
                arabicLexiconRepository = lexiconRepository,
                ocrTextExtractor = arabicOcrEngine,
                riddleRulesProvider = riddleRulesRepository,
            )
            initialized = true
        }
    }
}
