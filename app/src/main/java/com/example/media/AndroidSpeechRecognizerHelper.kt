package com.example.media

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlin.math.roundToInt

class AndroidSpeechRecognizerHelper(private val context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager: AudioManager? =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var speechRecognizer: SpeechRecognizer? = null
    private val mutedStreams = mutableSetOf<Int>()

    @Volatile
    private var latestRmsAmplitude: Int = 0

    @Volatile
    private var isListening: Boolean = false

    @Volatile
    private var isAwaitingRetry: Boolean = false

    @Volatile
    private var lastPartialText: String = ""

    private var hasRetriedServerDisconnect: Boolean = false
    private var sessionGeneration: Long = 0L
    private var activeVocabularyHint: String = ""
    private var activeOnStarted: (() -> Unit)? = null
    private var activeOnFinalResult: ((String) -> Unit)? = null
    private var activeOnError: ((String) -> Unit)? = null

    private val unmuteSafetyRunnable = Runnable {
        unmuteAudioStreams()
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            latestRmsAmplitude = (norm * 14000f).roundToInt()
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            latestRmsAmplitude = 0
            unmuteAudioStreams()
        }

        override fun onError(error: Int) {
            if (!isListening) return
            isListening = false
            latestRmsAmplitude = 0

            val partial = lastPartialText.trim()
            if (partial.isNotEmpty() &&
                (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH)
            ) {
                unmuteAudioStreams()
                val cb = activeOnFinalResult
                clearActiveCallbacks()
                runCatching { cb?.invoke(partial) }
                return
            }

            if (error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED && !hasRetriedServerDisconnect) {
                hasRetriedServerDisconnect = true
                val gen = sessionGeneration
                isAwaitingRetry = true
                Log.w(TAG, "SpeechRecognizer Error 11 (ERROR_SERVER_DISCONNECTED); destroying & retrying once silently")
                destroyRecognizerOnly()
                mainHandler.postDelayed({
                    if (sessionGeneration != gen || !isAwaitingRetry) return@postDelayed
                    isAwaitingRetry = false
                    startRecognizerCall(notifyStarted = false)
                }, SERVER_DISCONNECT_RETRY_DELAY_MS)
                return
            }

            unmuteAudioStreams()
            val message = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "لم يتم التقاط كلام واضح، حاول مجدداً"
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "تعذر التفريغ المحلي، تحقق من الشبكة ($error)"
                SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "ERROR_SERVER_DISCONNECTED ($error): تعذر الاتصال بخدمة التفريغ الصوتي"
                else -> "تعذر التفريغ الصوتي ($error)"
            }
            val cb = activeOnError
            clearActiveCallbacks()
            runCatching { cb?.invoke(message) }
        }

        override fun onResults(results: Bundle?) {
            if (!isListening) return
            isListening = false
            latestRmsAmplitude = 0
            unmuteAudioStreams()

            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty().ifEmpty { lastPartialText.trim() }
            val onFinal = activeOnFinalResult
            val onErr = activeOnError
            clearActiveCallbacks()
            if (best.isEmpty()) {
                runCatching { onErr?.invoke("لم يتم التقاط كلام واضح") }
            } else {
                runCatching { onFinal?.invoke(best) }
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull()?.trim().orEmpty()
            if (partial.isNotEmpty()) lastPartialText = partial
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    fun getCurrentAmplitude(): Int = latestRmsAmplitude

    fun startListening(
        vocabularyHint: String,
        onStarted: () -> Unit = {},
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit,
    ): Boolean {
        if (!isAvailable(appContext)) return false
        runOnMainSyncOrPost {
            startListeningOnMain(vocabularyHint, onStarted, onFinalResult, onError)
        }
        return true
    }

    private fun startListeningOnMain(
        vocabularyHint: String,
        onStarted: () -> Unit,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        cancelOnMain(keepMuted = false)
        sessionGeneration++
        hasRetriedServerDisconnect = false
        isAwaitingRetry = false
        activeVocabularyHint = vocabularyHint
        activeOnStarted = onStarted
        activeOnFinalResult = onFinalResult
        activeOnError = onError

        muteAudioStreamsTemporarily()
        startRecognizerCall(notifyStarted = true)
    }

    private fun startRecognizerCall(notifyStarted: Boolean) {
        try {
            val recognizer = ensureRecognizer()
            lastPartialText = ""
            latestRmsAmplitude = 0
            isListening = true

            val intent = buildRecognizerIntent(activeVocabularyHint)
            recognizer.startListening(intent)
            if (notifyStarted) {
                activeOnStarted?.invoke()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to start Android SpeechRecognizer", t)
            val cb = activeOnError
            destroyRecognizerOnly()
            unmuteAudioStreams()
            isListening = false
            isAwaitingRetry = false
            clearActiveCallbacks()
            runCatching { cb?.invoke("تعذر تشغيل التفريغ الصوتي المحلي: ${t.javaClass.simpleName}") }
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer {
        speechRecognizer?.let { return it }
        return SpeechRecognizer.createSpeechRecognizer(appContext).also { created ->
            created.setRecognitionListener(recognitionListener)
            speechRecognizer = created
        }
    }

    private fun buildRecognizerIntent(vocabularyHint: String): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && vocabularyHint.isNotBlank()) {
                val biasingList = ArrayList(
                    vocabularyHint.split('،', ',', '|', ';')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .take(40)
                )
                if (biasingList.isNotEmpty()) {
                    putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, biasingList)
                }
            }
        }
    }

    fun stopListening() {
        runOnMainSyncOrPost {
            runCatching { speechRecognizer?.stopListening() }
        }
    }

    fun cancel() {
        runOnMainSyncOrPost {
            cancelOnMain(keepMuted = false)
        }
    }

    fun release() {
        runOnMainSyncOrPost {
            cancelOnMain(keepMuted = false)
            destroyRecognizerOnly()
        }
    }

    private fun cancelOnMain(keepMuted: Boolean) {
        sessionGeneration++
        isListening = false
        isAwaitingRetry = false
        latestRmsAmplitude = 0
        lastPartialText = ""
        clearActiveCallbacks()
        runCatching { speechRecognizer?.cancel() }
        if (!keepMuted) {
            unmuteAudioStreams()
        }
    }

    private fun destroyRecognizerOnly() {
        val existing = speechRecognizer
        speechRecognizer = null
        if (existing != null) {
            runCatching { existing.cancel() }
            runCatching { existing.destroy() }
        }
    }

    private fun clearActiveCallbacks() {
        activeOnStarted = null
        activeOnFinalResult = null
        activeOnError = null
    }

    private fun muteAudioStreamsTemporarily() {
        val manager = audioManager ?: return
        mainHandler.removeCallbacks(unmuteSafetyRunnable)
        val streams = intArrayOf(
            AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_SYSTEM,
            AudioManager.STREAM_MUSIC,
        )
        for (stream in streams) {
            if (mutedStreams.contains(stream)) continue
            runCatching {
                if (!manager.isStreamMute(stream)) {
                    manager.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
                    mutedStreams.add(stream)
                }
            }.onFailure { err ->
                Log.w(TAG, "Unable to mute stream $stream (likely DND restriction)", err)
            }
        }
        mainHandler.postDelayed(unmuteSafetyRunnable, MUTE_SAFETY_TIMEOUT_MS)
    }

    private fun unmuteAudioStreams() {
        mainHandler.removeCallbacks(unmuteSafetyRunnable)
        val manager = audioManager ?: return
        if (mutedStreams.isEmpty()) return
        val toRestore = mutedStreams.toList()
        mutedStreams.clear()
        for (stream in toRestore) {
            runCatching {
                manager.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
            }.onFailure { err ->
                Log.w(TAG, "Unable to unmute stream $stream", err)
            }
        }
    }

    private fun runOnMainSyncOrPost(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        private const val TAG = "AndroidSpeechHelper"
        private const val SERVER_DISCONNECT_RETRY_DELAY_MS = 120L
        private const val MUTE_SAFETY_TIMEOUT_MS = 15_000L

        fun isAvailable(context: Context): Boolean {
            return runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
        }
    }
}
