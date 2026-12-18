package com.example.domain.usecase

import com.example.domain.model.ArabicPuzzleCatalog
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.PreferencesRepository
import com.example.domain.repository.VoiceAssistantGateway

class ProcessVoiceQuestionUseCase(
    private val preferencesRepository: PreferencesRepository,
    private val voiceAssistantGateway: VoiceAssistantGateway,
    private val sessionContextUseCase: ManageSessionContextUseCase,
    private val formatArabicAnswerUseCase: FormatArabicAnswerUseCase,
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

        val snapshot = preferencesRepository.currentSnapshot()
        val contextHint = sessionContextUseCase.buildContextHint(
            manualTopic = snapshot.manualTopic,
            learnedTopics = snapshot.learnedTopics,
            learnedExamples = snapshot.learnedExamples,
        )
        val rawResult = voiceAssistantGateway.askFromAudio(
            audioBytes = audioBytes,
            modelName = snapshot.modelName,
            contextHint = contextHint,
            customApiKey = snapshot.apiKey,
            useGoogleSearch = snapshot.useGoogleSearch,
            thinkingMode = snapshot.thinkingMode,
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

        val snapshot = preferencesRepository.currentSnapshot()
        val contextHint = sessionContextUseCase.buildContextHint(
            manualTopic = snapshot.manualTopic,
            learnedTopics = snapshot.learnedTopics,
            learnedExamples = snapshot.learnedExamples,
        )
        val rawResult = voiceAssistantGateway.askFromImage(
            imageBytes = imageBytes,
            modelName = snapshot.modelName,
            contextHint = contextHint,
            customApiKey = snapshot.apiKey,
            useGoogleSearch = snapshot.useGoogleSearch,
            thinkingMode = snapshot.thinkingMode,
        )

        return finalizeQueryResult(rawResult)
    }

    suspend fun processCorrectionAudio(
        audioBytes: ByteArray,
        topic: String,
        heardQuestion: String,
        wrongAnswer: String,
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
        val canonicalTopic = ArabicPuzzleCatalog.normalizeTopicName(topic)
        val rawCorrection = voiceAssistantGateway.extractSpokenAnswerOnly(
            audioBytes = audioBytes,
            modelName = snapshot.modelName,
            topic = canonicalTopic,
            heardQuestion = heardQuestion,
            customApiKey = snapshot.apiKey,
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

        val now = System.currentTimeMillis()
        preferencesRepository.addLearnedExample(
            LearnedExample(
                id = "corr_$now",
                heard = heardQuestion.trim().ifEmpty { "تصحيح صوتي" },
                topic = canonicalTopic,
                answer = formatted,
                wrongAnswer = wrongAnswer.trim(),
                isCorrection = true,
                timestamp = now,
            )
        )
        sessionContextUseCase.recordTurn(
            topic = canonicalTopic,
            pattern = "",
            answer = formatted,
            heard = heardQuestion,
        )

        return VoiceQueryResult(
            answer = formatted,
            topic = canonicalTopic,
            heard = heardQuestion,
            elapsedMs = rawCorrection.elapsedMs,
            isError = false,
        )
    }

    fun saveConfirmedExample(heard: String, topic: String, answer: String) {
        val cleanAnswer = formatArabicAnswerUseCase(answer, preferencesRepository.currentSnapshot().removeHamza)
        if (cleanAnswer.isBlank()) return
        val now = System.currentTimeMillis()
        preferencesRepository.addLearnedExample(
            LearnedExample(
                id = "ok_$now",
                heard = heard.trim().ifEmpty { cleanAnswer },
                topic = ArabicPuzzleCatalog.normalizeTopicName(topic),
                answer = cleanAnswer,
                wrongAnswer = "",
                isCorrection = false,
                timestamp = now,
            )
        )
    }

    private fun finalizeQueryResult(rawResult: VoiceQueryResult): VoiceQueryResult {
        val snapshot = preferencesRepository.currentSnapshot()
        val formattedAnswer = formatArabicAnswerUseCase(rawResult.answer, snapshot.removeHamza)
        val finalIsError = rawResult.isError || formattedAnswer.isBlank()
        val finalAnswer = formattedAnswer.ifBlank { "لم يتم استلام إجابة" }
        val cleanHeard = rawResult.heard.trim()
        val canonicalTopic = ArabicPuzzleCatalog.normalizeTopicName(rawResult.topic)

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
            elapsedMs = rawResult.elapsedMs,
            isError = finalIsError,
        )
    }
}
