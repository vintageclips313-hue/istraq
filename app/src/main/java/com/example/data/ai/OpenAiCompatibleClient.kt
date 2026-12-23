package com.example.data.ai

import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.example.domain.model.AiProvider
import com.example.domain.model.UserErrorSanitizer
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.AiRequestConfig
import com.example.domain.security.EndpointUrlValidator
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

class OpenAiCompatibleClient(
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
        val provider = config.provider
        val baseUrl = if (provider == AiProvider.CUSTOM) config.customBaseUrl.trim() else provider.defaultBaseUrl
        val apiKey = config.apiKey.trim()
        val modelName = InputValidation.sanitizeModelName(config.modelName).let {
            if (provider == AiProvider.OPENROUTER) it else it.ifEmpty { provider.defaultModel }
        }
        if (modelName.isEmpty()) {
            return VoiceQueryResult(
                answer = "اختر نموذج ${provider.displayNameAr} أولاً من قائمة النماذج (يمكنك تفعيل فلتر المجاني فقط).",
                topic = "تنبيه",
                elapsedMs = 0L,
                isError = true,
                modelUsed = "",
            )
        }

        if (baseUrl.isEmpty()) {
            return VoiceQueryResult("يرجى إدخال Base URL للمزوّد المخصّص", "عام", elapsedMs = 0L, isError = true, modelUsed = modelName)
        }
        val cleanBase = when (val check = EndpointUrlValidator.validateHttpsEndpoint(baseUrl)) {
            is EndpointUrlValidator.Result.Valid -> check.normalizedUrl
            is EndpointUrlValidator.Result.Invalid -> {
                return VoiceQueryResult(check.arabicReason, "تنبيه", elapsedMs = 0L, isError = true, modelUsed = modelName)
            }
        }
        if (apiKey.isEmpty() && provider != AiProvider.CUSTOM) {
            return VoiceQueryResult("يرجى إدخال مفتاح API لـ ${provider.displayNameAr}", "عام", elapsedMs = 0L, isError = true, modelUsed = modelName)
        }
        if (!rateLimiter.tryAcquire()) {
            val waitSec = ((rateLimiter.retryAfterMs() + 999L) / 1000L).coerceAtLeast(1L)
            return VoiceQueryResult("تم بلوغ حد الطلبات المحلي مؤقتاً، أعد المحاولة بعد $waitSec ثانية", "تنبيه", elapsedMs = 0L, isError = true, modelUsed = modelName)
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
            is QueryPayload.MultiModal -> {
                val validImages = payload.images.filter { it.isNotEmpty() }
                if (validImages.isEmpty()) {
                    promptText
                } else {
                    JSONArray().apply {
                        put(JSONObject().put("type", "text").put("text", promptText))
                        validImages.forEach { img ->
                            val dataUrl = "data:image/jpeg;base64,${Base64.encodeToString(img, Base64.NO_WRAP)}"
                            put(
                                JSONObject()
                                    .put("type", "image_url")
                                    .put("image_url", JSONObject().put("url", dataUrl))
                            )
                        }
                    }
                }
            }
            is QueryPayload.Text, is QueryPayload.Audio -> promptText
        }

        val useStream = onPartialText != null
        val messages = JSONArray().apply {
            val sys = config.systemInstruction.trim()
            if (sys.isNotEmpty()) {
                put(JSONObject().put("role", "system").put("content", sys))
            }
            put(JSONObject().put("role", "user").put("content", messageContent))
        }
        val body = JSONObject().apply {
            put("model", modelName)
            put("messages", messages)
            put("temperature", 0.1)
            put("max_tokens", MAX_TOKENS)
            if (useStream) put("stream", true)
        }

        val reqBuilder = Request.Builder()
            .url("$cleanBase/chat/completions")
            .post(body.toString().toRequestBody(AiResponseParser.JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json; charset=UTF-8")
            .header("Connection", "close")
        if (useStream) {
            reqBuilder.header("Accept", "text/event-stream")
        }
        if (apiKey.isNotEmpty()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }
        if (provider == AiProvider.OPENROUTER) {
            reqBuilder.header("HTTP-Referer", "https://istraq.app")
            reqBuilder.header("X-Title", "Istraq Assistant")
        }

        return try {
            httpClient.executeCancellable(reqBuilder.build()).use { resp ->
                val respBody = resp.body
                val attemptMs = (SystemClock.elapsedRealtime() - attemptStart).coerceAtLeast(0L)
                if (!resp.isSuccessful) {
                    val raw = respBody?.string().orEmpty()
                    Log.e(TAG, "${provider.displayNameAr} HTTP ${resp.code}: ${SecurityRedactor.truncateAndRedact(raw, 240)}")
                    onAttemptLog?.invoke("${provider.displayNameAr}: $modelName -> HTTP ${resp.code} (${attemptMs} ms)")
                    val elapsed = com.example.domain.model.ElapsedTimeFormatter.sanitizeElapsedMs(
                        SystemClock.elapsedRealtime() - effectiveStartMs
                    )
                    val sanitized = UserErrorSanitizer.fromHttpFailure(
                        code = resp.code,
                        responseBody = raw,
                        providerLabel = provider.displayNameAr,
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
                val contentText = if (useStream && contentType.contains("event-stream") && respBody != null) {
                    val buffer = StringBuilder()
                    var lastEmitted = ""
                    respBody.byteStream().bufferedReader(Charsets.UTF_8).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            currentCoroutineContext().ensureActive()
                            val trimmed = line?.trim().orEmpty()
                            if (!trimmed.startsWith("data:")) continue
                            val data = trimmed.removePrefix("data:").trim()
                            if (data.isEmpty() || data == "[DONE]") continue
                            val delta = extractDeltaFromChat(data)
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
                    val raw = respBody?.string().orEmpty()
                    extractTextFromChat(raw)
                }
                val finalAttemptMs = (SystemClock.elapsedRealtime() - attemptStart).coerceAtLeast(0L)
                onAttemptLog?.invoke("${provider.displayNameAr}: $modelName -> OK (${finalAttemptMs} ms)")
                val elapsed = com.example.domain.model.ElapsedTimeFormatter.sanitizeElapsedMs(
                    SystemClock.elapsedRealtime() - effectiveStartMs
                )
                val parsed = AiResponseParser.toVoiceQueryResult(contentText, elapsed, modelUsed = modelName)
                if (parsed.isError && parsed.technicalDetails.isBlank()) {
                    parsed.copy(
                        technicalDetails = "المزود: ${provider.displayNameAr}\nالنموذج: $modelName\nرمز HTTP: ${resp.code}\nالزمن: ${elapsed} ms\nالسبب: رد فارغ أو تعذر تحليل JSON"
                    )
                } else {
                    parsed
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val attemptMs = (SystemClock.elapsedRealtime() - attemptStart).coerceAtLeast(0L)
            onAttemptLog?.invoke("${provider.displayNameAr}: $modelName -> ${t::class.java.simpleName} (${attemptMs} ms)")
            Log.e(TAG, "${provider.displayNameAr} error (${t.javaClass.simpleName})")
            val elapsed = com.example.domain.model.ElapsedTimeFormatter.sanitizeElapsedMs(
                SystemClock.elapsedRealtime() - effectiveStartMs
            )
            val sanitized = UserErrorSanitizer.fromThrowable(
                t = t,
                providerLabel = provider.displayNameAr,
                modelName = modelName,
                fallbackMessage = "تعذر الاتصال بـ ${provider.displayNameAr}",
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
    ): Result<List<String>> {
        val cleanKey = apiKey.trim()
        val effectiveBase = if (provider == AiProvider.CUSTOM) customBaseUrl.trim() else provider.defaultBaseUrl
        if (effectiveBase.isEmpty()) {
            return Result.failure(IllegalArgumentException("أدخل Base URL أولاً"))
        }
        val validatedBase = when (val check = EndpointUrlValidator.validateHttpsEndpoint(effectiveBase)) {
            is EndpointUrlValidator.Result.Valid -> check.normalizedUrl
            is EndpointUrlValidator.Result.Invalid -> {
                return Result.failure(IllegalArgumentException(check.arabicReason))
            }
        }
        val modelsUrl = "$validatedBase/models"
        val reqBuilder = Request.Builder().url(modelsUrl).get()
        if (cleanKey.isNotEmpty()) {
            reqBuilder.header("Authorization", "Bearer $cleanKey")
        }
        if (provider == AiProvider.OPENROUTER) {
            reqBuilder.header("HTTP-Referer", "https://istraq.app")
            reqBuilder.header("X-Title", "Istraq Assistant")
        }
        return runCatching {
            httpClient.executeCancellable(reqBuilder.build()).use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val arr = JSONObject(body).optJSONArray("data") ?: JSONArray()
                val fetched = buildList {
                    for (i in 0 until arr.length()) {
                        val id = arr.optJSONObject(i)?.optString("id", "")?.trim().orEmpty()
                        if (id.isNotEmpty()) add(id)
                    }
                }.distinct().let { list ->
                    if (provider == AiProvider.OPENROUTER) {
                        val free = list.filter { it.endsWith(":free", ignoreCase = true) }
                        val paid = list.filterNot { it.endsWith(":free", ignoreCase = true) }
                        (free + paid).take(400)
                    } else {
                        list.take(200)
                    }
                }
                if (fetched.isEmpty()) provider.suggestedModels else fetched
            }
        }.onFailure { if (it is CancellationException) throw it }
    }

    private fun extractDeltaFromChat(chunkJson: String): String {
        return try {
            val root = JSONObject(chunkJson)
            val choices = root.optJSONArray("choices") ?: return ""
            if (choices.length() == 0) return ""
            choices.optJSONObject(0)?.optJSONObject("delta")?.optString("content", "").orEmpty()
        } catch (_: Exception) {
            ""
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
        private const val MAX_TOKENS = 1024
    }
}

