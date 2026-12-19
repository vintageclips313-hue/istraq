package com.example.media

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlin.math.roundToInt

class AndroidSpeechRecognizerHelper(private val context: Context) {
    private var speechRecognizer: SpeechRecognizer? = null
    private var latestRmsAmplitude: Int = 0
    private var isListening: Boolean = false
    private var lastPartialText: String = ""

    fun getCurrentAmplitude(): Int = latestRmsAmplitude

    fun startListening(
        vocabularyHint: String,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit,
    ): Boolean {
        if (!isAvailable(context)) return false
        cancel()

        return try {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            lastPartialText = ""
            latestRmsAmplitude = 0
            isListening = true

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) {
                    // Map [-2..10] dB into [0..14000] scale matching MediaRecorder amplitude
                    val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    latestRmsAmplitude = (norm * 14000f).roundToInt()
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() {
                    latestRmsAmplitude = 0
                }

                override fun onError(error: Int) {
                    if (!isListening) return
                    isListening = false
                    latestRmsAmplitude = 0
                    val partial = lastPartialText.trim()
                    if (partial.isNotEmpty() && (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH)) {
                        onFinalResult(partial)
                        return
                    }
                    val message = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "لم يتم التقاط كلام واضح، حاول مجدداً"
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "تعذر التفريغ المحلي، تحقق من الشبكة"
                        else -> "تعذر التفريغ الصوتي ($error)"
                    }
                    onError(message)
                }

                override fun onResults(results: Bundle?) {
                    if (!isListening) return
                    isListening = false
                    latestRmsAmplitude = 0
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty().ifEmpty { lastPartialText.trim() }
                    if (best.isEmpty()) {
                        onError("لم يتم التقاط كلام واضح")
                    } else {
                        onFinalResult(best)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull()?.trim().orEmpty()
                    if (partial.isNotEmpty()) lastPartialText = partial
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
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

            speechRecognizer = recognizer
            recognizer.startListening(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start Android SpeechRecognizer", e)
            cancel()
            false
        }
    }

    fun stopListening() {
        runCatching { speechRecognizer?.stopListening() }
    }

    fun cancel() {
        isListening = false
        latestRmsAmplitude = 0
        lastPartialText = ""
        runCatching { speechRecognizer?.cancel() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    companion object {
        private const val TAG = "AndroidSpeechHelper"

        fun isAvailable(context: Context): Boolean {
            return runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
        }
    }
}
