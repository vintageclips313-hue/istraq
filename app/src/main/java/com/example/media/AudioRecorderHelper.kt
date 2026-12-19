package com.example.media

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import java.io.File

class AudioRecorderHelper(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null

    fun startRecording(): Boolean {
        cancelAndDelete()
        val outputFile = File(context.cacheDir, "istraq_q_${System.currentTimeMillis()}.m4a")
        return try {
            val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(1)
                setAudioSamplingRate(16000)
                setAudioEncodingBitRate(48000)
                setOutputFile(outputFile.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            currentFile = outputFile
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start audio recording", e)
            runCatching { recorder?.release() }
            recorder = null
            deleteFile(outputFile)
            currentFile = null
            false
        }
    }

    fun stopAndGetFile(): File? {
        val activeRecorder = recorder ?: return null
        val file = currentFile
        recorder = null
        currentFile = null
        return try {
            activeRecorder.stop()
            activeRecorder.release()
            if (file != null && file.exists() && file.length() > 0L) {
                file
            } else {
                deleteFile(file)
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop audio recording cleanly", e)
            runCatching { activeRecorder.release() }
            deleteFile(file)
            null
        }
    }

    fun getMaxAmplitude(): Int {
        return try {
            recorder?.maxAmplitude ?: 0
        } catch (_: Exception) {
            0
        }
    }

    fun cancelAndDelete() {
        val activeRecorder = recorder
        val file = currentFile
        recorder = null
        currentFile = null
        if (activeRecorder != null) {
            runCatching { activeRecorder.stop() }
            runCatching { activeRecorder.release() }
        }
        deleteFile(file)
    }

    fun deleteFile(file: File?) {
        if (file != null && file.exists()) {
            runCatching { file.delete() }
        }
    }

    companion object {
        private const val TAG = "AudioRecorderHelper"
    }
}
