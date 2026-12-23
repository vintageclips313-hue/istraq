package com.example.data.ai

import android.os.SystemClock
import com.example.data.WhisperSttClient
import com.example.domain.model.AiProvider
import com.example.domain.model.ThinkingMode
import com.example.domain.repository.AiRequestConfig
import kotlinx.coroutines.CancellationException

interface SpeechToTextEngine {
    suspend fun transcribe(
        audioBytes: ByteArray,
        config: AiRequestConfig,
        vocabularyHint: String = config.vocabularyHint,
    ): Result<String>
}

class WhisperAndGeminiSttEngine(
    private val whisperSttClient: WhisperSttClient,
    private val geminiClient: GeminiClient,
) : SpeechToTextEngine {

    override suspend fun transcribe(
        audioBytes: ByteArray,
        config: AiRequestConfig,
        vocabularyHint: String,
    ): Result<String> {
        val whisperKey = config.whisperApiKey.trim()
        val whisperProvider = config.whisperProvider
        if (whisperKey.isNotEmpty() && whisperProvider != null) {
            val whisperRes = runCatching {
                whisperSttClient.transcribe(
                    audioBytes = audioBytes,
                    provider = whisperProvider,
                    apiKey = whisperKey,
                    vocabularyHint = vocabularyHint,
                )
            }.getOrElse { Result.failure(it) }
            if (whisperRes.isSuccess) return whisperRes
        }

        // Use ONLY the user's explicitly selected Gemini model (never a hardcoded unverified fallback).
        val selectedGeminiModel = if (config.provider == AiProvider.GEMINI) config.modelName.trim() else ""
        if (selectedGeminiModel.isEmpty()) {
            return Result.failure(
                IllegalStateException("تعذر تفريغ الصوت دون إعداد Whisper أو اختيار نموذج Gemini من الإعدادات.")
            )
        }

        val transcribePrompt = buildString {
            appendLine("فرّغ الكلام العربي في هذا التسجيل حرفياً بدقة دون أي إضافة أو إجابة.")
            if (vocabularyHint.isNotBlank()) {
                appendLine("تلميح مفردات ومصطلحات محتملة: $vocabularyHint")
            }
            append("أرجع JSON فقط: {\"answer\":\"النص المنطوق فقط\"}")
        }

        val transcribeConfig = AiRequestConfig(
            provider = AiProvider.GEMINI,
            apiKey = config.apiKey.trim(),
            modelName = selectedGeminiModel,
            useGoogleSearch = false,
            thinkingMode = ThinkingMode.FAST,
        )

        return try {
            val res = geminiClient.generate(
                payload = QueryPayload.Audio(audioBytes),
                promptText = transcribePrompt,
                config = transcribeConfig,
                startMs = SystemClock.elapsedRealtime(),
                useCorrectionSchema = true,
            )
            if (res.isError || res.answer.isBlank()) {
                Result.failure(IllegalStateException(res.answer.ifBlank { "تعذر تفريغ الصوت" }))
            } else {
                Result.success(res.answer)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
