package com.example.data.ai

import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.example.domain.model.AiProvider
import com.example.domain.model.UserErrorSanitizer
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.AiRequestConfig
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class OpenAiCompatibleClient(
    private val httpClient: OkHttpClient,
) : AiProviderClient {

    override suspend fun generate(
        payload: QueryPayload,
        promptText: String,
        config: AiRequestConfig,
        startMs: Long,
        useCorrectionSchema: Boolean,
    ): VoiceQueryResult {
        val provider = config.provider
        val baseUrl = if (provider == AiProvider.CUSTOM) config.customBaseUrl.trim() else provider.defaultBaseUrl
        val cleanBase = baseUrl.trimEnd('/')
        val apiKey = config.apiKey.trim()
        val modelName = config.modelName.trim().ifEmpty { provider.defaultModel }

        if (cleanBase.isEmpty()) {
            return VoiceQueryResult("يرجى إدخال Base URL للمزوّد المخصّص", "عام", elapsedMs = 0L, isError = true)
        }
        if (apiKey.isEmpty() && provider != AiProvider.CUSTOM) {
            return VoiceQueryResult("يرجى إدخال مفتاح API لـ ${provider.displayNameAr}", "عام", elapsedMs = 0L, isError = true)
        }

        val messageContent: Any = when (payload) {
            is QueryPayload.Image -> {
                val dataUrl = "data:image/jpeg;base64,${Base64.encodeToString(payload.bytes, Base64.NO_WRAP)}"
                JSONArray()
                    .put(JSONObject().put("type", "text").put("text", promptText))
                    .put(
                        JSONObject()
                            .put("type", "image_url")
                            .put("image_url", JSONObject().put("url", dataUrl))
                    )
            }
            is QueryPayload.Text, is QueryPayload.Audio -> promptText
        }

        val body = JSONObject().apply {
            put("model", modelName)
            put(
                "messages",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("content", messageContent)
                )
            )
            put("temperature", 0.2)
            put("max_tokens", 1024)
        }

        val reqBuilder = Request.Builder()
            .url("$cleanBase/chat/completions")
            .post(body.toString().toRequestBody(AiResponseParser.JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json; charset=UTF-8")
            .header("Connection", "close")
        if (apiKey.isNotEmpty()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }
        if (provider == AiProvider.OPENROUTER) {
            reqBuilder.header("HTTP-Referer", "https://istraq.app")
            reqBuilder.header("X-Title", "Istraq Assistant")
        }

        return try {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val elapsed = SystemClock.elapsedRealtime() - startMs
                if (!resp.isSuccessful) {
                    Log.e(TAG, "${provider.displayNameAr} HTTP ${resp.code}: $raw")
                    val sanitized = UserErrorSanitizer.fromHttpFailure(
                        code = resp.code,
                        responseBody = raw,
                        providerLabel = provider.displayNameAr,
                        modelName = modelName,
                    )
                    return VoiceQueryResult(
                        answer = sanitized.userMessage,
                        topic = "تنبيه",
                        elapsedMs = elapsed,
                        isError = true,
                        technicalDetails = sanitized.technicalDetails,
                    )
                }
                val contentText = extractTextFromChat(raw)
                AiResponseParser.toVoiceQueryResult(contentText, elapsed)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "${provider.displayNameAr} error", t)
            val sanitized = UserErrorSanitizer.fromThrowable(
                t = t,
                providerLabel = provider.displayNameAr,
                modelName = modelName,
                fallbackMessage = "تعذر الاتصال بـ ${provider.displayNameAr}",
            )
            VoiceQueryResult(
                answer = sanitized.userMessage,
                topic = "تنبيه",
                elapsedMs = SystemClock.elapsedRealtime() - startMs,
                isError = true,
                technicalDetails = sanitized.technicalDetails,
            )
        }
    }

    override suspend fun fetchModels(
        provider: AiProvider,
        apiKey: String,
        customBaseUrl: String,
    ): Result<List<String>> {
        val cleanKey = apiKey.trim()
        val effectiveBase = if (provider == AiProvider.CUSTOM) customBaseUrl.trim() else provider.defaultBaseUrl
        if (effectiveBase.isEmpty()) {
            return Result.failure(IllegalArgumentException("أدخل Base URL أولاً"))
        }
        val modelsUrl = "${effectiveBase.trimEnd('/')}/models"
        val reqBuilder = Request.Builder().url(modelsUrl).get()
        if (cleanKey.isNotEmpty()) {
            reqBuilder.header("Authorization", "Bearer $cleanKey")
        }
        return runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val arr = JSONObject(body).optJSONArray("data") ?: JSONArray()
                val fetched = buildList {
                    for (i in 0 until arr.length()) {
                        val id = arr.optJSONObject(i)?.optString("id", "")?.trim().orEmpty()
                        if (id.isNotEmpty()) add(id)
                    }
                }.distinct().take(60)
                if (fetched.isEmpty()) provider.suggestedModels else fetched
            }
        }
    }

    private fun extractTextFromChat(responseJson: String): String {
        return try {
            val root = JSONObject(responseJson)
            val choices = root.optJSONArray("choices") ?: return ""
            if (choices.length() == 0) return ""
            choices.optJSONObject(0)?.optJSONObject("message")?.optString("content", "").orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    companion object {
        private const val TAG = "OpenAiCompatClient"
    }
}
