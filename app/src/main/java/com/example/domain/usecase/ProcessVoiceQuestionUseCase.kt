package com.example.domain.usecase

import com.example.domain.model.ArabicLetterRuleMatcher
import com.example.domain.model.ElapsedTimeFormatter
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LexiconQueryHint
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.RiddleRulesProvider
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.AiRequestConfig
import com.example.domain.repository.ArabicLexiconRepository
import com.example.domain.repository.OcrTextExtractor
import com.example.domain.repository.PreferencesRepository
import com.example.domain.repository.VoiceAssistantGateway

class ProcessVoiceQuestionUseCase(
    private val preferencesRepository: PreferencesRepository,
    private val voiceAssistantGateway: VoiceAssistantGateway,
    private val sessionContextUseCase: ManageSessionContextUseCase,
    private val formatArabicAnswerUseCase: FormatArabicAnswerUseCase,
    private val arabicLexiconRepository: ArabicLexiconRepository? = null,
    private val ocrTextExtractor: OcrTextExtractor? = null,
    private val riddleRulesProvider: RiddleRulesProvider? = null,
) {
    suspend operator fun invoke(
        audioBytes: ByteArray,
        onPartialAnswer: ((String) -> Unit)? = null,
    ): VoiceQueryResult {
        if (audioBytes.isEmpty()) {
            return VoiceQueryResult(
                answer = "لم يتم التقاط صوت واضح، حاول مجدداً",
                topic = "عام",
                elapsedMs = 0L,
                isError = true,
            )
        }

        val (contextHint, config) = buildContextAndConfig()
        val rawResult = voiceAssistantGateway.askFromAudio(
            audioBytes = audioBytes,
            contextHint = contextHint,
            config = config,
            onPartialAnswer = onPartialAnswer,
        )
        return finalizeQueryResult(rawResult)
    }

    suspend fun processSpokenText(
        spokenText: String,
        onPartialAnswer: ((String) -> Unit)? = null,
    ): VoiceQueryResult {
        val cleaned = spokenText.trim()
        if (cleaned.isEmpty()) {
            return VoiceQueryResult(
                answer = "لم يتم التقاط كلام واضح، حاول مجدداً",
                topic = "عام",
                elapsedMs = 0L,
                isError = true,
            )
        }
        val (contextHint, config) = buildContextAndConfig(spokenHintText = cleaned)
        val rawResult = voiceAssistantGateway.askFromText(
            spokenText = cleaned,
            contextHint = contextHint,
            config = config,
            onPartialAnswer = onPartialAnswer,
        )
        return finalizeQueryResult(rawResult)
    }

    suspend fun processImage(
        imageBytes: ByteArray,
        discussionNote: String = "",
        onPartialAnswer: ((String) -> Unit)? = null,
    ): VoiceQueryResult {
        if (imageBytes.isEmpty()) {
            return VoiceQueryResult(
                answer = "تعذر التقاط صورة واضحة",
                topic = "عام",
                elapsedMs = 0L,
                isError = true,
            )
        }

        val cleanNote = discussionNote.trim()
        val initialSnapshot = preferencesRepository.currentSnapshot()
        var extractedOcrText = ""
        if (initialSnapshot.useLocalOcrForImages && ocrTextExtractor != null && ocrTextExtractor.isReady()) {
            extractedOcrText = ocrTextExtractor.extractArabicText(imageBytes).getOrNull()?.trim().orEmpty()
            // Fast OCR-only shortcut only when the user did not attach extra image discussion context
            if (cleanNote.isEmpty() && extractedOcrText.length >= 4) {
                val (contextHint, config) = buildContextAndConfig(spokenHintText = extractedOcrText)
                val ocrResult = voiceAssistantGateway.askFromText(
                    spokenText = extractedOcrText,
                    contextHint = contextHint,
                    config = config,
                    onPartialAnswer = onPartialAnswer,
                )
                val ensuredHeard = ocrResult.heard.ifBlank { extractedOcrText }
                if (!ocrResult.isError) {
                    return finalizeQueryResult(ocrResult.copy(heard = ensuredHeard))
                }
                if (
                    ocrResult.answer.contains("إنترنت") ||
                    ocrResult.answer.contains("مفتاح") ||
                    ocrResult.answer.contains("مشغولة") ||
                    ocrResult.answer.contains("حد الطلبات") ||
                    ocrResult.answer.contains("ضغط مؤقت") ||
                    ocrResult.answer.contains("البوابة") ||
                    ocrResult.answer.contains("انتهت مهلة") ||
                    ocrResult.answer.contains("خادم المزوّد")
                ) {
                    return finalizeQueryResult(ocrResult.copy(heard = ensuredHeard))
                }
            }
        }

        val hintForRules = listOf(extractedOcrText, cleanNote)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        val (contextHint, config) = buildContextAndConfig(
            spokenHintText = hintForRules,
            discussionNote = cleanNote,
        )
        val rawResult = voiceAssistantGateway.askFromImage(
            imageBytes = imageBytes,
            contextHint = contextHint,
            config = config,
            onPartialAnswer = onPartialAnswer,
        )
        val preservedHeard = rawResult.heard.ifBlank { extractedOcrText }
        return finalizeQueryResult(rawResult.copy(heard = preservedHeard))
    }

    suspend fun discussAnswer(
        previousQuestion: String,
        previousAnswer: String,
        discussionNote: String = "",
        imageBytes: ByteArray? = null,
        extraImages: List<ByteArray> = emptyList(),
        discussionAudioBytes: ByteArray? = null,
        onPartialAnswer: ((String) -> Unit)? = null,
    ): VoiceQueryResult {
        val cleanNote = discussionNote.trim()
        val allImages = (listOfNotNull(imageBytes) + extraImages).filter { it.isNotEmpty() }
        val hasAudio = discussionAudioBytes != null && discussionAudioBytes.isNotEmpty()
        if (cleanNote.isEmpty() && !hasAudio && extraImages.isEmpty()) {
            return VoiceQueryResult(
                answer = "تكلّم أو أضف معلومة أو صورة قبل الإرسال",
                topic = "تنبيه",
                heard = previousQuestion.trim(),
                elapsedMs = 0L,
                isError = true,
            )
        }

        val cleanQuestion = previousQuestion.trim()
        val cleanPreviousAnswer = previousAnswer.trim()
        val hintForRules = listOf(cleanQuestion, cleanNote)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        val (contextHint, config) = buildContextAndConfig(
            spokenHintText = hintForRules,
            discussionNote = cleanNote,
            previousQuestion = cleanQuestion,
            previousAnswer = cleanPreviousAnswer,
        )
        val rawResult = when {
            allImages.size > 1 || hasAudio -> {
                voiceAssistantGateway.askMultiModal(
                    images = allImages,
                    audioBytes = discussionAudioBytes,
                    contextHint = contextHint,
                    config = config,
                    onPartialAnswer = onPartialAnswer,
                )
            }
            allImages.size == 1 -> {
                voiceAssistantGateway.askFromImage(
                    imageBytes = allImages.first(),
                    contextHint = contextHint,
                    config = config,
                    onPartialAnswer = onPartialAnswer,
                )
            }
            else -> {
                voiceAssistantGateway.askFromText(
                    spokenText = cleanQuestion.ifBlank { cleanNote },
                    contextHint = contextHint,
                    config = config,
                    onPartialAnswer = onPartialAnswer,
                )
            }
        }
        val preservedHeard = rawResult.heard.ifBlank { cleanQuestion }
        return finalizeQueryResult(rawResult.copy(heard = preservedHeard))
    }

    suspend fun processCorrectionAudio(
        audioBytes: ByteArray,
        topic: String,
        heardQuestion: String,
        wrongAnswer: String,
        existingRejected: List<String> = emptyList(),
    ): VoiceQueryResult {
        if (audioBytes.isEmpty()) {
            return VoiceQueryResult(
                answer = "لم يتم التقاط الجواب الصحيح، حاول مجدداً",
                topic = topic,
                heard = heardQuestion,
                elapsedMs = 0L,
                isError = true,
            )
        }

        val snapshot = preferencesRepository.currentSnapshot()
        val canonicalTopic = ArabicLetterRuleMatcher.normalizeTopicName(topic)
        val (_, config) = buildContextAndConfig()
        val rawCorrection = voiceAssistantGateway.extractSpokenAnswerOnly(
            audioBytes = audioBytes,
            topic = canonicalTopic,
            heardQuestion = heardQuestion,
            config = config,
        )

        val formatted = formatArabicAnswerUseCase(rawCorrection.answer, snapshot.removeHamza)
        val safeElapsedMs = ElapsedTimeFormatter.sanitizeElapsedMs(rawCorrection.elapsedMs)
        val isError = rawCorrection.isError || formatted.isBlank()
        if (isError) {
            return VoiceQueryResult(
                answer = formatted.ifBlank { "تعذر سماع التصحيح بوضوح" },
                topic = canonicalTopic,
                heard = heardQuestion,
                elapsedMs = safeElapsedMs,
                isError = true,
                modelUsed = rawCorrection.modelUsed,
                technicalDetails = rawCorrection.technicalDetails,
            )
        }

        saveCorrectionText(
            heardQuestion = heardQuestion,
            topic = canonicalTopic,
            correctAnswer = formatted,
            wrongAnswer = wrongAnswer,
            existingRejected = existingRejected,
        )

        return VoiceQueryResult(
            answer = formatted,
            topic = canonicalTopic,
            heard = heardQuestion,
            rejectedAnswers = (existingRejected + wrongAnswer).map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            elapsedMs = safeElapsedMs,
            isError = false,
            modelUsed = rawCorrection.modelUsed,
        )
    }

    fun saveCorrectionText(
        heardQuestion: String,
        topic: String,
        correctAnswer: String,
        wrongAnswer: String,
        existingRejected: List<String> = emptyList(),
    ) {
        val snapshot = preferencesRepository.currentSnapshot()
        val cleanAnswer = formatArabicAnswerUseCase(correctAnswer, snapshot.removeHamza)
        if (cleanAnswer.isBlank()) return
        val canonicalTopic = ArabicLetterRuleMatcher.normalizeTopicName(topic)
        val cleanWrong = wrongAnswer.trim()
        val rejected = (existingRejected + cleanWrong)
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != cleanAnswer }
            .distinct()

        val now = System.currentTimeMillis()
        preferencesRepository.addLearnedExample(
            LearnedExample(
                id = "corr_$now",
                heard = heardQuestion.trim().ifEmpty { "تصحيح صوتي" },
                topic = canonicalTopic,
                answer = cleanAnswer,
                wrongAnswer = cleanWrong.ifEmpty { rejected.firstOrNull().orEmpty() },
                rejectedAnswers = rejected,
                isCorrection = true,
                timestamp = now,
            )
        )
        sessionContextUseCase.recordTurn(
            topic = canonicalTopic,
            pattern = "",
            answer = cleanAnswer,
            heard = heardQuestion,
        )
    }

    fun saveConfirmedExample(
        heard: String,
        topic: String,
        answer: String,
        rejectedAnswers: List<String> = emptyList(),
    ) {
        val cleanAnswer = formatArabicAnswerUseCase(answer, preferencesRepository.currentSnapshot().removeHamza)
        if (cleanAnswer.isBlank()) return
        val cleanRejected = rejectedAnswers
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != cleanAnswer }
            .distinct()
        val now = System.currentTimeMillis()
        preferencesRepository.addLearnedExample(
            LearnedExample(
                id = "ok_$now",
                heard = heard.trim().ifEmpty { cleanAnswer },
                topic = ArabicLetterRuleMatcher.normalizeTopicName(topic),
                answer = cleanAnswer,
                wrongAnswer = cleanRejected.firstOrNull().orEmpty(),
                rejectedAnswers = cleanRejected,
                isCorrection = cleanRejected.isNotEmpty(),
                timestamp = now,
            )
        )
    }

    private fun buildContextAndConfig(
        spokenHintText: String = "",
        discussionNote: String = "",
        previousQuestion: String = "",
        previousAnswer: String = "",
    ): Pair<String, AiRequestConfig> {
        val snapshot = preferencesRepository.currentSnapshot()
        val riddleMatch = if (snapshot.riddlesModeEnabled && riddleRulesProvider != null) {
            val queryForRiddle = listOf(previousQuestion, spokenHintText, discussionNote)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .ifBlank {
                    if (snapshot.manualTopic != PreferencesSnapshot.MODE_AUTO) snapshot.manualTopic else ""
                }
            riddleRulesProvider.matchWithDiagnostics(queryForRiddle)
        } else {
            com.example.domain.model.RiddleMatchResult.DISABLED
        }
        val cleanNote = discussionNote.trim()
        val cleanPrevQ = previousQuestion.trim()
        val cleanPrevA = previousAnswer.trim()
        val discussionBlock = when {
            cleanPrevQ.isNotBlank() || cleanPrevA.isNotBlank() -> buildString {
                appendLine("[مناقشة وتعديل الإجابة السابقة]")
                if (cleanPrevQ.isNotBlank()) appendLine("السؤال السابق: $cleanPrevQ")
                if (cleanPrevA.isNotBlank()) appendLine("الإجابة السابقة: $cleanPrevA")
                if (cleanNote.isNotBlank()) appendLine("معلومة/تصحيح المستخدم: $cleanNote")
                append("أعد الإجابة المعدّلة فقط: أقصر جواب مباشر، فاصلة عربية (، ) بين الإجابات، وأرقام إنجليزية (0-9) فقط.")
            }
            cleanNote.isNotBlank() -> "معلومة إضافية للسؤال (استخدمها كسياق مباشر قبل الإجابة): $cleanNote"
            else -> ""
        }
        val baseContextHint = sessionContextUseCase.buildContextHint(
            manualTopic = snapshot.manualTopic,
            learnedTopics = snapshot.learnedTopics,
            learnedExamples = snapshot.learnedExamples,
            guidePackName = snapshot.activeGuidePackLabel,
            guideInstruction = snapshot.importedGuideInstruction,
        )
        // Strict order: discussion context and general session context (riddleHint travels explicitly in AiRequestConfig -> top of systemInstruction)
        val contextHint = listOf(discussionBlock, baseContextHint)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
        val vocabHint = sessionContextUseCase.buildVocabularyHint(
            learnedTopics = snapshot.learnedTopics,
            learnedExamples = snapshot.learnedExamples,
            guidePackName = snapshot.activeGuidePackLabel,
        )
        val pinnedTopicSpec = if (snapshot.manualTopic != PreferencesSnapshot.MODE_AUTO) {
            snapshot.learnedTopics.firstOrNull {
                it.name.trim().equals(snapshot.manualTopic.trim(), ignoreCase = true)
            }
        } else {
            snapshot.learnedTopics.firstOrNull { topic ->
                spokenHintText.isNotBlank() && spokenHintText.contains(topic.name.trim(), ignoreCase = true)
            }
        }
        val activeRuleText = pinnedTopicSpec?.let {
            listOf(it.description, it.patterns.joinToString(" "))
                .filter { part -> part.isNotBlank() }
                .joinToString(" ")
        }.orEmpty()
        val activeLetterRule = pinnedTopicSpec?.letterRule.orEmpty()
        val constraintKind = ArabicLetterRuleMatcher.detectConstraint(
            topic = pinnedTopicSpec?.name ?: snapshot.manualTopic,
            ruleText = activeRuleText,
            explicitRuleKey = activeLetterRule,
        )
        val lexiconHint = if (arabicLexiconRepository != null && spokenHintText.isNotBlank()) {
            arabicLexiconRepository.queryForHint(
                spokenOrTopicText = spokenHintText,
                constraintKind = constraintKind,
            )
        } else {
            LexiconQueryHint()
        }

        val whisperCreds = snapshot.whisperCredentials()
        val config = AiRequestConfig(
            provider = snapshot.selectedProvider,
            apiKey = snapshot.activeApiKey,
            modelName = snapshot.activeModelName,
            customBaseUrl = snapshot.activeBaseUrl,
            useGoogleSearch = snapshot.useGoogleSearch,
            useLocalOcr = snapshot.useLocalOcrForImages,
            thinkingMode = snapshot.thinkingMode,
            voiceInputMode = snapshot.voiceInputMode,
            whisperProvider = whisperCreds?.first,
            whisperApiKey = whisperCreds?.second.orEmpty(),
            vocabularyHint = vocabHint,
            activeTopicRuleText = activeRuleText,
            activeTopicLetterRule = activeLetterRule,
            riddlesModeEnabled = snapshot.riddlesModeEnabled,
            matchedRiddleType = riddleMatch.matchedTypeName,
            matchedRiddleFile = riddleMatch.matchedFileName.ifBlank {
                if (snapshot.riddlesModeEnabled) "riddles_reference.json" else "disabled"
            },
            riddleHint = riddleMatch.hint,
            lexiconCandidates = lexiconHint.candidates,
            lexiconDefinitions = lexiconHint.matchedDefinitions,
            lexiconCollocations = lexiconHint.matchedCollocations,
        )
        return contextHint to config
    }

    private fun finalizeQueryResult(rawResult: VoiceQueryResult): VoiceQueryResult {
        val snapshot = preferencesRepository.currentSnapshot()
        val formattedAnswer = formatArabicAnswerUseCase(rawResult.answer, snapshot.removeHamza)
        val formattedAlternatives = rawResult.alternatives
            .map { formatArabicAnswerUseCase(it, snapshot.removeHamza) }
            .filter { it.isNotBlank() && it != formattedAnswer }
            .distinct()
        val finalIsError = rawResult.isError || formattedAnswer.isBlank()
        val finalAnswer = formattedAnswer.ifBlank { "لم يتم استلام إجابة" }
        val cleanHeard = rawResult.heard.trim()
        val canonicalTopic = ArabicLetterRuleMatcher.normalizeTopicName(rawResult.topic)

        val safeElapsedMs = ElapsedTimeFormatter.sanitizeElapsedMs(rawResult.elapsedMs)

        if (!finalIsError) {
            sessionContextUseCase.recordTurn(
                topic = canonicalTopic,
                pattern = rawResult.questionPattern,
                answer = finalAnswer,
                heard = cleanHeard,
            )
            preferencesRepository.recordLearnedQuestion(
                topic = canonicalTopic,
                pattern = rawResult.questionPattern,
            )
            preferencesRepository.addHistoryItem(
                HistoryItem(
                    topic = canonicalTopic,
                    answer = finalAnswer,
                    elapsedMs = safeElapsedMs,
                    heard = cleanHeard,
                )
            )
        }

        return VoiceQueryResult(
            answer = finalAnswer,
            topic = canonicalTopic,
            questionPattern = rawResult.questionPattern,
            heard = cleanHeard,
            check = rawResult.check,
            alternatives = formattedAlternatives,
            rejectedAnswers = rawResult.rejectedAnswers,
            elapsedMs = safeElapsedMs,
            isError = finalIsError,
            technicalDetails = rawResult.technicalDetails,
            modelUsed = rawResult.modelUsed,
        )
    }
}
