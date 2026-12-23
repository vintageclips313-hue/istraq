package com.example.data

import android.util.Log
import com.example.data.ai.executeCancellable
import com.example.domain.model.AiProvider
import com.example.domain.security.InputValidation
import com.example.domain.security.SecurityRedactor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

class WhisperSttClient(private val httpClient: OkHttpClient) {

    suspend fun transcribe(
        audioBytes: ByteArray,
        provider: AiProvider,
        apiKey: String,
        vocabularyHint: String = "",
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("مفتاح Whisper غير متوفر"))
        }
        if (audioBytes.size.toLong() > InputValidation.MAX_AUDIO_UPLOAD_BYTES) {
            return@withContext Result.failure(
                InputValidation.SizeLimitExceededException(InputValidation.MAX_AUDIO_UPLOAD_BYTES)
            )
        }

        val (url, model) = when (provider) {
            AiProvider.GROQ -> "https://api.groq.com/openai/v1/audio/transcriptions" to "whisper-large-v3-turbo"
            AiProvider.OPENAI -> "https://api.openai.com/v1/audio/transcriptions" to "whisper-1"
            else -> return@withContext Result.failure(IllegalArgumentException("مزوّد Whisper غير مدعوم"))
        }

        val bodyBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                "question.m4a",
                audioBytes.toRequestBody("audio/m4a".toMediaType())
            )
            .addFormDataPart("model", model)
            .addFormDataPart("language", "ar")
            .addFormDataPart("response_format", "json")

        val promptHint = buildString {
            append("اللغة العربية الفصحى واللهجات العربية.")
            if (vocabularyHint.isNotBlank()) {
                append(" المصطلحات: ").append(vocabularyHint.take(400))
            }
        }
        bodyBuilder.addFormDataPart("prompt", promptHint)

        val request = Request.Builder()
            .url(url)
            .post(bodyBuilder.build())
            .header("Authorization", "Bearer $cleanKey")
            .header("Connection", "close")
            .build()

        try {
            httpClient.executeCancellable(request).use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    Log.e(TAG, "Whisper HTTP ${response.code}: ${SecurityRedactor.truncateAndRedact(rawBody, 200)}")
                    return@withContext Result.failure(IllegalStateException("فشل تفريغ الصوت (${response.code})"))
                }
                val text = JSONObject(rawBody).optString("text", "").trim()
                if (text.isEmpty()) {
                    Result.failure(IllegalStateException("لم يرجع Whisper نصاً واضحاً"))
                } else {
                    Result.success(text)
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "Whisper request error (${e.javaClass.simpleName})")
            Result.failure(e)
        }
    }

    companion object {
        private const val TAG = "WhisperSttClient"
    }
}
