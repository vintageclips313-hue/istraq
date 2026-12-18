package com.example.data

import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.example.domain.model.ArabicPuzzleCatalog
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.VoiceAssistantGateway
import com.example.domain.usecase.ArabicLetterValidator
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class HybridVoiceAssistantGateway(
    private val letterValidator: ArabicLetterValidator = ArabicLetterValidator(),
) : VoiceAssistantGateway {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private val answerSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "heard" to Schema.string(
                    description = "تفريغ دقيق للسؤال كما سُمع"
                ),
                "topic" to Schema.string(
                    description = "نوع السؤال المستخرج من بداية التسجيل أو المطابق للأنواع الـ 12"
                ),
                "check" to Schema.string(
                    description = "تحقق منطقي أو حرفي مختصر (وللغز تشابك اذكر الكلمتين الوسيطتين بصيغة: كلمة1 + كلمة2)"
                ),
                "answer" to Schema.string(
                    description = "الإجابة النهائية الصحيحة فقط بأقل كلمات ممكنة دون شرح أو نقطة في النهاية"
                ),
            )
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

    override suspend fun askFromAudio(
        audioBytes: ByteArray,
        modelName: String,
        contextHint: String,
        customApiKey: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
    ): VoiceQueryResult = withContext(Dispatchers.IO) {
        executeQueryWithLetterValidation(
            mediaBytes = audioBytes,
            mimeType = MIME_AUDIO_M4A,
            isImage = false,
            modelName = modelName,
            contextHint = contextHint,
            customApiKey = customApiKey,
            useGoogleSearch = useGoogleSearch,
            thinkingMode = thinkingMode,
        )
    }

    override suspend fun askFromImage(
        imageBytes: ByteArray,
        modelName: String,
        contextHint: String,
        customApiKey: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
    ): VoiceQueryResult = withContext(Dispatchers.IO) {
        executeQueryWithLetterValidation(
            mediaBytes = imageBytes,
            mimeType = MIME_IMAGE_JPEG,
            isImage = true,
            modelName = modelName,
            contextHint = contextHint,
            customApiKey = customApiKey,
            useGoogleSearch = useGoogleSearch,
            thinkingMode = thinkingMode,
        )
    }

    override suspend fun extractSpokenAnswerOnly(
        audioBytes: ByteArray,
        modelName: String,
        topic: String,
        heardQuestion: String,
        customApiKey: String,
    ): VoiceQueryResult = withContext(Dispatchers.IO) {
        val startMs = SystemClock.elapsedRealtime()
        val effectiveModel = modelName.trim().ifEmpty { PreferencesSnapshot.DEFAULT_MODEL }
        val promptText = buildString {
            appendLine("المستخدم ينطق الآن الإجابة الصحيحة فقط (دون إعادة نوع السؤال) لتصحيح سؤال سابق.")
            if (topic.isNotBlank()) appendLine("نوع السؤال: $topic")
            if (heardQuestion.isNotBlank()) appendLine("السؤال السابق: $heardQuestion")
            appendLine("استمع بدقة وميّز الحروف المتشابهة (س/ص، ت/ط، د/ض، ذ/ظ، ق/ك، ح/ه).")
            appendLine("أرجع النص المنطوق فقط بصيغة JSON: {\"answer\":\"الإجابة الصحيحة فقط\"}")
        }
        val trimmedKey = customApiKey.trim()
        return@withContext if (trimmedKey.isNotEmpty()) {
            val outcome = executeCustomRestCall(
                mediaBytes = audioBytes,
                mimeType = MIME_AUDIO_M4A,
                promptText = promptText,
                apiKey = trimmedKey,
                modelName = effectiveModel,
                includeSearchTool = false,
                thinkingMode = ThinkingMode.FAST,
            )
            mapCustomRestOutcome(outcome, SystemClock.elapsedRealtime() - startMs)
        } else {
            try {
                val inputContent = content {
                    inlineData(audioBytes, MIME_AUDIO_M4A)
                    text(promptText)
                }
                val model = buildFirebaseModel(
                    modelName = effectiveModel,
                    useGoogleSearch = false,
                    thinkingMode = ThinkingMode.FAST,
                    schema = correctionAnswerSchema,
                )
                val raw = withTimeout(25_000L) { generateTextFromModel(model, inputContent) }
                toVoiceQueryResult(raw, SystemClock.elapsedRealtime() - startMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Correction extraction error", e)
                val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "تعذر استخراج التصحيح الصوتي"
                VoiceQueryResult(msg, topic, elapsedMs = SystemClock.elapsedRealtime() - startMs, isError = true)
            }
        }
    }

    private suspend fun executeQueryWithLetterValidation(
        mediaBytes: ByteArray,
        mimeType: String,
        isImage: Boolean,
        modelName: String,
        contextHint: String,
        customApiKey: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
    ): VoiceQueryResult {
        val startMs = SystemClock.elapsedRealtime()
        val effectiveModel = modelName.trim().ifEmpty { PreferencesSnapshot.DEFAULT_MODEL }
        val basePrompt = buildPromptText(contextHint = contextHint, useGoogleSearch = useGoogleSearch, isImage = isImage)
        val trimmedKey = customApiKey.trim()

        val firstAttempt = dispatchSingleAttempt(
            mediaBytes = mediaBytes,
            mimeType = mimeType,
            promptText = basePrompt,
            modelName = effectiveModel,
            customApiKey = trimmedKey,
            useGoogleSearch = useGoogleSearch,
            thinkingMode = thinkingMode,
            startMs = startMs,
        )
        if (firstAttempt.isError) return firstAttempt

        val validation = letterValidator.validate(
            topic = firstAttempt.topic,
            answer = firstAttempt.answer,
            checkField = firstAttempt.check,
        )
        if (validation.isValid) return firstAttempt

        Log.w(
            TAG,
            "Letter validation failed for topic='${firstAttempt.topic}', answer='${firstAttempt.answer}': ${validation.reason}. Retrying once."
        )

        val retryPrompt = buildString {
            appendLine(basePrompt)
            appendLine()
            appendLine("تنبيه تصحيحي إلزامي (المحاولة الأخيرة):")
            appendLine("إجابتك السابقة (\"${firstAttempt.answer}\") لنوع (\"${firstAttempt.topic}\") غير صحيحة حرفياً بسبب: ${validation.reason}.")
            append("أعد التحقق من الحروف بدقة وأعطِ الإجابة النهائية الصحيحة فقط داخل JSON دون شرح.")
        }

        val secondAttempt = dispatchSingleAttempt(
            mediaBytes = mediaBytes,
            mimeType = mimeType,
            promptText = retryPrompt,
            modelName = effectiveModel,
            customApiKey = trimmedKey,
            useGoogleSearch = useGoogleSearch,
            thinkingMode = thinkingMode,
            startMs = startMs,
        )
        return if (!secondAttempt.isError) secondAttempt else firstAttempt
    }

    private suspend fun dispatchSingleAttempt(
        mediaBytes: ByteArray,
        mimeType: String,
        promptText: String,
        modelName: String,
        customApiKey: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
        startMs: Long,
    ): VoiceQueryResult {
        return if (customApiKey.isNotEmpty()) {
            askViaCustomRestApi(
                mediaBytes = mediaBytes,
                mimeType = mimeType,
                promptText = promptText,
                apiKey = customApiKey,
                modelName = modelName,
                useGoogleSearch = useGoogleSearch,
                thinkingMode = thinkingMode,
                startMs = startMs,
            )
        } else {
            askViaFirebaseAiLogic(
                mediaBytes = mediaBytes,
                mimeType = mimeType,
                promptText = promptText,
                modelName = modelName,
                useGoogleSearch = useGoogleSearch,
                thinkingMode = thinkingMode,
                startMs = startMs,
            )
        }
    }

    private fun resolveThinkingLevel(thinkingMode: ThinkingMode): ThinkingLevel {
        return when (thinkingMode) {
            ThinkingMode.FAST -> ThinkingLevel.LOW
            ThinkingMode.MEDIUM -> ThinkingLevel.MEDIUM
            ThinkingMode.HIGH -> ThinkingLevel.HIGH
        }
    }

    private fun resolveThinkingLevelString(thinkingMode: ThinkingMode): String {
        return when (thinkingMode) {
            ThinkingMode.FAST -> "low"
            ThinkingMode.MEDIUM -> "medium"
            ThinkingMode.HIGH -> "high"
        }
    }

    private fun buildFirebaseModel(
        modelName: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
        schema: Schema = answerSchema,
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

    private fun buildPromptText(contextHint: String, useGoogleSearch: Boolean, isImage: Boolean): String {
        return buildString {
            if (contextHint.isNotBlank()) {
                appendLine(contextHint.trim())
                appendLine()
            }
            appendLine("أنت خبير متخصص في الألغاز العربية وألعاب الكلمات الـ 12: (${ArabicPuzzleCatalog.canonicalNames.joinToString("، ")}).")
            appendLine("نفّذ الخطوات التالية بالترتيب:")
            if (isImage) {
                appendLine("أ) اقرأ النص والمربعات والحروف الظاهرة في الصورة بدقة عالية (خصوصاً ألغاز مثل تنقيص حرف ومربعات الحروف المخفية).")
            } else {
                appendLine("أ) افحص أولاً نوع السؤال المنطوق في بداية التسجيل وطابقه مع الدليل المستورد أو الأنواع الـ 12، وميّز الحروف المتشابهة (س/ص، ت/ط، د/ض، ذ/ظ، ق/ك، ح/ه) والفصحى واللهجات (العراقية والخليجية والشامية والمصرية).")
            }
            appendLine("ب) فرّغ السؤال كما سُمِع/قُرِئ بدقة في حقل \"heard\"، وضع اسم النوع المطابق في حقل \"topic\".")
            if (useGoogleSearch) {
                appendLine("ج) استخدم بحث Google للتحقق من الحقائق والمعلومات التاريخية والدينية والجغرافية والرياضية والحالية، وتحقق منطقياً وحرفياً داخل حقل \"check\" (وللغز تشابك اكتب الكلمتين الوسيطتين بصيغة: كلمة1 + كلمة2).")
            } else {
                appendLine("ج) تحقق منطقياً وحرفياً بدقة داخل حقل \"check\" دون تخمين (وللغز تشابك اكتب الكلمتين الوسيطتين بصيغة: كلمة1 + كلمة2).")
            }
            appendLine("د) أخرج الإجابة النهائية الصحيحة فقط داخل حقل \"answer\" بأقل كلمات ممكنة، دون شرح أو نقطة في النهاية، وبصيغة النوع المطلوب (كلمة واحدة، أو كلمتان بـ \" / \"، أو ثلاث كلمات بـ \" / \"، أو عبارة من كلمتين).")
            appendLine()
            appendLine("أرجع كائن JSON فقط بدون أي نص خارجي:")
            append("{\"heard\":\"تفريغ دقيق للسؤال كما سُمع\",\"topic\":\"نوع السؤال المستخرج\",\"check\":\"تحقق منطقي أو حرفي مختصر\",\"answer\":\"الإجابة النهائية الصحيحة فقط\"}")
        }
    }

    private suspend fun askViaFirebaseAiLogic(
        mediaBytes: ByteArray,
        mimeType: String,
        promptText: String,
        modelName: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
        startMs: Long,
    ): VoiceQueryResult {
        val inputContent = content {
            inlineData(mediaBytes, mimeType)
            text(promptText)
        }
        val primary = buildFirebaseModel(
            modelName = modelName,
            useGoogleSearch = useGoogleSearch,
            thinkingMode = thinkingMode,
        )
        val fallbackModel = if (modelName == PreferencesSnapshot.DEFAULT_MODEL) {
            null
        } else {
            buildFirebaseModel(
                modelName = PreferencesSnapshot.DEFAULT_MODEL,
                useGoogleSearch = useGoogleSearch,
                thinkingMode = thinkingMode,
            )
        }

        return try {
            val rawJson = runFirebaseWithFallback(
                primary = primary,
                fallback = fallbackModel,
            ) { model ->
                generateTextFromModel(model, inputContent)
            }

            toVoiceQueryResult(rawJson, SystemClock.elapsedRealtime() - startMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (useGoogleSearch && isSearchToolFailure(e)) {
                Log.w(TAG, "Firebase Google Search failed; retrying immediately without search tool", e)
                return askViaFirebaseAiLogic(
                    mediaBytes = mediaBytes,
                    mimeType = mimeType,
                    promptText = promptText,
                    modelName = modelName,
                    useGoogleSearch = false,
                    thinkingMode = thinkingMode,
                    startMs = startMs,
                )
            }
            val elapsed = SystemClock.elapsedRealtime() - startMs
            if (e is TimeoutCancellationException) {
                Log.e(TAG, "Firebase AI request timed out", e)
                VoiceQueryResult("انتهت مهلة الاتصال، حاول مجدداً", "عام", elapsedMs = elapsed, isError = true)
            } else {
                Log.e(TAG, "Firebase AI Logic error", e)
                val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "تعذر الاتصال بنموذج الذكاء الاصطناعي"
                VoiceQueryResult(msg, "عام", elapsedMs = elapsed, isError = true)
            }
        }
    }

    private suspend fun generateTextFromModel(
        model: GenerativeModel,
        inputContent: Content,
    ): String {
        val buffer = StringBuilder()
        model.generateContentStream(inputContent).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
        }
        return buffer.toString()
    }

    private suspend fun <T> runFirebaseWithFallback(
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
            Log.w(TAG, "Primary model timed out; failing over to fast fallback", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (fallback == null || !isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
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

    private fun askViaCustomRestApi(
        mediaBytes: ByteArray,
        mimeType: String,
        promptText: String,
        apiKey: String,
        modelName: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
        startMs: Long,
    ): VoiceQueryResult {
        return try {
            val response = executeCustomRestCall(
                mediaBytes = mediaBytes,
                mimeType = mimeType,
                promptText = promptText,
                apiKey = apiKey,
                modelName = modelName,
                includeSearchTool = useGoogleSearch,
                thinkingMode = thinkingMode,
            )

            if (!response.isSuccess && useGoogleSearch && shouldRetryRestWithoutSearch(response.code, response.body)) {
                Log.w(
                    TAG,
                    "Custom REST Google Search failed (HTTP ${response.code}); retrying immediately without search tool"
                )
                val retry = executeCustomRestCall(
                    mediaBytes = mediaBytes,
                    mimeType = mimeType,
                    promptText = promptText,
                    apiKey = apiKey,
                    modelName = modelName,
                    includeSearchTool = false,
                    thinkingMode = thinkingMode,
                )
                return mapCustomRestOutcome(retry, SystemClock.elapsedRealtime() - startMs)
            }

            mapCustomRestOutcome(response, SystemClock.elapsedRealtime() - startMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Custom API request failed", e)
            val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "فشل الاتصال بالخادم"
            VoiceQueryResult(msg, "عام", elapsedMs = SystemClock.elapsedRealtime() - startMs, isError = true)
        }
    }

    private data class RestOutcome(val isSuccess: Boolean, val code: Int, val body: String)

    private fun executeCustomRestCall(
        mediaBytes: ByteArray,
        mimeType: String,
        promptText: String,
        apiKey: String,
        modelName: String,
        includeSearchTool: Boolean,
        thinkingMode: ThinkingMode,
    ): RestOutcome {
        val base64Media = Base64.encodeToString(mediaBytes, Base64.NO_WRAP)
        val payload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put(
                            "parts",
                            JSONArray()
                                .put(
                                    JSONObject().apply {
                                        put(
                                            "inline_data",
                                            JSONObject().apply {
                                                put("mime_type", mimeType)
                                                put("data", base64Media)
                                            }
                                        )
                                    }
                                )
                                .put(JSONObject().apply { put("text", promptText) })
                        )
                    }
                )
            )
            if (includeSearchTool) {
                put(
                    "tools",
                    JSONArray().put(
                        JSONObject().put("google_search", JSONObject())
                    )
                )
            }
            put(
                "generationConfig",
                JSONObject().apply {
                    if (!includeSearchTool) {
                        put("responseMimeType", "application/json")
                    }
                    put(
                        "thinkingConfig",
                        JSONObject().apply {
                            put("thinkingLevel", resolveThinkingLevelString(thinkingMode))
                        }
                    )
                    put("maxOutputTokens", 1024)
                }
            )
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$apiKey"
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json; charset=UTF-8")
            .header("Connection", "close")
            .build()

        httpClient.newCall(request).execute().use { response ->
            return RestOutcome(
                isSuccess = response.isSuccessful,
                code = response.code,
                body = response.body?.string().orEmpty(),
            )
        }
    }

    private fun shouldRetryRestWithoutSearch(code: Int, responseBody: String): Boolean {
        if (code in setOf(400, 403, 404, 429)) return true
        val lower = responseBody.lowercase()
        return SEARCH_TOOL_ERROR_PHRASES.any { it in lower }
    }

    private fun mapCustomRestOutcome(outcome: RestOutcome, elapsedMs: Long): VoiceQueryResult {
        if (!outcome.isSuccess) {
            Log.e(TAG, "Custom API HTTP ${outcome.code}: ${outcome.body}")
            return VoiceQueryResult("خطأ من الخادم (${outcome.code})", "عام", elapsedMs = elapsedMs, isError = true)
        }
        val text = extractTextFromRestResponse(outcome.body)
        return toVoiceQueryResult(text, elapsedMs)
    }

    private fun toVoiceQueryResult(rawText: String, elapsedMs: Long): VoiceQueryResult {
        if (rawText.isBlank()) {
            return VoiceQueryResult("لم يتم استلام إجابة", "عام", elapsedMs = elapsedMs, isError = true)
        }
        val parsed = parseStructuredResult(rawText)
        return if (parsed.answer.isBlank()) {
            VoiceQueryResult("لم يتم استلام إجابة", parsed.topic, heard = parsed.heard, check = parsed.check, elapsedMs = elapsedMs, isError = true)
        } else {
            VoiceQueryResult(
                answer = parsed.answer,
                topic = ArabicPuzzleCatalog.normalizeTopicName(parsed.topic),
                questionPattern = "",
                heard = parsed.heard,
                check = parsed.check,
                elapsedMs = elapsedMs,
                isError = false,
            )
        }
    }

    private fun extractTextFromRestResponse(responseJson: String): String {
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
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse REST candidates", e)
            ""
        }
    }

    private data class ParsedResponse(
        val heard: String,
        val topic: String,
        val check: String,
        val answer: String,
    )

    private fun parseStructuredResult(rawText: String): ParsedResponse {
        val cleaned = rawText
            .replace(Regex("```json\\s*", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trim()

        val candidates = extractBalancedJsonObjects(cleaned)
        for (jsonSlice in candidates.asReversed()) {
            try {
                val obj = JSONObject(jsonSlice)
                val heard = obj.optString("heard", "").trim()
                val topic = obj.optString("topic", "عام").trim().ifEmpty { "عام" }
                val check = obj.optString("check", "").trim()
                val answer = stripCitations(obj.optString("answer", "")).trim()
                if (answer.isNotEmpty()) {
                    return ParsedResponse(
                        heard = heard,
                        topic = ArabicPuzzleCatalog.normalizeTopicName(topic),
                        check = check,
                        answer = answer,
                    )
                }
            } catch (_: Exception) {
                // Continue trying earlier JSON slices
            }
        }

        val regexAnswer = Regex("\"answer\"\\s*:\\s*\"([^\"]+)\"").find(cleaned)?.groupValues?.getOrNull(1)?.trim()
        if (!regexAnswer.isNullOrEmpty()) {
            val regexHeard = Regex("\"heard\"\\s*:\\s*\"([^\"]*)\"").find(cleaned)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val regexTopic = Regex("\"topic\"\\s*:\\s*\"([^\"]*)\"").find(cleaned)?.groupValues?.getOrNull(1)?.trim().orEmpty().ifEmpty { "عام" }
            val regexCheck = Regex("\"check\"\\s*:\\s*\"([^\"]*)\"").find(cleaned)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            return ParsedResponse(
                heard = regexHeard,
                topic = ArabicPuzzleCatalog.normalizeTopicName(regexTopic),
                check = regexCheck,
                answer = stripCitations(regexAnswer).trim(),
            )
        }

        return ParsedResponse(
            heard = "",
            topic = "عام",
            check = "",
            answer = stripCitations(cleaned).trim(),
        )
    }

    private fun extractBalancedJsonObjects(text: String): List<String> {
        val results = mutableListOf<String>()
        var depth = 0
        var inString = false
        var escaped = false
        var startIdx = -1

        for (i in text.indices) {
            val ch = text[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (inString) continue
            if (ch == '{') {
                if (depth == 0) startIdx = i
                depth++
            } else if (ch == '}' && depth > 0) {
                depth--
                if (depth == 0 && startIdx != -1) {
                    results.add(text.substring(startIdx, i + 1))
                    startIdx = -1
                }
            }
        }
        return results
    }

    private fun stripCitations(value: String): String {
        return value.replace(Regex("\\s*\\[\\d+(?:\\s*,\\s*\\d+)*\\]"), "")
    }

    companion object {
        private const val TAG = "HybridVoiceGateway"
        private const val MIME_AUDIO_M4A = "audio/m4a"
        private const val MIME_IMAGE_JPEG = "image/jpeg"
        private const val PRIMARY_TIMEOUT_MS = 32_000L
        private const val FALLBACK_TIMEOUT_MS = 40_000L
        private val JSON_MEDIA_TYPE = "application/json; charset=UTF-8".toMediaType()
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
