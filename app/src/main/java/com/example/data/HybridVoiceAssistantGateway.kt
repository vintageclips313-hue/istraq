package com.example.data

import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.example.domain.model.AiProvider
import com.example.domain.model.ArabicLetterRuleMatcher
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.AiRequestConfig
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

    private val whisperSttClient: WhisperSttClient by lazy {
        WhisperSttClient(httpClient)
    }

    private val answerSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "heard" to Schema.string(description = "تفريغ دقيق للسؤال كما سُمع أو قُرئ"),
                "topic" to Schema.string(description = "تصنيف السؤال المطابق للدليل أو المجال العام"),
                "check" to Schema.string(description = "تحقق منطقي مختصر أو خطوة استنتاجية"),
                "answer" to Schema.string(description = "الإجابة النهائية الصحيحة فقط بأقل كلمات ممكنة دون شرح أو نقطة"),
                "alternatives" to Schema.array(
                    items = Schema.string(),
                    description = "بدائل مختصرة محتملة إن وجدت وإلا مصفوفة فارغة",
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

    override suspend fun askFromAudio(
        audioBytes: ByteArray,
        contextHint: String,
        config: AiRequestConfig,
    ): VoiceQueryResult = withContext(Dispatchers.IO) {
        val startMs = SystemClock.elapsedRealtime()
        val shouldUseSttFirst = config.voiceInputMode == VoiceInputMode.STT_FIRST || !config.provider.supportsDirectAudio

        if (shouldUseSttFirst) {
            val transcriptResult = transcribeAudioToArabicText(audioBytes, config)
            val transcript = transcriptResult.getOrNull()?.trim().orEmpty()
            if (transcript.isNotEmpty()) {
                val solved = askFromText(spokenText = transcript, contextHint = contextHint, config = config)
                return@withContext if (solved.heard.isBlank()) solved.copy(heard = transcript) else solved
            }
            if (!config.provider.supportsDirectAudio) {
                val err = transcriptResult.exceptionOrNull()?.localizedMessage
                    ?: "يتطلب المزوّد المختار مفتاح Whisper (Groq/OpenAI) أو التفريغ الصوتي المحلي"
                return@withContext VoiceQueryResult(
                    answer = err,
                    topic = "عام",
                    elapsedMs = SystemClock.elapsedRealtime() - startMs,
                    isError = true,
                )
            }
        }

        executeQueryWithConditionalValidation(
            payload = QueryPayload.Audio(audioBytes),
            contextHint = contextHint,
            config = config,
            startMs = startMs,
        )
    }

    override suspend fun askFromText(
        spokenText: String,
        contextHint: String,
        config: AiRequestConfig,
    ): VoiceQueryResult = withContext(Dispatchers.IO) {
        val startMs = SystemClock.elapsedRealtime()
        val result = executeQueryWithConditionalValidation(
            payload = QueryPayload.Text(spokenText),
            contextHint = contextHint,
            config = config,
            startMs = startMs,
        )
        if (result.heard.isBlank()) result.copy(heard = spokenText) else result
    }

    override suspend fun askFromImage(
        imageBytes: ByteArray,
        contextHint: String,
        config: AiRequestConfig,
    ): VoiceQueryResult = withContext(Dispatchers.IO) {
        executeQueryWithConditionalValidation(
            payload = QueryPayload.Image(imageBytes),
            contextHint = contextHint,
            config = config,
            startMs = SystemClock.elapsedRealtime(),
        )
    }

    override suspend fun extractSpokenAnswerOnly(
        audioBytes: ByteArray,
        topic: String,
        heardQuestion: String,
        config: AiRequestConfig,
    ): VoiceQueryResult = withContext(Dispatchers.IO) {
        val startMs = SystemClock.elapsedRealtime()
        val whisperKey = config.whisperApiKey.trim()
        val whisperProvider = config.whisperProvider
        if (whisperKey.isNotEmpty() && whisperProvider != null) {
            val stt = whisperSttClient.transcribe(
                audioBytes = audioBytes,
                provider = whisperProvider,
                apiKey = whisperKey,
                vocabularyHint = listOf(topic, heardQuestion, config.vocabularyHint).filter { it.isNotBlank() }.joinToString("، "),
            )
            val txt = stt.getOrNull()?.trim().orEmpty()
            if (txt.isNotEmpty()) {
                return@withContext VoiceQueryResult(
                    answer = txt,
                    topic = topic,
                    heard = heardQuestion,
                    elapsedMs = SystemClock.elapsedRealtime() - startMs,
                    isError = false,
                )
            }
        }

        val promptText = buildString {
            appendLine("المستخدم ينطق الآن الإجابة الصحيحة فقط (دون إعادة نوع السؤال) لتصحيح سؤال سابق.")
            if (topic.isNotBlank()) appendLine("التصنيف: $topic")
            if (heardQuestion.isNotBlank()) appendLine("السؤال السابق: $heardQuestion")
            appendLine("استمع بدقة وميّز الحروف المتشابهة (س/ص، ت/ط، د/ض، ذ/ظ، ق/ك، ح/ه).")
            appendLine("أرجع النص المنطوق فقط بصيغة JSON: {\"answer\":\"الإجابة الصحيحة فقط\"}")
        }

        val geminiKey = if (config.provider == AiProvider.GEMINI) config.apiKey.trim() else ""
        val geminiModel = if (config.provider == AiProvider.GEMINI) {
            config.modelName.trim().ifEmpty { PreferencesSnapshot.DEFAULT_MODEL }
        } else {
            PreferencesSnapshot.FALLBACK_GEMINI_MODEL
        }

        if (geminiKey.isNotEmpty()) {
            val outcome = executeGeminiRestCall(
                payload = QueryPayload.Audio(audioBytes),
                promptText = promptText,
                apiKey = geminiKey,
                modelName = geminiModel,
                includeSearchTool = false,
                thinkingMode = ThinkingMode.FAST,
            )
            return@withContext mapGeminiRestOutcome(outcome, SystemClock.elapsedRealtime() - startMs)
        }

        try {
            val inputContent = content {
                inlineData(audioBytes, MIME_AUDIO_M4A)
                text(promptText)
            }
            val model = buildFirebaseModel(
                modelName = geminiModel,
                useGoogleSearch = false,
                thinkingMode = ThinkingMode.FAST,
                schema = correctionAnswerSchema,
            )
            val raw = withTimeout(25_000L) { generateTextFromModel(model, inputContent) }
            toVoiceQueryResult(raw, SystemClock.elapsedRealtime() - startMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Correction audio extraction failed", e)
            val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "تعذر استخراج التصحيح الصوتي"
            VoiceQueryResult(msg, topic, elapsedMs = SystemClock.elapsedRealtime() - startMs, isError = true)
        }
    }

    override suspend fun fetchAvailableModels(
        provider: AiProvider,
        apiKey: String,
        customBaseUrl: String,
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        val effectiveBase = if (provider == AiProvider.CUSTOM) customBaseUrl.trim() else provider.defaultBaseUrl

        if (provider == AiProvider.ANTHROPIC) {
            return@withContext Result.success(provider.suggestedModels)
        }

        if (provider == AiProvider.GEMINI) {
            if (cleanKey.isEmpty()) {
                return@withContext Result.success(provider.suggestedModels)
            }
            val url = "https://generativelanguage.googleapis.com/v1beta/models?key=$cleanKey"
            val req = Request.Builder().url(url).get().build()
            return@withContext runCatching {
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

        if (effectiveBase.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("أدخل Base URL أولاً"))
        }
        val modelsUrl = "${effectiveBase.trimEnd('/')}/models"
        val reqBuilder = Request.Builder().url(modelsUrl).get()
        if (cleanKey.isNotEmpty()) {
            reqBuilder.header("Authorization", "Bearer $cleanKey")
        }
        return@withContext runCatching {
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

    override suspend fun testConnection(
        provider: AiProvider,
        apiKey: String,
        modelName: String,
        customBaseUrl: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        val testConfig = AiRequestConfig(
            provider = provider,
            apiKey = apiKey.trim(),
            modelName = modelName.trim().ifEmpty { provider.defaultModel },
            customBaseUrl = customBaseUrl.trim(),
            useGoogleSearch = false,
            thinkingMode = ThinkingMode.FAST,
        )
        val res = dispatchSingleAttempt(
            payload = QueryPayload.Text("اكتب كلمة جاهز فقط داخل JSON: {\"heard\":\"اختبار\",\"topic\":\"عام\",\"check\":\"اتصال\",\"answer\":\"جاهز\"}"),
            promptText = "أرجع فقط JSON: {\"heard\":\"اختبار\",\"topic\":\"عام\",\"check\":\"ok\",\"answer\":\"جاهز\"}",
            config = testConfig,
            startMs = SystemClock.elapsedRealtime(),
        )
        if (res.isError) {
            Result.failure(IllegalStateException(res.answer))
        } else {
            Result.success("متصل (${testConfig.modelName})")
        }
    }

    private suspend fun transcribeAudioToArabicText(
        audioBytes: ByteArray,
        config: AiRequestConfig,
    ): Result<String> {
        val whisperKey = config.whisperApiKey.trim()
        val whisperProvider = config.whisperProvider
        if (whisperKey.isNotEmpty() && whisperProvider != null) {
            val res = whisperSttClient.transcribe(
                audioBytes = audioBytes,
                provider = whisperProvider,
                apiKey = whisperKey,
                vocabularyHint = config.vocabularyHint,
            )
            if (res.isSuccess) return res
        }

        // Fallback: use Gemini Flash-Lite audio transcription (via user Gemini key or Firebase AI Logic)
        val transcribePrompt = buildString {
            appendLine("فرّغ الكلام العربي في هذا التسجيل حرفياً بدقة دون أي إضافة أو إجابة.")
            if (config.vocabularyHint.isNotBlank()) {
                appendLine("تلميح مفردات ومصطلحات محتملة: ${config.vocabularyHint}")
            }
            append("أرجع JSON فقط: {\"answer\":\"النص المنطوق فقط\"}")
        }
        val geminiKey = if (config.provider == AiProvider.GEMINI) config.apiKey.trim() else ""
        return try {
            if (geminiKey.isNotEmpty()) {
                val out = executeGeminiRestCall(
                    payload = QueryPayload.Audio(audioBytes),
                    promptText = transcribePrompt,
                    apiKey = geminiKey,
                    modelName = PreferencesSnapshot.FALLBACK_GEMINI_MODEL,
                    includeSearchTool = false,
                    thinkingMode = ThinkingMode.FAST,
                )
                val mapped = mapGeminiRestOutcome(out, 0L)
                if (mapped.isError || mapped.answer.isBlank()) {
                    Result.failure(IllegalStateException(mapped.answer))
                } else {
                    Result.success(mapped.answer)
                }
            } else {
                val model = buildFirebaseModel(
                    modelName = PreferencesSnapshot.FALLBACK_GEMINI_MODEL,
                    useGoogleSearch = false,
                    thinkingMode = ThinkingMode.FAST,
                    schema = correctionAnswerSchema,
                )
                val input = content {
                    inlineData(audioBytes, MIME_AUDIO_M4A)
                    text(transcribePrompt)
                }
                val raw = withTimeout(20_000L) { generateTextFromModel(model, input) }
                val parsed = parseStructuredResult(raw)
                if (parsed.answer.isBlank()) {
                    Result.failure(IllegalStateException("تعذر تفريغ الصوت"))
                } else {
                    Result.success(parsed.answer)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private sealed interface QueryPayload {
        data class Audio(val bytes: ByteArray) : QueryPayload
        data class Image(val bytes: ByteArray) : QueryPayload
        data class Text(val spokenText: String) : QueryPayload
    }

    private suspend fun executeQueryWithConditionalValidation(
        payload: QueryPayload,
        contextHint: String,
        config: AiRequestConfig,
        startMs: Long,
    ): VoiceQueryResult {
        val basePrompt = buildPromptText(
            contextHint = contextHint,
            payload = payload,
            useWebSearch = config.useGoogleSearch && config.provider.supportsWebSearch,
            vocabularyHint = config.vocabularyHint,
        )

        val firstAttempt = dispatchSingleAttempt(
            payload = payload,
            promptText = basePrompt,
            config = config,
            startMs = startMs,
        )
        if (firstAttempt.isError) return firstAttempt

        val validation = letterValidator.validate(
            topic = firstAttempt.topic,
            answer = firstAttempt.answer,
            checkField = firstAttempt.check,
            topicRuleText = config.activeTopicRuleText,
            explicitRuleKey = config.activeTopicLetterRule,
        )
        if (!validation.applied || validation.isValid) {
            return firstAttempt
        }

        Log.w(
            TAG,
            "Conditional letter validator triggered for '${firstAttempt.topic}': ${validation.reason}. Retrying once."
        )

        val retryPrompt = buildString {
            appendLine(basePrompt)
            appendLine()
            appendLine("تنبيه تصحيحي إلزامي (المحاولة الأخيرة):")
            appendLine("إجابتك السابقة (\"${firstAttempt.answer}\") لنوع (\"${firstAttempt.topic}\") تخالف قاعدة الحروف: ${validation.reason}.")
            append("أعد التحقق من الحروف بدقة وأعطِ الإجابة النهائية الصحيحة فقط داخل JSON دون شرح.")
        }

        val secondAttempt = dispatchSingleAttempt(
            payload = payload,
            promptText = retryPrompt,
            config = config,
            startMs = startMs,
        )
        return if (!secondAttempt.isError) secondAttempt else firstAttempt
    }

    private suspend fun dispatchSingleAttempt(
        payload: QueryPayload,
        promptText: String,
        config: AiRequestConfig,
        startMs: Long,
    ): VoiceQueryResult {
        val effectiveModel = config.modelName.trim().ifEmpty { config.provider.defaultModel }
        val apiKey = config.apiKey.trim()

        return when (config.provider) {
            AiProvider.GEMINI -> {
                if (apiKey.isNotEmpty()) {
                    askViaGeminiRestApi(
                        payload = payload,
                        promptText = promptText,
                        apiKey = apiKey,
                        modelName = effectiveModel,
                        useGoogleSearch = config.useGoogleSearch,
                        thinkingMode = config.thinkingMode,
                        startMs = startMs,
                    )
                } else {
                    askViaFirebaseAiLogic(
                        payload = payload,
                        promptText = promptText,
                        modelName = effectiveModel,
                        useGoogleSearch = config.useGoogleSearch,
                        thinkingMode = config.thinkingMode,
                        startMs = startMs,
                    )
                }
            }

            AiProvider.OPENAI,
            AiProvider.OPENROUTER,
            AiProvider.GROQ,
            AiProvider.CUSTOM -> {
                val baseUrl = if (config.provider == AiProvider.CUSTOM) {
                    config.customBaseUrl.trim()
                } else {
                    config.provider.defaultBaseUrl
                }
                askViaOpenAiCompatibleApi(
                    provider = config.provider,
                    baseUrl = baseUrl,
                    apiKey = apiKey,
                    modelName = effectiveModel,
                    payload = payload,
                    promptText = promptText,
                    startMs = startMs,
                )
            }

            AiProvider.ANTHROPIC -> {
                askViaAnthropicApi(
                    apiKey = apiKey,
                    modelName = effectiveModel,
                    payload = payload,
                    promptText = promptText,
                    startMs = startMs,
                )
            }
        }
    }

    private fun buildPromptText(
        contextHint: String,
        payload: QueryPayload,
        useWebSearch: Boolean,
        vocabularyHint: String,
    ): String {
        return buildString {
            if (contextHint.isNotBlank()) {
                appendLine(contextHint.trim())
                appendLine()
            }
            if (vocabularyHint.isNotBlank()) {
                appendLine("مفردات ومصطلحات مساعدة للتعرّف الصحيح: $vocabularyHint")
                appendLine()
            }
            appendLine("أنت مساعد ذكي دقيق ومتعدد المجالات يجيب عن الأسئلة بأسرع صيغة واضحة ومباشرة.")
            appendLine("نفّذ الخطوات التالية بالترتيب:")
            when (payload) {
                is QueryPayload.Image -> {
                    appendLine("أ) اقرأ النص والبيانات والحروف الظاهرة في الصورة بدقة عالية.")
                }

                is QueryPayload.Audio -> {
                    appendLine("أ) استمع بدقة وميّز الحروف العربية المتشابهة (س/ص، ت/ط، د/ض، ذ/ظ، ق/ك، ح/ه) والفصحى واللهجات العربية، وفرّغ السؤال كما سُمِع في حقل \"heard\".")
                }

                is QueryPayload.Text -> {
                    appendLine("أ) النص المسموع: \"${payload.spokenText}\". ضعه في حقل \"heard\".")
                }
            }
            appendLine("ب) افحص النص المسموع (heard)؛ وإذا بدا أن إحدى الكلمات تحوي خطأً سمعياً أو إملائياً قريباً لفظياً، استنتج الكلمة العربية الصحيحة المنسجمة مع سياق السؤال ونوعه قبل الإجابة، دون إظهار الشرح على البطاقة.")
            appendLine("ج) حدّد التصنيف الأنسب في حقل \"topic\" (مطابقاً للدليل المخصّص إن وُجد، أو اسم المجال العام مثل: ثقافة عامة، ديني، رياضة، لغز).")
            if (useWebSearch) {
                appendLine("د) استخدم بحث Google للتحقق من المعلومات والحقائق الدقيقة، واكتب تحققاً منطقياً مختصراً داخل \"check\" دون تخمين.")
            } else {
                appendLine("د) تحقق منطقياً وعلمياً بدقة داخل حقل \"check\" دون تخمين.")
            }
            appendLine("هـ) أخرج الإجابة النهائية الصحيحة فقط داخل حقل \"answer\" بأقل كلمات ممكنة، دون شرح أو نقطة في النهاية، وأدرج حتى بديلين مختصرين في \"alternatives\" عند وجود صيغة بديلة صحيحة فقط وإلا مصفوفة فارغة [].")
            appendLine()
            appendLine("أرجع كائن JSON فقط بدون أي نص خارجي:")
            append("{\"heard\":\"تفريغ السؤال\",\"topic\":\"التصنيف\",\"check\":\"تحقق مختصر\",\"answer\":\"الإجابة النهائية الصحيحة فقط\",\"alternatives\":[]}")
        }
    }

    // ==================== 1. Firebase AI Logic (Gemini Default) ====================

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

    private suspend fun askViaFirebaseAiLogic(
        payload: QueryPayload,
        promptText: String,
        modelName: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
        startMs: Long,
    ): VoiceQueryResult {
        val inputContent = content {
            when (payload) {
                is QueryPayload.Audio -> inlineData(payload.bytes, MIME_AUDIO_M4A)
                is QueryPayload.Image -> inlineData(payload.bytes, MIME_IMAGE_JPEG)
                is QueryPayload.Text -> Unit
            }
            text(promptText)
        }

        val primary = buildFirebaseModel(
            modelName = modelName,
            useGoogleSearch = useGoogleSearch,
            thinkingMode = thinkingMode,
        )
        val fallbackModel = if (modelName == PreferencesSnapshot.FALLBACK_GEMINI_MODEL) {
            null
        } else {
            buildFirebaseModel(
                modelName = PreferencesSnapshot.FALLBACK_GEMINI_MODEL,
                useGoogleSearch = useGoogleSearch,
                thinkingMode = thinkingMode,
            )
        }

        return try {
            val rawJson = runFirebaseWithFallback(primary = primary, fallback = fallbackModel) { model ->
                generateTextFromModel(model, inputContent)
            }
            toVoiceQueryResult(rawJson, SystemClock.elapsedRealtime() - startMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (useGoogleSearch && isSearchToolFailure(e)) {
                Log.w(TAG, "Firebase Google Search failed; retrying without search tool", e)
                return askViaFirebaseAiLogic(
                    payload = payload,
                    promptText = promptText,
                    modelName = modelName,
                    useGoogleSearch = false,
                    thinkingMode = thinkingMode,
                    startMs = startMs,
                )
            }
            val elapsed = SystemClock.elapsedRealtime() - startMs
            if (e is TimeoutCancellationException) {
                VoiceQueryResult("انتهت مهلة الاتصال، حاول مجدداً", "عام", elapsedMs = elapsed, isError = true)
            } else {
                Log.e(TAG, "Firebase AI Logic error", e)
                val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "تعذر الاتصال بنموذج الذكاء الاصطناعي"
                VoiceQueryResult(msg, "عام", elapsedMs = elapsed, isError = true)
            }
        }
    }

    private suspend fun generateTextFromModel(model: GenerativeModel, inputContent: Content): String {
        val buffer = StringBuilder()
        model.generateContentStream(inputContent).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) buffer.append(delta)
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (fallback == null || !isTransientAiFailure(e)) throw e
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    // ==================== 2. Gemini Google AI Studio REST ====================

    private fun askViaGeminiRestApi(
        payload: QueryPayload,
        promptText: String,
        apiKey: String,
        modelName: String,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
        startMs: Long,
    ): VoiceQueryResult {
        return try {
            val response = executeGeminiRestCall(
                payload = payload,
                promptText = promptText,
                apiKey = apiKey,
                modelName = modelName,
                includeSearchTool = useGoogleSearch,
                thinkingMode = thinkingMode,
            )

            if (!response.isSuccess && useGoogleSearch && shouldRetryRestWithoutSearch(response.code, response.body)) {
                val retry = executeGeminiRestCall(
                    payload = payload,
                    promptText = promptText,
                    apiKey = apiKey,
                    modelName = modelName,
                    includeSearchTool = false,
                    thinkingMode = thinkingMode,
                )
                return mapGeminiRestOutcome(retry, SystemClock.elapsedRealtime() - startMs)
            }
            mapGeminiRestOutcome(response, SystemClock.elapsedRealtime() - startMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini REST error", e)
            val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "فشل الاتصال بخادم Gemini"
            VoiceQueryResult(msg, "عام", elapsedMs = SystemClock.elapsedRealtime() - startMs, isError = true)
        }
    }

    private data class RestOutcome(val isSuccess: Boolean, val code: Int, val body: String)

    private fun executeGeminiRestCall(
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
                        .put("mime_type", MIME_AUDIO_M4A)
                        .put("data", Base64.encodeToString(payload.bytes, Base64.NO_WRAP))
                )
            )
            is QueryPayload.Image -> parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", MIME_IMAGE_JPEG)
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
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json; charset=UTF-8")
            .header("Connection", "close")
            .build()

        httpClient.newCall(request).execute().use { response ->
            return RestOutcome(response.isSuccessful, response.code, response.body?.string().orEmpty())
        }
    }

    private fun mapGeminiRestOutcome(outcome: RestOutcome, elapsedMs: Long): VoiceQueryResult {
        if (!outcome.isSuccess) {
            return VoiceQueryResult("خطأ من Gemini (${outcome.code})", "عام", elapsedMs = elapsedMs, isError = true)
        }
        val text = extractTextFromGeminiRest(outcome.body)
        return toVoiceQueryResult(text, elapsedMs)
    }

    // ==================== 3. OpenAI / OpenRouter / Groq / Custom ====================

    private fun askViaOpenAiCompatibleApi(
        provider: AiProvider,
        baseUrl: String,
        apiKey: String,
        modelName: String,
        payload: QueryPayload,
        promptText: String,
        startMs: Long,
    ): VoiceQueryResult {
        val cleanBase = baseUrl.trimEnd('/')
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
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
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
                    return VoiceQueryResult("خطأ من ${provider.displayNameAr} (${resp.code})", "عام", elapsedMs = elapsed, isError = true)
                }
                val contentText = extractTextFromOpenAiChat(raw)
                toVoiceQueryResult(contentText, elapsed)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "${provider.displayNameAr} error", e)
            VoiceQueryResult(
                e.localizedMessage?.takeIf { it.isNotBlank() } ?: "فشل الاتصال بـ ${provider.displayNameAr}",
                "عام",
                elapsedMs = SystemClock.elapsedRealtime() - startMs,
                isError = true,
            )
        }
    }

    // ==================== 4. Anthropic Claude API ====================

    private fun askViaAnthropicApi(
        apiKey: String,
        modelName: String,
        payload: QueryPayload,
        promptText: String,
        startMs: Long,
    ): VoiceQueryResult {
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
                            .put("media_type", MIME_IMAGE_JPEG)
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
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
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
                    return VoiceQueryResult("خطأ من Anthropic (${resp.code})", "عام", elapsedMs = elapsed, isError = true)
                }
                val text = extractTextFromAnthropic(raw)
                toVoiceQueryResult(text, elapsed)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Anthropic error", e)
            VoiceQueryResult(
                e.localizedMessage?.takeIf { it.isNotBlank() } ?: "فشل الاتصال بـ Anthropic",
                "عام",
                elapsedMs = SystemClock.elapsedRealtime() - startMs,
                isError = true,
            )
        }
    }

    // ==================== Response Parsers & Helpers ====================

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

    private fun extractTextFromOpenAiChat(responseJson: String): String {
        return try {
            val root = JSONObject(responseJson)
            val choices = root.optJSONArray("choices") ?: return ""
            if (choices.length() == 0) return ""
            choices.optJSONObject(0)?.optJSONObject("message")?.optString("content", "").orEmpty()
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

    private data class ParsedResponse(
        val heard: String,
        val topic: String,
        val check: String,
        val answer: String,
        val alternatives: List<String>,
    )

    private fun toVoiceQueryResult(rawText: String, elapsedMs: Long): VoiceQueryResult {
        if (rawText.isBlank()) {
            return VoiceQueryResult("لم يتم استلام إجابة", "عام", elapsedMs = elapsedMs, isError = true)
        }
        val parsed = parseStructuredResult(rawText)
        return if (parsed.answer.isBlank()) {
            VoiceQueryResult(
                answer = "لم يتم استلام إجابة",
                topic = parsed.topic,
                heard = parsed.heard,
                check = parsed.check,
                alternatives = parsed.alternatives,
                elapsedMs = elapsedMs,
                isError = true,
            )
        } else {
            VoiceQueryResult(
                answer = parsed.answer,
                topic = ArabicLetterRuleMatcher.normalizeTopicName(parsed.topic),
                questionPattern = "",
                heard = parsed.heard,
                check = parsed.check,
                alternatives = parsed.alternatives,
                elapsedMs = elapsedMs,
                isError = false,
            )
        }
    }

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
                val altArray = obj.optJSONArray("alternatives")
                val alternatives = buildList {
                    if (altArray != null) {
                        for (i in 0 until altArray.length()) {
                            val alt = stripCitations(altArray.optString(i, "")).trim()
                            if (alt.isNotEmpty() && alt != answer && alt !in this) add(alt)
                        }
                    }
                }
                if (answer.isNotEmpty()) {
                    return ParsedResponse(
                        heard = heard,
                        topic = ArabicLetterRuleMatcher.normalizeTopicName(topic),
                        check = check,
                        answer = answer,
                        alternatives = alternatives,
                    )
                }
            } catch (_: Exception) {
                // Keep scanning
            }
        }

        val regexAnswer = Regex("\"answer\"\\s*:\\s*\"([^\"]+)\"").find(cleaned)?.groupValues?.getOrNull(1)?.trim()
        if (!regexAnswer.isNullOrEmpty()) {
            val regexHeard = Regex("\"heard\"\\s*:\\s*\"([^\"]*)\"").find(cleaned)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val regexTopic = Regex("\"topic\"\\s*:\\s*\"([^\"]*)\"").find(cleaned)?.groupValues?.getOrNull(1)?.trim().orEmpty().ifEmpty { "عام" }
            val regexCheck = Regex("\"check\"\\s*:\\s*\"([^\"]*)\"").find(cleaned)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            return ParsedResponse(
                heard = regexHeard,
                topic = ArabicLetterRuleMatcher.normalizeTopicName(regexTopic),
                check = regexCheck,
                answer = stripCitations(regexAnswer).trim(),
                alternatives = emptyList(),
            )
        }

        return ParsedResponse(
            heard = "",
            topic = "عام",
            check = "",
            answer = stripCitations(cleaned).trim(),
            alternatives = emptyList(),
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
