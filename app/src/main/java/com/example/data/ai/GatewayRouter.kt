package com.example.data.ai

import com.example.domain.model.AiProvider
import com.example.domain.model.ArabicLetterRuleMatcher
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
                    elapsedMs = (nowMs() - startMs).coerceAtLeast(0L),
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
            geminiClient.generate(
                payload = QueryPayload.Audio(audioBytes),
                promptText = prompt,
                config = config.copy(useGoogleSearch = false, thinkingMode = ThinkingMode.FAST),
                startMs = startMs,
                useCorrectionSchema = true,
            )
        } else {
            val sttResult = sttEngine.transcribe(
                audioBytes = audioBytes,
                config = config,
                vocabularyHint = "$topic، $heardQuestion",
            )
            val elapsed = (nowMs() - startMs).coerceAtLeast(0L)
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

    private suspend fun executeWithValidation(
        payload: QueryPayload,
        prompt: String,
        contextHint: String,
        config: AiRequestConfig,
        startMs: Long,
    ): VoiceQueryResult {
        val client = clientFor(config.provider)
        val initial = client.generate(
            payload = payload,
            promptText = prompt,
            config = config,
            startMs = startMs,
            useCorrectionSchema = false,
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
            appendLine()
            appendLine("[تصحيح إلزامي للقيد الحرفي]:")
            appendLine("- إجابتك السابقة (${blendedInitial.answer}) خالفت الشرط الحرفي: ${validation.reason}")
            if (config.lexiconCandidates.isNotEmpty()) {
                appendLine("- راجع مرشحات المعجم المحلي أولاً: ${config.lexiconCandidates.joinToString(" / ")}")
            }
            append("- أعد الفحص الحرفي بدقة في حقل \"check\" وأرجع JSON نهائياً يحقق الشرط 100%.")
        }

        val retried = client.generate(
            payload = payload,
            promptText = retryPrompt,
            config = config,
            startMs = startMs,
            useCorrectionSchema = false,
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
        appendLine("أنت «استراق»، مساعد عربي ذكي فائق الدقة للمسابقات الثقافية والألغاز اللغوية والأسئلة السريعة.")
        if (isVision) {
            appendLine("- حلّل الصورة المرفقة بدقة واقرأ السؤال الأساسي فقط متجاهلاً العناصر الزخرفية.")
        } else if (!spokenText.isNullOrBlank()) {
            appendLine("- النص المُفرّغ من المستخدم: \"$spokenText\"")
            appendLine("- صحّح أولاً أي أخطاء سمعية شائعة (س/ص، ت/ط، د/ض، ذ/ظ، ق/ك، ح/ه، ث/س) وحوّل اللهجات (العراقية، الخليجية، الشامية، المصرية) إلى معناها الفصيح الدقيق قبل استنتاج الإجابة.")
        } else {
            appendLine("- استمع للتسجيل الصوتي بدقة وميّز الحروف العربية المتقاربة صوتياً (س/ص، ت/ط، د/ض، ذ/ظ، ق/ك، ح/ه، ث/س) مع تحويل اللهجات (العراقية، الخليجية، الشامية، المصرية) إلى الفصحى قبل الإجابة.")
        }

        if (contextHint.isNotBlank()) {
            appendLine()
            appendLine("[السياق والذاكرة]:")
            appendLine(contextHint.trim())
        }

        if (config.activeTopicRuleText.isNotBlank() || config.activeTopicLetterRule.isNotBlank()) {
            appendLine()
            appendLine("[قاعدة التصنيف النشط]: ${config.activeTopicRuleText} (${config.activeTopicLetterRule})".trim())
        }

        if (config.lexiconCandidates.isNotEmpty() || config.lexiconDefinitions.isNotEmpty() || config.lexiconCollocations.isNotEmpty()) {
            appendLine()
            appendLine("[بيانات المعجم العربي المحلي — أولوية عالية]:")
            if (config.lexiconCandidates.isNotEmpty()) {
                appendLine("- كلمات مرشحة مطابقة للقيد من المعجم المحلي: ${config.lexiconCandidates.joinToString(" ، ")}")
                appendLine("  اختر أدق كلمة عربية فصيحة وشائعة تطابق المعنى في \"answer\" وضع أنسب الكلمات المتبقية في \"alternatives\".")
            }
            if (config.lexiconDefinitions.isNotEmpty()) {
                appendLine("- تعريفات ومعانٍ مطابقة:")
                config.lexiconDefinitions.forEach { appendLine("  • $it") }
            }
            if (config.lexiconCollocations.isNotEmpty()) {
                appendLine("- تلازمات وتراكيب معجمية قريبة:")
                config.lexiconCollocations.forEach { appendLine("  • $it") }
            }
        }

        appendLine()
        appendLine("[منهجية التحقق في حقل check]:")
        appendLine("1) فرّغ السؤال بدقة في \"heard\"؛ وإذا اشتبهت في كلمة مسموعة خطأً فأشر للتصحيح السياقي داخل \"check\".")
        appendLine("2) اعتمد التحليل الصرفي والجذري (الجذر والوزن وعدد الحروف) والمفاضلة بالشيوع والدقة اللغوية.")
        if (config.useGoogleSearch && config.provider.supportsWebSearch) {
            appendLine("3) عند استخدام بحث Google للتحقق من المعاني والألفاظ العربية، استند إلى المعاجم العربية الموثوقة (لسان العرب، القاموس المحيط، المعجم الوسيط، معجم المعاني).")
        }
        appendLine()
        appendLine("[التنسيق الإلزامي للإجابة]:")
        appendLine("- في \"topic\": اكتب المجال الفعلي للسؤال؛ وإن خرج السؤال عن مجال الدليل المخصّص فأجب في المجال الجديد واكتب اسمه مباشرة (مثل: شعر، تاريخ، علوم، لغة).")
        appendLine("- في \"answer\": اكتب الإجابة النهائية المختصرة فقط (كلمة، مصطلح، أو زوج مفصول بـ / في ألغاز الكلمات) دون مقدمات أو شرح أو نقطة ختامية.")
        append("أرجع كائن JSON فقط بهذا الشكل: {\"heard\":\"...\",\"topic\":\"...\",\"check\":\"...\",\"answer\":\"...\",\"alternatives\":[\"...\",\"...\"]}")
    }
}
