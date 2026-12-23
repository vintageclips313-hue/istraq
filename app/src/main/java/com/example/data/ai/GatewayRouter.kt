package com.example.data.ai

import com.example.domain.model.AiProvider
import com.example.domain.model.ElapsedTimeFormatter
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import com.example.domain.model.VoiceQueryResult
import com.example.domain.model.MatchRiddleRuleUseCase
import com.example.domain.model.RiddleRulesProvider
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
    private val riddleRulesProvider: RiddleRulesProvider? = null,
    private val onDiagnosticLog: ((String) -> Unit)? = null,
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
            val sysInstruction = buildSystemInstruction(contextHint, config, isVision = false)
            val userPrompt = buildUserPrompt(spokenText = null, contextHint = contextHint, isVision = false)
            executeWithValidation(
                payload = QueryPayload.Audio(audioBytes),
                prompt = userPrompt,
                config = config.copy(systemInstruction = sysInstruction),
                startMs = startMs,
                onPartialAnswer = onPartialAnswer,
            )
        } else {
            val sttResult = sttEngine.transcribe(audioBytes, config)
            val transcript = sttResult.getOrNull()?.trim().orEmpty()
            if (transcript.isEmpty()) {
                val err = sttResult.exceptionOrNull()?.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "تعذر تفريغ الصوت"
                val failRes = VoiceQueryResult(
                    answer = err,
                    topic = "عام",
                    elapsedMs = ElapsedTimeFormatter.sanitizeElapsedMs(nowMs() - startMs),
                    isError = true,
                )
                emitDiagnostic(config, failRes)
                return@withContext failRes
            }
            val resolvedConfig = resolveRiddleRuleFromText(config, transcript)
            val sysInstruction = buildSystemInstruction(contextHint, resolvedConfig, isVision = false)
            val userPrompt = buildUserPrompt(spokenText = transcript, contextHint = contextHint, isVision = false)
            val result = executeWithValidation(
                payload = QueryPayload.Text(transcript),
                prompt = userPrompt,
                config = resolvedConfig.copy(systemInstruction = sysInstruction),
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
        val sysInstruction = buildSystemInstruction(contextHint, config, isVision = false)
        val userPrompt = buildUserPrompt(spokenText = cleanSpoken, contextHint = contextHint, isVision = false)
        val result = executeWithValidation(
            payload = QueryPayload.Text(cleanSpoken),
            prompt = userPrompt,
            config = config.copy(systemInstruction = sysInstruction),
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
        val sysInstruction = buildSystemInstruction(contextHint, config, isVision = true)
        val userPrompt = buildUserPrompt(spokenText = null, contextHint = contextHint, isVision = true)
        executeWithValidation(
            payload = QueryPayload.Image(imageBytes),
            prompt = userPrompt,
            config = config.copy(systemInstruction = sysInstruction),
            startMs = startMs,
            onPartialAnswer = onPartialAnswer,
        )
    }

    override suspend fun askMultiModal(
        images: List<ByteArray>,
        audioBytes: ByteArray?,
        contextHint: String,
        config: AiRequestConfig,
        onPartialAnswer: ((String) -> Unit)?,
    ): VoiceQueryResult = withContext(Dispatchers.IO) {
        val startMs = nowMs()
        val validImages = images.filter { it.isNotEmpty() }
        var effectiveContext = contextHint
        var payloadToSend: QueryPayload? = null
        var spokenTranscript: String? = null

        if (audioBytes != null && audioBytes.isNotEmpty()) {
            if (config.provider == AiProvider.GEMINI && config.voiceInputMode == VoiceInputMode.DIRECT_AUDIO) {
                payloadToSend = QueryPayload.MultiModal(images = validImages, audioBytes = audioBytes)
            } else {
                val sttResult = sttEngine.transcribe(audioBytes, config)
                val transcript = sttResult.getOrNull()?.trim().orEmpty()
                if (transcript.isEmpty() && validImages.isEmpty() && effectiveContext.isBlank()) {
                    val err = sttResult.exceptionOrNull()?.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "تعذر تفريغ الملاحظة الصوتية"
                    val failRes = VoiceQueryResult(
                        answer = err,
                        topic = "عام",
                        elapsedMs = ElapsedTimeFormatter.sanitizeElapsedMs(nowMs() - startMs),
                        isError = true,
                    )
                    emitDiagnostic(config, failRes)
                    return@withContext failRes
                }
                if (transcript.isNotEmpty()) {
                    spokenTranscript = transcript
                    effectiveContext = listOf(
                        effectiveContext,
                        "ملاحظة صوتية للمستخدم: $transcript",
                    ).filter { it.isNotBlank() }.joinToString("\n")
                }
            }
        }

        val finalPayload = payloadToSend ?: when {
            validImages.size > 1 -> QueryPayload.MultiModal(images = validImages)
            validImages.size == 1 -> QueryPayload.Image(validImages.first())
            else -> QueryPayload.Text(spokenTranscript ?: effectiveContext.ifBlank { "حلّل الطلب" })
        }

        val resolvedConfig = if (!spokenTranscript.isNullOrBlank()) {
            resolveRiddleRuleFromText(config, "$effectiveContext $spokenTranscript")
        } else {
            config
        }
        val isVision = validImages.isNotEmpty()
        val sysInstruction = buildSystemInstruction(effectiveContext, resolvedConfig, isVision = isVision)
        val userPrompt = buildString {
            append(buildUserPrompt(spokenText = spokenTranscript, contextHint = effectiveContext, isVision = isVision))
            if (validImages.size > 1) {
                append("\nمرفق ${validImages.size} صور: اجمع المعلومات من جميع الصور معاً قبل الإجابة.")
            }
            if (finalPayload is QueryPayload.MultiModal && finalPayload.audioBytes != null) {
                append("\nاستمع أيضاً للتسجيل الصوتي المرفق كمعلومة/تصحيح مباشر على الإجابة.")
            }
        }
        val result = executeWithValidation(
            payload = finalPayload,
            prompt = userPrompt,
            config = resolvedConfig.copy(systemInstruction = sysInstruction),
            startMs = startMs,
            onPartialAnswer = onPartialAnswer,
        )
        if (result.heard.isBlank() && !spokenTranscript.isNullOrBlank()) {
            result.copy(heard = spokenTranscript)
        } else {
            result
        }
    }

    override suspend fun extractSpokenAnswerOnly(
        audioBytes: ByteArray,
        topic: String,
        heardQuestion: String,
        config: AiRequestConfig,
    ): VoiceQueryResult = withContext(Dispatchers.IO) {
        val startMs = nowMs()
        if (config.provider == AiProvider.GEMINI && config.voiceInputMode == VoiceInputMode.DIRECT_AUDIO) {
            val sysInstruction = "استمع للتسجيل الصوتي القصير واستخرج الإجابة النهائية المنطوقة فقط دون أي شرح. أرجع JSON: {\"answer\":\"...\"}"
            val prompt = buildString {
                appendLine("التصنيف: $topic")
                if (heardQuestion.isNotBlank()) appendLine("السؤال الأصلي: $heardQuestion")
                append("استخرج الجواب النهائي المنطوق بدقة.")
            }
            val res = geminiClient.generate(
                payload = QueryPayload.Audio(audioBytes),
                promptText = prompt,
                config = config.copy(
                    useGoogleSearch = false,
                    thinkingMode = ThinkingMode.FAST,
                    systemInstruction = sysInstruction,
                ),
                startMs = startMs,
                useCorrectionSchema = true,
            )
            val sanitized = sanitizeResult(res, startMs)
            emitDiagnostic(config.copy(useGoogleSearch = false, thinkingMode = ThinkingMode.FAST), sanitized)
            sanitized
        } else {
            val sttResult = sttEngine.transcribe(
                audioBytes = audioBytes,
                config = config,
                vocabularyHint = "$topic، $heardQuestion",
            )
            val elapsed = ElapsedTimeFormatter.sanitizeElapsedMs(nowMs() - startMs)
            val answer = sttResult.getOrNull()?.trim().orEmpty()
            val result = if (answer.isEmpty()) {
                val err = sttResult.exceptionOrNull()?.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "تعذر سماع التصحيح بوضوح"
                VoiceQueryResult(answer = err, topic = topic, heard = heardQuestion, elapsedMs = elapsed, isError = true)
            } else {
                VoiceQueryResult(answer = answer, topic = topic, heard = heardQuestion, elapsedMs = elapsed, isError = false)
            }
            emitDiagnostic(config, result)
            result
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
        val trimmedModel = modelName.trim()
        val effectiveModel = if (provider == AiProvider.GEMINI || provider == AiProvider.OPENROUTER) {
            trimmedModel
        } else {
            trimmedModel.ifEmpty { provider.defaultModel }
        }
        if (effectiveModel.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException("اختر نموذج ${provider.displayNameAr} أولاً قبل اختبار الاتصال.")
            )
        }
        val testConfig = AiRequestConfig(
            provider = provider,
            apiKey = apiKey,
            modelName = effectiveModel,
            customBaseUrl = customBaseUrl,
            useGoogleSearch = false,
            thinkingMode = ThinkingMode.FAST,
            systemInstruction = "أرجع JSON فقط: {\"heard\":\"اختبار\",\"topic\":\"نظام\",\"check\":\"اتصال\",\"answer\":\"جاهز\",\"alternatives\":[]}",
        )
        try {
            val res = clientFor(provider).generate(
                payload = QueryPayload.Text("أجب بكلمة واحدة: جاهز"),
                promptText = "أجب بكلمة واحدة: جاهز",
                config = testConfig,
                startMs = startMs,
                useCorrectionSchema = false,
            )
            if (res.isError) {
                val modelInfo = res.modelUsed.ifBlank { effectiveModel }
                Result.failure(IllegalStateException("${res.answer} ($modelInfo)"))
            } else {
                val elapsed = (nowMs() - startMs).coerceAtLeast(1L)
                val used = res.modelUsed.ifBlank { effectiveModel }
                Result.success("متصل عبر $used (${elapsed} ms)")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Builds the dedicated system instruction sent separately to every provider.
     * Order is critical:
     * 1. Riddles Mode rule/catalog (ONLY when riddlesModeEnabled == true)
     * 2. Deep reasoning protocol (internal thought separated from concise output)
     * 3. Active topic & local lexicon hints
     * 4. Strict concise JSON output contract
     */
    fun buildSystemInstruction(
        contextHint: String,
        config: AiRequestConfig,
        isVision: Boolean,
    ): String = buildString {
        if (config.riddlesModeEnabled && config.riddleHint.isNotBlank()) {
            appendLine(config.riddleHint.trim().take(MatchRiddleRuleUseCase.MAX_RIDDLE_HINT_CHARS))
            appendLine()
        }

        appendLine("أنت «استراق» — محرّك إجابات عربي دقيق وسريع.")
        appendLine("منهجية التحليل الداخلي (فكّر بعمق داخلياً ولا تعرض خطوات التفكير في الإجابة النهائية):")
        appendLine("1. حلّل السؤال بدقة وميّز المعنى المقصود؛ واستبعد التفسيرات الخاطئة أو المتداولة بالخطأ.")
        appendLine("2. طبّق جميع قيود اللغة والعدد والأحرف والوزن والصرف${if (config.riddlesModeEnabled) " وقاعدة وضع الألغاز المفعّل أعلاه" else ""}.")
        if (isVision) {
            appendLine("3. اقرأ السؤال الأساسي في الصورة بعناية وطبّق أي معلومة إضافية مرفقة في سياق المناقشة.")
        } else {
            appendLine("3. صحّح الأخطاء السمعية (س/ص، ت/ط، د/ض، ذ/ظ، ق/ك، ح/ه، ث/س) واللهجات العربية قبل الإجابة.")
        }
        if (config.useGoogleSearch && config.provider.supportsWebSearch) {
            appendLine("4. عند أي سؤال معرفي أو حديث أو لغوي أو لغز صعب أو شك في الدقة: تحقّق فوراً عبر أداة البحث (Google Search) والمراجع الموثوقة قبل تثبيت الجواب.")
        }
        appendLine("5. أرجع الخلاصة الأدق والأقصر فقط داخل الحقل \"answer\".")

        if (config.activeTopicRuleText.isNotBlank() || config.activeTopicLetterRule.isNotBlank()) {
            appendLine()
            appendLine("[قاعدة المجال]: ${config.activeTopicRuleText} (${config.activeTopicLetterRule})".trim())
        }

        if (contextHint.isNotBlank()) {
            appendLine()
            appendLine("[سياق إضافي]:")
            appendLine(contextHint.trim())
        }

        appendLine()
        appendLine("قواعد الإخراج الصارمة:")
        appendLine("- \"answer\": أقصر جواب مباشر ومحدد فقط دون شرح أو مقدمات، فصل الكلمات المتعددة بفاصلة عربية واحدة (، ) وليس (/)، وأرقام إنجليزية (0-9) فقط.")
        if (config.multiAnswerModeEnabled) {
            appendLine("- وضع الأجوبة المتعددة مفعّل: إذا توفرت أكثر من إجابة صحيحة أو محتملة للسؤال، ضع الإجابة الأرجح في \"answer\" وضع جميع الإجابات البديلة الممكنة (حتى 6 إجابات مختلفة دون تكرار) داخل مصفوفة \"alternatives\".")
        }
        appendLine("- \"topic\": المجال الفعلي للسؤال؛ وإن خرج عن الدليل اكتب المجال الجديد مباشرة.")
        append("أرجع JSON فقط: {\"heard\":\"...\",\"topic\":\"...\",\"check\":\"...\",\"answer\":\"...\",\"alternatives\":[]}")
    }

    private fun resolveRiddleRuleFromText(config: AiRequestConfig, queryText: String): AiRequestConfig {
        if (!config.riddlesModeEnabled || riddleRulesProvider == null || queryText.isBlank()) return config
        val match = riddleRulesProvider.matchWithDiagnostics(queryText)
        if (match.hint.isBlank()) return config
        return config.copy(
            matchedRiddleType = match.matchedTypeName,
            matchedRiddleFile = match.matchedFileName.ifBlank { "riddles_reference.json" },
            riddleHint = match.hint,
        )
    }

    fun buildUserPrompt(
        spokenText: String?,
        contextHint: String,
        isVision: Boolean,
    ): String = buildString {
        if (isVision) {
            append("حلّل الصورة واستخرج السؤال الأساسي وأجب عنه وفق التعليمات.")
            if (contextHint.contains("معلومة إضافية") || contextHint.contains("مناقشة وتعديل")) {
                append("\nالتزم حرفياً بالمعلومة الإضافية/التعديل المرفق في السياق.")
            }
        } else if (!spokenText.isNullOrBlank()) {
            append("السؤال: \"$spokenText\"")
        } else {
            append("استمع إلى السؤال الصوتي وأجب عنه وفق التعليمات.")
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

    private fun sanitizeResult(res: VoiceQueryResult, startMs: Long): VoiceQueryResult {
        val candidateElapsed = if (res.elapsedMs in 0L..ElapsedTimeFormatter.MAX_VALID_ELAPSED_MS) {
            res.elapsedMs
        } else {
            nowMs() - startMs
        }
        return res.copy(elapsedMs = ElapsedTimeFormatter.sanitizeElapsedMs(candidateElapsed))
    }

    private fun emitDiagnostic(config: AiRequestConfig, result: VoiceQueryResult) {
        val searchFlag = if (config.useGoogleSearch && config.provider.supportsWebSearch) "on" else "off"
        val modelLabel = result.modelUsed.ifBlank { config.modelName }
        val statusLabel = if (result.isError) "err" else "ok"
        val riddleType = if (config.riddlesModeEnabled) config.matchedRiddleType else "disabled"
        val riddleFile = if (config.riddlesModeEnabled) config.matchedRiddleFile.ifBlank { "none" } else "disabled"
        onDiagnosticLog?.invoke(
            "REQ riddles=${config.riddlesModeEnabled} multi=${config.multiAnswerModeEnabled} match=$riddleType file=$riddleFile model=$modelLabel search=$searchFlag thinking=${config.thinkingMode.name} elapsed=${result.elapsedMs}ms status=$statusLabel"
        )
    }

    private suspend fun executeWithValidation(
        payload: QueryPayload,
        prompt: String,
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
        if (initial.isError) {
            emitDiagnostic(config, initial)
            return initial
        }

        val validation = letterValidator.validate(
            topic = initial.topic,
            answer = initial.answer,
            checkField = initial.check,
            topicRuleText = config.activeTopicRuleText,
            explicitRuleKey = config.activeTopicLetterRule,
        )
        if (!validation.applied || validation.isValid) {
            emitDiagnostic(config, initial)
            return initial
        }

        val retryPrompt = buildString {
            appendLine(prompt)
            appendLine("[تصحيح حرفي]: إجابتك السابقة (${initial.answer}) خالفت الشرط: ${validation.reason}")
            append("أرجع JSON نهائياً يحقق الشرط مع فصل الكلمات المتعددة بفاصلة عربية (، ).")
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
        if (retried.isError) {
            emitDiagnostic(config, initial)
            return initial
        }

        val retryValidation = letterValidator.validate(
            topic = retried.topic,
            answer = retried.answer,
            checkField = retried.check,
            topicRuleText = config.activeTopicRuleText,
            explicitRuleKey = config.activeTopicLetterRule,
        )
        val finalResult = if (retryValidation.isValid || !retried.isError) retried else initial
        emitDiagnostic(config, finalResult)
        return finalResult
    }
}
