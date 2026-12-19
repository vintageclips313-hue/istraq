package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppContainer
import com.example.domain.model.AssistantOverlayState
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.VoiceInputMode
import com.example.media.AndroidSpeechRecognizerHelper
import com.example.media.AudioRecorderHelper
import com.example.media.ScreenCaptureHelper
import com.example.ui.OverlayController
import com.example.ui.PillState
import com.example.ui.ScreenCapturePermissionActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class FloatingAssistantService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var audioRecorder: AudioRecorderHelper
    private lateinit var speechRecognizerHelper: AndroidSpeechRecognizerHelper
    private lateinit var screenCaptureHelper: ScreenCaptureHelper
    private lateinit var overlayController: OverlayController

    private var vadMonitorJob: Job? = null
    private var usingLiveSpeechRecognizer: Boolean = false
    private var pendingCorrectionContext: PendingCorrectionContext? = null

    private data class LastDisplayedQuestion(
        val heard: String,
        val topic: String,
        val answer: String,
        val alternatives: List<String>,
        val rejectedAnswers: List<String>,
        val isError: Boolean,
    )

    private data class PendingCorrectionContext(
        val topic: String,
        val heard: String,
        val wrongAnswer: String,
        val existingRejected: List<String>,
    )

    private var lastDisplayedQuestion: LastDisplayedQuestion? = null

    override fun onCreate() {
        super.onCreate()
        AppContainer.ensureInitialized(this)
        audioRecorder = AudioRecorderHelper(this)
        speechRecognizerHelper = AndroidSpeechRecognizerHelper(this)
        screenCaptureHelper = ScreenCaptureHelper(this)

        overlayController = OverlayController(
            context = this,
            sessionContextUseCase = AppContainer.sessionContextUseCase,
            amplitudeProvider = {
                if (usingLiveSpeechRecognizer) speechRecognizerHelper.getCurrentAmplitude()
                else audioRecorder.getMaxAmplitude()
            },
            onPillClick = { handlePillClick() },
            onCopyClick = { text ->
                copyToClipboard(text)
                Toast.makeText(this, getString(R.string.status_copied), Toast.LENGTH_SHORT).show()
            },
            onApproveClick = { handleApproveClick() },
            onRejectClick = { handleRejectClick() },
            onAlternativeClick = { alt -> handleAlternativeClick(alt) },
            onToggleHamzaClick = { handleToggleHamzaClick() },
            onScreenshotClick = { handleScreenshotClick() },
        )

        createNotificationChannel()
        startForegroundCompat(includeMediaProjection = false)

        AppContainer.updateOverlayState(AssistantOverlayState.Idle)
        overlayController.showPill()

        serviceScope.launch {
            AppContainer.preferencesRepository.state.collectLatest { snapshot ->
                overlayController.setShowScreenshotButton(snapshot.showScreenshotInPill)
            }
        }
        setRunningState(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_PROJECTION_GRANTED -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Int.MIN_VALUE)
                @Suppress("DEPRECATION")
                val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                if (resultCode != Int.MIN_VALUE && data != null) {
                    startForegroundCompat(includeMediaProjection = true)
                    if (screenCaptureHelper.attachProjection(resultCode, data)) {
                        captureOneShotViaMediaProjectionAndSolve()
                    } else {
                        startForegroundCompat(includeMediaProjection = false)
                        Toast.makeText(this, getString(R.string.vision_capture_failed), Toast.LENGTH_SHORT).show()
                    }
                }
            }

            ACTION_PROJECTION_DENIED -> {
                Toast.makeText(this, getString(R.string.vision_permission_denied), Toast.LENGTH_SHORT).show()
            }
        }
        setRunningState(true)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(includeMediaProjection: Boolean) {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val fgsTypes = if (includeMediaProjection) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            startForeground(NOTIFICATION_ID, notification, fgsTypes)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun handlePillClick() {
        when (AppContainer.overlayState.value) {
            is AssistantOverlayState.Processing -> {
                Toast.makeText(this, getString(R.string.status_sending), Toast.LENGTH_SHORT).show()
            }

            is AssistantOverlayState.Idle, is AssistantOverlayState.Result -> {
                startQuestionRecording()
            }

            is AssistantOverlayState.Recording -> {
                if (usingLiveSpeechRecognizer) {
                    speechRecognizerHelper.stopListening()
                } else {
                    stopQuestionRecordingAndSolve()
                }
            }

            is AssistantOverlayState.CorrectionRecording -> {
                if (usingLiveSpeechRecognizer) {
                    speechRecognizerHelper.stopListening()
                } else {
                    stopCorrectionRecordingAndSave()
                }
            }
        }
    }

    private fun startQuestionRecording() {
        vadMonitorJob?.cancel()
        pendingCorrectionContext = null
        val snapshot = AppContainer.preferencesRepository.currentSnapshot()
        val needsStt = snapshot.voiceInputMode == VoiceInputMode.STT_FIRST || !snapshot.selectedProvider.supportsDirectAudio
        val hasWhisper = snapshot.whisperCredentials() != null

        if (needsStt && !hasWhisper && AndroidSpeechRecognizerHelper.isAvailable(this)) {
            val vocabHint = AppContainer.sessionContextUseCase.buildVocabularyHint(
                learnedTopics = snapshot.learnedTopics,
                learnedExamples = snapshot.learnedExamples,
                guidePackName = snapshot.activeGuidePackLabel,
            )
            val started = speechRecognizerHelper.startListening(
                vocabularyHint = vocabHint,
                onFinalResult = { spokenText ->
                    usingLiveSpeechRecognizer = false
                    solveFromSpokenText(spokenText)
                },
                onError = { errMsg ->
                    usingLiveSpeechRecognizer = false
                    Toast.makeText(this, errMsg, Toast.LENGTH_SHORT).show()
                    AppContainer.updateOverlayState(AssistantOverlayState.Idle)
                    overlayController.setPillState(PillState.IDLE)
                },
            )
            if (started) {
                usingLiveSpeechRecognizer = true
                AppContainer.updateOverlayState(AssistantOverlayState.Recording)
                overlayController.setPillState(PillState.RECORDING)
                return
            }
        }

        usingLiveSpeechRecognizer = false
        val started = audioRecorder.startRecording()
        if (started) {
            AppContainer.updateOverlayState(AssistantOverlayState.Recording)
            overlayController.setPillState(PillState.RECORDING)
            startVadSilenceMonitor(isCorrection = false)
        } else {
            Toast.makeText(this, getString(R.string.mic_start_failed), Toast.LENGTH_SHORT).show()
            AppContainer.updateOverlayState(AssistantOverlayState.Idle)
            overlayController.setPillState(PillState.IDLE)
        }
    }

    private fun solveFromSpokenText(spokenText: String) {
        AppContainer.updateOverlayState(AssistantOverlayState.Processing)
        overlayController.setPillState(PillState.SENDING)
        serviceScope.launch {
            try {
                val result = AppContainer.processVoiceQuestionUseCase.processSpokenText(spokenText)
                presentResult(
                    answer = result.answer,
                    topic = result.topic,
                    heard = result.heard,
                    alternatives = result.alternatives,
                    elapsedMs = result.elapsedMs,
                    isError = result.isError,
                )
            } finally {
                overlayController.setPillState(PillState.IDLE)
            }
        }
    }

    private fun stopQuestionRecordingAndSolve() {
        vadMonitorJob?.cancel()
        vadMonitorJob = null
        val audioFile = audioRecorder.stopAndGetFile()
        if (audioFile == null) {
            Toast.makeText(this, getString(R.string.audio_empty_error), Toast.LENGTH_SHORT).show()
            AppContainer.updateOverlayState(AssistantOverlayState.Idle)
            overlayController.setPillState(PillState.IDLE)
            return
        }

        AppContainer.updateOverlayState(AssistantOverlayState.Processing)
        overlayController.setPillState(PillState.SENDING)

        serviceScope.launch {
            try {
                val audioBytes = audioFile.readBytes()
                val result = AppContainer.processVoiceQuestionUseCase(audioBytes)
                presentResult(
                    answer = result.answer,
                    topic = result.topic,
                    heard = result.heard,
                    alternatives = result.alternatives,
                    elapsedMs = result.elapsedMs,
                    isError = result.isError,
                )
            } finally {
                audioRecorder.deleteFile(audioFile)
                overlayController.setPillState(PillState.IDLE)
            }
        }
    }

    private fun handleApproveClick() {
        val current = lastDisplayedQuestion ?: return
        if (!current.isError && current.answer.isNotBlank()) {
            AppContainer.processVoiceQuestionUseCase.saveConfirmedExample(
                heard = current.heard,
                topic = current.topic,
                answer = current.answer,
                rejectedAnswers = current.rejectedAnswers,
            )
        }
        overlayController.hideResult()
        AppContainer.updateOverlayState(AssistantOverlayState.Idle)
    }

    private fun handleAlternativeClick(chosenAlternative: String) {
        val current = lastDisplayedQuestion ?: return
        val updatedRejected = (current.rejectedAnswers + current.answer)
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != chosenAlternative }
            .distinct()
        val remainingAlts = current.alternatives.filter { it != chosenAlternative }

        lastDisplayedQuestion = current.copy(
            answer = chosenAlternative,
            alternatives = remainingAlts,
            rejectedAnswers = updatedRejected,
        )
        copyToClipboard(chosenAlternative)
        overlayController.updateDisplayedAnswerOnly(
            updatedAnswer = chosenAlternative,
            removeHamza = AppContainer.preferencesRepository.currentSnapshot().removeHamza,
            updatedAlternatives = remainingAlts,
        )
    }

    private fun handleRejectClick() {
        val current = lastDisplayedQuestion ?: return
        vadMonitorJob?.cancel()
        val ctx = PendingCorrectionContext(
            topic = current.topic,
            heard = current.heard,
            wrongAnswer = current.answer,
            existingRejected = current.rejectedAnswers,
        )
        pendingCorrectionContext = ctx

        val snapshot = AppContainer.preferencesRepository.currentSnapshot()
        val needsStt = snapshot.voiceInputMode == VoiceInputMode.STT_FIRST || !snapshot.selectedProvider.supportsDirectAudio
        val hasWhisper = snapshot.whisperCredentials() != null

        if (needsStt && !hasWhisper && AndroidSpeechRecognizerHelper.isAvailable(this)) {
            val started = speechRecognizerHelper.startListening(
                vocabularyHint = "${ctx.topic}، ${ctx.heard}",
                onFinalResult = { spokenAnswer ->
                    usingLiveSpeechRecognizer = false
                    pendingCorrectionContext = null
                    saveSpokenCorrectionText(ctx, spokenAnswer)
                },
                onError = { errMsg ->
                    usingLiveSpeechRecognizer = false
                    pendingCorrectionContext = null
                    Toast.makeText(this, errMsg, Toast.LENGTH_SHORT).show()
                    overlayController.hideResult()
                    AppContainer.updateOverlayState(AssistantOverlayState.Idle)
                    overlayController.setPillState(PillState.IDLE)
                },
            )
            if (started) {
                usingLiveSpeechRecognizer = true
                AppContainer.updateOverlayState(AssistantOverlayState.CorrectionRecording)
                overlayController.setPillState(PillState.CORRECTION_RECORDING)
                overlayController.showCorrectionListeningState()
                return
            }
        }

        usingLiveSpeechRecognizer = false
        val started = audioRecorder.startRecording()
        if (!started) {
            pendingCorrectionContext = null
            Toast.makeText(this, getString(R.string.mic_start_failed), Toast.LENGTH_SHORT).show()
            return
        }
        AppContainer.updateOverlayState(AssistantOverlayState.CorrectionRecording)
        overlayController.setPillState(PillState.CORRECTION_RECORDING)
        overlayController.showCorrectionListeningState()
        startVadSilenceMonitor(isCorrection = true)
    }

    private fun saveSpokenCorrectionText(ctx: PendingCorrectionContext, spokenAnswer: String) {
        val clean = AppContainer.formatArabicAnswerUseCase(
            spokenAnswer,
            AppContainer.preferencesRepository.currentSnapshot().removeHamza
        )
        if (clean.isBlank()) {
            Toast.makeText(this, "تعذر سماع التصحيح بوضوح", Toast.LENGTH_SHORT).show()
            overlayController.hideResult()
        } else {
            AppContainer.processVoiceQuestionUseCase.saveCorrectionText(
                heardQuestion = ctx.heard,
                topic = ctx.topic,
                correctAnswer = clean,
                wrongAnswer = ctx.wrongAnswer,
                existingRejected = ctx.existingRejected,
            )
            copyToClipboard(clean)
            overlayController.showLearnedFlashAndClose(clean)
        }
        AppContainer.updateOverlayState(AssistantOverlayState.Idle)
        overlayController.setPillState(PillState.IDLE)
    }

    private fun stopCorrectionRecordingAndSave() {
        vadMonitorJob?.cancel()
        vadMonitorJob = null
        val ctx = pendingCorrectionContext
        pendingCorrectionContext = null
        val audioFile = audioRecorder.stopAndGetFile()
        if (audioFile == null || ctx == null) {
            Toast.makeText(this, getString(R.string.audio_empty_error), Toast.LENGTH_SHORT).show()
            AppContainer.updateOverlayState(AssistantOverlayState.Idle)
            overlayController.setPillState(PillState.IDLE)
            overlayController.hideResult()
            return
        }

        AppContainer.updateOverlayState(AssistantOverlayState.Processing)
        overlayController.setPillState(PillState.SENDING)

        serviceScope.launch {
            try {
                val audioBytes = audioFile.readBytes()
                val correction = AppContainer.processVoiceQuestionUseCase.processCorrectionAudio(
                    audioBytes = audioBytes,
                    topic = ctx.topic,
                    heardQuestion = ctx.heard,
                    wrongAnswer = ctx.wrongAnswer,
                    existingRejected = ctx.existingRejected,
                )
                if (correction.isError) {
                    Toast.makeText(this@FloatingAssistantService, correction.answer, Toast.LENGTH_SHORT).show()
                    overlayController.hideResult()
                } else {
                    copyToClipboard(correction.answer)
                    overlayController.showLearnedFlashAndClose(correction.answer)
                }
                AppContainer.updateOverlayState(AssistantOverlayState.Idle)
            } finally {
                audioRecorder.deleteFile(audioFile)
                overlayController.setPillState(PillState.IDLE)
            }
        }
    }

    private fun handleToggleHamzaClick() {
        val repo = AppContainer.preferencesRepository
        val nextRemoveHamza = !repo.currentSnapshot().removeHamza
        repo.setRemoveHamza(nextRemoveHamza)

        val current = lastDisplayedQuestion ?: return
        val reformatted = AppContainer.formatArabicAnswerUseCase(current.answer, nextRemoveHamza)
        val reformattedAlts = current.alternatives.map {
            AppContainer.formatArabicAnswerUseCase(it, nextRemoveHamza)
        }
        lastDisplayedQuestion = current.copy(answer = reformatted, alternatives = reformattedAlts)
        if (!current.isError && reformatted.isNotBlank()) {
            copyToClipboard(reformatted)
        }
        overlayController.updateDisplayedAnswerOnly(reformatted, nextRemoveHamza, reformattedAlts)
    }

    private fun handleScreenshotClick() {
        if (AppContainer.overlayState.value is AssistantOverlayState.Processing) return
        val captureMode = AppContainer.preferencesRepository.currentSnapshot().screenCaptureMode
        if (captureMode == ScreenCaptureMode.AUTO_ACCESSIBILITY_FIRST && IstraqAccessibilityService.isConnected) {
            captureSingleFrameViaAccessibilityAndSolve()
        } else {
            val permissionIntent = Intent(this, ScreenCapturePermissionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(permissionIntent)
        }
    }

    private fun captureSingleFrameViaAccessibilityAndSolve() {
        AppContainer.updateOverlayState(AssistantOverlayState.Processing)
        overlayController.setPillState(PillState.SENDING)
        serviceScope.launch {
            overlayController.setOverlayVisibleForScreenshot(false)
            delay(160L)
            val jpegBytes = IstraqAccessibilityService.captureSingleFrameJpeg()
            overlayController.setOverlayVisibleForScreenshot(true)
            solveCapturedJpeg(jpegBytes)
        }
    }

    private fun captureOneShotViaMediaProjectionAndSolve() {
        AppContainer.updateOverlayState(AssistantOverlayState.Processing)
        overlayController.setPillState(PillState.SENDING)
        serviceScope.launch {
            overlayController.setOverlayVisibleForScreenshot(false)
            delay(180L)
            val jpegBytes = screenCaptureHelper.captureSingleJpeg()
            // Immediately tear down MediaProjection and downgrade FGS so no persistent casting icon remains
            screenCaptureHelper.release()
            startForegroundCompat(includeMediaProjection = false)
            overlayController.setOverlayVisibleForScreenshot(true)
            solveCapturedJpeg(jpegBytes)
        }
    }

    private suspend fun solveCapturedJpeg(jpegBytes: ByteArray?) {
        if (jpegBytes == null || jpegBytes.isEmpty()) {
            Toast.makeText(this@FloatingAssistantService, getString(R.string.vision_capture_failed), Toast.LENGTH_SHORT).show()
            AppContainer.updateOverlayState(AssistantOverlayState.Idle)
            overlayController.setPillState(PillState.IDLE)
            return
        }

        try {
            val result = AppContainer.processVoiceQuestionUseCase.processImage(jpegBytes)
            presentResult(
                answer = result.answer,
                topic = result.topic,
                heard = result.heard,
                alternatives = result.alternatives,
                elapsedMs = result.elapsedMs,
                isError = result.isError,
            )
        } finally {
            overlayController.setPillState(PillState.IDLE)
        }
    }

    private fun presentResult(
        answer: String,
        topic: String,
        heard: String,
        alternatives: List<String>,
        elapsedMs: Long,
        isError: Boolean,
    ) {
        if (!isError) {
            copyToClipboard(answer)
        }
        lastDisplayedQuestion = LastDisplayedQuestion(
            heard = heard,
            topic = topic,
            answer = answer,
            alternatives = alternatives,
            rejectedAnswers = emptyList(),
            isError = isError,
        )
        val removeHamza = AppContainer.preferencesRepository.currentSnapshot().removeHamza
        AppContainer.updateOverlayState(
            AssistantOverlayState.Result(
                answer = answer,
                topic = topic,
                heard = heard,
                alternatives = alternatives,
                elapsedMs = elapsedMs,
                isError = isError,
            )
        )
        overlayController.showResult(
            answer = answer,
            topic = topic,
            heard = heard,
            alternatives = alternatives,
            elapsedMs = elapsedMs,
            isError = isError,
            removeHamza = removeHamza,
        )
    }

    private fun startVadSilenceMonitor(isCorrection: Boolean) {
        if (!AppContainer.preferencesRepository.currentSnapshot().autoStopOnSilence) return
        vadMonitorJob?.cancel()
        vadMonitorJob = serviceScope.launch {
            val startAt = SystemClock.elapsedRealtime()
            var speechStarted = false
            var silenceStartAt = 0L

            while (isActive) {
                delay(VAD_POLL_INTERVAL_MS)
                val expectedState = if (isCorrection) {
                    AssistantOverlayState.CorrectionRecording
                } else {
                    AssistantOverlayState.Recording
                }
                if (AppContainer.overlayState.value != expectedState) break

                val now = SystemClock.elapsedRealtime()
                if (now - startAt < VAD_INITIAL_GRACE_MS) continue

                val amp = audioRecorder.getMaxAmplitude()
                if (amp >= VAD_SPEECH_THRESHOLD) {
                    speechStarted = true
                    silenceStartAt = 0L
                } else if (speechStarted && amp < VAD_SILENCE_THRESHOLD) {
                    if (silenceStartAt == 0L) {
                        silenceStartAt = now
                    } else if (now - silenceStartAt >= VAD_SILENCE_DURATION_MS) {
                        if (isCorrection) {
                            stopCorrectionRecordingAndSave()
                        } else {
                            stopQuestionRecordingAndSolve()
                        }
                        break
                    }
                } else {
                    silenceStartAt = 0L
                }
            }
        }
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("istraq_answer", text))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_mic)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun setRunningState(running: Boolean) {
        isRunning = running
        _isRunningFlow.value = running
        runCatching {
            TileService.requestListeningState(
                this,
                ComponentName(this, IstraqTileService::class.java)
            )
        }
    }

    override fun onDestroy() {
        vadMonitorJob?.cancel()
        setRunningState(false)
        AppContainer.updateOverlayState(AssistantOverlayState.Idle)
        serviceScope.cancel()
        speechRecognizerHelper.cancel()
        audioRecorder.cancelAndDelete()
        screenCaptureHelper.release()
        overlayController.destroy()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "istraq_floating_channel"
        const val NOTIFICATION_ID = 101
        const val ACTION_STOP = "com.example.action.STOP_FLOATING_ASSISTANT"
        const val ACTION_PROJECTION_GRANTED = "com.example.action.PROJECTION_GRANTED"
        const val ACTION_PROJECTION_DENIED = "com.example.action.PROJECTION_DENIED"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private const val VAD_POLL_INTERVAL_MS = 100L
        private const val VAD_INITIAL_GRACE_MS = 500L
        private const val VAD_SPEECH_THRESHOLD = 1300
        private const val VAD_SILENCE_THRESHOLD = 850
        private const val VAD_SILENCE_DURATION_MS = 1500L

        @Volatile
        var isRunning: Boolean = false
            private set

        private val _isRunningFlow = MutableStateFlow(false)
        val isRunningFlow: StateFlow<Boolean> = _isRunningFlow.asStateFlow()
    }
}
