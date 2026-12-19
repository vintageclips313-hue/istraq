package com.example.data.ai

import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.example.domain.model.AiProvider
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.AiRequestConfig
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FirebaseAIException
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class GeminiClient(
    private val httpClient: OkHttpClient,
) : AiProviderClient {

    private val answerSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "heard" to Schema.string(description = "تفريغ دقيق للسؤال كما سُمع أو قُرئ"),
                "topic" to Schema.string(description = "تصنيف السؤال المطابق للدليل أو المجال العام"),
                "check" to Schema.string(description = "تحقق منطقي وجذري مختصر"),
                "answer" to Schema.string(description = "الإجابة النهائية الصحيحة فقط بأقل كلمات ممكنة دون شرح أو نقطة"),
                "alternatives" to Schema.array(
                    items = Schema.string(),
                    description = "أقوى بديلين مختصرين إن وجدا وإلا مصفوفة فارغة",
                ),
            ),
            optionalProperties = listOf("alternatives"),
        )
    }

    private val correctionAnswerSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "answer" to Schema.string(
                    description = "الإجابة النهائية الصحيحة المنطوقة فقط دون أي شرح أو نقطة"
                ),
            )
        )
    }

    override suspend fun generate(
        payload: QueryPayload,
        promptText: String,
        config: AiRequestConfig,
        startMs: Long,
        useCorrectionSchema: Boolean,
    ): VoiceQueryResult {
        val modelName = config.modelName.trim().ifEmpty { AiProvider.GEMINI.defaultModel }
        val apiKey = config.apiKey.trim()
        return if (apiKey.isNotEmpty()) {
            askViaRest(
                payload = payload,
                promptText = promptText,
                apiKey = apiKey,
                modelName = modelName,
                useGoogleSearch = config.useGoogleSearch && !useCorrectionSchema,
                thinkingMode = config.thinkingMode,
                startMs = startMs,
            )
        } else {
            askViaFirebase(
                payload = payload,
                promptText = promptText,
                modelName = modelName,
                useGoogleSearch = config.useGoogleSearch && !useCorrectionSchema,
                thinkingMode = config.thinkingMode,
                schema = if (useCorrectionSchema) correctionAnswerSchema else answerSchema,
                startMs = startMs,
            )
        }
    }

    override suspend fun fetchModels(
        provider: AiProvider,
        apiKey: String,
        customBaseUrl: String,
    ): Result<List<String>> {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return Result.success(provider.suggestedModels)
        val url = "https://generativelanguage.googleapis.com/v1beta/models?key=$cleanKey"
        val req = Request.Builder().url(url).get().build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val arr = JSONObject(body).optJSONArray("models") ?: JSONArray()
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val methods = obj.optJSONArray("supportedGenerationMethods")?.toString().orEmpty()
                        if (methods.contains("generateContent")) {
                            val id = obj.optString("name", "").removePrefix("models/").trim()
                            if (id.isNotEmpty() && id.startsWith("gemini-")) add(id)
                        }
                    }
                }.distinct()
                if (list.isEmpty()) provider.suggestedModels else (provider.suggestedModels + list).distinct()
            }
        }
    }

    private fun resolveThinkingLevel(thinkingMode: ThinkingMode): ThinkingLevel = when (thinkingMode) {
        ThinkingMode.AUTO_SMART -> ThinkingLevel.MEDIUM
        ThinkingMode.FAST -> ThinkingLevel.LOW
        ThinkingMode.MEDIUM -> ThinkingLevel.MEDIUM
        ThinkingMode.HIGH -> ThinkingLevel.HIGH
    }

    private fun resolveThinkingLevelString(thinkingMode: ThinkingMode): String = when (thinkingMode) {
        ThinkingMode.AUTO_SMART -> "medium"
        ThinkingMode.FAST -> "low"
        ThinkingMode.MEDIUM -> "medium"
        ThinkingMode.HIGH -> "high"
    }

    private fun buildFirebaseModel(
        modelName: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
        schema: Schema,
    ): GenerativeModel {
        val level = resolveThinkingLevel(thinkingMode)
        val config = generationConfig {
            if (!useGoogleSearch) {
                responseMimeType = "application/json"
                responseSchema = schema
            }
            maxOutputTokens = 1024
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
        return if (useGoogleSearch) {
            Firebase.ai.generativeModel(
                modelName = modelName,
                generationConfig = config,
                tools = listOf(Tool.googleSearch()),
            )
        } else {
            Firebase.ai.generativeModel(
                modelName = modelName,
                generationConfig = config,
            )
        }
    }

    private suspend fun askViaFirebase(
        payload: QueryPayload,
        promptText: String,
        modelName: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
        schema: Schema,
        startMs: Long,
    ): VoiceQueryResult {
        val inputContent = content {
            when (payload) {
                is QueryPayload.Audio -> inlineData(payload.bytes, AiResponseParser.MIME_AUDIO_M4A)
                is QueryPayload.Image -> inlineData(payload.bytes, AiResponseParser.MIME_IMAGE_JPEG)
                is QueryPayload.Text -> Unit
            }
            text(promptText)
        }

        val primary = buildFirebaseModel(modelName, useGoogleSearch, thinkingMode, schema)
        val fallbackModel = if (modelName == PreferencesSnapshot.FALLBACK_GEMINI_MODEL) {
            null
        } else {
            buildFirebaseModel(PreferencesSnapshot.FALLBACK_GEMINI_MODEL, useGoogleSearch, thinkingMode, schema)
        }

        return try {
            val rawJson = runWithFallback(primary, fallbackModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(inputContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) buffer.append(delta)
                }
                buffer.toString()
            }
            AiResponseParser.toVoiceQueryResult(rawJson, SystemClock.elapsedRealtime() - startMs)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (useGoogleSearch && t is Exception && isSearchToolFailure(t)) {
                Log.w(TAG, "Firebase Google Search failed; retrying without search tool", t)
                return askViaFirebase(
                    payload = payload,
                    promptText = promptText,
                    modelName = modelName,
                    useGoogleSearch = false,
                    thinkingMode = thinkingMode,
                    schema = schema,
                    startMs = startMs,
                )
            }
            val elapsed = SystemClock.elapsedRealtime() - startMs
            if (t is TimeoutCancellationException) {
                VoiceQueryResult("انتهت مهلة الاتصال، حاول مجدداً", "عام", elapsedMs = elapsed, isError = true)
            } else {
                Log.e(TAG, "Firebase AI Logic error", t)
                val msg = t.localizedMessage?.takeIf { it.isNotBlank() } ?: "تعذر الاتصال بنموذج الذكاء الاصطناعي"
                VoiceQueryResult(msg, "عام", elapsedMs = elapsed, isError = true)
            }
        }
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel?,
        block: suspend (GenerativeModel) -> T,
    ): T {
        val primaryTimeout = if (fallback == null) 40_000L else PRIMARY_TIMEOUT_MS
        try {
            return withTimeout(primaryTimeout) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (fallback == null) throw e
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (fallback == null || !isTransientAiFailure(e)) throw e
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private data class RestOutcome(val isSuccess: Boolean, val code: Int, val body: String)

    private fun askViaRest(
        payload: QueryPayload,
        promptText: String,
        apiKey: String,
        modelName: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
        startMs: Long,
    ): VoiceQueryResult {
        return try {
            var response = executeRestCall(payload, promptText, apiKey, modelName, useGoogleSearch, thinkingMode)
            if (!response.isSuccess && useGoogleSearch && shouldRetryRestWithoutSearch(response.code, response.body)) {
                response = executeRestCall(payload, promptText, apiKey, modelName, false, thinkingMode)
            }
            if (!response.isSuccess && response.code in setOf(429, 503, 504) && modelName != PreferencesSnapshot.FALLBACK_GEMINI_MODEL) {
                Log.w(TAG, "Gemini REST transient ${response.code} on $modelName; falling back to ${PreferencesSnapshot.FALLBACK_GEMINI_MODEL}")
                val fallbackResp = executeRestCall(
                    payload = payload,
                    promptText = promptText,
                    apiKey = apiKey,
                    modelName = PreferencesSnapshot.FALLBACK_GEMINI_MODEL,
                    includeSearchTool = useGoogleSearch,
                    thinkingMode = ThinkingMode.FAST,
                )
                return mapRestOutcome(fallbackResp, SystemClock.elapsedRealtime() - startMs)
            }
            mapRestOutcome(response, SystemClock.elapsedRealtime() - startMs)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (modelName != PreferencesSnapshot.FALLBACK_GEMINI_MODEL) {
                val fallbackAttempt = runCatching {
                    executeRestCall(
                        payload = payload,
                        promptText = promptText,
                        apiKey = apiKey,
                        modelName = PreferencesSnapshot.FALLBACK_GEMINI_MODEL,
                        includeSearchTool = false,
                        thinkingMode = ThinkingMode.FAST,
                    )
                }.getOrNull()
                if (fallbackAttempt != null && fallbackAttempt.isSuccess) {
                    return mapRestOutcome(fallbackAttempt, SystemClock.elapsedRealtime() - startMs)
                }
            }
            Log.e(TAG, "Gemini REST error", t)
            val msg = t.localizedMessage?.takeIf { it.isNotBlank() } ?: "فشل الاتصال بخادم Gemini"
            VoiceQueryResult(msg, "عام", elapsedMs = SystemClock.elapsedRealtime() - startMs, isError = true)
        }
    }

    private fun executeRestCall(
        payload: QueryPayload,
        promptText: String,
        apiKey: String,
        modelName: String,
        includeSearchTool: Boolean,
        thinkingMode: ThinkingMode,
    ): RestOutcome {
        val parts = JSONArray()
        when (payload) {
            is QueryPayload.Audio -> parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", AiResponseParser.MIME_AUDIO_M4A)
                        .put("data", Base64.encodeToString(payload.bytes, Base64.NO_WRAP))
                )
            )
            is QueryPayload.Image -> parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", AiResponseParser.MIME_IMAGE_JPEG)
                        .put("data", Base64.encodeToString(payload.bytes, Base64.NO_WRAP))
                )
            )
            is QueryPayload.Text -> Unit
        }
        parts.put(JSONObject().put("text", promptText))

        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            if (includeSearchTool) {
                put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
            }
            put(
                "generationConfig",
                JSONObject().apply {
                    if (!includeSearchTool) {
                        put("responseMimeType", "application/json")
                    }
                    put(
                        "thinkingConfig",
                        JSONObject().put("thinkingLevel", resolveThinkingLevelString(thinkingMode))
                    )
                    put("maxOutputTokens", 1024)
                }
            )
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$apiKey"
        val request = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(AiResponseParser.JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json; charset=UTF-8")
            .header("Connection", "close")
            .build()

        httpClient.newCall(request).execute().use { response ->
            return RestOutcome(response.isSuccessful, response.code, response.body?.string().orEmpty())
        }
    }

    private fun mapRestOutcome(outcome: RestOutcome, elapsedMs: Long): VoiceQueryResult {
        if (!outcome.isSuccess) {
            return VoiceQueryResult("خطأ من Gemini (${outcome.code})", "عام", elapsedMs = elapsedMs, isError = true)
        }
        val text = extractTextFromGeminiRest(outcome.body)
        return AiResponseParser.toVoiceQueryResult(text, elapsedMs)
    }

    private fun extractTextFromGeminiRest(responseJson: String): String {
        return try {
            val root = JSONObject(responseJson)
            val candidates = root.optJSONArray("candidates") ?: return ""
            if (candidates.length() == 0) return ""
            val content = candidates.optJSONObject(0)?.optJSONObject("content") ?: return ""
            val parts = content.optJSONArray("parts") ?: return ""
            buildString {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    if (part.optBoolean("thought", false)) continue
                    val partText = part.optString("text", "")
                    if (partText.isNotBlank()) append(partText)
                }
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun isSearchToolFailure(e: Exception): Boolean {
        val message = e.message.orEmpty().lowercase()
        if ("app check" in message) return false
        return e is FirebaseAIException ||
            SEARCH_TOOL_FALLBACK_STATUS_REGEX.containsMatchIn(message) ||
            SEARCH_TOOL_ERROR_PHRASES.any { it in message }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private fun shouldRetryRestWithoutSearch(code: Int, responseBody: String): Boolean {
        if (code in setOf(400, 403, 404, 429)) return true
        val lower = responseBody.lowercase()
        return SEARCH_TOOL_ERROR_PHRASES.any { it in lower }
    }

    companion object {
        private const val TAG = "GeminiClient"
        private const val PRIMARY_TIMEOUT_MS = 32_000L
        private const val FALLBACK_TIMEOUT_MS = 40_000L
        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403|404)\\b")
        private val SEARCH_TOOL_FALLBACK_STATUS_REGEX = Regex("\\b(?:400|403|404|429)\\b")
        private val SEARCH_TOOL_ERROR_PHRASES = listOf(
            "google_search", "googlesearch", "grounding", "search", "tool",
            "unsupported", "not supported", "permission", "quota", "rate limit",
            "resource exhausted", "resource_exhausted", "too many requests",
        )
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable", "overloaded", "high demand", "resource exhausted",
            "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded",
        )
    }
}
