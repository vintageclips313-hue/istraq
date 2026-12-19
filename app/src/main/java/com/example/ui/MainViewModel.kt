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
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.LexiconStatus
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.SessionTurn
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import com.example.domain.usecase.ManageSessionContextUseCase
import com.example.service.FloatingAssistantService
import com.example.service.IstraqAccessibilityService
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
    val selectedProvider: AiProvider = AiProvider.GEMINI,
    val providerApiKeys: Map<AiProvider, String> = emptyMap(),
    val providerModels: Map<AiProvider, String> = emptyMap(),
    val customBaseUrl: String = "",
    val voiceInputMode: VoiceInputMode = VoiceInputMode.DIRECT_AUDIO,
    val showScreenshotInPill: Boolean = true,
    val pillScale: Float = 1.0f,
    val pillAlpha: Float = 0.94f,
    val manualTopic: String = PreferencesSnapshot.MODE_AUTO,
    val useGoogleSearch: Boolean = true,
    val thinkingMode: ThinkingMode = ThinkingMode.HIGH,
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
) {
    val activeGuideLabel: String
        get() = importedFileName.substringBeforeLast('.').trim().ifEmpty { "عام" }
}

data class ImportResult(
    val success: Boolean,
    val count: Int = 0,
    val fileName: String = "",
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
    val sessionContextUseCase: ManageSessionContextUseCase = AppContainer.sessionContextUseCase

    private val _permissions = MutableStateFlow(readPermissions(application))
    private val _lastCrashLog = MutableStateFlow(crashLogManager.readCrashLog())

    private val _fetchedModels = MutableStateFlow<List<String>>(emptyList())
    val fetchedModels: StateFlow<List<String>> = _fetchedModels.asStateFlow()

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

    val uiState: StateFlow<MainUiState> = combine(
        runtimeFlagsFlow,
        prefsRepo.state,
        sessionContextUseCase.sessionTurns,
    ) { runtime, snapshot, turns ->
        MainUiState(
            permissions = runtime.permissions,
            isServiceRunning = runtime.isRunning,
            isAccessibilityEnabled = runtime.isAccessibility,
            removeHamza = snapshot.removeHamza,
            selectedProvider = snapshot.selectedProvider,
            providerApiKeys = snapshot.providerApiKeys,
            providerModels = snapshot.providerModels,
            customBaseUrl = snapshot.customBaseUrl,
            voiceInputMode = snapshot.voiceInputMode,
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
            lexiconStatus = runtime.lexiconStatus,
            lastCrashLog = runtime.crashLog,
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

    private fun buildInitialState(app: Application): MainUiState {
        val snap = prefsRepo.currentSnapshot()
        return MainUiState(
            permissions = readPermissions(app),
            isServiceRunning = overlayStateHolder.isFloatingRunning,
            isAccessibilityEnabled = overlayStateHolder.isAccessibilityConnected.value || IstraqAccessibilityService.isConnected,
            removeHamza = snap.removeHamza,
            selectedProvider = snap.selectedProvider,
            providerApiKeys = snap.providerApiKeys,
            providerModels = snap.providerModels,
            customBaseUrl = snap.customBaseUrl,
            voiceInputMode = snap.voiceInputMode,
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
            lexiconStatus = lexiconRepo.status.value,
            lastCrashLog = crashLogManager.readCrashLog(),
        )
    }

    fun refreshPermissions() {
        _permissions.value = readPermissions(getApplication())
        overlayStateHolder.setAccessibilityConnected(IstraqAccessibilityService.isConnected)
        _lastCrashLog.value = crashLogManager.readCrashLog()
    }

    fun clearCrashLog() {
        crashLogManager.clearCrashLog()
        _lastCrashLog.value = ""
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
            val fileName = resolveFileName(app, uri)
            val content = app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            }.orEmpty()
            val parsed = memoryJsonUseCase.importFromJson(content)
            if (parsed.isEmpty()) {
                ImportResult(success = false)
            } else {
                prefsRepo.mergeLearnedExamples(parsed)
                ImportResult(success = true, count = parsed.size, fileName = fileName)
            }
        } catch (_: Exception) {
            ImportResult(success = false)
        }
    }

    fun importQuestionGuideFromUri(uri: Uri): ImportResult {
        val app = getApplication<Application>()
        return try {
            val fileName = resolveFileName(app, uri)
            val content = app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            }.orEmpty()
            val fallbackTitle = fileName.substringBeforeLast('.').ifBlank { "حزمة مخصّصة" }
            val pack = importGuideUseCase.parsePack(content, fallbackTitle = fallbackTitle)
            if (pack.topics.isEmpty() && pack.systemInstruction.isBlank()) {
                ImportResult(success = false)
            } else {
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
            }
        } catch (_: Exception) {
            ImportResult(success = false)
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
        provider: AiProvider,
        apiKey: String,
        modelName: String,
        customBaseUrl: String,
        voiceInputMode: VoiceInputMode,
        showScreenshotInPill: Boolean,
        pillScale: Float,
        pillAlpha: Float,
        removeHamza: Boolean,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
        autoStopOnSilence: Boolean,
        manualTopic: String,
    ) {
        prefsRepo.saveProviderConfig(
            provider = provider,
            apiKey = apiKey,
            modelName = modelName,
            customBaseUrl = customBaseUrl,
        )
        prefsRepo.setVoiceInputMode(voiceInputMode)
        prefsRepo.setShowScreenshotInPill(showScreenshotInPill)
        prefsRepo.setPillScale(pillScale)
        prefsRepo.setPillAlpha(pillAlpha)
        prefsRepo.setRemoveHamza(removeHamza)
        prefsRepo.setUseGoogleSearch(useGoogleSearch)
        prefsRepo.setThinkingMode(thinkingMode)
        prefsRepo.setAutoStopOnSilence(autoStopOnSilence)
        prefsRepo.setManualTopic(manualTopic)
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
