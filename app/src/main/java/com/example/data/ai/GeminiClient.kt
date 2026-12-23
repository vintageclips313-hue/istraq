package com.example.data.ai

import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.example.domain.model.AiProvider
import com.example.domain.model.ElapsedTimeFormatter
import com.example.domain.model.ThinkingMode
import com.example.domain.model.UserErrorSanitizer
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.AiRequestConfig
import com.example.domain.security.InputValidation
import com.example.domain.security.RequestRateLimiter
import com.example.domain.security.SecurityRedactor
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
import kotlinx.coroutines.delay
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
    private val rateLimiter: RequestRateLimiter = RequestRateLimiter(maxRequests = 30, windowMs = 60_000L),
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
        val modelName = InputValidation.sanitizeModelName(config.modelName)
        if (modelName.isEmpty()) {
            return VoiceQueryResult(
                answer = "لم يتم اختيار نموذج Gemini بعد. افتح الإعدادات، اضغط جلب النماذج المتاحة لحسابك، واختر نموذجاً.",
                topic = "تنبيه",
                elapsedMs = 0L,
                isError = true,
                modelUsed = "",
            )
        }
        val apiKey = config.apiKey.trim()
        if (!rateLimiter.tryAcquire()) {
            val waitSec = ((rateLimiter.retryAfterMs() + 999L) / 1000L).coerceAtLeast(1L)
            return VoiceQueryResult(
                answer = "تم بلوغ حد الطلبات المحلي مؤقتاً، أعد المحاولة بعد $waitSec ثانية",
                topic = "تنبيه",
                elapsedMs = 0L,
                isError = true,
                modelUsed = modelName,
            )
        }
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
        if (cleanKey.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("أدخل مفتاح Gemini API أولاً لجلب النماذج المتاحة فعلياً لحسابك.")
            )
        }
        return runCatching {
            val collected = linkedSetOf<String>()
            var pageToken: String? = null
            var pages = 0
            do {
                pages++
                val url = buildString {
                    append("https://generativelanguage.googleapis.com/v1beta/models?pageSize=100")
                    if (!pageToken.isNullOrBlank()) {
                        append("&pageToken=")
                        append(java.net.URLEncoder.encode(pageToken, Charsets.UTF_8.name()))
                    }
                }
                val req = Request.Builder()
                    .url(url)
                    .header("x-goog-api-key", cleanKey)
                    .get()
                    .build()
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
                    val root = JSONObject(body)
                    val arr = root.optJSONArray("models") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val methodsArr = obj.optJSONArray("supportedGenerationMethods")
                        var supportsGenerate = false
                        if (methodsArr != null) {
                            for (m in 0 until methodsArr.length()) {
                                if (methodsArr.optString(m) == "generateContent") {
                                    supportsGenerate = true
                                    break
                                }
                            }
                        }
                        if (supportsGenerate) {
                            val id = obj.optString("name", "").removePrefix("models/").trim()
                            if (id.isNotEmpty()) collected.add(id)
                        }
                    }
                    pageToken = root.optString("nextPageToken", "").trim().takeIf { it.isNotEmpty() }
                }
            } while (!pageToken.isNullOrBlank() && pages < MAX_MODEL_PAGES)

            if (collected.isEmpty()) {
                error("لم يُعثر على أي نموذج يدعم generateContent لهذا المفتاح.")
            }
            collected.toList().sorted()
        }
    }

    private fun resolveThinkingLevel(modelName: String, thinkingMode: ThinkingMode): ThinkingLevel {
        val isFlashLite = modelName.contains("flash-lite", ignoreCase = true)
        return when (thinkingMode) {
            ThinkingMode.AUTO_SMART, ThinkingMode.FAST -> {
                if (isFlashLite) ThinkingLevel.MINIMAL else ThinkingLevel.LOW
            }
            ThinkingMode.MEDIUM -> ThinkingLevel.MEDIUM
            ThinkingMode.HIGH -> ThinkingLevel.HIGH
        }
    }

    private fun resolveThinkingLevelString(modelName: String, thinkingMode: ThinkingMode): String {
        val isFlashLite = modelName.contains("flash-lite", ignoreCase = true)
        return when (thinkingMode) {
            ThinkingMode.AUTO_SMART, ThinkingMode.FAST -> {
                if (isFlashLite) "minimal" else "low"
            }
            ThinkingMode.MEDIUM -> "medium"
            ThinkingMode.HIGH -> "high"
        }
    }

    private fun buildFirebaseModel(
        modelName: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
        systemInstruction: String,
        schema: Schema,
    ): GenerativeModel {
        val level = resolveThinkingLevel(modelName, thinkingMode)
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

    // Strictly execute ONLY the user-selected model with zero silent fallback.
    private fun selectedModelOnly(primaryModel: String): List<String> = listOf(primaryModel)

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
                is QueryPayload.MultiModal -> {
                    payload.images.filter { it.isNotEmpty() }.forEach { img ->
                        inlineData(img, AiResponseParser.MIME_IMAGE_JPEG)
                    }
                    payload.audioBytes?.takeIf { it.isNotEmpty() }?.let { audio ->
                        inlineData(audio, AiResponseParser.MIME_AUDIO_M4A)
                    }
                }
                is QueryPayload.Text -> Unit
            }
            text(promptText)
        }

        val models = selectedModelOnly(modelName)
        val attemptTrail = mutableListOf<String>()
        var lastError: Throwable? = null
        var lastModel = modelName
        var searchDisabledAfterUnsupported = false

        for ((idx, candidateModel) in models.withIndex()) {
            currentCoroutineContext().ensureActive()
            lastModel = candidateModel
            var useSearchHere = useGoogleSearch && !searchDisabledAfterUnsupported
            val timeoutMs = PRIMARY_TIMEOUT_MS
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
                attemptTrail.add("$candidateModel -> ${t::class.java.simpleName}: ${SecurityRedactor.truncateAndRedact(t.message, 90)} (${attemptMs} ms)")
                if (!transient) {
                    break
                }
                if (idx < models.lastIndex) {
                    delay(TRANSIENT_BACKOFF_MS)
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
            elapsedMs = elapsed,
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
        val diagnosticNote: String = "",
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
        val models = selectedModelOnly(modelName)
        val attemptTrail = mutableListOf<String>()
        var lastThrown: Throwable? = null
        var lastOutcome: RestOutcome? = null
        var lastModel = modelName
        var searchDisabledAfterUnsupported = false
        var retriedBusyOnce = false

        // Execute strictly the selected model while preserving thinkingMode and Search.
        for ((idx, candidateModel) in models.withIndex()) {
            currentCoroutineContext().ensureActive()
            lastModel = candidateModel
            var includeSearch = useGoogleSearch && !searchDisabledAfterUnsupported
            val timeoutMs = PRIMARY_TIMEOUT_MS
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
                    attemptTrail.add("$candidateModel -> NO_SEARCH_RETRY (HTTP ${response.code})")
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
                // Single bounded retry with short backoff on 429/503 on the primary model only
                if (!response.isSuccess && !retriedBusyOnce && idx == 0 && response.code in RETRY_BACKOFF_HTTP_CODES) {
                    retriedBusyOnce = true
                    val errPreview = extractApiErrorMessage(response.body).take(80)
                    attemptTrail.add("$candidateModel -> HTTP ${response.code}${if (errPreview.isNotEmpty()) " ($errPreview)" else ""} -> BACKOFF_${TRANSIENT_BACKOFF_MS}ms")
                    delay(TRANSIENT_BACKOFF_MS)
                    response = withTimeout(timeoutMs) {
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
                }
                val attemptMs = (SystemClock.elapsedRealtime() - attemptStart).coerceAtLeast(0L)
                if (response.isSuccess) {
                    val noteSuffix = if (response.diagnosticNote.isNotBlank()) ", note=${response.diagnosticNote}" else ""
                    attemptTrail.add("$candidateModel -> OK (${attemptMs} ms, search=$includeSearch, think=${thinkingMode.name}$noteSuffix)")
                    logAttempts(attemptTrail)
                    return mapRestOutcome(
                        outcome = response,
                        elapsedMs = ElapsedTimeFormatter.sanitizeElapsedMs(SystemClock.elapsedRealtime() - startMs),
                        attemptTrail = attemptTrail,
                    )
                }

                val errPreview = extractApiErrorMessage(response.body).take(90)
                attemptTrail.add("$candidateModel -> HTTP ${response.code}${if (errPreview.isNotEmpty()) " [$errPreview]" else ""} (${attemptMs} ms)")
                lastOutcome = response

                if (response.code !in TRANSIENT_HTTP_CODES) break
                if (idx < models.lastIndex) {
                    delay(TRANSIENT_BACKOFF_MS)
                }
            } catch (ce: CancellationException) {
                if (ce !is TimeoutCancellationException) throw ce
                currentCoroutineContext().ensureActive()
                val attemptMs = (SystemClock.elapsedRealtime() - attemptStart).coerceAtLeast(0L)
                attemptTrail.add("$candidateModel -> TIMEOUT (${attemptMs} ms)")
                lastThrown = ce
            } catch (t: Throwable) {
                val attemptMs = (SystemClock.elapsedRealtime() - attemptStart).coerceAtLeast(0L)
                attemptTrail.add("$candidateModel -> ${t::class.java.simpleName}: ${SecurityRedactor.truncateAndRedact(t.message, 90)} (${attemptMs} ms)")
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
        val sanitized = UserErrorSanitizer.fromThrowable(
            t = err,
            providerLabel = AiProvider.GEMINI.displayNameAr,
            modelName = lastModel,
            elapsedMs = elapsed,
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

    private suspend fun executeRestStreamCall(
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
            is QueryPayload.MultiModal -> {
                payload.images.filter { it.isNotEmpty() }.forEach { img ->
                    parts.put(
                        JSONObject().put(
                            "inline_data",
                            JSONObject()
                                .put("mime_type", AiResponseParser.MIME_IMAGE_JPEG)
                                .put("data", Base64.encodeToString(img, Base64.NO_WRAP))
                        )
                    )
                }
                payload.audioBytes?.takeIf { it.isNotEmpty() }?.let { audio ->
                    parts.put(
                        JSONObject().put(
                            "inline_data",
                            JSONObject()
                                .put("mime_type", AiResponseParser.MIME_AUDIO_M4A)
                                .put("data", Base64.encodeToString(audio, Base64.NO_WRAP))
                        )
                    )
                }
            }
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
                        JSONObject().put("thinkingLevel", resolveThinkingLevelString(modelName, thinkingMode))
                    )
                    put("maxOutputTokens", MAX_OUTPUT_TOKENS)
                }
            )
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:streamGenerateContent?alt=sse"
        val request = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(AiResponseParser.JSON_MEDIA_TYPE))
            .header("x-goog-api-key", apiKey)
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
                val extracted = extractTextFromGeminiRest(rawJson)
                if (extracted.embeddedError.isNotBlank()) {
                    return RestOutcome(
                        isSuccess = false,
                        code = extracted.embeddedErrorCode.takeIf { it > 0 } ?: 500,
                        body = rawJson,
                        modelUsed = modelName,
                        diagnosticNote = extracted.embeddedError,
                    )
                }
                if (onPartialText != null && extracted.text.isNotEmpty()) {
                    val partial = AiResponseParser.extractPartialAnswer(extracted.text)
                    if (partial.isNotEmpty()) onPartialText(partial)
                }
                return RestOutcome(
                    isSuccess = true,
                    code = response.code,
                    body = extracted.text,
                    modelUsed = modelName,
                    diagnosticNote = extracted.diagnosticNote,
                )
            }

            val fullText = StringBuilder()
            var lastEmitted = ""
            var lastNote = ""
            var lastEmbeddedError = ""
            var lastEmbeddedCode = 0
            var rawFallbackSnippet = ""
            respBody.byteStream().bufferedReader(Charsets.UTF_8).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    currentCoroutineContext().ensureActive()
                    val trimmed = line?.trim().orEmpty()
                    if (!trimmed.startsWith("data:")) continue
                    val dataJson = trimmed.removePrefix("data:").trim()
                    if (dataJson.isEmpty() || dataJson == "[DONE]") continue
                    if (rawFallbackSnippet.isEmpty()) rawFallbackSnippet = dataJson.take(260)
                    val extracted = extractTextFromGeminiRest(dataJson)
                    if (extracted.embeddedError.isNotBlank()) {
                        lastEmbeddedError = extracted.embeddedError
                        lastEmbeddedCode = extracted.embeddedErrorCode
                    }
                    if (extracted.diagnosticNote.isNotBlank()) {
                        lastNote = extracted.diagnosticNote
                    }
                    if (extracted.text.isNotEmpty()) {
                        fullText.append(extracted.text)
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
            if (fullText.isEmpty() && lastEmbeddedError.isNotBlank()) {
                return RestOutcome(
                    isSuccess = false,
                    code = lastEmbeddedCode.takeIf { it > 0 } ?: 500,
                    body = lastEmbeddedError,
                    modelUsed = modelName,
                    diagnosticNote = lastEmbeddedError,
                )
            }
            val finalNote = if (fullText.isEmpty() && lastNote.isBlank() && rawFallbackSnippet.isNotBlank()) {
                "empty_stream($rawFallbackSnippet)"
            } else {
                lastNote
            }
            return RestOutcome(
                isSuccess = true,
                code = response.code,
                body = fullText.toString(),
                modelUsed = modelName,
                diagnosticNote = finalNote,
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
                elapsedMs = elapsedMs,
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
        val parsed = AiResponseParser.toVoiceQueryResult(
            rawText = outcome.body,
            elapsedMs = elapsedMs,
            modelUsed = outcome.modelUsed,
        )
        if (parsed.isError && parsed.technicalDetails.isBlank()) {
            val extra = buildString {
                append("المزود: ${AiProvider.GEMINI.displayNameAr}\n")
                append("النموذج: ${outcome.modelUsed}\n")
                append("رمز HTTP: ${outcome.code}\n")
                append("الزمن: ${ElapsedTimeFormatter.formatSeconds(elapsedMs, suffix = "s")} (${elapsedMs} ms)")
                if (outcome.diagnosticNote.isNotBlank()) append("\nتشخيص: ${outcome.diagnosticNote}")
                if (attemptTrail.isNotEmpty()) append("\nالمحاولات: ${attemptTrail.joinToString(" | ")}")
            }
            return parsed.copy(technicalDetails = extra)
        }
        return parsed
    }

    private data class RestChunkExtract(
        val text: String = "",
        val diagnosticNote: String = "",
        val embeddedError: String = "",
        val embeddedErrorCode: Int = 0,
    )

    private fun extractTextFromGeminiRest(responseJson: String): RestChunkExtract {
        return try {
            val root = JSONObject(responseJson)
            val errObj = root.optJSONObject("error")
            if (errObj != null) {
                val errCode = errObj.optInt("code", 0)
                val errMsg = errObj.optString("message", errObj.toString()).trim()
                return RestChunkExtract(
                    embeddedError = if (errCode > 0) "HTTP $errCode: $errMsg" else errMsg,
                    embeddedErrorCode = errCode,
                )
            }
            val candidates = root.optJSONArray("candidates")
                ?: return RestChunkExtract(diagnosticNote = "no_candidates")
            if (candidates.length() == 0) {
                return RestChunkExtract(diagnosticNote = "empty_candidates")
            }
            val first = candidates.optJSONObject(0) ?: return RestChunkExtract(diagnosticNote = "null_candidate")
            val finishReason = first.optString("finishReason", "").trim()
            val content = first.optJSONObject("content")
            val parts = content?.optJSONArray("parts")
            val text = if (parts == null) {
                ""
            } else {
                buildString {
                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        if (part.optBoolean("thought", false)) continue
                        val partText = part.optString("text", "")
                        if (partText.isNotEmpty()) append(partText)
                    }
                }
            }
            val note = if (finishReason.isNotEmpty() && finishReason != "STOP") "finish=$finishReason" else ""
            RestChunkExtract(text = text, diagnosticNote = note)
        } catch (e: Exception) {
            RestChunkExtract(diagnosticNote = "json_parse:${e::class.java.simpleName}:${e.message.orEmpty().take(60)}")
        }
    }

    private fun extractApiErrorMessage(responseBody: String): String {
        val clean = responseBody.trim()
        if (clean.isEmpty()) return ""
        val extracted = runCatching {
            val err = JSONObject(clean).optJSONObject("error")
            err?.optString("message", "")?.trim().orEmpty().ifBlank { clean.take(120) }
        }.getOrDefault(clean.take(120))
        return SecurityRedactor.truncateAndRedact(extracted, 120)
    }

    private fun logAttempts(trail: List<String>) {
        if (trail.isEmpty()) return
        onAttemptLog?.invoke(SecurityRedactor.redact("Gemini: ${trail.joinToString(" | ")}"))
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
        private const val MAX_MODEL_PAGES = 5
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val TRANSIENT_BACKOFF_MS = 650L
        private const val MAX_OUTPUT_TOKENS = 4096
        private val RETRY_BACKOFF_HTTP_CODES = setOf(429, 503)
        private val TRANSIENT_HTTP_CODES = setOf(429, 500, 502, 503, 504)
        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|500|502|503|504)\\b")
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

