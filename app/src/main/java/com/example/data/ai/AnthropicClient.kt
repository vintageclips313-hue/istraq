package com.example.data.ai

import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.example.domain.model.AiProvider
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.AiRequestConfig
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class AnthropicClient(
    private val httpClient: OkHttpClient,
) : AiProviderClient {

    override suspend fun generate(
        payload: QueryPayload,
        promptText: String,
        config: AiRequestConfig,
        startMs: Long,
        useCorrectionSchema: Boolean,
    ): VoiceQueryResult {
        val apiKey = config.apiKey.trim()
        val modelName = config.modelName.trim().ifEmpty { AiProvider.ANTHROPIC.defaultModel }
        if (apiKey.isEmpty()) {
            return VoiceQueryResult("يرجى إدخال مفتاح Anthropic API", "عام", elapsedMs = 0L, isError = true)
        }

        val contentArr = JSONArray()
        if (payload is QueryPayload.Image) {
            contentArr.put(
                JSONObject()
                    .put("type", "image")
                    .put(
                        "source",
                        JSONObject()
                            .put("type", "base64")
                            .put("media_type", AiResponseParser.MIME_IMAGE_JPEG)
                            .put("data", Base64.encodeToString(payload.bytes, Base64.NO_WRAP))
                    )
            )
        }
        contentArr.put(JSONObject().put("type", "text").put("text", promptText))

        val body = JSONObject().apply {
            put("model", modelName)
            put("max_tokens", 1024)
            put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", contentArr)))
        }

        val req = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .post(body.toString().toRequestBody(AiResponseParser.JSON_MEDIA_TYPE))
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .header("Content-Type", "application/json; charset=UTF-8")
            .header("Connection", "close")
            .build()

        return try {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val elapsed = SystemClock.elapsedRealtime() - startMs
                if (!resp.isSuccessful) {
                    Log.e(TAG, "Anthropic HTTP ${resp.code}: $raw")
                    val sanitized = com.example.domain.model.UserErrorSanitizer.fromHttpFailure(
                        code = resp.code,
                        responseBody = raw,
                        providerLabel = AiProvider.ANTHROPIC.displayNameAr,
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
                val text = extractTextFromAnthropic(raw)
                AiResponseParser.toVoiceQueryResult(text, elapsed)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Anthropic error", t)
            val sanitized = com.example.domain.model.UserErrorSanitizer.fromThrowable(
                t = t,
                providerLabel = AiProvider.ANTHROPIC.displayNameAr,
                modelName = modelName,
                fallbackMessage = "تعذر الاتصال بـ Anthropic",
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
    ): Result<List<String>> = Result.success(provider.suggestedModels)

    private fun extractTextFromAnthropic(responseJson: String): String {
        return try {
            val root = JSONObject(responseJson)
            val arr = root.optJSONArray("content") ?: return ""
            buildString {
                for (i in 0 until arr.length()) {
                    val block = arr.optJSONObject(i) ?: continue
                    if (block.optString("type") == "text") {
                        append(block.optString("text", ""))
                    }
                }
            }
        } catch (_: Exception) {
            ""
        }
    }

    companion object {
        private const val TAG = "AnthropicClient"
    }
}
