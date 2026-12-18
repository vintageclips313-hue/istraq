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
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppContainer
import com.example.domain.model.AssistantOverlayState
import com.example.media.AudioRecorderHelper
import com.example.ui.OverlayController
import com.example.ui.PillState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class FloatingAssistantService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var audioRecorder: AudioRecorderHelper
    private lateinit var overlayController: OverlayController

    override fun onCreate() {
        super.onCreate()
        AppContainer.ensureInitialized(this)
        audioRecorder = AudioRecorderHelper(this)

        overlayController = OverlayController(
            context = this,
            sessionContextUseCase = AppContainer.sessionContextUseCase,
            amplitudeProvider = { audioRecorder.getMaxAmplitude() },
            onPillClick = { handlePillClick() },
            onCopyClick = { text ->
                copyToClipboard(text)
                Toast.makeText(this, getString(R.string.status_copied), Toast.LENGTH_SHORT).show()
            },
        )

        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        AppContainer.updateOverlayState(AssistantOverlayState.Idle)
        overlayController.showPill()
        setRunningState(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        setRunningState(true)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun handlePillClick() {
        when (AppContainer.overlayState.value) {
            is AssistantOverlayState.Processing -> {
                Toast.makeText(this, getString(R.string.status_sending), Toast.LENGTH_SHORT).show()
            }

            is AssistantOverlayState.Idle, is AssistantOverlayState.Result -> {
                val started = audioRecorder.startRecording()
                if (started) {
                    AppContainer.updateOverlayState(AssistantOverlayState.Recording)
                    overlayController.setPillState(PillState.RECORDING)
                } else {
                    Toast.makeText(this, getString(R.string.mic_start_failed), Toast.LENGTH_SHORT).show()
                    AppContainer.updateOverlayState(AssistantOverlayState.Idle)
                    overlayController.setPillState(PillState.IDLE)
                }
            }

            is AssistantOverlayState.Recording -> {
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
                        if (!result.isError) {
                            copyToClipboard(result.answer)
                        }
                        AppContainer.updateOverlayState(
                            AssistantOverlayState.Result(
                                answer = result.answer,
                                topic = result.topic,
                                heard = result.heard,
                                elapsedMs = result.elapsedMs,
                                isError = result.isError,
                            )
                        )
                        overlayController.showResult(
                            answer = result.answer,
                            topic = result.topic,
                            heard = result.heard,
                            elapsedMs = result.elapsedMs,
                            isError = result.isError,
                        )
                    } finally {
                        audioRecorder.deleteFile(audioFile)
                        overlayController.setPillState(PillState.IDLE)
                    }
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
        setRunningState(false)
        AppContainer.updateOverlayState(AssistantOverlayState.Idle)
        serviceScope.cancel()
        audioRecorder.cancelAndDelete()
        overlayController.destroy()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "istraq_floating_channel"
        const val NOTIFICATION_ID = 101
        const val ACTION_STOP = "com.example.action.STOP_FLOATING_ASSISTANT"

        @Volatile
        var isRunning: Boolean = false
            private set

        private val _isRunningFlow = MutableStateFlow(false)
        val isRunningFlow: StateFlow<Boolean> = _isRunningFlow.asStateFlow()
    }
}
