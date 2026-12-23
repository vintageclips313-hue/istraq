package com.example.data.ai

import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.example.domain.model.AiProvider
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.AiRequestConfig
import com.example.domain.security.InputValidation
import com.example.domain.security.RequestRateLimiter
import com.example.domain.security.SecurityRedactor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class AnthropicClient(
    private val httpClient: OkHttpClient,
    private val onAttemptLog: ((String) -> Unit)? = null,
    private val rateLimiter: RequestRateLimiter = RequestRateLimiter(maxRequests = 30, windowMs = 60_000L),
) : AiProviderClient {

    override suspend fun generate(
        payload: QueryPayload,
        promptText: String,
        config: AiRequestConfig,
        startMs: Long,
        useCorrectionSchema: Boolean,
        onPartialText: ((String) -> Unit)?,
    ): VoiceQueryResult {
        val effectiveStartMs = if (startMs > 0L) startMs else SystemClock.elapsedRealtime()
        val attemptStart = SystemClock.elapsedRealtime()
        val apiKey = config.apiKey.trim()
        val modelName = InputValidation.sanitizeModelName(config.modelName).ifEmpty { AiProvider.ANTHROPIC.defaultModel }
        if (apiKey.isEmpty()) {
            return VoiceQueryResult("يرجى إدخال مفتاح Anthropic API", "عام", elapsedMs = 0L, isError = true, modelUsed = modelName)
        }
        if (!rateLimiter.tryAcquire()) {
            val waitSec = ((rateLimiter.retryAfterMs() + 999L) / 1000L).coerceAtLeast(1L)
            return VoiceQueryResult("تم بلوغ حد الطلبات المحلي مؤقتاً، أعد المحاولة بعد $waitSec ثانية", "تنبيه", elapsedMs = 0L, isError = true, modelUsed = modelName)
        }

        val contentArr = JSONArray()
        when (payload) {
            is QueryPayload.Image -> {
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
            is QueryPayload.MultiModal -> {
                payload.images.filter { it.isNotEmpty() }.forEach { img ->
                    contentArr.put(
                        JSONObject()
                            .put("type", "image")
                            .put(
                                "source",
                                JSONObject()
                                    .put("type", "base64")
                                    .put("media_type", AiResponseParser.MIME_IMAGE_JPEG)
                                    .put("data", Base64.encodeToString(img, Base64.NO_WRAP))
                            )
                    )
                }
            }
            is QueryPayload.Text, is QueryPayload.Audio -> Unit
        }
        contentArr.put(JSONObject().put("type", "text").put("text", promptText))

        val useStream = onPartialText != null
        val body = JSONObject().apply {
            put("model", modelName)
            put("max_tokens", MAX_TOKENS)
            val sys = config.systemInstruction.trim()
            if (sys.isNotEmpty()) {
                put("system", sys)
            }
            if (useStream) put("stream", true)
            put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", contentArr)))
        }

        val reqBuilder = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .post(body.toString().toRequestBody(AiResponseParser.JSON_MEDIA_TYPE))
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .header("Content-Type", "application/json; charset=UTF-8")
            .header("Connection", "close")
        if (useStream) reqBuilder.header("Accept", "text/event-stream")

        return try {
            httpClient.executeCancellable(reqBuilder.build()).use { resp ->
                val respBody = resp.body
                val attemptMs = (SystemClock.elapsedRealtime() - attemptStart).coerceAtLeast(0L)
                if (!resp.isSuccessful) {
                    val raw = respBody?.string().orEmpty()
                    Log.e(TAG, "Anthropic HTTP ${resp.code}: ${SecurityRedactor.truncateAndRedact(raw, 240)}")
                    onAttemptLog?.invoke("Anthropic: $modelName -> HTTP ${resp.code} (${attemptMs} ms)")
                    val elapsed = com.example.domain.model.ElapsedTimeFormatter.sanitizeElapsedMs(
                        SystemClock.elapsedRealtime() - effectiveStartMs
                    )
                    val sanitized = com.example.domain.model.UserErrorSanitizer.fromHttpFailure(
                        code = resp.code,
                        responseBody = raw,
                        providerLabel = AiProvider.ANTHROPIC.displayNameAr,
                        modelName = modelName,
                        elapsedMs = elapsed,
                    )
                    return VoiceQueryResult(
                        answer = sanitized.userMessage,
                        topic = "تنبيه",
                        elapsedMs = elapsed,
                        isError = true,
                        technicalDetails = sanitized.technicalDetails,
                        modelUsed = modelName,
                    )
                }

                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                val text = if (useStream && contentType.contains("event-stream") && respBody != null) {
                    val buffer = StringBuilder()
                    var lastEmitted = ""
                    respBody.byteStream().bufferedReader(Charsets.UTF_8).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            currentCoroutineContext().ensureActive()
                            val trimmed = line?.trim().orEmpty()
                            if (!trimmed.startsWith("data:")) continue
                            val data = trimmed.removePrefix("data:").trim()
                            if (data.isEmpty()) continue
                            val delta = extractDeltaFromAnthropic(data)
                            if (delta.isNotEmpty()) {
                                buffer.append(delta)
                                val partial = AiResponseParser.extractPartialAnswer(buffer.toString())
                                if (partial.isNotEmpty() && partial != lastEmitted) {
                                    lastEmitted = partial
                                    onPartialText(partial)
                                }
                            }
                        }
                    }
                    buffer.toString()
                } else {
                    extractTextFromAnthropic(respBody?.string().orEmpty())
                }
                val finalAttemptMs = (SystemClock.elapsedRealtime() - attemptStart).coerceAtLeast(0L)
                onAttemptLog?.invoke("Anthropic: $modelName -> OK (${finalAttemptMs} ms)")
                val elapsed = com.example.domain.model.ElapsedTimeFormatter.sanitizeElapsedMs(
                    SystemClock.elapsedRealtime() - effectiveStartMs
                )
                val parsed = AiResponseParser.toVoiceQueryResult(text, elapsed, modelUsed = modelName)
                if (parsed.isError && parsed.technicalDetails.isBlank()) {
                    parsed.copy(
                        technicalDetails = "المزود: ${AiProvider.ANTHROPIC.displayNameAr}\nالنموذج: $modelName\nرمز HTTP: ${resp.code}\nالزمن: ${elapsed} ms\nالسبب: رد فارغ أو تعذر تحليل JSON"
                    )
                } else {
                    parsed
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val attemptMs = (SystemClock.elapsedRealtime() - attemptStart).coerceAtLeast(0L)
            onAttemptLog?.invoke("Anthropic: $modelName -> ${t::class.java.simpleName} (${attemptMs} ms)")
            Log.e(TAG, "Anthropic error (${t.javaClass.simpleName})")
            val elapsed = com.example.domain.model.ElapsedTimeFormatter.sanitizeElapsedMs(
                SystemClock.elapsedRealtime() - effectiveStartMs
            )
            val sanitized = com.example.domain.model.UserErrorSanitizer.fromThrowable(
                t = t,
                providerLabel = AiProvider.ANTHROPIC.displayNameAr,
                modelName = modelName,
                fallbackMessage = "تعذر الاتصال بـ Anthropic",
                elapsedMs = elapsed,
            )
            VoiceQueryResult(
                answer = sanitized.userMessage,
                topic = "تنبيه",
                elapsedMs = elapsed,
                isError = true,
                technicalDetails = sanitized.technicalDetails,
                modelUsed = modelName,
            )
        }
    }

    override suspend fun fetchModels(
        provider: AiProvider,
        apiKey: String,
        customBaseUrl: String,
    ): Result<List<String>> = Result.success(provider.suggestedModels)

    private fun extractDeltaFromAnthropic(chunkJson: String): String {
        return try {
            val root = JSONObject(chunkJson)
            if (root.optString("type") != "content_block_delta") return ""
            root.optJSONObject("delta")?.optString("text", "").orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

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
        private const val MAX_TOKENS = 1024
    }
}

