package com.example.data.ai

import com.example.domain.model.AiProvider
import com.example.domain.model.ArabicLetterRuleMatcher
import com.example.domain.model.ElapsedTimeFormatter
import com.example.domain.model.LetterConstraintKind
import com.example.domain.model.LexiconQueryHint
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.AiRequestConfig
import com.example.domain.repository.VoiceAssistantGateway
import com.example.domain.usecase.ArabicLetterValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class GatewayRouter(
    private val geminiClient: AiProviderClient,
    private val openAiClient: AiProviderClient,
    private val anthropicClient: AiProviderClient,
    private val sttEngine: SpeechToTextEngine,
    private val letterValidator: ArabicLetterValidator,
    private val lexiconLookup: ((String, LetterConstraintKind?) -> LexiconQueryHint)? = null,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
) : VoiceAssistantGateway {

    override suspend fun askFromAudio(
        audioBytes: ByteArray,
        contextHint: String,
        config: AiRequestConfig,
        onPartialAnswer: ((String) -> Unit)?,
    ): VoiceQueryResult = withContext(Dispatchers.IO) {
        val startMs = nowMs()
        if (config.provider == AiProvider.GEMINI && config.voiceInputMode == VoiceInputMode.DIRECT_AUDIO) {
            val prompt = buildQuestionPrompt(
                contextHint = contextHint,
                config = config,
                spokenText = null,
                isVision = false,
            )
            executeWithValidation(
                payload = QueryPayload.Audio(audioBytes),
                prompt = prompt,
                contextHint = contextHint,
                config = config,
                startMs = startMs,
                onPartialAnswer = onPartialAnswer,
            )
        } else {
            val sttResult = sttEngine.transcribe(audioBytes, config)
            val transcript = sttResult.getOrNull()?.trim().orEmpty()
            if (transcript.isEmpty()) {
                val err = sttResult.exceptionOrNull()?.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "تعذر تفريغ الصوت"
                return@withContext VoiceQueryResult(
                    answer = err,
                    topic = "عام",
                    elapsedMs = ElapsedTimeFormatter.sanitizeElapsedMs(nowMs() - startMs),
                    isError = true,
                )
            }
            val enrichedConfig = enrichConfigFromLexiconIfEmpty(transcript, config)
            val prompt = buildQuestionPrompt(
                contextHint = contextHint,
                config = enrichedConfig,
                spokenText = transcript,
                isVision = false,
            )
            val result = executeWithValidation(
                payload = QueryPayload.Text(transcript),
                prompt = prompt,
                contextHint = contextHint,
                config = enrichedConfig,
                startMs = startMs,
                onPartialAnswer = onPartialAnswer,
            )
            if (result.heard.isBlank() && transcript.isNotEmpty()) {
                result.copy(heard = transcript)
            } else {
                result
            }
        }
    }

    override suspend fun askFromText(
        spokenText: String,
        contextHint: String,
        config: AiRequestConfig,
        onPartialAnswer: ((String) -> Unit)?,
    ): VoiceQueryResult = withContext(Dispatchers.IO) {
        val startMs = nowMs()
        val cleanSpoken = spokenText.trim()
        val enrichedConfig = enrichConfigFromLexiconIfEmpty(cleanSpoken, config)
        val prompt = buildQuestionPrompt(
            contextHint = contextHint,
            config = enrichedConfig,
            spokenText = cleanSpoken,
            isVision = false,
        )
        val result = executeWithValidation(
            payload = QueryPayload.Text(cleanSpoken),
            prompt = prompt,
            contextHint = contextHint,
            config = enrichedConfig,
            startMs = startMs,
            onPartialAnswer = onPartialAnswer,
        )
        if (result.heard.isBlank() && cleanSpoken.isNotEmpty()) {
            result.copy(heard = cleanSpoken)
        } else {
            result
        }
    }

    override suspend fun askFromImage(
        imageBytes: ByteArray,
        contextHint: String,
        config: AiRequestConfig,
        onPartialAnswer: ((String) -> Unit)?,
    ): VoiceQueryResult = withContext(Dispatchers.IO) {
        val startMs = nowMs()
        val prompt = buildQuestionPrompt(
            contextHint = contextHint,
            config = config,
            spokenText = null,
            isVision = true,
        )
        executeWithValidation(
            payload = QueryPayload.Image(imageBytes),
            prompt = prompt,
            contextHint = contextHint,
            config = config,
            startMs = startMs,
            onPartialAnswer = onPartialAnswer,
        )
    }

    override suspend fun extractSpokenAnswerOnly(
        audioBytes: ByteArray,
        topic: String,
        heardQuestion: String,
        config: AiRequestConfig,
    ): VoiceQueryResult = withContext(Dispatchers.IO) {
        val startMs = nowMs()
        if (config.provider == AiProvider.GEMINI && config.voiceInputMode == VoiceInputMode.DIRECT_AUDIO) {
            val prompt = buildString {
                appendLine("استمع للتسجيل الصوتي القصير؛ المستخدم ينطق الإجابة الصحيحة للسؤال التالي فقط.")
                appendLine("التصنيف: $topic")
                if (heardQuestion.isNotBlank()) appendLine("السؤال الأصلي: $heardQuestion")
                append("استخرج الجواب النهائي المنطوق بدقة بصيغة JSON: {\"answer\":\"الإجابة الصحيحة فقط\"}")
            }
            val res = geminiClient.generate(
                payload = QueryPayload.Audio(audioBytes),
                promptText = prompt,
                config = config.copy(useGoogleSearch = false, thinkingMode = ThinkingMode.FAST),
                startMs = startMs,
                useCorrectionSchema = true,
            )
            sanitizeResult(res, startMs)
        } else {
            val sttResult = sttEngine.transcribe(
                audioBytes = audioBytes,
                config = config,
                vocabularyHint = "$topic، $heardQuestion",
            )
            val elapsed = ElapsedTimeFormatter.sanitizeElapsedMs(nowMs() - startMs)
            val answer = sttResult.getOrNull()?.trim().orEmpty()
            if (answer.isEmpty()) {
                val err = sttResult.exceptionOrNull()?.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "تعذر سماع التصحيح بوضوح"
                VoiceQueryResult(answer = err, topic = topic, heard = heardQuestion, elapsedMs = elapsed, isError = true)
            } else {
                VoiceQueryResult(answer = answer, topic = topic, heard = heardQuestion, elapsedMs = elapsed, isError = false)
            }
        }
    }

    override suspend fun fetchAvailableModels(
        provider: AiProvider,
        apiKey: String,
        customBaseUrl: String,
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            clientFor(provider).fetchModels(provider, apiKey, customBaseUrl).getOrThrow()
        }
    }

    override suspend fun testConnection(
        provider: AiProvider,
        apiKey: String,
        modelName: String,
        customBaseUrl: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        val startMs = nowMs()
        val testConfig = AiRequestConfig(
            provider = provider,
            apiKey = apiKey,
            modelName = modelName.trim().ifEmpty { provider.defaultModel },
            customBaseUrl = customBaseUrl,
            useGoogleSearch = false,
            thinkingMode = ThinkingMode.FAST,
        )
        try {
            val res = clientFor(provider).generate(
                payload = QueryPayload.Text("أجب بكلمة واحدة: جاهز"),
                promptText = "أرجع JSON فقط: {\"heard\":\"اختبار\",\"topic\":\"نظام\",\"check\":\"اتصال\",\"answer\":\"جاهز\",\"alternatives\":[]}",
                config = testConfig,
                startMs = startMs,
                useCorrectionSchema = false,
            )
            if (res.isError) {
                Result.failure(IllegalStateException(res.answer))
            } else {
                val elapsed = (nowMs() - startMs).coerceAtLeast(1L)
                Result.success("متصل (${elapsed} ms)")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun clientFor(provider: AiProvider): AiProviderClient = when (provider) {
        AiProvider.GEMINI -> geminiClient
        AiProvider.ANTHROPIC -> anthropicClient
        AiProvider.OPENAI,
        AiProvider.OPENROUTER,
        AiProvider.GROQ,
        AiProvider.CUSTOM -> openAiClient
    }

    private fun enrichConfigFromLexiconIfEmpty(spokenText: String, config: AiRequestConfig): AiRequestConfig {
        if (config.lexiconCandidates.isNotEmpty() || config.lexiconDefinitions.isNotEmpty() || config.lexiconCollocations.isNotEmpty()) {
            return config
        }
        val lookup = lexiconLookup ?: return config
        val constraint = ArabicLetterRuleMatcher.detectConstraint(
            topic = "",
            ruleText = config.activeTopicRuleText,
            explicitRuleKey = config.activeTopicLetterRule,
        )
        val hint = runCatching { lookup(spokenText, constraint) }.getOrDefault(LexiconQueryHint())
        if (hint.isEmpty) return config
        return config.copy(
            lexiconCandidates = hint.candidates,
            lexiconDefinitions = hint.matchedDefinitions,
            lexiconCollocations = hint.matchedCollocations,
        )
    }

    private fun sanitizeResult(res: VoiceQueryResult, startMs: Long): VoiceQueryResult {
        val candidateElapsed = if (res.elapsedMs in 0L..ElapsedTimeFormatter.MAX_VALID_ELAPSED_MS) {
            res.elapsedMs
        } else {
            nowMs() - startMs
        }
        return res.copy(elapsedMs = ElapsedTimeFormatter.sanitizeElapsedMs(candidateElapsed))
    }

    private suspend fun executeWithValidation(
        payload: QueryPayload,
        prompt: String,
        contextHint: String,
        config: AiRequestConfig,
        startMs: Long,
        onPartialAnswer: ((String) -> Unit)?,
    ): VoiceQueryResult {
        val client = clientFor(config.provider)
        val initial = sanitizeResult(
            client.generate(
                payload = payload,
                promptText = prompt,
                config = config,
                startMs = startMs,
                useCorrectionSchema = false,
                onPartialText = onPartialAnswer,
            ),
            startMs = startMs,
        )
        if (initial.isError) return initial

        val blendedInitial = blendLexiconAlternatives(initial, config)
        val validation = letterValidator.validate(
            topic = blendedInitial.topic,
            answer = blendedInitial.answer,
            checkField = blendedInitial.check,
            topicRuleText = config.activeTopicRuleText,
            explicitRuleKey = config.activeTopicLetterRule,
        )
        if (!validation.applied || validation.isValid) {
            return blendedInitial
        }

        val retryPrompt = buildString {
            appendLine(prompt)
            appendLine("[تصحيح حرفي]: إجابتك السابقة (${blendedInitial.answer}) خالفت الشرط: ${validation.reason}")
            if (config.lexiconCandidates.isNotEmpty()) {
                appendLine("مرشحات المعجم: ${config.lexiconCandidates.take(5).joinToString("، ")}")
            }
            append("أرجع JSON نهائياً يحقق الشرط مع فصل الكلمات المتعددة بفاصلة (، ).")
        }

        val retried = sanitizeResult(
            client.generate(
                payload = payload,
                promptText = retryPrompt,
                config = config,
                startMs = startMs,
                useCorrectionSchema = false,
                onPartialText = onPartialAnswer,
            ),
            startMs = startMs,
        )
        if (retried.isError) return blendedInitial

        val blendedRetry = blendLexiconAlternatives(retried, config)
        val retryValidation = letterValidator.validate(
            topic = blendedRetry.topic,
            answer = blendedRetry.answer,
            checkField = blendedRetry.check,
            topicRuleText = config.activeTopicRuleText,
            explicitRuleKey = config.activeTopicLetterRule,
        )
        return if (retryValidation.isValid || !blendedRetry.isError) blendedRetry else blendedInitial
    }

    private fun blendLexiconAlternatives(
        result: VoiceQueryResult,
        config: AiRequestConfig,
    ): VoiceQueryResult {
        if (result.isError || config.lexiconCandidates.isEmpty()) return result
        val normalizedAnswer = letterValidator.normalizeArabicForLetterMath(result.answer)
        val mergedAlts = linkedMapOf<String, String>()
        result.alternatives.forEach { alt ->
            val clean = alt.trim()
            val norm = letterValidator.normalizeArabicForLetterMath(clean)
            if (clean.isNotEmpty() && norm != normalizedAnswer && !mergedAlts.containsKey(norm)) {
                mergedAlts[norm] = clean
            }
        }
        config.lexiconCandidates.forEach { candidate ->
            val clean = candidate.trim()
            val norm = letterValidator.normalizeArabicForLetterMath(clean)
            if (clean.isNotEmpty() && norm != normalizedAnswer && !mergedAlts.containsKey(norm)) {
                mergedAlts[norm] = clean
            }
        }
        return result.copy(alternatives = mergedAlts.values.take(4))
    }

    private fun buildQuestionPrompt(
        contextHint: String,
        config: AiRequestConfig,
        spokenText: String?,
        isVision: Boolean,
    ): String = buildString {
        appendLine("أنت «استراق». أجب بأقصر جواب مباشر ومحدد فقط دون شرح أو مقدمات.")
        if (isVision) {
            appendLine("اقرأ السؤال الأساسي في الصورة فقط.")
        } else if (!spokenText.isNullOrBlank()) {
            appendLine("السؤال: \"$spokenText\"")
            appendLine("صحّح الأخطاء السمعية (س/ص، ت/ط، د/ض، ذ/ظ، ق/ك، ح/ه، ث/س) واللهجات العربية قبل الإجابة.")
        } else {
            appendLine("استمع وميّز الحروف المتقاربة صوتياً واللهجات العربية قبل الإجابة.")
        }

        if (contextHint.isNotBlank()) {
            appendLine("[سياق]: ${contextHint.trim()}")
        }

        if (config.activeTopicRuleText.isNotBlank() || config.activeTopicLetterRule.isNotBlank()) {
            appendLine("[قاعدة]: ${config.activeTopicRuleText} (${config.activeTopicLetterRule})".trim())
        }

        if (config.lexiconCandidates.isNotEmpty() || config.lexiconDefinitions.isNotEmpty() || config.lexiconCollocations.isNotEmpty()) {
            appendLine("[معجم محلي]:")
            if (config.lexiconCandidates.isNotEmpty()) {
                appendLine("- مرشحات: ${config.lexiconCandidates.take(5).joinToString("، ")}")
            }
            config.lexiconDefinitions.take(3).forEach { appendLine("- $it") }
            config.lexiconCollocations.take(2).forEach { appendLine("- $it") }
        }

        if (config.useGoogleSearch && config.provider.supportsWebSearch) {
            appendLine("تحقّق معجمياً من المعاجم العربية الموثوقة عند الحاجة.")
        }

        appendLine("قواعد الإخراج:")
        appendLine("- \"answer\": أقصر جواب مباشر فقط دون شرح أو مقدمات، فصل الكلمات المتعددة بفاصلة (، ) وليس (/)، أرقام إنجليزية (0-9) فقط.")
        appendLine("- \"topic\": المجال الفعلي للسؤال؛ وإن خرج عن الدليل اكتب المجال الجديد مباشرة.")
        append("أرجع JSON فقط: {\"heard\":\"...\",\"topic\":\"...\",\"check\":\"...\",\"answer\":\"...\",\"alternatives\":[]}")
    }
}
