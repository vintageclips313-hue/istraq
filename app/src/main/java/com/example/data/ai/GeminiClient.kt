package com.example.data.ai

import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.example.domain.model.AiProvider
import com.example.domain.model.ElapsedTimeFormatter
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ThinkingMode
import com.example.domain.model.UserErrorSanitizer
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.AiRequestConfig
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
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
    private val onAttemptLog: ((String) -> Unit)? = null,
) : AiProviderClient {

    private val answerSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "heard" to Schema.string(description = "تفريغ مختصر للسؤال"),
                "topic" to Schema.string(description = "تصنيف السؤال"),
                "check" to Schema.string(description = "تحقق مختصر جداً"),
                "answer" to Schema.string(description = "أقصر إجابة مباشرة فقط؛ افصل بين إجابتين بفاصلة عربية (،) وليس (/)، وأرقام إنجليزية 0-9"),
                "alternatives" to Schema.array(
                    items = Schema.string(),
                    description = "بديل واحد أو بديلان مختصران إن وجدا",
                ),
            ),
            optionalProperties = listOf("alternatives"),
        )
    }

    private val correctionAnswerSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "answer" to Schema.string(
                    description = "الإجابة النهائية الصحيحة المنطوقة فقط دون أي شرح"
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
        onPartialText: ((String) -> Unit)?,
    ): VoiceQueryResult {
        val effectiveStartMs = if (startMs > 0L) startMs else SystemClock.elapsedRealtime()
        val modelName = config.modelName.trim().ifEmpty { AiProvider.GEMINI.defaultModel }
        val apiKey = config.apiKey.trim()
        return if (apiKey.isNotEmpty()) {
            askViaRest(
                payload = payload,
                promptText = promptText,
                systemInstruction = config.systemInstruction,
                apiKey = apiKey,
                modelName = modelName,
                useGoogleSearch = config.useGoogleSearch && !useCorrectionSchema,
                thinkingMode = config.thinkingMode,
                startMs = effectiveStartMs,
                onPartialText = onPartialText,
            )
        } else {
            askViaFirebase(
                payload = payload,
                promptText = promptText,
                systemInstruction = config.systemInstruction,
                modelName = modelName,
                useGoogleSearch = config.useGoogleSearch && !useCorrectionSchema,
                thinkingMode = config.thinkingMode,
                schema = if (useCorrectionSchema) correctionAnswerSchema else answerSchema,
                startMs = effectiveStartMs,
                onPartialText = onPartialText,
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
                if (!resp.isSuccessful) {
                    val sanitized = UserErrorSanitizer.fromHttpFailure(
                        code = resp.code,
                        responseBody = body,
                        providerLabel = AiProvider.GEMINI.displayNameAr,
                    )
                    error("${sanitized.userMessage} | ${sanitized.technicalDetails}")
                }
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
        systemInstruction: String,
        schema: Schema,
    ): GenerativeModel {
        val level = resolveThinkingLevel(thinkingMode)
        val config = generationConfig {
            if (!useGoogleSearch) {
                responseMimeType = "application/json"
                responseSchema = schema
            }
            maxOutputTokens = MAX_OUTPUT_TOKENS
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
        val sysContent = systemInstruction.trim().takeIf { it.isNotEmpty() }?.let { sys ->
            content(role = "system") { text(sys) }
        }
        return if (useGoogleSearch) {
            Firebase.ai.generativeModel(
                modelName = modelName,
                generationConfig = config,
                tools = listOf(Tool.googleSearch()),
                systemInstruction = sysContent,
            )
        } else {
            Firebase.ai.generativeModel(
                modelName = modelName,
                generationConfig = config,
                systemInstruction = sysContent,
            )
        }
    }

    private fun modelAttemptChain(primaryModel: String): List<String> {
        return listOf(
            primaryModel,
            PreferencesSnapshot.FALLBACK_GEMINI_MODEL,
            STABLE_FAST_BACKUP_MODEL,
        ).distinct()
    }

    private suspend fun askViaFirebase(
        payload: QueryPayload,
        promptText: String,
        systemInstruction: String,
        modelName: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
        schema: Schema,
        startMs: Long,
        onPartialText: ((String) -> Unit)?,
    ): VoiceQueryResult {
        val inputContent = content {
            when (payload) {
                is QueryPayload.Audio -> inlineData(payload.bytes, AiResponseParser.MIME_AUDIO_M4A)
                is QueryPayload.Image -> inlineData(payload.bytes, AiResponseParser.MIME_IMAGE_JPEG)
                is QueryPayload.Text -> Unit
            }
            text(promptText)
        }

        val models = modelAttemptChain(modelName)
        val attemptTrail = mutableListOf<String>()
        var lastError: Throwable? = null
        var lastModel = modelName
        var searchDisabledAfterUnsupported = false

        for ((idx, candidateModel) in models.withIndex()) {
            currentCoroutineContext().ensureActive()
            lastModel = candidateModel
            var useSearchHere = useGoogleSearch && !searchDisabledAfterUnsupported
            val timeoutMs = if (idx == 0) PRIMARY_TIMEOUT_MS else FALLBACK_TIMEOUT_MS
            val attemptStart = SystemClock.elapsedRealtime()
            var lastEmitted = ""

            try {
                val rawJson = try {
                    val model = buildFirebaseModel(candidateModel, useSearchHere, thinkingMode, systemInstruction, schema)
                    withTimeout(timeoutMs) {
                        val buffer = StringBuilder()
                        model.generateContentStream(inputContent).collect { chunk ->
                            val delta = chunk.text
                            if (!delta.isNullOrEmpty()) {
                                buffer.append(delta)
                                if (onPartialText != null) {
                                    val partial = AiResponseParser.extractPartialAnswer(buffer.toString())
                                    if (partial.isNotEmpty() && partial != lastEmitted) {
                                        lastEmitted = partial
                                        onPartialText(partial)
                                    }
                                }
                            }
                        }
                        buffer.toString()
                    }
                } catch (e: Exception) {
                    if (useSearchHere && isSearchToolOnlyFailure(e)) {
                        searchDisabledAfterUnsupported = true
                        useSearchHere = false
                        attemptTrail.add("$candidateModel -> NO_SEARCH_RETRY")
                        val fallbackNoSearchModel = buildFirebaseModel(candidateModel, false, thinkingMode, systemInstruction, schema)
                        withTimeout(timeoutMs) {
                            val buffer = StringBuilder()
                            fallbackNoSearchModel.generateContentStream(inputContent).collect { chunk ->
                                val delta = chunk.text
                                if (!delta.isNullOrEmpty()) {
                                    buffer.append(delta)
                                    if (onPartialText != null) {
                                        val partial = AiResponseParser.extractPartialAnswer(buffer.toString())
                                        if (partial.isNotEmpty() && partial != lastEmitted) {
                                            lastEmitted = partial
                                            onPartialText(partial)
                                        }
                                    }
                                }
                            }
                            buffer.toString()
                        }
                    } else {
                        throw e
                    }
                }
                val attemptMs = (SystemClock.elapsedRealtime() - attemptStart).coerceAtLeast(0L)
                attemptTrail.add("$candidateModel -> OK (${attemptMs} ms, search=$useSearchHere, think=${thinkingMode.name})")
                logAttempts(attemptTrail)
                val totalElapsed = ElapsedTimeFormatter.sanitizeElapsedMs(SystemClock.elapsedRealtime() - startMs)
                return AiResponseParser.toVoiceQueryResult(rawJson, totalElapsed, modelUsed = candidateModel)
            } catch (ce: CancellationException) {
                val attemptMs = (SystemClock.elapsedRealtime() - attemptStart).coerceAtLeast(0L)
                if (ce !is TimeoutCancellationException) throw ce
                currentCoroutineContext().ensureActive()
                attemptTrail.add("$candidateModel -> TIMEOUT (${attemptMs} ms)")
                lastError = ce
            } catch (t: Throwable) {
                val attemptMs = (SystemClock.elapsedRealtime() - attemptStart).coerceAtLeast(0L)
                lastError = t
                val transient = t is Exception && isTransientAiFailure(t)
                attemptTrail.add("$candidateModel -> ${t::class.java.simpleName} (${attemptMs} ms)")
                if (!transient) {
                    break
                }
            }
        }

        logAttempts(attemptTrail)
        val elapsed = ElapsedTimeFormatter.sanitizeElapsedMs(SystemClock.elapsedRealtime() - startMs)
        val err = lastError ?: IllegalStateException("تعذر الاتصال بخدمة الذكاء الاصطناعي")
        val sanitized = UserErrorSanitizer.fromThrowable(
            t = err,
            providerLabel = AiProvider.GEMINI.displayNameAr,
            modelName = lastModel,
            fallbackMessage = if (err is TimeoutCancellationException) {
                "انتهت مهلة الاتصال، أعد المحاولة"
            } else {
                "تعذر الاتصال بخدمة الذكاء الاصطناعي"
            },
        )
        return VoiceQueryResult(
            answer = sanitized.userMessage,
            topic = "تنبيه",
            elapsedMs = elapsed,
            isError = true,
            technicalDetails = "${sanitized.technicalDetails}\nالمحاولات: ${attemptTrail.joinToString(" | ")}",
            modelUsed = lastModel,
        )
    }

    private data class RestOutcome(
        val isSuccess: Boolean,
        val code: Int,
        val body: String,
        val modelUsed: String,
    )

    private suspend fun askViaRest(
        payload: QueryPayload,
        promptText: String,
        systemInstruction: String,
        apiKey: String,
        modelName: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
        startMs: Long,
        onPartialText: ((String) -> Unit)?,
    ): VoiceQueryResult {
        val models = modelAttemptChain(modelName)
        val attemptTrail = mutableListOf<String>()
        var lastThrown: Throwable? = null
        var lastOutcome: RestOutcome? = null
        var searchDisabledAfterUnsupported = false

        // Each model in the chain is attempted cleanly while preserving thinkingMode and Search.
        for ((idx, candidateModel) in models.withIndex()) {
            currentCoroutineContext().ensureActive()
            var includeSearch = useGoogleSearch && !searchDisabledAfterUnsupported
            val timeoutMs = if (idx == 0) PRIMARY_TIMEOUT_MS else FALLBACK_TIMEOUT_MS
            val attemptStart = SystemClock.elapsedRealtime()

            try {
                var response = withTimeout(timeoutMs) {
                    executeRestStreamCall(
                        payload = payload,
                        promptText = promptText,
                        systemInstruction = systemInstruction,
                        apiKey = apiKey,
                        modelName = candidateModel,
                        includeSearchTool = includeSearch,
                        thinkingMode = thinkingMode,
                        onPartialText = onPartialText,
                    )
                }
                if (!response.isSuccess && includeSearch && isSearchToolOnlyHttpFailure(response.code, response.body)) {
                    searchDisabledAfterUnsupported = true
                    includeSearch = false
                    attemptTrail.add("$candidateModel -> NO_SEARCH_RETRY")
                    response = withTimeout(timeoutMs) {
                        executeRestStreamCall(
                            payload = payload,
                            promptText = promptText,
                            systemInstruction = systemInstruction,
                            apiKey = apiKey,
                            modelName = candidateModel,
                            includeSearchTool = false,
                            thinkingMode = thinkingMode,
                            onPartialText = onPartialText,
                        )
                    }
                }
                val attemptMs = (SystemClock.elapsedRealtime() - attemptStart).coerceAtLeast(0L)
                if (response.isSuccess) {
                    attemptTrail.add("$candidateModel -> OK (${attemptMs} ms, search=$includeSearch, think=${thinkingMode.name})")
                    logAttempts(attemptTrail)
                    return mapRestOutcome(
                        outcome = response,
                        elapsedMs = ElapsedTimeFormatter.sanitizeElapsedMs(SystemClock.elapsedRealtime() - startMs),
                        attemptTrail = attemptTrail,
                    )
                }

                attemptTrail.add("$candidateModel -> HTTP ${response.code} (${attemptMs} ms)")
                lastOutcome = response

                if (response.code !in TRANSIENT_HTTP_CODES) break
            } catch (ce: CancellationException) {
                if (ce !is TimeoutCancellationException) throw ce
                currentCoroutineContext().ensureActive()
                val attemptMs = (SystemClock.elapsedRealtime() - attemptStart).coerceAtLeast(0L)
                attemptTrail.add("$candidateModel -> TIMEOUT (${attemptMs} ms)")
                lastThrown = ce
            } catch (t: Throwable) {
                val attemptMs = (SystemClock.elapsedRealtime() - attemptStart).coerceAtLeast(0L)
                attemptTrail.add("$candidateModel -> ${t::class.java.simpleName} (${attemptMs} ms)")
                lastThrown = t
                if (isNonTransientClientError(t)) break
            }
        }

        logAttempts(attemptTrail)
        val elapsed = ElapsedTimeFormatter.sanitizeElapsedMs(SystemClock.elapsedRealtime() - startMs)
        if (lastOutcome != null) {
            return mapRestOutcome(lastOutcome, elapsed, attemptTrail)
        }
        val err = lastThrown ?: IllegalStateException("تعذر الاتصال بخادم Gemini")
        val sanitized = UserErrorSanitizer.fromThrowable(err, AiProvider.GEMINI.displayNameAr, modelName)
        return VoiceQueryResult(
            answer = sanitized.userMessage,
            topic = "تنبيه",
            elapsedMs = elapsed,
            isError = true,
            technicalDetails = "${sanitized.technicalDetails}\nالمحاولات: ${attemptTrail.joinToString(" | ")}",
            modelUsed = modelName,
        )
    }

    private fun executeRestStreamCall(
        payload: QueryPayload,
        promptText: String,
        systemInstruction: String,
        apiKey: String,
        modelName: String,
        includeSearchTool: Boolean,
        thinkingMode: ThinkingMode,
        onPartialText: ((String) -> Unit)?,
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
            val sysTrimmed = systemInstruction.trim()
            if (sysTrimmed.isNotEmpty()) {
                put(
                    "system_instruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sysTrimmed)))
                )
            }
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
                    put("maxOutputTokens", MAX_OUTPUT_TOKENS)
                }
            )
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:streamGenerateContent?alt=sse&key=$apiKey"
        val request = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(AiResponseParser.JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json; charset=UTF-8")
            .header("Accept", "text/event-stream")
            .header("Connection", "close")
            .build()

        httpClient.newCall(request).execute().use { response ->
            val respBody = response.body ?: return RestOutcome(
                isSuccess = response.isSuccessful,
                code = response.code,
                body = "",
                modelUsed = modelName,
            )
            if (!response.isSuccessful) {
                return RestOutcome(
                    isSuccess = false,
                    code = response.code,
                    body = respBody.string(),
                    modelUsed = modelName,
                )
            }

            val contentType = response.header("Content-Type").orEmpty().lowercase()
            if (!contentType.contains("event-stream")) {
                val rawJson = respBody.string()
                val text = extractTextFromGeminiRest(rawJson)
                if (onPartialText != null && text.isNotEmpty()) {
                    val partial = AiResponseParser.extractPartialAnswer(text)
                    if (partial.isNotEmpty()) onPartialText(partial)
                }
                return RestOutcome(
                    isSuccess = true,
                    code = response.code,
                    body = text,
                    modelUsed = modelName,
                )
            }

            val fullText = StringBuilder()
            var lastEmitted = ""
            respBody.byteStream().bufferedReader(Charsets.UTF_8).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val trimmed = line?.trim().orEmpty()
                    if (!trimmed.startsWith("data:")) continue
                    val dataJson = trimmed.removePrefix("data:").trim()
                    if (dataJson.isEmpty() || dataJson == "[DONE]") continue
                    val chunkText = extractTextFromGeminiRest(dataJson)
                    if (chunkText.isNotEmpty()) {
                        fullText.append(chunkText)
                        if (onPartialText != null) {
                            val partial = AiResponseParser.extractPartialAnswer(fullText.toString())
                            if (partial.isNotEmpty() && partial != lastEmitted) {
                                lastEmitted = partial
                                onPartialText(partial)
                            }
                        }
                    }
                }
            }
            return RestOutcome(
                isSuccess = true,
                code = response.code,
                body = fullText.toString(),
                modelUsed = modelName,
            )
        }
    }

    private fun mapRestOutcome(
        outcome: RestOutcome,
        elapsedMs: Long,
        attemptTrail: List<String>,
    ): VoiceQueryResult {
        if (!outcome.isSuccess) {
            val sanitized = UserErrorSanitizer.fromHttpFailure(
                code = outcome.code,
                responseBody = outcome.body,
                providerLabel = AiProvider.GEMINI.displayNameAr,
                modelName = outcome.modelUsed,
            )
            val details = if (attemptTrail.isNotEmpty()) {
                "${sanitized.technicalDetails}\nالمحاولات: ${attemptTrail.joinToString(" | ")}"
            } else {
                sanitized.technicalDetails
            }
            return VoiceQueryResult(
                answer = sanitized.userMessage,
                topic = "تنبيه",
                elapsedMs = elapsedMs,
                isError = true,
                technicalDetails = details,
                modelUsed = outcome.modelUsed,
            )
        }
        return AiResponseParser.toVoiceQueryResult(
            rawText = outcome.body,
            elapsedMs = elapsedMs,
            modelUsed = outcome.modelUsed,
        )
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
                    if (partText.isNotEmpty()) append(partText)
                }
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun logAttempts(trail: List<String>) {
        if (trail.isEmpty()) return
        onAttemptLog?.invoke("Gemini: ${trail.joinToString(" | ")}")
    }

    private fun isSearchToolOnlyFailure(e: Exception): Boolean {
        val message = e.message.orEmpty().lowercase()
        if ("app check" in message || isTransientAiFailure(e)) return false
        return e is FirebaseAIException && SEARCH_TOOL_ERROR_PHRASES.any { it in message }
    }

    private fun isSearchToolOnlyHttpFailure(code: Int, responseBody: String): Boolean {
        if (code != 400 && code != 404) return false
        val lower = responseBody.lowercase()
        return SEARCH_TOOL_ERROR_PHRASES.any { it in lower }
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
        val genericMsg = e.message.orEmpty().lowercase()
        return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(genericMsg) ||
            TRANSIENT_SERVER_ERROR_PHRASES.any { it in genericMsg }
    }

    private fun isNonTransientClientError(t: Throwable): Boolean {
        val msg = t.message.orEmpty().lowercase()
        return "401" in msg || "403" in msg || "api_key" in msg || "unknownhost" in msg
    }

    companion object {
        private const val TAG = "GeminiClient"
        private const val STABLE_FAST_BACKUP_MODEL = "gemini-3.8-flash"
        private const val PRIMARY_TIMEOUT_MS = 18_000L
        private const val FALLBACK_TIMEOUT_MS = 20_000L
        private const val MAX_OUTPUT_TOKENS = 1536
        private val TRANSIENT_HTTP_CODES = setOf(429, 502, 503, 504)
        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|502|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403|404)\\b")
        private val SEARCH_TOOL_ERROR_PHRASES = listOf(
            "google_search", "googlesearch", "grounding", "search tool", "tool not supported", "unsupported",
        )
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable", "overloaded", "high demand", "resource exhausted",
            "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded",
        )
    }
}

