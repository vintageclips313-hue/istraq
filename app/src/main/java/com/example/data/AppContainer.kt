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
import com.example.data.account.AccountRepositoryImpl
import com.example.data.account.CloudSyncEngine
import com.example.data.account.FirebaseCredentialAuthBackend
import com.example.data.account.UnconfiguredRemoteAuthBackend
import com.example.data.account.UserSyncSettingsRepository
import com.example.data.local.IstraqDatabase
import com.example.data.security.SessionTokenCipherStore
import com.example.domain.repository.AccountRepository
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

    lateinit var accountRepository: AccountRepository
        private set

    lateinit var accountRepositoryImpl: AccountRepositoryImpl
        private set

    var firebaseAuthBackend: FirebaseCredentialAuthBackend? = null
        private set

    var userSyncSettingsRepository: UserSyncSettingsRepository? = null
        private set

    var cloudSyncEngine: CloudSyncEngine? = null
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

            val sessionTokenStore = SessionTokenCipherStore(appCtx)
            val useFirebaseAuth = FirebaseCredentialAuthBackend.isAvailable(appCtx)
            val settingsRepo = if (useFirebaseAuth) UserSyncSettingsRepository(appCtx) else null
            userSyncSettingsRepository = settingsRepo
            val syncEngine = if (useFirebaseAuth && settingsRepo != null) {
                CloudSyncEngine(
                    context = appCtx,
                    dao = IstraqDatabase.getInstance(appCtx).istraqDao(),
                    prefsRepo = repo,
                    settingsRepo = settingsRepo,
                )
            } else {
                null
            }
            cloudSyncEngine = syncEngine
            val fbBackend = if (useFirebaseAuth && syncEngine != null) {
                FirebaseCredentialAuthBackend(
                    appContext = appCtx,
                    onCloudWipe = { uid -> syncEngine.deleteAllUserCloudData(uid) },
                )
            } else {
                null
            }
            firebaseAuthBackend = fbBackend
            val selectedBackend = fbBackend ?: UnconfiguredRemoteAuthBackend()

            val repoImpl = AccountRepositoryImpl(
                backend = selectedBackend,
                tokenStore = sessionTokenStore,
                onLocalDataWipe = {
                    val prefsCleared = repo.clearAllLocalData()
                    runCatching { lexiconRepository.deleteLexicon() }
                    runCatching { crashLogManager.clearCrashLog() }
                    runCatching { sessionContextUseCase.resetSession() }
                    prefsCleared
                },
                isCloudSessionPresent = {
                    fbBackend?.currentAuthenticatedOutcome() != null
                },
            )
            fbBackend?.currentAuthenticatedOutcome()?.let { active ->
                repoImpl.restoreActiveSession(active)
                syncEngine?.onSignedIn(active.user.userId)
            }
            accountRepositoryImpl = repoImpl
            accountRepository = repoImpl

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
