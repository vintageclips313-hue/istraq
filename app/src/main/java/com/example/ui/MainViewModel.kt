package com.example.ui

import android.Manifest
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ProviderTier
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.SettingsDraft
import com.example.domain.model.SessionState
import com.example.domain.model.SessionTurn
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import com.example.domain.sync.SyncPreferences
import com.example.domain.sync.SyncUiState
import com.example.domain.usecase.ManageSessionContextUseCase
import com.example.service.FloatingAssistantService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
    val isDarkTheme: Boolean = false,
    val riddlesModeEnabled: Boolean = false,
    val multiAnswerModeEnabled: Boolean = false,
    val providerTier: ProviderTier = ProviderTier.FREE,
    val selectedProvider: AiProvider = AiProvider.OPENROUTER,
    val providerApiKeys: Map<AiProvider, String> = emptyMap(),
    val providerModels: Map<AiProvider, String> = emptyMap(),
    val providerFetchedModels: Map<AiProvider, List<String>> = emptyMap(),
    val providerModelsFetchedAtMs: Map<AiProvider, Long> = emptyMap(),
    val customBaseUrl: String = "",
    val voiceInputMode: VoiceInputMode = VoiceInputMode.STT_FIRST,
    val screenCaptureMode: ScreenCaptureMode = ScreenCaptureMode.MEDIA_PROJECTION_SINGLE_FRAME,
    val showScreenshotInPill: Boolean = true,
    val pillScale: Float = 1.0f,
    val pillAlpha: Float = 0.94f,
    val manualTopic: String = PreferencesSnapshot.MODE_AUTO,
    val useGoogleSearch: Boolean = true,
    val thinkingMode: ThinkingMode = ThinkingMode.AUTO_SMART,
    val autoStopOnSilence: Boolean = true,
    val history: List<HistoryItem> = emptyList(),
    val learnedTopics: List<LearnedTopic> = emptyList(),
    val learnedExamples: List<LearnedExample> = emptyList(),
    val importedFileName: String = "",
    val importedGuideInstruction: String = "",
    val sessionTurns: List<SessionTurn> = emptyList(),
    val dominantTopic: String = "عام",
    val lastCrashLog: String = "",
    val voskReady: Boolean = false,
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
    private val crashLogManager = AppContainer.crashLogManager
    private val overlayStateHolder = AppContainer.overlayStateHolder
    private val importGuideUseCase = AppContainer.importQuestionGuideUseCase
    private val memoryJsonUseCase = AppContainer.learnedMemoryJsonUseCase
    private val gateway = AppContainer.voiceAssistantGateway
    private val offlineSttChecker = AppContainer.offlineSttChecker
    val sessionContextUseCase: ManageSessionContextUseCase = AppContainer.sessionContextUseCase

    private val _permissions = MutableStateFlow(readPermissions(application))
    private val _lastCrashLog = MutableStateFlow(crashLogManager.readCrashLog())
    private val _voskReady = MutableStateFlow(offlineSttChecker.isVoskModelAvailable())
    private val _showOnboardingReplay = MutableStateFlow(false)

    private val _fetchedModels = MutableStateFlow<List<String>>(emptyList())
    val fetchedModels: StateFlow<List<String>> = _fetchedModels.asStateFlow()

    private val _modelsFetchError = MutableStateFlow<String?>(null)
    val modelsFetchError: StateFlow<String?> = _modelsFetchError.asStateFlow()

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
        _lastCrashLog,
    ) { permissions, isRunning, crashLog ->
        RuntimeBundle(
            permissions = permissions,
            isRunning = isRunning,
            isAccessibility = false,
            crashLog = crashLog,
        )
    }

    val uiState: StateFlow<MainUiState> = combine(
        runtimeFlagsFlow,
        _voskReady,
        _showOnboardingReplay,
        prefsRepo.state,
    ) { runtime, voskReady, replay, snapshot ->
        val turns = sessionContextUseCase.sessionTurns.value
        MainUiState(
            permissions = runtime.permissions,
            isServiceRunning = runtime.isRunning,
            isAccessibilityEnabled = runtime.isAccessibility,
            isDarkTheme = snapshot.isDarkTheme,
            removeHamza = snapshot.removeHamza,
            riddlesModeEnabled = snapshot.riddlesModeEnabled,
            multiAnswerModeEnabled = snapshot.multiAnswerModeEnabled,
            providerTier = snapshot.providerTier,
            selectedProvider = snapshot.selectedProvider,
            providerApiKeys = snapshot.providerApiKeys,
            providerModels = snapshot.providerModels,
            providerFetchedModels = snapshot.providerFetchedModels,
            providerModelsFetchedAtMs = snapshot.providerModelsFetchedAtMs,
            customBaseUrl = snapshot.customBaseUrl,
            voiceInputMode = snapshot.voiceInputMode,
            screenCaptureMode = snapshot.screenCaptureMode,
            showScreenshotInPill = snapshot.showScreenshotInPill,
            pillScale = snapshot.pillScale,
            pillAlpha = snapshot.pillAlpha,
            manualTopic = snapshot.manualTopic,
            useGoogleSearch = snapshot.useGoogleSearch,
            thinkingMode = snapshot.thinkingMode,
            autoStopOnSilence = snapshot.autoStopOnSilence,
            history = snapshot.history,
            learnedTopics = snapshot.learnedTopics,
            learnedExamples = snapshot.learnedExamples,
            importedFileName = snapshot.importedFileName,
            importedGuideInstruction = snapshot.importedGuideInstruction,
            sessionTurns = turns,
            dominantTopic = sessionContextUseCase.getDominantTopic(),
            lastCrashLog = runtime.crashLog,
            voskReady = voskReady,
            isOnboardingCompleted = snapshot.isOnboardingCompleted,
            showOnboardingReplay = replay,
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
        val crashLog: String,
    )

    private fun buildInitialState(app: Application): MainUiState {
        val snap = prefsRepo.currentSnapshot()
        return MainUiState(
            permissions = readPermissions(app),
            isServiceRunning = overlayStateHolder.isFloatingRunning,
            isAccessibilityEnabled = false,
            isDarkTheme = snap.isDarkTheme,
            removeHamza = snap.removeHamza,
            riddlesModeEnabled = snap.riddlesModeEnabled,
            multiAnswerModeEnabled = snap.multiAnswerModeEnabled,
            providerTier = snap.providerTier,
            selectedProvider = snap.selectedProvider,
            providerApiKeys = snap.providerApiKeys,
            providerModels = snap.providerModels,
            providerFetchedModels = snap.providerFetchedModels,
            providerModelsFetchedAtMs = snap.providerModelsFetchedAtMs,
            customBaseUrl = snap.customBaseUrl,
            voiceInputMode = snap.voiceInputMode,
            screenCaptureMode = snap.screenCaptureMode,
            showScreenshotInPill = snap.showScreenshotInPill,
            pillScale = snap.pillScale,
            pillAlpha = snap.pillAlpha,
            manualTopic = snap.manualTopic,
            useGoogleSearch = snap.useGoogleSearch,
            thinkingMode = snap.thinkingMode,
            autoStopOnSilence = snap.autoStopOnSilence,
            history = snap.history,
            learnedTopics = snap.learnedTopics,
            learnedExamples = snap.learnedExamples,
            importedFileName = snap.importedFileName,
            importedGuideInstruction = snap.importedGuideInstruction,
            sessionTurns = sessionContextUseCase.sessionTurns.value,
            dominantTopic = sessionContextUseCase.getDominantTopic(),
            lastCrashLog = crashLogManager.readCrashLog(),
            voskReady = offlineSttChecker.isVoskModelAvailable(),
            isOnboardingCompleted = snap.isOnboardingCompleted,
            showOnboardingReplay = false,
        )
    }

    fun refreshPermissions() {
        _permissions.value = readPermissions(getApplication())
        overlayStateHolder.setAccessibilityConnected(false)
        _lastCrashLog.value = crashLogManager.readCrashLog()
        _voskReady.value = offlineSttChecker.isVoskModelAvailable()
    }

    fun completeOnboarding() {
        prefsRepo.setOnboardingCompleted(true)
        _showOnboardingReplay.value = false
    }

    fun openOnboardingReplay() {
        _showOnboardingReplay.value = true
    }

    fun saveOnboardingProviderConfig(
        tier: ProviderTier,
        provider: AiProvider,
        apiKey: String,
        customBaseUrl: String,
    ) {
        val snap = prefsRepo.currentSnapshot()
        val model = if (provider == AiProvider.GEMINI) {
            snap.providerModels[provider]?.trim().orEmpty()
        } else {
            snap.providerModels[provider]?.ifBlank { provider.defaultModel }
                ?: provider.defaultModel
        }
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
            _modelsFetchError.value = null
            val result = gateway.fetchAvailableModels(provider, apiKey, customBaseUrl)
            result.fold(
                onSuccess = { models ->
                    val fetchedAtMs = System.currentTimeMillis()
                    prefsRepo.saveFetchedModels(provider, models, fetchedAtMs)
                    _fetchedModels.value = models
                    _modelsFetchError.value = null
                },
                onFailure = { err ->
                    _fetchedModels.value = emptyList()
                    _modelsFetchError.value = err.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "تعذر جلب النماذج من المزوّد"
                },
            )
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
        _modelsFetchError.value = null
        _fetchedModels.value = emptyList()
    }

    fun saveSettings(draft: SettingsDraft) {
        saveAllSettings(
            providerTier = draft.providerTier,
            provider = draft.provider,
            apiKey = draft.apiKey,
            modelName = draft.modelName,
            customBaseUrl = draft.customBaseUrl,
            voiceInputMode = draft.voiceInputMode,
            screenCaptureMode = draft.screenCaptureMode,
            showScreenshotInPill = draft.showScreenshotInPill,
            pillScale = draft.pillScale,
            pillAlpha = draft.pillAlpha,
            removeHamza = draft.removeHamza,
            riddlesModeEnabled = draft.riddlesModeEnabled,
            multiAnswerModeEnabled = draft.multiAnswerModeEnabled,
            useGoogleSearch = draft.useGoogleSearch,
            thinkingMode = draft.thinkingMode,
            autoStopOnSilence = draft.autoStopOnSilence,
            manualTopic = draft.manualTopic,
        )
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
        multiAnswerModeEnabled: Boolean = prefsRepo.currentSnapshot().multiAnswerModeEnabled,
        useGoogleSearch: Boolean,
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
        prefsRepo.setScreenCaptureMode(ScreenCaptureMode.MEDIA_PROJECTION_SINGLE_FRAME)
        prefsRepo.setShowScreenshotInPill(showScreenshotInPill)
        prefsRepo.setPillScale(pillScale)
        prefsRepo.setPillAlpha(pillAlpha)
        prefsRepo.setRemoveHamza(removeHamza)
        prefsRepo.setRiddlesModeEnabled(riddlesModeEnabled)
        prefsRepo.setMultiAnswerModeEnabled(multiAnswerModeEnabled)
        prefsRepo.setUseGoogleSearch(useGoogleSearch)
        prefsRepo.setThinkingMode(thinkingMode)
        prefsRepo.setAutoStopOnSilence(autoStopOnSilence)
        prefsRepo.setManualTopic(manualTopic)
    }

    fun setRiddlesModeEnabled(enabled: Boolean) {
        prefsRepo.setRiddlesModeEnabled(enabled)
    }

    fun setMultiAnswerModeEnabled(enabled: Boolean) {
        prefsRepo.setMultiAnswerModeEnabled(enabled)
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
