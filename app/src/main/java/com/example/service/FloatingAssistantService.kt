package com.example.service

import android.Manifest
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
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import android.app.Activity
import com.example.MainActivity
import com.example.R
import com.example.data.AppContainer
import com.example.domain.model.AssistantOverlayState
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.UserErrorSanitizer
import com.example.domain.model.VoiceInputMode
import com.example.media.AudioRecorderHelper
import com.example.media.OfflineArabicSttEngine
import com.example.media.ScreenCaptureHelper
import com.example.ui.OverlayController
import com.example.ui.PillState
import com.example.ui.ScreenCapturePermissionActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class FloatingAssistantService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var audioRecorder: AudioRecorderHelper
    private lateinit var offlineSttEngine: OfflineArabicSttEngine
    private lateinit var screenCaptureHelper: ScreenCaptureHelper
    private lateinit var overlayController: OverlayController

    private var vadMonitorJob: Job? = null
    private var usingLiveSpeechRecognizer: Boolean = false
    private var isDiscussionVoiceActive: Boolean = false
    private var isDiscussionUsingStt: Boolean = false
    private val extraDiscussionImages = mutableListOf<ByteArray>()
    private var pendingCorrectionContext: PendingCorrectionContext? = null

    private data class LastDisplayedQuestion(
        val heard: String,
        val topic: String,
        val answer: String,
        val alternatives: List<String>,
        val rejectedAnswers: List<String>,
        val isError: Boolean,
        val imageBytes: ByteArray? = null,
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
        offlineSttEngine = OfflineArabicSttEngine(this)
        screenCaptureHelper = ScreenCaptureHelper(this)

        overlayController = OverlayController(
            context = this,
            sessionContextUseCase = AppContainer.sessionContextUseCase,
            amplitudeProvider = {
                if (usingLiveSpeechRecognizer) offlineSttEngine.getCurrentAmplitude()
                else audioRecorder.getMaxAmplitude()
            },
            onPillClick = { safeUiAction("pill_click") { handlePillClick() } },
            onCopyClick = { text ->
                safeUiAction("copy_click") {
                    copyToClipboard(text)
                    Toast.makeText(this, getString(R.string.status_copied), Toast.LENGTH_SHORT).show()
                }
            },
            onApproveClick = { safeUiAction("approve_click") { handleApproveClick() } },
            onRejectClick = { safeUiAction("reject_click") { handleRejectClick() } },
            onMisheardIgnoreClick = { safeUiAction("ignore_click") { handleMisheardIgnoreClick() } },
            onAlternativeClick = { alt -> safeUiAction("alt_click") { handleAlternativeClick(alt) } },
            onToggleHamzaClick = { safeUiAction("hamza_click") { handleToggleHamzaClick() } },
            onScreenshotClick = { safeUiAction("screenshot_click") { handleScreenshotClick() } },
            onDiscussSubmit = { note -> safeUiAction("discuss_submit") { handleDiscussSubmit(note) } },
            onDiscussVoiceClick = { safeUiAction("discuss_voice") { handleDiscussVoiceClick() } },
            onDiscussAttachImageClick = { safeUiAction("discuss_attach_img") { handleDiscussAttachScreenshotClick() } },
            onDismissRequested = {
                setRunningState(false)
                stopSelf()
            },
        )

        createNotificationChannel()
        if (!hasRequiredRuntimePermissions()) {
            Toast.makeText(this, getString(R.string.permissions_missing_toast), Toast.LENGTH_LONG).show()
            setRunningState(false)
            stopSelf()
            return
        }

        val foregroundStarted = startForegroundCompat()
        if (!foregroundStarted) {
            Toast.makeText(this, getString(R.string.permissions_missing_toast), Toast.LENGTH_LONG).show()
            setRunningState(false)
            stopSelf()
            return
        }

        AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Idle)
        overlayController.showPill()

        serviceScope.launch {
            AppContainer.preferencesRepository.state.collectLatest { snapshot ->
                overlayController.setShowScreenshotButton(snapshot.showScreenshotInPill)
                overlayController.setPillStyle(snapshot.pillScale, snapshot.pillAlpha)
            }
        }
        setRunningState(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !hasRequiredRuntimePermissions()) {
            setRunningState(false)
            stopSelf()
            return START_NOT_STICKY
        }
        setRunningState(true)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun hasRequiredRuntimePermissions(): Boolean {
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val hasOverlay = Settings.canDrawOverlays(this)
        return hasMic && hasOverlay
    }

    private fun startForegroundCompat(includeMediaProjection: Boolean = false): Boolean {
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val types = if (includeMediaProjection) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
                startForeground(NOTIFICATION_ID, notification, types)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (t: Throwable) {
            AppContainer.crashLogManager.recordNonFatal("FloatingService.startForeground", t)
            false
        }
    }

    private fun handlePillClick() {
        if (isDiscussionVoiceActive) {
            stopDiscussionVoiceAndSubmit()
            return
        }
        when (AppContainer.overlayStateHolder.overlayState.value) {
            is AssistantOverlayState.Processing -> {
                Toast.makeText(this, getString(R.string.status_sending), Toast.LENGTH_SHORT).show()
            }

            is AssistantOverlayState.Idle, is AssistantOverlayState.Result -> {
                startQuestionRecording()
            }

            is AssistantOverlayState.Recording -> {
                if (usingLiveSpeechRecognizer) {
                    offlineSttEngine.stopListening()
                } else {
                    stopQuestionRecordingAndSolve()
                }
            }

            is AssistantOverlayState.CorrectionRecording -> {
                if (usingLiveSpeechRecognizer) {
                    offlineSttEngine.stopListening()
                } else {
                    stopCorrectionRecordingAndSave()
                }
            }
        }
    }

    private fun startQuestionRecording() {
        vadMonitorJob?.cancel()
        pendingCorrectionContext = null
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            presentErrorCard("صلاحية الميكروفون غير متوفرة")
            return
        }

        val snapshot = AppContainer.preferencesRepository.currentSnapshot()
        val needsStt = snapshot.voiceInputMode == VoiceInputMode.STT_FIRST || !snapshot.selectedProvider.supportsDirectAudio
        val hasWhisper = snapshot.whisperCredentials() != null

        if (needsStt && !hasWhisper && offlineSttEngine.isOfflineOrFallbackAvailable()) {
            val vocabHint = AppContainer.sessionContextUseCase.buildVocabularyHint(
                learnedTopics = snapshot.learnedTopics,
                learnedExamples = snapshot.learnedExamples,
                guidePackName = snapshot.activeGuidePackLabel,
            )
            val started = offlineSttEngine.startListening(
                vocabularyHint = vocabHint,
                preferVosk = true,
                onFinalResult = { spokenText ->
                    usingLiveSpeechRecognizer = false
                    safeUiAction("stt_final") { solveFromSpokenText(spokenText) }
                },
                onError = { errMsg ->
                    usingLiveSpeechRecognizer = false
                    presentErrorCard(
                        message = UserErrorSanitizer.classifyRawMessage(errMsg, "تعذر التعرف على الصوت"),
                        technicalDetails = errMsg,
                    )
                    overlayController.setPillState(PillState.IDLE)
                },
            )
            if (started) {
                usingLiveSpeechRecognizer = true
                AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Recording)
                overlayController.setPillState(PillState.RECORDING)
                return
            }
        }

        usingLiveSpeechRecognizer = false
        val started = audioRecorder.startRecording()
        if (started) {
            AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Recording)
            overlayController.setPillState(PillState.RECORDING)
            startVadSilenceMonitor(isCorrection = false)
        } else {
            presentErrorCard(getString(R.string.mic_start_failed))
            overlayController.setPillState(PillState.IDLE)
        }
    }

    private fun solveFromSpokenText(spokenText: String) {
        AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Processing)
        overlayController.setPillState(PillState.SENDING)
        serviceScope.launch {
            try {
                val result = AppContainer.processVoiceQuestionUseCase.processSpokenText(
                    spokenText = spokenText,
                    onPartialAnswer = { chunk -> handleStreamingPartial(chunk) },
                )
                presentResult(
                    answer = result.answer,
                    topic = result.topic,
                    heard = result.heard,
                    alternatives = result.alternatives,
                    elapsedMs = result.elapsedMs,
                    isError = result.isError,
                    technicalDetails = result.technicalDetails,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                AppContainer.crashLogManager.recordNonFatal("solveFromSpokenText", t)
                val err = sanitizeThrowable(t, "تعذر معالجة السؤال النصي")
                presentErrorCard(err.userMessage, technicalDetails = err.technicalDetails, heard = spokenText)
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
            AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Idle)
            overlayController.setPillState(PillState.IDLE)
            return
        }

        AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Processing)
        overlayController.setPillState(PillState.SENDING)

        serviceScope.launch {
            try {
                val audioBytes = withContext(Dispatchers.IO) { audioFile.readBytes() }
                val result = AppContainer.processVoiceQuestionUseCase(
                    audioBytes = audioBytes,
                    onPartialAnswer = { chunk -> handleStreamingPartial(chunk) },
                )
                presentResult(
                    answer = result.answer,
                    topic = result.topic,
                    heard = result.heard,
                    alternatives = result.alternatives,
                    elapsedMs = result.elapsedMs,
                    isError = result.isError,
                    technicalDetails = result.technicalDetails,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                AppContainer.crashLogManager.recordNonFatal("stopQuestionRecordingAndSolve", t)
                val err = sanitizeThrowable(t, "تعذر إرسال التسجيل الصوتي")
                presentErrorCard(err.userMessage, technicalDetails = err.technicalDetails)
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
        AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Idle)
    }

    private fun handleMisheardIgnoreClick() {
        vadMonitorJob?.cancel()
        vadMonitorJob = null
        pendingCorrectionContext = null
        if (usingLiveSpeechRecognizer || isDiscussionUsingStt) {
            offlineSttEngine.cancel()
            usingLiveSpeechRecognizer = false
            isDiscussionUsingStt = false
        }
        if (isDiscussionVoiceActive) {
            isDiscussionVoiceActive = false
            overlayController.setDiscussVoiceRecording(false)
        }
        extraDiscussionImages.clear()
        overlayController.setDiscussExtraImageCount(0)
        audioRecorder.cancelAndDelete()
        lastDisplayedQuestion = null
        overlayController.hideResult()
        overlayController.setPillState(PillState.IDLE)
        AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Idle)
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

        if (needsStt && !hasWhisper && offlineSttEngine.isOfflineOrFallbackAvailable()) {
            val started = offlineSttEngine.startListening(
                vocabularyHint = "${ctx.topic}، ${ctx.heard}",
                preferVosk = true,
                onFinalResult = { spokenAnswer ->
                    usingLiveSpeechRecognizer = false
                    pendingCorrectionContext = null
                    safeUiAction("corr_stt_final") { saveSpokenCorrectionText(ctx, spokenAnswer) }
                },
                onError = { errMsg ->
                    usingLiveSpeechRecognizer = false
                    pendingCorrectionContext = null
                    presentErrorCard(
                        message = UserErrorSanitizer.classifyRawMessage(errMsg, "تعذر التعرف على التصحيح الصوتي"),
                        technicalDetails = errMsg,
                        heard = ctx.heard,
                    )
                    overlayController.setPillState(PillState.IDLE)
                },
            )
            if (started) {
                usingLiveSpeechRecognizer = true
                AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.CorrectionRecording)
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
        AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.CorrectionRecording)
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
        AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Idle)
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
            AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Idle)
            overlayController.setPillState(PillState.IDLE)
            overlayController.hideResult()
            return
        }

        AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Processing)
        overlayController.setPillState(PillState.SENDING)

        serviceScope.launch {
            try {
                val audioBytes = withContext(Dispatchers.IO) { audioFile.readBytes() }
                val correction = AppContainer.processVoiceQuestionUseCase.processCorrectionAudio(
                    audioBytes = audioBytes,
                    topic = ctx.topic,
                    heardQuestion = ctx.heard,
                    wrongAnswer = ctx.wrongAnswer,
                    existingRejected = ctx.existingRejected,
                )
                if (correction.isError) {
                    presentErrorCard(
                        message = correction.answer,
                        technicalDetails = correction.technicalDetails,
                        heard = correction.heard,
                    )
                } else {
                    copyToClipboard(correction.answer)
                    overlayController.showLearnedFlashAndClose(correction.answer)
                    AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Idle)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                AppContainer.crashLogManager.recordNonFatal("stopCorrectionRecordingAndSave", t)
                val err = sanitizeThrowable(t, "تعذر حفظ التصحيح الصوتي")
                presentErrorCard(err.userMessage, technicalDetails = err.technicalDetails, heard = ctx.heard)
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
        if (AppContainer.overlayStateHolder.overlayState.value is AssistantOverlayState.Processing) return
        val captureMode = AppContainer.preferencesRepository.currentSnapshot().screenCaptureMode
        when (captureMode) {
            ScreenCaptureMode.ACCESSIBILITY_ONLY -> {
                if (!IstraqAccessibilityService.isConnected) {
                    overlayController.showAccessibilityActivationAlert {
                        runCatching {
                            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            startActivity(intent)
                        }
                    }
                    return
                }
                captureSingleFrameViaAccessibilityAndSolve()
            }

            ScreenCaptureMode.ACCESSIBILITY_FIRST -> {
                if (IstraqAccessibilityService.isConnected) {
                    captureSingleFrameViaAccessibilityAndSolve()
                } else {
                    captureSingleFrameViaMediaProjectionAndSolve()
                }
            }

            ScreenCaptureMode.MEDIA_PROJECTION_SINGLE_FRAME -> {
                captureSingleFrameViaMediaProjectionAndSolve()
            }
        }
    }

    private fun captureSingleFrameViaAccessibilityAndSolve() {
        AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Processing)
        overlayController.setPillState(PillState.SENDING)
        serviceScope.launch {
            try {
                overlayController.setOverlayVisibleForScreenshot(false)
                delay(170L)
                val jpegBytes = IstraqAccessibilityService.captureSingleFrameJpeg()
                overlayController.setOverlayVisibleForScreenshot(true)
                solveCapturedJpeg(jpegBytes)
            } catch (ce: CancellationException) {
                overlayController.setOverlayVisibleForScreenshot(true)
                throw ce
            } catch (t: Throwable) {
                overlayController.setOverlayVisibleForScreenshot(true)
                AppContainer.crashLogManager.recordNonFatal("captureSingleFrameAccessibility", t)
                val err = sanitizeThrowable(t, getString(R.string.vision_capture_failed))
                presentErrorCard(err.userMessage, technicalDetails = err.technicalDetails)
                overlayController.setPillState(PillState.IDLE)
            }
        }
    }

    private fun captureSingleFrameViaMediaProjectionAndSolve() {
        AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Processing)
        overlayController.setPillState(PillState.SENDING)
        serviceScope.launch {
            try {
                overlayController.setOverlayVisibleForScreenshot(false)
                val permIntent = Intent(this@FloatingAssistantService, ScreenCapturePermissionActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                }
                startActivity(permIntent)

                val grant = withTimeoutOrNull(30_000L) {
                    AppContainer.overlayStateHolder.mediaProjectionGrants.first()
                }
                if (grant == null || grant.resultCode != Activity.RESULT_OK || grant.data == null) {
                    overlayController.setOverlayVisibleForScreenshot(true)
                    AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Idle)
                    overlayController.setPillState(PillState.IDLE)
                    Toast.makeText(
                        this@FloatingAssistantService,
                        "تم إلغاء مشاركة الشاشة أو انتهت المهلة",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@launch
                }

                delay(180L)
                startForegroundCompat(includeMediaProjection = true)
                val jpegBytes = try {
                    screenCaptureHelper.captureSingleFrameJpeg(
                        resultCode = grant.resultCode,
                        data = grant.data,
                    )
                } finally {
                    // Revert immediately so no permanent screen-recording indicator stays active
                    startForegroundCompat(includeMediaProjection = false)
                }
                overlayController.setOverlayVisibleForScreenshot(true)
                solveCapturedJpeg(jpegBytes)
            } catch (ce: CancellationException) {
                startForegroundCompat(includeMediaProjection = false)
                overlayController.setOverlayVisibleForScreenshot(true)
                throw ce
            } catch (t: Throwable) {
                startForegroundCompat(includeMediaProjection = false)
                overlayController.setOverlayVisibleForScreenshot(true)
                AppContainer.crashLogManager.recordNonFatal("captureSingleFrameMediaProjection", t)
                val err = sanitizeThrowable(t, getString(R.string.vision_capture_failed))
                presentErrorCard(err.userMessage, technicalDetails = err.technicalDetails)
                overlayController.setPillState(PillState.IDLE)
            }
        }
    }

    private suspend fun solveCapturedJpeg(jpegBytes: ByteArray?) {
        if (jpegBytes == null || jpegBytes.isEmpty()) {
            presentErrorCard(getString(R.string.vision_capture_failed))
            overlayController.setPillState(PillState.IDLE)
            return
        }

        try {
            val result = AppContainer.processVoiceQuestionUseCase.processImage(
                imageBytes = jpegBytes,
                onPartialAnswer = { chunk -> handleStreamingPartial(chunk) },
            )
            presentResult(
                answer = result.answer,
                topic = result.topic,
                heard = result.heard,
                alternatives = result.alternatives,
                elapsedMs = result.elapsedMs,
                isError = result.isError,
                technicalDetails = result.technicalDetails,
                sourceImageBytes = jpegBytes,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            AppContainer.crashLogManager.recordNonFatal("solveCapturedJpeg", t)
            val err = sanitizeThrowable(t, "تعذر تحليل لقطة الشاشة")
            presentErrorCard(err.userMessage, technicalDetails = err.technicalDetails)
        } finally {
            overlayController.setPillState(PillState.IDLE)
        }
    }

    private fun handleStreamingPartial(partial: String) {
        if (AppContainer.overlayStateHolder.overlayState.value !is AssistantOverlayState.Processing) return
        val clean = partial.trim()
        if (clean.isEmpty()) return
        val removeHamza = AppContainer.preferencesRepository.currentSnapshot().removeHamza
        val formatted = AppContainer.formatArabicAnswerUseCase(clean, removeHamza)
        if (formatted.isNotBlank()) {
            overlayController.showStreamingPartial(formatted)
        }
    }

    private fun handleDiscussVoiceClick() {
        val current = lastDisplayedQuestion ?: return
        if (AppContainer.overlayStateHolder.overlayState.value is AssistantOverlayState.Processing) return

        if (isDiscussionVoiceActive) {
            stopDiscussionVoiceAndSubmit()
            return
        }

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(this, "صلاحية الميكروفون غير متوفرة", Toast.LENGTH_SHORT).show()
            return
        }

        vadMonitorJob?.cancel()
        pendingCorrectionContext = null

        val snapshot = AppContainer.preferencesRepository.currentSnapshot()
        val needsStt = snapshot.voiceInputMode == VoiceInputMode.STT_FIRST || !snapshot.selectedProvider.supportsDirectAudio
        val hasWhisper = snapshot.whisperCredentials() != null

        if (needsStt && !hasWhisper && offlineSttEngine.isOfflineOrFallbackAvailable()) {
            val started = offlineSttEngine.startListening(
                vocabularyHint = "${current.topic}، ${current.heard}",
                preferVosk = true,
                onFinalResult = { spokenText ->
                    isDiscussionVoiceActive = false
                    isDiscussionUsingStt = false
                    usingLiveSpeechRecognizer = false
                    overlayController.setDiscussVoiceRecording(false)
                    overlayController.setPillState(PillState.IDLE)
                    safeUiAction("discuss_stt_final") {
                        handleDiscussSubmit(note = spokenText, audioBytes = null)
                    }
                },
                onError = { errMsg ->
                    isDiscussionVoiceActive = false
                    isDiscussionUsingStt = false
                    usingLiveSpeechRecognizer = false
                    overlayController.setDiscussVoiceRecording(false)
                    overlayController.setPillState(PillState.IDLE)
                    Toast.makeText(
                        this,
                        UserErrorSanitizer.classifyRawMessage(errMsg, "تعذر التعرف على صوت المناقشة"),
                        Toast.LENGTH_SHORT
                    ).show()
                },
            )
            if (started) {
                isDiscussionVoiceActive = true
                isDiscussionUsingStt = true
                usingLiveSpeechRecognizer = true
                overlayController.setDiscussVoiceRecording(true)
                overlayController.setPillState(PillState.RECORDING)
                return
            }
        }

        isDiscussionUsingStt = false
        usingLiveSpeechRecognizer = false
        val started = audioRecorder.startRecording()
        if (started) {
            isDiscussionVoiceActive = true
            overlayController.setDiscussVoiceRecording(true)
            overlayController.setPillState(PillState.RECORDING)
        } else {
            Toast.makeText(this, getString(R.string.mic_start_failed), Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopDiscussionVoiceAndSubmit() {
        if (isDiscussionUsingStt) {
            offlineSttEngine.stopListening()
            return
        }
        isDiscussionVoiceActive = false
        overlayController.setDiscussVoiceRecording(false)
        overlayController.setPillState(PillState.IDLE)
        val audioFile = audioRecorder.stopAndGetFile()
        if (audioFile == null) {
            Toast.makeText(this, getString(R.string.audio_empty_error), Toast.LENGTH_SHORT).show()
            return
        }
        serviceScope.launch {
            try {
                val audioBytes = withContext(Dispatchers.IO) { audioFile.readBytes() }
                if (audioBytes.isEmpty()) {
                    Toast.makeText(this@FloatingAssistantService, getString(R.string.audio_empty_error), Toast.LENGTH_SHORT).show()
                    return@launch
                }
                handleDiscussSubmit(note = "", audioBytes = audioBytes)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                AppContainer.crashLogManager.recordNonFatal("stopDiscussionVoiceAndSubmit", t)
                Toast.makeText(this@FloatingAssistantService, "تعذر قراءة التسجيل الصوتي", Toast.LENGTH_SHORT).show()
            } finally {
                audioRecorder.deleteFile(audioFile)
            }
        }
    }

    private fun handleDiscussAttachScreenshotClick() {
        if (lastDisplayedQuestion == null) return
        if (AppContainer.overlayStateHolder.overlayState.value is AssistantOverlayState.Processing) return
        if (extraDiscussionImages.size >= MAX_EXTRA_DISCUSSION_IMAGES) {
            Toast.makeText(this, "الحد الأقصى 3 صور إضافية", Toast.LENGTH_SHORT).show()
            return
        }

        val captureMode = AppContainer.preferencesRepository.currentSnapshot().screenCaptureMode
        when (captureMode) {
            ScreenCaptureMode.ACCESSIBILITY_ONLY -> {
                if (!IstraqAccessibilityService.isConnected) {
                    overlayController.showAccessibilityActivationAlert {
                        runCatching {
                            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            startActivity(intent)
                        }
                    }
                    return
                }
                captureExtraDiscussScreenshotViaAccessibility()
            }

            ScreenCaptureMode.ACCESSIBILITY_FIRST -> {
                if (IstraqAccessibilityService.isConnected) {
                    captureExtraDiscussScreenshotViaAccessibility()
                } else {
                    captureExtraDiscussScreenshotViaMediaProjection()
                }
            }

            ScreenCaptureMode.MEDIA_PROJECTION_SINGLE_FRAME -> {
                captureExtraDiscussScreenshotViaMediaProjection()
            }
        }
    }

    private fun captureExtraDiscussScreenshotViaAccessibility() {
        serviceScope.launch {
            try {
                overlayController.setOverlayVisibleForScreenshot(false)
                delay(170L)
                val jpegBytes = IstraqAccessibilityService.captureSingleFrameJpeg()
                overlayController.setOverlayVisibleForScreenshot(true, restoreResultCard = true)
                onExtraDiscussionImageCaptured(jpegBytes)
            } catch (ce: CancellationException) {
                overlayController.setOverlayVisibleForScreenshot(true, restoreResultCard = true)
                throw ce
            } catch (t: Throwable) {
                overlayController.setOverlayVisibleForScreenshot(true, restoreResultCard = true)
                AppContainer.crashLogManager.recordNonFatal("captureExtraDiscussAccessibility", t)
                Toast.makeText(this@FloatingAssistantService, getString(R.string.vision_capture_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun captureExtraDiscussScreenshotViaMediaProjection() {
        serviceScope.launch {
            try {
                overlayController.setOverlayVisibleForScreenshot(false)
                val permIntent = Intent(this@FloatingAssistantService, ScreenCapturePermissionActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                }
                startActivity(permIntent)

                val grant = withTimeoutOrNull(30_000L) {
                    AppContainer.overlayStateHolder.mediaProjectionGrants.first()
                }
                if (grant == null || grant.resultCode != Activity.RESULT_OK || grant.data == null) {
                    overlayController.setOverlayVisibleForScreenshot(true, restoreResultCard = true)
                    Toast.makeText(
                        this@FloatingAssistantService,
                        "تم إلغاء مشاركة الشاشة أو انتهت المهلة",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@launch
                }

                delay(180L)
                startForegroundCompat(includeMediaProjection = true)
                val jpegBytes = try {
                    screenCaptureHelper.captureSingleFrameJpeg(
                        resultCode = grant.resultCode,
                        data = grant.data,
                    )
                } finally {
                    startForegroundCompat(includeMediaProjection = false)
                }
                overlayController.setOverlayVisibleForScreenshot(true, restoreResultCard = true)
                onExtraDiscussionImageCaptured(jpegBytes)
            } catch (ce: CancellationException) {
                startForegroundCompat(includeMediaProjection = false)
                overlayController.setOverlayVisibleForScreenshot(true, restoreResultCard = true)
                throw ce
            } catch (t: Throwable) {
                startForegroundCompat(includeMediaProjection = false)
                overlayController.setOverlayVisibleForScreenshot(true, restoreResultCard = true)
                AppContainer.crashLogManager.recordNonFatal("captureExtraDiscussMediaProjection", t)
                Toast.makeText(this@FloatingAssistantService, getString(R.string.vision_capture_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun onExtraDiscussionImageCaptured(jpegBytes: ByteArray?) {
        if (jpegBytes == null || jpegBytes.isEmpty()) {
            Toast.makeText(this, getString(R.string.vision_capture_failed), Toast.LENGTH_SHORT).show()
            return
        }
        if (extraDiscussionImages.size >= MAX_EXTRA_DISCUSSION_IMAGES) return
        extraDiscussionImages.add(jpegBytes)
        overlayController.setDiscussExtraImageCount(extraDiscussionImages.size)
        Toast.makeText(
            this,
            "تم إرفاق صورة إضافية (${extraDiscussionImages.size})",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun handleDiscussSubmit(
        note: String,
        audioBytes: ByteArray? = null,
    ) {
        val current = lastDisplayedQuestion ?: return
        val cleanNote = note.trim()
        val attachedExtras = extraDiscussionImages.toList()
        if (cleanNote.isEmpty() && audioBytes == null && attachedExtras.isEmpty()) return
        if (AppContainer.overlayStateHolder.overlayState.value is AssistantOverlayState.Processing) return

        AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Processing)
        overlayController.setPillState(PillState.SENDING)
        serviceScope.launch {
            try {
                val result = AppContainer.processVoiceQuestionUseCase.discussAnswer(
                    previousQuestion = current.heard,
                    previousAnswer = current.answer,
                    discussionNote = cleanNote,
                    imageBytes = current.imageBytes,
                    extraImages = attachedExtras,
                    discussionAudioBytes = audioBytes,
                    onPartialAnswer = { chunk -> handleStreamingPartial(chunk) },
                )
                extraDiscussionImages.clear()
                overlayController.setDiscussExtraImageCount(0)
                presentResult(
                    answer = result.answer,
                    topic = result.topic,
                    heard = result.heard,
                    alternatives = result.alternatives,
                    elapsedMs = result.elapsedMs,
                    isError = result.isError,
                    technicalDetails = result.technicalDetails,
                    sourceImageBytes = current.imageBytes,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                AppContainer.crashLogManager.recordNonFatal("handleDiscussSubmit", t)
                val err = sanitizeThrowable(t, "تعذر تحديث الإجابة")
                presentErrorCard(
                    message = err.userMessage,
                    technicalDetails = err.technicalDetails,
                    heard = current.heard,
                )
            } finally {
                overlayController.setPillState(PillState.IDLE)
            }
        }
    }

    private fun presentResult(
        answer: String,
        topic: String,
        heard: String,
        alternatives: List<String>,
        elapsedMs: Long,
        isError: Boolean,
        technicalDetails: String = "",
        sourceImageBytes: ByteArray? = null,
    ) {
        if (!isError && answer.isNotBlank()) {
            copyToClipboard(answer)
        }
        extraDiscussionImages.clear()
        overlayController.setDiscussExtraImageCount(0)
        if (isDiscussionVoiceActive) {
            isDiscussionVoiceActive = false
            isDiscussionUsingStt = false
            overlayController.setDiscussVoiceRecording(false)
        }
        lastDisplayedQuestion = LastDisplayedQuestion(
            heard = heard,
            topic = topic,
            answer = answer,
            alternatives = alternatives,
            rejectedAnswers = emptyList(),
            isError = isError,
            imageBytes = sourceImageBytes,
        )
        val removeHamza = AppContainer.preferencesRepository.currentSnapshot().removeHamza
        AppContainer.overlayStateHolder.updateOverlayState(
            AssistantOverlayState.Result(
                answer = answer,
                topic = topic,
                heard = heard,
                alternatives = alternatives,
                elapsedMs = elapsedMs,
                isError = isError,
                technicalDetails = technicalDetails,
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
            technicalDetails = technicalDetails,
        )
    }

    private fun presentErrorCard(
        message: String,
        technicalDetails: String = "",
        heard: String = "",
    ) {
        presentResult(
            answer = message.ifBlank { "حدث خطأ غير متوقع" },
            topic = "تنبيه",
            heard = heard,
            alternatives = emptyList(),
            elapsedMs = 0L,
            isError = true,
            technicalDetails = technicalDetails,
        )
    }

    private fun safeUiAction(actionTag: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            AppContainer.crashLogManager.recordNonFatal("FloatingService.$actionTag", t)
            val err = sanitizeThrowable(t, "حدث خطأ داخلي وتمت حماية التطبيق من الإغلاق")
            presentErrorCard(err.userMessage, technicalDetails = err.technicalDetails)
            overlayController.setPillState(PillState.IDLE)
        }
    }

    private fun sanitizeThrowable(t: Throwable, fallback: String): UserErrorSanitizer.SanitizedError {
        val snap = runCatching { AppContainer.preferencesRepository.currentSnapshot() }.getOrNull()
        return UserErrorSanitizer.fromThrowable(
            t = t,
            providerLabel = snap?.selectedProvider?.displayNameAr.orEmpty(),
            modelName = snap?.activeModelName.orEmpty(),
            fallbackMessage = fallback,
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
                if (AppContainer.overlayStateHolder.overlayState.value != expectedState) break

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
        runCatching {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("istraq_answer", text))
        }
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
        AppContainer.overlayStateHolder.setFloatingServiceRunning(running)
        runCatching {
            TileService.requestListeningState(
                this,
                ComponentName(this, IstraqTileService::class.java)
            )
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::overlayController.isInitialized) {
            overlayController.onConfigurationChanged()
        }
    }

    override fun onDestroy() {
        vadMonitorJob?.cancel()
        setRunningState(false)
        AppContainer.overlayStateHolder.updateOverlayState(AssistantOverlayState.Idle)
        serviceScope.cancel()
        offlineSttEngine.release()
        audioRecorder.cancelAndDelete()
        overlayController.destroy()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "istraq_floating_channel"
        const val NOTIFICATION_ID = 101
        const val ACTION_STOP = "com.example.action.STOP_FLOATING_ASSISTANT"

        private const val VAD_POLL_INTERVAL_MS = 100L
        private const val VAD_INITIAL_GRACE_MS = 500L
        private const val VAD_SPEECH_THRESHOLD = 1300
        private const val VAD_SILENCE_THRESHOLD = 850
        private const val VAD_SILENCE_DURATION_MS = 1500L
        private const val MAX_EXTRA_DISCUSSION_IMAGES = 3
    }
}
