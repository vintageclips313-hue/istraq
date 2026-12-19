package com.example.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Offline Arabic Speech-to-Text engine.
 * - Uses Vosk Arabic model (`vosk-model-ar` in filesDir or bundled assets) when available.
 * - Falls back seamlessly to AndroidSpeechRecognizerHelper (0 MB fallback) if Vosk model is absent or fails.
 */
class OfflineArabicSttEngine(
    private val context: Context,
    private val androidSpeechFallback: AndroidSpeechRecognizerHelper = AndroidSpeechRecognizerHelper(context),
) {
    private val appContext = context.applicationContext
    private val modelDir: File = File(appContext.filesDir, VOSK_MODEL_DIR_NAME)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var voskModel: Model? = null

    @Volatile
    private var recognitionJob: Job? = null

    @Volatile
    private var activeAudioRecord: AudioRecord? = null

    @Volatile
    private var isRecordingVosk: Boolean = false

    @Volatile
    private var latestAmplitude: Int = 0

    @Volatile
    private var lastPartialText: String = ""

    @Volatile
    private var pendingOnFinalResult: ((String) -> Unit)? = null

    @Volatile
    private var pendingOnError: ((String) -> Unit)? = null

    fun isVoskModelAvailable(): Boolean {
        if (hasValidVoskModelFiles(modelDir)) return true
        return hasBundledAssetDirectory(ASSET_VOSK_DIR)
    }

    fun isOfflineOrFallbackAvailable(): Boolean {
        return isVoskModelAvailable() || AndroidSpeechRecognizerHelper.isAvailable(appContext)
    }

    fun getCurrentAmplitude(): Int {
        return if (isRecordingVosk) latestAmplitude else androidSpeechFallback.getCurrentAmplitude()
    }

    fun startListening(
        vocabularyHint: String,
        preferVosk: Boolean = true,
        onStarted: () -> Unit = {},
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit,
    ): Boolean {
        if (preferVosk && isVoskModelAvailable() && hasMicPermission()) {
            val started = startVoskListening(
                onStarted = onStarted,
                onFinalResult = onFinalResult,
                onError = { voskErr ->
                    Log.w(TAG, "Vosk failed ($voskErr), falling back to Android SpeechRecognizer")
                    if (AndroidSpeechRecognizerHelper.isAvailable(appContext)) {
                        val fbStarted = androidSpeechFallback.startListening(
                            vocabularyHint = vocabularyHint,
                            onStarted = onStarted,
                            onFinalResult = onFinalResult,
                            onError = onError,
                        )
                        if (!fbStarted) onError(voskErr)
                    } else {
                        onError(voskErr)
                    }
                },
            )
            if (started) return true
        }

        return androidSpeechFallback.startListening(
            vocabularyHint = vocabularyHint,
            onStarted = onStarted,
            onFinalResult = onFinalResult,
            onError = onError,
        )
    }

    fun stopListening() {
        if (isRecordingVosk) {
            isRecordingVosk = false
            runCatching { activeAudioRecord?.stop() }
        } else {
            androidSpeechFallback.stopListening()
        }
    }

    fun cancel() {
        isRecordingVosk = false
        latestAmplitude = 0
        lastPartialText = ""
        pendingOnFinalResult = null
        pendingOnError = null
        recognitionJob?.cancel()
        recognitionJob = null
        runCatching {
            activeAudioRecord?.stop()
            activeAudioRecord?.release()
        }
        activeAudioRecord = null
        androidSpeechFallback.cancel()
    }

    fun release() {
        cancel()
        androidSpeechFallback.release()
        runCatching { voskModel?.close() }
        voskModel = null
        scope.cancel()
    }

    private fun startVoskListening(
        onStarted: () -> Unit,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit,
    ): Boolean {
        cancel()
        pendingOnFinalResult = onFinalResult
        pendingOnError = onError
        isRecordingVosk = true
        lastPartialText = ""
        latestAmplitude = 0

        recognitionJob = scope.launch {
            var recognizer: Recognizer? = null
            var audioRecord: AudioRecord? = null
            try {
                val model = ensureVoskModelLoaded()
                if (model == null) {
                    isRecordingVosk = false
                    withContext(Dispatchers.Main) {
                        pendingOnError?.invoke("نموذج Vosk العربي غير جاهز")
                    }
                    return@launch
                }

                val minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(4096)

                audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2,
                )
                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                    isRecordingVosk = false
                    withContext(Dispatchers.Main) {
                        pendingOnError?.invoke("تعذر تهيئة مسجل الصوت لنموذج Vosk")
                    }
                    return@launch
                }

                activeAudioRecord = audioRecord
                recognizer = Recognizer(model, SAMPLE_RATE_HZ.toFloat())
                audioRecord.startRecording()

                withContext(Dispatchers.Main) { onStarted() }

                val buffer = ShortArray(2048)
                val finalBuffer = StringBuilder()

                while (isActive && isRecordingVosk) {
                    val read = audioRecord.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        updateAmplitude(buffer, read)
                        if (recognizer.acceptWaveForm(buffer, read)) {
                            val segmentText = extractVoskField(recognizer.result, "text")
                            if (segmentText.isNotEmpty()) {
                                if (finalBuffer.isNotEmpty()) finalBuffer.append(' ')
                                finalBuffer.append(segmentText)
                            }
                        } else {
                            val partial = extractVoskField(recognizer.partialResult, "partial")
                            if (partial.isNotEmpty()) lastPartialText = partial
                        }
                    } else if (read < 0) {
                        break
                    }
                }

                val tail = extractVoskField(recognizer.finalResult, "text")
                if (tail.isNotEmpty()) {
                    if (finalBuffer.isNotEmpty()) finalBuffer.append(' ')
                    finalBuffer.append(tail)
                }

                val transcript = finalBuffer.toString().trim().ifEmpty { lastPartialText.trim() }
                isRecordingVosk = false
                latestAmplitude = 0

                withContext(Dispatchers.Main) {
                    if (transcript.isNotEmpty()) {
                        pendingOnFinalResult?.invoke(transcript)
                    } else {
                        pendingOnError?.invoke("لم يتم التقاط كلام واضح")
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Vosk offline recognition failed", t)
                isRecordingVosk = false
                latestAmplitude = 0
                withContext(Dispatchers.Main) {
                    pendingOnError?.invoke("تعذر التفريغ المحلي (Vosk)")
                }
            } finally {
                runCatching { recognizer?.close() }
                runCatching {
                    audioRecord?.stop()
                    audioRecord?.release()
                }
                if (activeAudioRecord === audioRecord) {
                    activeAudioRecord = null
                }
            }
        }
        return true
    }

    private fun ensureVoskModelLoaded(): Model? {
        voskModel?.let { return it }
        synchronized(this) {
            voskModel?.let { return it }
            if (!hasValidVoskModelFiles(modelDir)) {
                copyAssetDirectoryIfPresent(ASSET_VOSK_DIR, modelDir)
            }
            if (!hasValidVoskModelFiles(modelDir)) return null
            return runCatching {
                Model(modelDir.absolutePath).also { voskModel = it }
            }.onFailure { err ->
                Log.e(TAG, "Failed opening Vosk model at ${modelDir.absolutePath}", err)
            }.getOrNull()
        }
    }

    private fun hasValidVoskModelFiles(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        val children = dir.listFiles() ?: return false
        return children.isNotEmpty() && (
            File(dir, "am").exists() ||
                File(dir, "conf").exists() ||
                File(dir, "graph").exists()
            )
    }

    private fun hasBundledAssetDirectory(assetPath: String): Boolean {
        return runCatching {
            val entries = appContext.assets.list(assetPath)
            entries != null && entries.isNotEmpty()
        }.getOrDefault(false)
    }

    private fun copyAssetDirectoryIfPresent(assetPath: String, targetDir: File) {
        runCatching {
            val children = appContext.assets.list(assetPath) ?: return
            if (children.isEmpty()) return
            if (!targetDir.exists()) targetDir.mkdirs()
            for (name in children) {
                val subAsset = "$assetPath/$name"
                val subTarget = File(targetDir, name)
                val nested = appContext.assets.list(subAsset)
                if (nested != null && nested.isNotEmpty()) {
                    copyAssetDirectoryIfPresent(subAsset, subTarget)
                } else {
                    appContext.assets.open(subAsset).use { input ->
                        FileOutputStream(subTarget).use { output ->
                            input.copyTo(output, bufferSize = 16_384)
                        }
                    }
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "No bundled Vosk asset copied from $assetPath", err)
        }
    }

    private fun updateAmplitude(samples: ShortArray, count: Int) {
        var peak = 0
        for (i in 0 until count) {
            val a = abs(samples[i].toInt())
            if (a > peak) peak = a
        }
        latestAmplitude = (peak * 0.7f).roundToInt().coerceIn(0, 32767)
    }

    private fun extractVoskField(jsonText: String?, key: String): String {
        if (jsonText.isNullOrBlank()) return ""
        return runCatching {
            JSONObject(jsonText).optString(key, "").trim()
        }.getOrDefault("")
    }

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        private const val TAG = "OfflineArabicStt"
        private const val SAMPLE_RATE_HZ = 16_000
        private const val ASSET_VOSK_DIR = "vosk-model-ar"
        private const val VOSK_MODEL_DIR_NAME = "vosk-model-ar"
    }
}
