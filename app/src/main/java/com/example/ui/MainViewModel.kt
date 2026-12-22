package com.example.ui

import android.Manifest
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppContainer
import com.example.domain.model.AiProvider
import com.example.domain.model.AuthErrorCode
import com.example.domain.model.AuthOperationResult
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.LexiconStatus
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ProviderTier
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.SessionState
import com.example.domain.model.SessionTurn
import com.example.domain.model.ThinkingMode
import com.example.domain.model.UserErrorSanitizer
import com.example.domain.model.VoiceInputMode
import com.example.domain.model.VoiceQueryResult
import com.example.domain.sync.SyncPreferences
import com.example.domain.sync.SyncUiState
import com.example.domain.usecase.ManageSessionContextUseCase
import com.example.media.AudioRecorderHelper
import com.example.media.OfflineArabicSttEngine
import com.example.service.FloatingAssistantService
import com.example.service.IstraqAccessibilityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class PermissionsUiState(
    val hasMic: Boolean = false,
    val hasNotification: Boolean = true,
    val hasOverlay: Boolean = false,
) {
    val allCoreGranted: Boolean get() = hasMic && hasOverlay
}

sealed interface ConnectionTestUiState {
    data object Idle : ConnectionTestUiState
    data object Testing : ConnectionTestUiState
    data class Success(val message: String) : ConnectionTestUiState
    data class Error(val message: String) : ConnectionTestUiState
}

data class MainUiState(
    val permissions: PermissionsUiState = PermissionsUiState(),
    val isServiceRunning: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val removeHamza: Boolean = false,
    val isDarkTheme: Boolean = true,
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
    val manualTopic: String = PreferencesSnapshot.MODE_AUTO,
    val useGoogleSearch: Boolean = true,
    val useLocalOcrForImages: Boolean = false,
    val thinkingMode: ThinkingMode = ThinkingMode.AUTO_SMART,
    val autoStopOnSilence: Boolean = true,
    val history: List<HistoryItem> = emptyList(),
    val learnedTopics: List<LearnedTopic> = emptyList(),
    val learnedExamples: List<LearnedExample> = emptyList(),
    val importedFileName: String = "",
    val importedGuideInstruction: String = "",
    val sessionTurns: List<SessionTurn> = emptyList(),
    val dominantTopic: String = "عام",
    val lexiconStatus: LexiconStatus = LexiconStatus(),
    val lastCrashLog: String = "",
    val voskReady: Boolean = false,
    val tessOcrReady: Boolean = false,
    val isAnalyzingImage: Boolean = false,
    val imageAnalysisResult: VoiceQueryResult? = null,
    val streamingImageAnswer: String = "",
    val hasPendingImage: Boolean = false,
    val pendingImageBytes: ByteArray? = null,
    val extraDiscussionImages: List<ByteArray> = emptyList(),
    val isRecordingDiscussionVoice: Boolean = false,
    val isRecordingPendingVoice: Boolean = false,
    val discussionVoiceMessage: String = "",
    val isOnboardingCompleted: Boolean = true,
    val showOnboardingReplay: Boolean = false,
) {
    val activeGuideLabel: String
        get() = importedFileName.substringBeforeLast('.').trim().ifEmpty { "عام" }
}

