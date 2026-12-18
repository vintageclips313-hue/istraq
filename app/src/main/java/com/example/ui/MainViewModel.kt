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
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.SessionTurn
import com.example.domain.model.ThinkingMode
import com.example.domain.usecase.ManageSessionContextUseCase
import com.example.service.FloatingAssistantService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class PermissionsUiState(
    val hasMic: Boolean = false,
    val hasNotification: Boolean = true,
    val hasOverlay: Boolean = false,
) {
    val allCoreGranted: Boolean get() = hasMic && hasOverlay
}

data class MainUiState(
    val permissions: PermissionsUiState = PermissionsUiState(),
    val isServiceRunning: Boolean = false,
    val removeHamza: Boolean = false,
    val manualTopic: String = PreferencesSnapshot.MODE_AUTO,
    val useGoogleSearch: Boolean = true,
    val thinkingMode: ThinkingMode = ThinkingMode.HIGH,
    val autoStopOnSilence: Boolean = true,
    val history: List<HistoryItem> = emptyList(),
    val learnedTopics: List<LearnedTopic> = emptyList(),
    val learnedExamples: List<LearnedExample> = emptyList(),
    val importedFileName: String = "",
    val apiKey: String = "",
    val modelName: String = PreferencesSnapshot.DEFAULT_MODEL,
    val sessionTurns: List<SessionTurn> = emptyList(),
    val dominantTopic: String = "عام",
)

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
    private val importGuideUseCase = AppContainer.importQuestionGuideUseCase
    private val memoryJsonUseCase = AppContainer.learnedMemoryJsonUseCase
    val sessionContextUseCase: ManageSessionContextUseCase = AppContainer.sessionContextUseCase
    private val _permissions = MutableStateFlow(readPermissions(application))

    val uiState: StateFlow<MainUiState> = combine(
        _permissions,
        FloatingAssistantService.isRunningFlow,
        prefsRepo.state,
        sessionContextUseCase.sessionTurns,
    ) { permissions, isRunning, snapshot, turns ->
        MainUiState(
            permissions = permissions,
            isServiceRunning = isRunning,
            removeHamza = snapshot.removeHamza,
            manualTopic = snapshot.manualTopic,
            useGoogleSearch = snapshot.useGoogleSearch,
            thinkingMode = snapshot.thinkingMode,
            autoStopOnSilence = snapshot.autoStopOnSilence,
            history = snapshot.history,
            learnedTopics = snapshot.learnedTopics,
            learnedExamples = snapshot.learnedExamples,
            importedFileName = snapshot.importedFileName,
            apiKey = snapshot.apiKey,
            modelName = snapshot.modelName,
            sessionTurns = turns,
            dominantTopic = sessionContextUseCase.getDominantTopic(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState(
            permissions = readPermissions(application),
            isServiceRunning = FloatingAssistantService.isRunning,
            removeHamza = prefsRepo.currentSnapshot().removeHamza,
            manualTopic = prefsRepo.currentSnapshot().manualTopic,
            useGoogleSearch = prefsRepo.currentSnapshot().useGoogleSearch,
            thinkingMode = prefsRepo.currentSnapshot().thinkingMode,
            autoStopOnSilence = prefsRepo.currentSnapshot().autoStopOnSilence,
            history = prefsRepo.currentSnapshot().history,
            learnedTopics = prefsRepo.currentSnapshot().learnedTopics,
            learnedExamples = prefsRepo.currentSnapshot().learnedExamples,
            importedFileName = prefsRepo.currentSnapshot().importedFileName,
            apiKey = prefsRepo.currentSnapshot().apiKey,
            modelName = prefsRepo.currentSnapshot().modelName,
            sessionTurns = sessionContextUseCase.sessionTurns.value,
            dominantTopic = sessionContextUseCase.getDominantTopic(),
        )
    )

    fun refreshPermissions() {
        _permissions.value = readPermissions(getApplication())
    }

    fun selectMode(mode: String) {
        prefsRepo.setManualTopic(mode)
    }

    fun toggleHamza() {
        prefsRepo.setRemoveHamza(!prefsRepo.currentSnapshot().removeHamza)
    }

    fun toggleGoogleSearch() {
        prefsRepo.setUseGoogleSearch(!prefsRepo.currentSnapshot().useGoogleSearch)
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
            val parsed = importGuideUseCase.parse(content, fallbackTitle = fileName.substringBeforeLast('.').ifBlank { "ملف مخصص" })
            if (parsed.isEmpty()) {
                ImportResult(success = false)
            } else {
                prefsRepo.mergeImportedTopics(parsed, fileName)
                ImportResult(success = true, count = parsed.size, fileName = fileName)
            }
        } catch (_: Exception) {
            ImportResult(success = false)
        }
    }

    fun saveApiSettings(
        apiKey: String,
        modelName: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
        autoStopOnSilence: Boolean,
    ) {
        prefsRepo.saveApiSettings(apiKey, modelName)
        prefsRepo.setUseGoogleSearch(useGoogleSearch)
        prefsRepo.setThinkingMode(thinkingMode)
        prefsRepo.setAutoStopOnSilence(autoStopOnSilence)
    }

    fun copyTextToClipboard(text: String) {
        val app = getApplication<Application>()
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("istraq_answer", text))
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
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "ملف_الأسئلة" } ?: "ملف_الأسئلة"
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
