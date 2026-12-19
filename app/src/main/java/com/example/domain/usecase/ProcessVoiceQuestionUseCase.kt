package com.example.domain.usecase

import com.example.domain.model.ArabicLetterRuleMatcher
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LexiconQueryHint
import com.example.domain.model.PreferencesSnapshot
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
) {
    suspend operator fun invoke(audioBytes: ByteArray): VoiceQueryResult {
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
        )
        return finalizeQueryResult(rawResult)
    }

    suspend fun processSpokenText(spokenText: String): VoiceQueryResult {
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
        )
        return finalizeQueryResult(rawResult)
    }

    suspend fun processImage(imageBytes: ByteArray): VoiceQueryResult {
        if (imageBytes.isEmpty()) {
            return VoiceQueryResult(
                answer = "تعذر التقاط صورة واضحة",
                topic = "عام",
                elapsedMs = 0L,
                isError = true,
            )
        }

        val initialSnapshot = preferencesRepository.currentSnapshot()
        var extractedOcrText = ""
        if (initialSnapshot.useLocalOcrForImages && ocrTextExtractor != null && ocrTextExtractor.isReady()) {
            extractedOcrText = ocrTextExtractor.extractArabicText(imageBytes).getOrNull()?.trim().orEmpty()
            if (extractedOcrText.length >= 4) {
                val (contextHint, config) = buildContextAndConfig(spokenHintText = extractedOcrText)
                val ocrResult = voiceAssistantGateway.askFromText(
                    spokenText = extractedOcrText,
                    contextHint = contextHint,
                    config = config,
                )
                val ensuredHeard = ocrResult.heard.ifBlank { extractedOcrText }
                if (!ocrResult.isError) {
                    return finalizeQueryResult(ocrResult.copy(heard = ensuredHeard))
                }
                if (ocrResult.answer.contains("إنترنت") || ocrResult.answer.contains("مفتاح") || ocrResult.answer.contains("مشغولة")) {
                    return finalizeQueryResult(ocrResult.copy(heard = ensuredHeard))
                }
            }
        }

        val (contextHint, config) = buildContextAndConfig()
        val rawResult = voiceAssistantGateway.askFromImage(
            imageBytes = imageBytes,
            contextHint = contextHint,
            config = config,
        )
        val preservedHeard = rawResult.heard.ifBlank { extractedOcrText }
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
        val isError = rawCorrection.isError || formatted.isBlank()
        if (isError) {
            return VoiceQueryResult(
                answer = formatted.ifBlank { "تعذر سماع التصحيح بوضوح" },
                topic = canonicalTopic,
                heard = heardQuestion,
                elapsedMs = rawCorrection.elapsedMs,
                isError = true,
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
            elapsedMs = rawCorrection.elapsedMs,
            isError = false,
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

    private fun buildContextAndConfig(spokenHintText: String = ""): Pair<String, AiRequestConfig> {
        val snapshot = preferencesRepository.currentSnapshot()
        val contextHint = sessionContextUseCase.buildContextHint(
            manualTopic = snapshot.manualTopic,
            learnedTopics = snapshot.learnedTopics,
            learnedExamples = snapshot.learnedExamples,
            guidePackName = snapshot.activeGuidePackLabel,
            guideInstruction = snapshot.importedGuideInstruction,
        )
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
                    elapsedMs = rawResult.elapsedMs,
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
            elapsedMs = rawResult.elapsedMs,
            isError = finalIsError,
            technicalDetails = rawResult.technicalDetails,
        )
    }
}
