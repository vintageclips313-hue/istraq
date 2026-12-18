package com.example.domain.usecase

import com.example.domain.model.HistoryItem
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
        )
        val rawResult = voiceAssistantGateway.askFromAudio(
            audioBytes = audioBytes,
            modelName = snapshot.modelName,
            contextHint = contextHint,
            customApiKey = snapshot.apiKey,
            useGoogleSearch = snapshot.useGoogleSearch,
            thinkingMode = snapshot.thinkingMode,
        )

        val formattedAnswer = formatArabicAnswerUseCase(rawResult.answer, snapshot.removeHamza)
        val finalIsError = rawResult.isError || formattedAnswer.isBlank()
        val finalAnswer = formattedAnswer.ifBlank { "لم يتم استلام إجابة" }
        val cleanHeard = rawResult.heard.trim()

        if (!finalIsError) {
            sessionContextUseCase.recordTurn(
                topic = rawResult.topic,
                pattern = rawResult.questionPattern,
                answer = finalAnswer,
                heard = cleanHeard,
            )
            preferencesRepository.recordLearnedQuestion(
                topic = rawResult.topic,
                pattern = rawResult.questionPattern,
            )
            preferencesRepository.addHistoryItem(
                HistoryItem(
                    topic = rawResult.topic,
                    answer = finalAnswer,
                    elapsedMs = rawResult.elapsedMs,
                    heard = cleanHeard,
                )
            )
        }

        return VoiceQueryResult(
            answer = finalAnswer,
            topic = rawResult.topic,
            questionPattern = rawResult.questionPattern,
            heard = cleanHeard,
            elapsedMs = rawResult.elapsedMs,
            isError = finalIsError,
        )
    }
}