data class ImportResult(
    val success: Boolean,
    val count: Int = 0,
    val fileName: String = "",
    val errorMessage: String = "",
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    init {
        AppContainer.ensureInitialized(application)
    }

    private val prefsRepo = AppContainer.preferencesRepository
    private val lexiconRepo = AppContainer.lexiconRepository
    private val crashLogManager = AppContainer.crashLogManager
    private val overlayStateHolder = AppContainer.overlayStateHolder
    private val importGuideUseCase = AppContainer.importQuestionGuideUseCase
    private val memoryJsonUseCase = AppContainer.learnedMemoryJsonUseCase
    private val gateway = AppContainer.voiceAssistantGateway
    private val processUseCase = AppContainer.processVoiceQuestionUseCase
    private val ocrEngine = AppContainer.arabicOcrEngine
    private val offlineSttChecker = AppContainer.offlineSttChecker
    val sessionContextUseCase: ManageSessionContextUseCase = AppContainer.sessionContextUseCase

    private val _permissions = MutableStateFlow(readPermissions(application))
    private val _lastCrashLog = MutableStateFlow(crashLogManager.readCrashLog())
    private val _voskReady = MutableStateFlow(offlineSttChecker.isVoskModelAvailable())
    private val _tessOcrReady = MutableStateFlow(ocrEngine.isReady())
    private val _isAnalyzingImage = MutableStateFlow(false)
    private val _imageAnalysisResult = MutableStateFlow<VoiceQueryResult?>(null)
    private val _streamingImageAnswer = MutableStateFlow("")
    private val _pendingImageBytes = MutableStateFlow<ByteArray?>(null)
    private val _extraDiscussionImages = MutableStateFlow<List<ByteArray>>(emptyList())
    private val _isRecordingDiscussionVoice = MutableStateFlow(false)
    private val _isRecordingPendingVoice = MutableStateFlow(false)
    private val _discussionVoiceMessage = MutableStateFlow("")
    private var lastAnalyzedImageBytes: ByteArray? = null
    private val _showOnboardingReplay = MutableStateFlow(false)

    private val discussionSttEngine by lazy { OfflineArabicSttEngine(getApplication()) }
    private val discussionAudioRecorder by lazy { AudioRecorderHelper(getApplication()) }
    private var discussionUsingStt: Boolean = false
    private var pendingUsingStt: Boolean = false

    init {
        viewModelScope.launch(Dispatchers.IO) {
            ocrEngine.warmUpTrainedDataIfPresent()
            _tessOcrReady.value = ocrEngine.isReady()
        }
    }

    private val _fetchedModels = MutableStateFlow<List<String>>(emptyList())
    val fetchedModels: StateFlow<List<String>> = _fetchedModels.asStateFlow()

    val accountSessionState: StateFlow<SessionState> = AppContainer.accountRepository.sessionState
    val accountBackendLabel: String
        get() = AppContainer.accountRepository.backendMode.arabicLabel
    val isGoogleSignInAvailable: Boolean
        get() = AppContainer.firebaseAuthBackend != null

    private val _isAccountBusy = MutableStateFlow(false)
    val isAccountBusy: StateFlow<Boolean> = _isAccountBusy.asStateFlow()

    private val _accountActionMessage = MutableStateFlow<String?>(null)
    val accountActionMessage: StateFlow<String?> = _accountActionMessage.asStateFlow()

    private val _requiresReauthForDelete = MutableStateFlow(false)
    val requiresReauthForDelete: StateFlow<Boolean> = _requiresReauthForDelete.asStateFlow()

    private val fallbackSyncPrefs = MutableStateFlow(SyncPreferences())
    val syncPreferences: StateFlow<SyncPreferences> =
        AppContainer.cloudSyncEngine?.syncPreferences ?: fallbackSyncPrefs.asStateFlow()

    private val fallbackSyncUiState = MutableStateFlow(SyncUiState())
    val syncUiState: StateFlow<SyncUiState> =
        AppContainer.cloudSyncEngine?.syncUiState ?: fallbackSyncUiState.asStateFlow()

    private val _isFetchingModels = MutableStateFlow(false)
    val isFetchingModels: StateFlow<Boolean> = _isFetchingModels.asStateFlow()

    private val _connectionTestState = MutableStateFlow<ConnectionTestUiState>(ConnectionTestUiState.Idle)
    val connectionTestState: StateFlow<ConnectionTestUiState> = _connectionTestState.asStateFlow()

    private val runtimeFlagsFlow = combine(
        _permissions,
        overlayStateHolder.isFloatingServiceRunning,
        overlayStateHolder.isAccessibilityConnected,
        lexiconRepo.status,
        _lastCrashLog,
    ) { permissions, isRunning, isAccessibility, lexStatus, crashLog ->
        RuntimeBundle(
            permissions = permissions,
            isRunning = isRunning,
            isAccessibility = isAccessibility || IstraqAccessibilityService.isConnected,
            lexiconStatus = lexStatus,
            crashLog = crashLog,
        )
    }

    private val engineFlagsFlow = combine(
        _voskReady,
        _tessOcrReady,
        _isAnalyzingImage,
        _imageAnalysisResult,
        _showOnboardingReplay,
    ) { voskReady, tessReady, analyzing, imageRes, replay ->
        EngineBundle(
            voskReady = voskReady,
            tessOcrReady = tessReady,
            isAnalyzingImage = analyzing,
            imageAnalysisResult = imageRes,
            showOnboardingReplay = replay,
        )
    }

    private val imageDiscussFlow = combine(
        _pendingImageBytes,
        _streamingImageAnswer,
        _extraDiscussionImages,
        _isRecordingDiscussionVoice,
        _discussionVoiceMessage,
    ) { pendingBytes, streaming, extraImages, recordingDiscuss, voiceMsg ->
        ImageDiscussBundle(
            pendingBytes = pendingBytes,
            streamingAnswer = streaming,
            extraImages = extraImages,
            isRecordingDiscussion = recordingDiscuss,
            voiceMessage = voiceMsg,
        )
    }

    val uiState: StateFlow<MainUiState> = combine(
        runtimeFlagsFlow,
        engineFlagsFlow,
        imageDiscussFlow,
        _isRecordingPendingVoice,
        prefsRepo.state,
    ) { runtime, engine, imageDiscuss, recordingPending, snapshot ->
        val turns = sessionContextUseCase.sessionTurns.value
        MainUiState(
            permissions = runtime.permissions,
            isServiceRunning = runtime.isRunning,
            isAccessibilityEnabled = runtime.isAccessibility,
            isDarkTheme = snapshot.isDarkTheme,
            removeHamza = snapshot.removeHamza,
            riddlesModeEnabled = snapshot.riddlesModeEnabled,
            providerTier = snapshot.providerTier,
            selectedProvider = snapshot.selectedProvider,
            providerApiKeys = snapshot.providerApiKeys,
            providerModels = snapshot.providerModels,
            customBaseUrl = snapshot.customBaseUrl,
            voiceInputMode = snapshot.voiceInputMode,
            screenCaptureMode = snapshot.screenCaptureMode,
            showScreenshotInPill = snapshot.showScreenshotInPill,
            pillScale = snapshot.pillScale,
            pillAlpha = snapshot.pillAlpha,
            manualTopic = snapshot.manualTopic,
            useGoogleSearch = snapshot.useGoogleSearch,
            useLocalOcrForImages = snapshot.useLocalOcrForImages,
            thinkingMode = snapshot.thinkingMode,
            autoStopOnSilence = snapshot.autoStopOnSilence,
            history = snapshot.history,
            learnedTopics = snapshot.learnedTopics,
            learnedExamples = snapshot.learnedExamples,
            importedFileName = snapshot.importedFileName,
            importedGuideInstruction = snapshot.importedGuideInstruction,
            sessionTurns = turns,
            dominantTopic = sessionContextUseCase.getDominantTopic(),
            lexiconStatus = runtime.lexiconStatus,
            lastCrashLog = runtime.crashLog,
            voskReady = engine.voskReady,
            tessOcrReady = engine.tessOcrReady,
            isAnalyzingImage = engine.isAnalyzingImage,
            imageAnalysisResult = engine.imageAnalysisResult,
            streamingImageAnswer = imageDiscuss.streamingAnswer,
            hasPendingImage = imageDiscuss.pendingBytes != null && imageDiscuss.pendingBytes.isNotEmpty(),
            pendingImageBytes = imageDiscuss.pendingBytes,
            extraDiscussionImages = imageDiscuss.extraImages,
            isRecordingDiscussionVoice = imageDiscuss.isRecordingDiscussion,
            isRecordingPendingVoice = recordingPending,
            discussionVoiceMessage = imageDiscuss.voiceMessage,
            isOnboardingCompleted = snapshot.isOnboardingCompleted,
            showOnboardingReplay = engine.showOnboardingReplay,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = buildInitialState(application),
    )

    private data class RuntimeBundle(
        val permissions: PermissionsUiState,
        val isRunning: Boolean,
        val isAccessibility: Boolean,
        val lexiconStatus: LexiconStatus,
        val crashLog: String,
    )

    private data class EngineBundle(
        val voskReady: Boolean,
        val tessOcrReady: Boolean,
        val isAnalyzingImage: Boolean,
        val imageAnalysisResult: VoiceQueryResult?,
        val showOnboardingReplay: Boolean,
    )

    private data class ImageDiscussBundle(
        val pendingBytes: ByteArray?,
        val streamingAnswer: String,
        val extraImages: List<ByteArray>,
        val isRecordingDiscussion: Boolean,
        val voiceMessage: String,
    )

    private fun buildInitialState(app: Application): MainUiState {
        val snap = prefsRepo.currentSnapshot()
        return MainUiState(
            permissions = readPermissions(app),
            isServiceRunning = overlayStateHolder.isFloatingRunning,
            isAccessibilityEnabled = overlayStateHolder.isAccessibilityConnected.value || IstraqAccessibilityService.isConnected,
            isDarkTheme = snap.isDarkTheme,
            removeHamza = snap.removeHamza,
            riddlesModeEnabled = snap.riddlesModeEnabled,
            providerTier = snap.providerTier,
            selectedProvider = snap.selectedProvider,
            providerApiKeys = snap.providerApiKeys,
            providerModels = snap.providerModels,
            customBaseUrl = snap.customBaseUrl,
            voiceInputMode = snap.voiceInputMode,
            screenCaptureMode = snap.screenCaptureMode,
            showScreenshotInPill = snap.showScreenshotInPill,
            pillScale = snap.pillScale,
            pillAlpha = snap.pillAlpha,
            manualTopic = snap.manualTopic,
            useGoogleSearch = snap.useGoogleSearch,
            useLocalOcrForImages = snap.useLocalOcrForImages,
            thinkingMode = snap.thinkingMode,
            autoStopOnSilence = snap.autoStopOnSilence,
            history = snap.history,
            learnedTopics = snap.learnedTopics,
            learnedExamples = snap.learnedExamples,
            importedFileName = snap.importedFileName,
            importedGuideInstruction = snap.importedGuideInstruction,
            sessionTurns = sessionContextUseCase.sessionTurns.value,
            dominantTopic = sessionContextUseCase.getDominantTopic(),
            lexiconStatus = lexiconRepo.status.value,
            lastCrashLog = crashLogManager.readCrashLog(),
            voskReady = offlineSttChecker.isVoskModelAvailable(),
            tessOcrReady = ocrEngine.isReady(),
            isOnboardingCompleted = snap.isOnboardingCompleted,
            showOnboardingReplay = false,
        )
    }

    fun refreshPermissions() {
        _permissions.value = readPermissions(getApplication())
        overlayStateHolder.setAccessibilityConnected(IstraqAccessibilityService.isConnected)
        _lastCrashLog.value = crashLogManager.readCrashLog()
        _voskReady.value = offlineSttChecker.isVoskModelAvailable()
        _tessOcrReady.value = ocrEngine.isReady()
    }

    fun completeOnboarding() {
        prefsRepo.setOnboardingCompleted(true)
        _showOnboardingReplay.value = false
    }

    fun openOnboardingReplay() {
        viewModelScope.launch(Dispatchers.IO) {
            ocrEngine.warmUpTrainedDataIfPresent()
            _tessOcrReady.value = ocrEngine.isReady()
        }
        _showOnboardingReplay.value = true
    }

    fun saveOnboardingProviderConfig(
        tier: ProviderTier,
        provider: AiProvider,
        apiKey: String,
        customBaseUrl: String,
    ) {
        val snap = prefsRepo.currentSnapshot()
        val model = snap.providerModels[provider]?.ifBlank { provider.defaultModel }
            ?: provider.defaultModel
        prefsRepo.setProviderTier(tier)
        prefsRepo.saveProviderConfig(
            provider = provider,
            apiKey = apiKey.trim(),
            modelName = model,
            customBaseUrl = if (provider == AiProvider.CUSTOM) customBaseUrl.trim() else snap.customBaseUrl,
        )
    }

    fun readClipboardText(): String {
        val app = getApplication<Application>()
        return runCatching {
            val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(app)?.toString().orEmpty()
        }.getOrDefault("")
    }

    fun clearCrashLog() {
        crashLogManager.clearCrashLog()
        _lastCrashLog.value = ""
    }

    fun prepareImageForAnalysis(uri: Uri) {
        if (_isAnalyzingImage.value) return
        _imageAnalysisResult.value = null
        _streamingImageAnswer.value = ""
        viewModelScope.launch {
            try {
                val jpegBytes = withContext(Dispatchers.IO) { decodeAndCompressImageUri(uri) }
                if (jpegBytes == null || jpegBytes.isEmpty()) {
                    _pendingImageBytes.value = null
                    _imageAnalysisResult.value = VoiceQueryResult(
                        answer = "تعذر قراءة الصورة المختارة",
                        topic = "تنبيه",
                        elapsedMs = 0L,
                        isError = true,
                    )
                    return@launch
                }
                _pendingImageBytes.value = jpegBytes
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                crashLogManager.recordNonFatal("MainViewModel.prepareImageForAnalysis", t)
                _pendingImageBytes.value = null
                _imageAnalysisResult.value = VoiceQueryResult(
                    answer = "تعذر قراءة الصورة المختارة",
                    topic = "تنبيه",
                    elapsedMs = 0L,
                    isError = true,
                    technicalDetails = t.localizedMessage.orEmpty(),
                )
            }
        }
    }

    fun cancelPendingImage() {
        _pendingImageBytes.value = null
        _streamingImageAnswer.value = ""
    }

    fun submitPendingImage(discussionNote: String) {
        val jpegBytes = _pendingImageBytes.value ?: return
        if (_isAnalyzingImage.value) return
        lastAnalyzedImageBytes = jpegBytes
        _pendingImageBytes.value = null
        _isAnalyzingImage.value = true
        _imageAnalysisResult.value = null
        _streamingImageAnswer.value = ""
        viewModelScope.launch {
            try {
                val result = processUseCase.processImage(
                    imageBytes = jpegBytes,
                    discussionNote = discussionNote.trim(),
                    onPartialAnswer = { chunk ->
                        val clean = chunk.trim()
                        if (clean.isNotEmpty()) {
                            val removeHamza = prefsRepo.currentSnapshot().removeHamza
                            _streamingImageAnswer.value = AppContainer.formatArabicAnswerUseCase(clean, removeHamza)
                        }
                    },
                )
                if (!result.isError && result.answer.isNotBlank()) {
                    copyTextToClipboard(result.answer)
                }
                _imageAnalysisResult.value = result
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                crashLogManager.recordNonFatal("MainViewModel.submitPendingImage", t)
                val snap = prefsRepo.currentSnapshot()
                val err = UserErrorSanitizer.fromThrowable(
                    t = t,
                    providerLabel = snap.selectedProvider.displayNameAr,
                    modelName = snap.activeModelName,
                    fallbackMessage = "تعذر تحليل الصورة",
                )
                _imageAnalysisResult.value = VoiceQueryResult(
                    answer = err.userMessage,
                    topic = "تنبيه",
                    elapsedMs = 0L,
                    isError = true,
                    technicalDetails = err.technicalDetails,
                )
            } finally {
                _streamingImageAnswer.value = ""
                _isAnalyzingImage.value = false
            }
        }
    }

    fun addExtraDiscussionImage(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val jpegBytes = withContext(Dispatchers.IO) { decodeAndCompressImageUri(uri) }
                if (jpegBytes != null && jpegBytes.isNotEmpty()) {
                    _extraDiscussionImages.value = (_extraDiscussionImages.value + jpegBytes).take(3)
                    _discussionVoiceMessage.value = ""
                } else {
                    _discussionVoiceMessage.value = "تعذر إرفاق الصورة"
                }
            }.onFailure { err ->
                crashLogManager.recordNonFatal("MainViewModel.addExtraDiscussionImage", err)
                _discussionVoiceMessage.value = "تعذر إرفاق الصورة"
            }
        }
    }

    fun removeExtraDiscussionImage(index: Int) {
        val current = _extraDiscussionImages.value
        if (index in current.indices) {
            _extraDiscussionImages.value = current.filterIndexed { i, _ -> i != index }
        }
    }

    fun togglePendingImageVoiceRecording(onTranscribed: (String) -> Unit) {
        if (_isRecordingPendingVoice.value) {
            if (pendingUsingStt) {
                discussionSttEngine.stopListening()
            } else {
                discussionAudioRecorder.cancelAndDelete()
                _isRecordingPendingVoice.value = false
            }
            return
        }
        val app = getApplication<Application>()
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            _discussionVoiceMessage.value = "اسمح بصلاحية الميكروفون للتحدث"
            return
        }
        _discussionVoiceMessage.value = ""
        val snap = prefsRepo.currentSnapshot()
        val vocabHint = sessionContextUseCase.buildVocabularyHint(
            learnedTopics = snap.learnedTopics,
            learnedExamples = snap.learnedExamples,
            guidePackName = snap.activeGuidePackLabel,
        )
        val started = discussionSttEngine.startListening(
            vocabularyHint = vocabHint,
            preferVosk = true,
            onFinalResult = { spokenText ->
                _isRecordingPendingVoice.value = false
                pendingUsingStt = false
                val clean = spokenText.trim()
                if (clean.isNotEmpty()) onTranscribed(clean)
            },
            onError = { errMsg ->
                _isRecordingPendingVoice.value = false
                pendingUsingStt = false
                _discussionVoiceMessage.value = UserErrorSanitizer.classifyRawMessage(errMsg, "تعذر التعرف على الصوت")
            },
        )
        if (started) {
            pendingUsingStt = true
            _isRecordingPendingVoice.value = true
        } else {
            _discussionVoiceMessage.value = "تعذر تشغيل الميكروفون"
        }
    }

    fun toggleDiscussionVoiceRecording() {
        if (_isAnalyzingImage.value) return
        if (_isRecordingDiscussionVoice.value) {
            if (discussionUsingStt) {
                discussionSttEngine.stopListening()
            } else {
                val file = discussionAudioRecorder.stopAndGetFile()
                _isRecordingDiscussionVoice.value = false
                if (file != null) {
                    viewModelScope.launch {
                        try {
                            val bytes = withContext(Dispatchers.IO) { file.readBytes() }
                            if (bytes.isNotEmpty()) {
                                discussImageResult(discussionNote = "", audioBytes = bytes)
                            }
                        } finally {
                            discussionAudioRecorder.deleteFile(file)
                        }
                    }
                }
            }
            return
        }

        val app = getApplication<Application>()
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            _discussionVoiceMessage.value = "اسمح بصلاحية الميكروفون للمناقشة الصوتية"
            return
        }
        _discussionVoiceMessage.value = ""
        val snap = prefsRepo.currentSnapshot()
        val needsStt = snap.voiceInputMode == VoiceInputMode.STT_FIRST || !snap.selectedProvider.supportsDirectAudio
        val hasWhisper = snap.whisperCredentials() != null

        if (needsStt && !hasWhisper && discussionSttEngine.isOfflineOrFallbackAvailable()) {
            val vocabHint = sessionContextUseCase.buildVocabularyHint(
                learnedTopics = snap.learnedTopics,
                learnedExamples = snap.learnedExamples,
                guidePackName = snap.activeGuidePackLabel,
            )
            val started = discussionSttEngine.startListening(
                vocabularyHint = vocabHint,
                preferVosk = true,
                onFinalResult = { spokenText ->
                    discussionUsingStt = false
                    _isRecordingDiscussionVoice.value = false
                    val clean = spokenText.trim()
                    if (clean.isNotEmpty()) {
                        discussImageResult(discussionNote = clean)
                    } else {
                        _discussionVoiceMessage.value = "لم يتم التقاط كلام واضح"
                    }
                },
                onError = { errMsg ->
                    discussionUsingStt = false
                    _isRecordingDiscussionVoice.value = false
                    _discussionVoiceMessage.value = UserErrorSanitizer.classifyRawMessage(errMsg, "تعذر التعرف على الصوت")
                },
            )
            if (started) {
                discussionUsingStt = true
                _isRecordingDiscussionVoice.value = true
                return
            }
        }

        discussionUsingStt = false
        val started = discussionAudioRecorder.startRecording()
        if (started) {
            _isRecordingDiscussionVoice.value = true
        } else {
            _discussionVoiceMessage.value = "تعذر تشغيل الميكروفون"
        }
    }

    fun discussImageResult(discussionNote: String, audioBytes: ByteArray? = null) {
        val current = _imageAnalysisResult.value ?: return
        val cleanNote = discussionNote.trim()
        val extraImgs = _extraDiscussionImages.value
        val hasAudio = audioBytes != null && audioBytes.isNotEmpty()
        if (cleanNote.isEmpty() && !hasAudio && extraImgs.isEmpty()) return
        if (_isAnalyzingImage.value) return
        _discussionVoiceMessage.value = ""
        _extraDiscussionImages.value = emptyList()
        _isAnalyzingImage.value = true
        _streamingImageAnswer.value = ""
        viewModelScope.launch {
            try {
                val result = processUseCase.discussAnswer(
                    previousQuestion = current.heard,
                    previousAnswer = current.answer,
                    discussionNote = cleanNote,
                    imageBytes = lastAnalyzedImageBytes,
                    extraImages = extraImgs,
                    discussionAudioBytes = audioBytes,
                    onPartialAnswer = { chunk ->
                        val clean = chunk.trim()
                        if (clean.isNotEmpty()) {
                            val removeHamza = prefsRepo.currentSnapshot().removeHamza
                            _streamingImageAnswer.value = AppContainer.formatArabicAnswerUseCase(clean, removeHamza)
                        }
                    },
                )
                if (!result.isError && result.answer.isNotBlank()) {
                    copyTextToClipboard(result.answer)
                }
                _imageAnalysisResult.value = result
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                crashLogManager.recordNonFatal("MainViewModel.discussImageResult", t)
                val snap = prefsRepo.currentSnapshot()
                val err = UserErrorSanitizer.fromThrowable(
                    t = t,
                    providerLabel = snap.selectedProvider.displayNameAr,
                    modelName = snap.activeModelName,
                    fallbackMessage = "تعذر إعادة الإجابة",
                )
                _imageAnalysisResult.value = VoiceQueryResult(
                    answer = err.userMessage,
                    topic = "تنبيه",
                    heard = current.heard,
                    elapsedMs = 0L,
                    isError = true,
                    technicalDetails = err.technicalDetails,
                )
            } finally {
                _streamingImageAnswer.value = ""
                _isAnalyzingImage.value = false
            }
        }
    }

    fun dismissImageAnalysisResult() {
        discussionSttEngine.cancel()
        discussionAudioRecorder.cancelAndDelete()
        _isRecordingDiscussionVoice.value = false
        _isRecordingPendingVoice.value = false
        _extraDiscussionImages.value = emptyList()
        _discussionVoiceMessage.value = ""
        _imageAnalysisResult.value = null
        _streamingImageAnswer.value = ""
        lastAnalyzedImageBytes = null
    }

    override fun onCleared() {
        runCatching { discussionSttEngine.release() }
        runCatching { discussionAudioRecorder.cancelAndDelete() }
        super.onCleared()
    }

    fun importTessTrainedDataFromUri(uri: Uri, onComplete: (Result<Boolean>) -> Unit) {
        viewModelScope.launch {
            val res = ocrEngine.importTrainedDataFromUri(uri)
            _tessOcrReady.value = ocrEngine.isReady()
            onComplete(res)
        }
    }

    private fun decodeAndCompressImageUri(uri: Uri): ByteArray? {
        val resolver = getApplication<Application>().contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (bounds.outWidth / sampleSize > 1400 || bounds.outHeight / sampleSize > 1400) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = resolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, decodeOpts)
        } ?: return null

        return try {
            val maxSide = maxOf(bitmap.width, bitmap.height)
            val scaled = if (maxSide > 1400) {
                val ratio = 1400f / maxSide.toFloat()
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * ratio).toInt().coerceAtLeast(1),
                    (bitmap.height * ratio).toInt().coerceAtLeast(1),
                    true,
                )
            } else {
                bitmap
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
            if (scaled !== bitmap) runCatching { scaled.recycle() }
            runCatching { bitmap.recycle() }
            out.toByteArray()
        } catch (t: Throwable) {
            runCatching { bitmap.recycle() }
            throw t
        }
    }

    fun importLexiconFromUri(uri: Uri, onComplete: (Result<LexiconStatus>) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val fileName = resolveFileName(app, uri)
            val result = lexiconRepo.importFromUri(uri, fileName)
            onComplete(result)
        }
    }

    fun deleteLexicon() {
        lexiconRepo.deleteLexicon()
    }

    fun selectMode(mode: String) {
        prefsRepo.setManualTopic(mode)
    }

    fun clearHistoryAndResetContext() {
        prefsRepo.clearHistory()
        sessionContextUseCase.resetSession()
        prefsRepo.setManualTopic(PreferencesSnapshot.MODE_AUTO)
    }

    fun clearLearnedTopics() {
        prefsRepo.clearLearnedTopics()
        sessionContextUseCase.resetSession()
    }

    fun updateLearnedExample(example: LearnedExample) {
        prefsRepo.updateLearnedExample(example)
    }

    fun deleteLearnedExample(id: String) {
        prefsRepo.deleteLearnedExample(id)
    }

    fun clearLearnedExamples() {
        prefsRepo.clearLearnedExamples()
    }

    fun clearAccountActionMessage() {
        _accountActionMessage.value = null
    }

    fun signInWithGoogle(activityContext: Context, onResult: ((String) -> Unit)? = null) {
        val backend = AppContainer.firebaseAuthBackend
        if (backend == null) {
            val msg = "خدمة حساب Google غير مُعدّة حالياً. جميع الميزات المحلية تعمل دون حساب."
            _accountActionMessage.value = msg
            onResult?.invoke(msg)
            return
        }
        if (_isAccountBusy.value) return
        viewModelScope.launch {
            _isAccountBusy.value = true
            _accountActionMessage.value = null
            _requiresReauthForDelete.value = false
            try {
                val rawResult = backend.signInWithGoogle(activityContext)
                when (val applied = AppContainer.accountRepositoryImpl.applyExternalOutcome(rawResult)) {
                    is AuthOperationResult.Success -> {
                        val active = applied.data as? SessionState.Active
                        if (active != null) {
                            AppContainer.cloudSyncEngine?.onSignedIn(active.user.userId)
                        }
                        val msg = "تم تسجيل الدخول بنجاح."
                        _accountActionMessage.value = msg
                        onResult?.invoke(msg)
                    }
                    is AuthOperationResult.Failure -> {
                        _accountActionMessage.value = applied.error.arabicMessage
                        onResult?.invoke(applied.error.arabicMessage)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isAccountBusy.value = false
            }
        }
    }

    fun signOutAccount(onResult: ((String) -> Unit)? = null) {
        if (_isAccountBusy.value) return
        viewModelScope.launch {
            _isAccountBusy.value = true
            _requiresReauthForDelete.value = false
            try {
                AppContainer.cloudSyncEngine?.onSignedOut()
                AppContainer.accountRepository.signOut()
                val msg = "تم تسجيل الخروج ومسح حالة الجلسة."
                _accountActionMessage.value = msg
                onResult?.invoke(msg)
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isAccountBusy.value = false
            }
        }
    }

    fun updateSyncPreferences(updated: SyncPreferences) {
        AppContainer.cloudSyncEngine?.updateSyncPreferences(updated)
    }

    fun syncNow(onResult: ((String) -> Unit)? = null) {
        val engine = AppContainer.cloudSyncEngine ?: run {
            val msg = "المزامنة السحابية غير مُعدّة حالياً."
            onResult?.invoke(msg)
            return
        }
        viewModelScope.launch {
            val res = engine.syncNow(allowOnAccountMismatch = false)
            val msg = if (res.isSuccess) {
                engine.syncUiState.value.message.ifBlank { "تمت المزامنة." }
            } else {
                engine.syncUiState.value.message.ifBlank { "تعذّرت المزامنة." }
            }
            onResult?.invoke(msg)
        }
    }

    fun restoreFromCloud(onResult: ((String) -> Unit)? = null) {
        val engine = AppContainer.cloudSyncEngine ?: run {
            val msg = "الاستعادة السحابية غير مُعدّة حالياً."
            onResult?.invoke(msg)
            return
        }
        viewModelScope.launch {
            val res = engine.restoreFromCloud()
            val msg = res.getOrElse {
                engine.syncUiState.value.message.ifBlank { "تعذّرت الاستعادة من السحابة." }
            }
            onResult?.invoke(msg)
        }
    }

    /**
     * Deletes ONLY local data on this device without deleting the remote Firebase account or cloud docs.
     */
    fun deleteAllLocalData(onResult: ((Boolean) -> Unit)? = null) {
        viewModelScope.launch {
            AppContainer.cloudSyncEngine?.stopRealtimeListeners()
            val prefsCleared = prefsRepo.clearAllLocalData()
            runCatching { lexiconRepo.deleteLexicon() }
            runCatching { crashLogManager.clearCrashLog() }
            runCatching { sessionContextUseCase.resetSession() }
            _lastCrashLog.value = crashLogManager.readCrashLog()
            _accountActionMessage.value = if (prefsCleared) {
                "تم حذف جميع البيانات المحلية من هذا الجهاز."
            } else {
                "تعذّر حذف جزء من البيانات المحلية."
            }
            onResult?.invoke(prefsCleared)
        }
    }

    /**
     * Real fail-closed account deletion: deletes ALL cloud docs first, then Firebase Auth user,
     * then wipes local data only after both remote operations succeed.
     */
    fun deleteAccountAndAllData(onResult: ((String) -> Unit)? = null) {
        if (_isAccountBusy.value) return
        viewModelScope.launch {
            _isAccountBusy.value = true
            _accountActionMessage.value = null
            try {
                AppContainer.cloudSyncEngine?.stopRealtimeListeners()
                val res = AppContainer.accountRepository.deleteAccountAndData(
                    reAuthPassword = null,
                    deleteLocalData = true,
                )
                _lastCrashLog.value = crashLogManager.readCrashLog()
                when (res) {
                    is AuthOperationResult.Success -> {
                        _requiresReauthForDelete.value = false
                        AppContainer.cloudSyncEngine?.onSignedOut()
                        val msg = "تم حذف الحساب وجميع البيانات السحابية والمحلية."
                        _accountActionMessage.value = msg
                        onResult?.invoke(msg)
                    }
                    is AuthOperationResult.Failure -> {
                        val needsReauth = (res.error.code == AuthErrorCode.REAUTH_REQUIRED)
                        _requiresReauthForDelete.value = needsReauth
                        AppContainer.cloudSyncEngine?.markDeletionPending(needsReauth)
                        _accountActionMessage.value = res.error.arabicMessage
                        onResult?.invoke(res.error.arabicMessage)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isAccountBusy.value = false
            }
        }
    }

    fun reauthenticateAndDeleteAccount(activityContext: Context, onResult: ((String) -> Unit)? = null) {
        val backend = AppContainer.firebaseAuthBackend ?: return
        if (_isAccountBusy.value) return
        viewModelScope.launch {
            _isAccountBusy.value = true
            try {
                when (val reauth = backend.reauthenticateWithGoogle(activityContext)) {
                    is AuthOperationResult.Failure -> {
                        _accountActionMessage.value = reauth.error.arabicMessage
                        onResult?.invoke(reauth.error.arabicMessage)
                    }
                    is AuthOperationResult.Success -> {
                        _isAccountBusy.value = false
                        deleteAccountAndAllData(onResult)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isAccountBusy.value = false
            }
        }
    }

    fun exportLearnedMemoryToUri(uri: Uri): Int {
        val app = getApplication<Application>()
        return try {
            val examples = prefsRepo.currentSnapshot().learnedExamples
            val json = memoryJsonUseCase.exportToJson(examples)
            app.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                it.write(json)
            } ?: return -1
            examples.size
        } catch (_: Exception) {
            -1
        }
    }

    fun importLearnedMemoryFromUri(uri: Uri): ImportResult {
        val app = getApplication<Application>()
        return try {
            val fileName = com.example.domain.security.InputValidation.sanitizeDisplayFileName(
                resolveFileName(app, uri),
                fallback = "memory.json",
            )
            val content = app.contentResolver.openInputStream(uri)?.use { stream ->
                com.example.domain.security.InputValidation.readTextBounded(
                    stream,
                    com.example.domain.security.InputValidation.MAX_MEMORY_JSON_BYTES,
                )
            }.orEmpty()
            val parsed = memoryJsonUseCase.importFromJson(content)
            if (parsed.isEmpty()) {
                ImportResult(success = false)
            } else {
                prefsRepo.mergeLearnedExamples(parsed)
                ImportResult(success = true, count = parsed.size, fileName = fileName)
            }
        } catch (limit: com.example.domain.security.InputValidation.SizeLimitExceededException) {
            ImportResult(success = false, errorMessage = limit.message.orEmpty())
        } catch (_: Exception) {
            ImportResult(success = false)
        }
    }

    fun importQuestionGuideFromUri(uri: Uri): ImportResult {
        val app = getApplication<Application>()
        return try {
            val fileName = com.example.domain.security.InputValidation.sanitizeDisplayFileName(
                resolveFileName(app, uri),
                fallback = "guide.json",
            )
            val content = app.contentResolver.openInputStream(uri)?.use { stream ->
                com.example.domain.security.InputValidation.readTextBounded(
                    stream,
                    com.example.domain.security.InputValidation.MAX_GUIDE_JSON_BYTES,
                )
            }.orEmpty()
            val fallbackTitle = fileName.substringBeforeLast('.').ifBlank { "حزمة مخصّصة" }
            val packResult = importGuideUseCase.parseJsonPackStrict(
                rawContent = content,
                fileName = fileName,
                fallbackTitle = fallbackTitle,
            )
            packResult.fold(
                onSuccess = { pack ->
                    prefsRepo.mergeImportedTopics(
                        topics = pack.topics,
                        fileName = pack.packName.ifBlank { fileName },
                        guideInstruction = pack.systemInstruction,
                    )
                    ImportResult(
                        success = true,
                        count = pack.topics.size,
                        fileName = pack.packName.ifBlank { fileName },
                    )
                },
                onFailure = { err ->
                    ImportResult(
                        success = false,
                        fileName = fileName,
                        errorMessage = err.localizedMessage ?: "صيغة الملف غير مدعومة، يُقبل ملف .json فقط",
                    )
                },
            )
        } catch (limit: com.example.domain.security.InputValidation.SizeLimitExceededException) {
            ImportResult(
                success = false,
                errorMessage = limit.message.orEmpty(),
            )
        } catch (_: Exception) {
            ImportResult(
                success = false,
                errorMessage = "تعذر قراءة ملف JSON المحدد",
            )
        }
    }

    fun fetchModels(provider: AiProvider, apiKey: String, customBaseUrl: String) {
        viewModelScope.launch {
            _isFetchingModels.value = true
            val result = gateway.fetchAvailableModels(provider, apiKey, customBaseUrl)
            _fetchedModels.value = result.getOrDefault(provider.suggestedModels)
            _isFetchingModels.value = false
        }
    }

    fun testConnection(provider: AiProvider, apiKey: String, modelName: String, customBaseUrl: String) {
        viewModelScope.launch {
            _connectionTestState.value = ConnectionTestUiState.Testing
            val res = gateway.testConnection(provider, apiKey, modelName, customBaseUrl)
            _connectionTestState.value = res.fold(
                onSuccess = { msg -> ConnectionTestUiState.Success(msg) },
                onFailure = { err ->
                    ConnectionTestUiState.Error(err.localizedMessage ?: "فشل اختبار الاتصال")
                },
            )
        }
    }

    fun clearConnectionTest() {
        _connectionTestState.value = ConnectionTestUiState.Idle
        _fetchedModels.value = emptyList()
    }

    fun saveAllSettings(
        providerTier: ProviderTier,
        provider: AiProvider,
        apiKey: String,
        modelName: String,
        customBaseUrl: String,
        voiceInputMode: VoiceInputMode,
        screenCaptureMode: ScreenCaptureMode,
        showScreenshotInPill: Boolean,
        pillScale: Float,
        pillAlpha: Float,
        removeHamza: Boolean,
        riddlesModeEnabled: Boolean,
        useGoogleSearch: Boolean,
        useLocalOcrForImages: Boolean,
        thinkingMode: ThinkingMode,
        autoStopOnSilence: Boolean,
        manualTopic: String,
    ) {
        prefsRepo.setProviderTier(providerTier)
        prefsRepo.saveProviderConfig(
            provider = provider,
            apiKey = apiKey,
            modelName = modelName,
            customBaseUrl = customBaseUrl,
        )
        prefsRepo.setVoiceInputMode(voiceInputMode)
        prefsRepo.setScreenCaptureMode(screenCaptureMode)
        prefsRepo.setShowScreenshotInPill(showScreenshotInPill)
        prefsRepo.setPillScale(pillScale)
        prefsRepo.setPillAlpha(pillAlpha)
        prefsRepo.setRemoveHamza(removeHamza)
        prefsRepo.setRiddlesModeEnabled(riddlesModeEnabled)
        prefsRepo.setUseGoogleSearch(useGoogleSearch)
        prefsRepo.setUseLocalOcrForImages(useLocalOcrForImages)
        prefsRepo.setThinkingMode(thinkingMode)
        prefsRepo.setAutoStopOnSilence(autoStopOnSilence)
        prefsRepo.setManualTopic(manualTopic)
    }

    fun setDarkTheme(isDark: Boolean) {
        prefsRepo.setDarkTheme(isDark)
    }

    fun copyTextToClipboard(text: String) {
        val app = getApplication<Application>()
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("istraq_text", text))
    }

    fun startFloatingService() {
        val app = getApplication<Application>()
        ContextCompat.startForegroundService(app, Intent(app, FloatingAssistantService::class.java))
    }

    fun stopFloatingService() {
        val app = getApplication<Application>()
        app.stopService(Intent(app, FloatingAssistantService::class.java))
    }

    private fun resolveFileName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIdx != -1 && cursor.moveToFirst()) {
                val name = cursor.getString(nameIdx)
                if (!name.isNullOrBlank()) return name
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "ملف" } ?: "ملف"
    }

    private fun readPermissions(context: Context): PermissionsUiState {
        val mic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val overlay = Settings.canDrawOverlays(context)
        return PermissionsUiState(
            hasMic = mic,
            hasNotification = notif,
            hasOverlay = overlay,
        )
    }
}
