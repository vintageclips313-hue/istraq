package com.example.domain.repository

import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceQueryResult
import kotlinx.coroutines.flow.StateFlow

interface PreferencesRepository {
    val state: StateFlow<PreferencesSnapshot>
    fun currentSnapshot(): PreferencesSnapshot
    fun setRemoveHamza(removeHamza: Boolean)
    fun setManualTopic(topic: String)
    fun setUseGoogleSearch(enabled: Boolean)
    fun setThinkingMode(mode: ThinkingMode)
    fun setAutoStopOnSilence(enabled: Boolean)
    fun saveApiSettings(apiKey: String, modelName: String)
    fun addHistoryItem(item: HistoryItem)
    fun clearHistory()
    fun mergeImportedTopics(topics: List<LearnedTopic>, fileName: String)
    fun recordLearnedQuestion(topic: String, pattern: String)
    fun clearLearnedTopics()
    fun addLearnedExample(example: LearnedExample)
    fun updateLearnedExample(example: LearnedExample)
    fun deleteLearnedExample(id: String)
    fun mergeLearnedExamples(examples: List<LearnedExample>)
    fun clearLearnedExamples()
}

interface VoiceAssistantGateway {
    suspend fun askFromAudio(
        audioBytes: ByteArray,
        modelName: String,
        contextHint: String,
        customApiKey: String,
        useGoogleSearch: Boolean = true,
        thinkingMode: ThinkingMode = ThinkingMode.HIGH,
    ): VoiceQueryResult

    suspend fun askFromImage(
        imageBytes: ByteArray,
        modelName: String,
        contextHint: String,
        customApiKey: String,
        useGoogleSearch: Boolean = true,
        thinkingMode: ThinkingMode = ThinkingMode.HIGH,
    ): VoiceQueryResult

    suspend fun extractSpokenAnswerOnly(
        audioBytes: ByteArray,
        modelName: String,
        topic: String,
        heardQuestion: String,
        customApiKey: String,
    ): VoiceQueryResult
}
