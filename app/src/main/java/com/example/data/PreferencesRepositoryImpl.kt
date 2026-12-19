package com.example.data

import android.content.Context
import com.example.domain.model.AiProvider
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import com.example.domain.repository.PreferencesRepository
import com.example.domain.usecase.LearnedMemoryJsonUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class PreferencesRepositoryImpl(context: Context) : PreferencesRepository {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val memoryJsonUseCase = LearnedMemoryJsonUseCase()

    init {
        migrateLegacyKeysIfNeeded()
    }

    private val _state = MutableStateFlow(readSnapshot())
    override val state: StateFlow<PreferencesSnapshot> = _state.asStateFlow()

    override fun currentSnapshot(): PreferencesSnapshot = readSnapshot()

    private fun migrateLegacyKeysIfNeeded() {
        val legacyKey = prefs.getString(KEY_LEGACY_API_KEY, "")?.trim().orEmpty()
        if (legacyKey.isNotEmpty() && prefs.getString(keyForProviderApiKey(AiProvider.GEMINI), null).isNullOrEmpty()) {
            prefs.edit()
                .putString(keyForProviderApiKey(AiProvider.GEMINI), legacyKey)
                .remove(KEY_LEGACY_API_KEY)
                .apply()
        }
        val legacyModel = prefs.getString(KEY_LEGACY_MODEL_NAME, "")?.trim().orEmpty()
        if (legacyModel.isNotEmpty() && prefs.getString(keyForProviderModel(AiProvider.GEMINI), null).isNullOrEmpty()) {
            prefs.edit()
                .putString(keyForProviderModel(AiProvider.GEMINI), legacyModel)
                .remove(KEY_LEGACY_MODEL_NAME)
                .apply()
        }
    }

    override fun setRemoveHamza(removeHamza: Boolean) {
        prefs.edit().putBoolean(KEY_REMOVE_HAMZA, removeHamza).apply()
        _state.value = readSnapshot()
    }

    override fun setManualTopic(topic: String) {
        val sanitized = topic.trim().ifEmpty { PreferencesSnapshot.MODE_AUTO }
        prefs.edit().putString(KEY_MANUAL_TOPIC, sanitized).apply()
        _state.value = readSnapshot()
    }

    override fun setUseGoogleSearch(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_USE_GOOGLE_SEARCH, enabled).apply()
        _state.value = readSnapshot()
    }

    override fun setThinkingMode(mode: ThinkingMode) {
        prefs.edit().putString(KEY_THINKING_MODE, mode.prefValue).apply()
        _state.value = readSnapshot()
    }

    override fun setAutoStopOnSilence(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_STOP_SILENCE, enabled).apply()
        _state.value = readSnapshot()
    }

    override fun setVoiceInputMode(mode: VoiceInputMode) {
        prefs.edit().putString(KEY_VOICE_INPUT_MODE, mode.prefValue).apply()
        _state.value = readSnapshot()
    }

    override fun setShowScreenshotInPill(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_SCREENSHOT_IN_PILL, enabled).apply()
        _state.value = readSnapshot()
    }

    override fun setScreenCaptureMode(mode: ScreenCaptureMode) {
        prefs.edit().putString(KEY_SCREEN_CAPTURE_MODE, mode.prefValue).apply()
        _state.value = readSnapshot()
    }

    override fun setSelectedProvider(provider: AiProvider) {
        prefs.edit().putString(KEY_SELECTED_PROVIDER, provider.prefValue).apply()
        _state.value = readSnapshot()
    }

    override fun saveProviderConfig(
        provider: AiProvider,
        apiKey: String,
        modelName: String,
        customBaseUrl: String,
    ) {
        val cleanModel = modelName.trim().ifEmpty { provider.defaultModel }
        val editor = prefs.edit()
            .putString(KEY_SELECTED_PROVIDER, provider.prefValue)
            .putString(keyForProviderApiKey(provider), apiKey.trim())
            .putString(keyForProviderModel(provider), cleanModel)
        if (provider == AiProvider.CUSTOM) {
            editor.putString(KEY_CUSTOM_BASE_URL, customBaseUrl.trim())
        }
        editor.apply()
        _state.value = readSnapshot()
    }

    override fun addHistoryItem(item: HistoryItem) {
        if (item.answer.isBlank()) return
        val current = readHistory().toMutableList()
        current.add(0, item)
        val trimmed = current.take(PreferencesSnapshot.MAX_HISTORY)
        val arr = JSONArray()
        trimmed.forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("topic", entry.topic)
                    put("answer", entry.answer)
                    put("elapsedMs", entry.elapsedMs)
                    put("heard", entry.heard)
                }
            )
        }
        prefs.edit().putString(KEY_ANSWER_HISTORY, arr.toString()).apply()
        _state.value = readSnapshot()
    }

    override fun clearHistory() {
        prefs.edit().putString(KEY_ANSWER_HISTORY, "[]").apply()
        _state.value = readSnapshot()
    }

    override fun mergeImportedTopics(
        topics: List<LearnedTopic>,
        fileName: String,
        guideInstruction: String,
    ) {
        if (topics.isEmpty() && guideInstruction.isBlank()) return
        // Replace old file-based guide topics cleanly so switching JSON packs never mixes old rules
        val runtimeMap = readLearnedTopics()
            .filterNot { it.fromFile }
            .associateBy { it.name }
            .toMutableMap()

        topics.forEach { incoming ->
            val cleanName = incoming.name.trim()
            if (cleanName.isNotEmpty()) {
                val existing = runtimeMap[cleanName]
                val mergedPatterns = (incoming.patterns + existing?.patterns.orEmpty())
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                runtimeMap[cleanName] = LearnedTopic(
                    name = cleanName,
                    patterns = mergedPatterns,
                    hitCount = existing?.hitCount ?: 0,
                    fromFile = true,
                    description = incoming.description,
                    answerFormat = incoming.answerFormat,
                    letterRule = incoming.letterRule,
                )
            }
        }
        writeLearnedTopics(
            topics = runtimeMap.values.toList(),
            fileName = fileName.trim(),
            guideInstruction = guideInstruction.trim(),
        )
        prefs.edit().putString(KEY_MANUAL_TOPIC, PreferencesSnapshot.MODE_AUTO).apply()
        _state.value = readSnapshot()
    }

    override fun recordLearnedQuestion(topic: String, pattern: String) {
        val cleanName = topic.trim()
        if (cleanName.isEmpty() || cleanName == PreferencesSnapshot.MODE_AUTO) return

        val map = readLearnedTopics().associateBy { it.name }.toMutableMap()
        val existing = map[cleanName]
        val updatedPatterns = buildList {
            if (existing != null) addAll(existing.patterns)
            val cleanPattern = pattern.trim()
            if (cleanPattern.isNotEmpty() && cleanPattern !in this) {
                add(cleanPattern)
            }
        }

        map[cleanName] = LearnedTopic(
            name = cleanName,
            patterns = updatedPatterns,
            hitCount = (existing?.hitCount ?: 0) + 1,
            fromFile = existing?.fromFile ?: false,
            description = existing?.description.orEmpty(),
            answerFormat = existing?.answerFormat.orEmpty(),
            letterRule = existing?.letterRule.orEmpty(),
        )
        val sorted = map.values
            .sortedWith(compareByDescending<LearnedTopic> { it.fromFile }.thenByDescending { it.hitCount })
            .take(MAX_LEARNED_TOPICS)
        writeLearnedTopics(
            topics = sorted,
            fileName = prefs.getString(KEY_IMPORTED_FILE_NAME, "").orEmpty(),
            guideInstruction = prefs.getString(KEY_IMPORTED_INSTRUCTION, "").orEmpty(),
        )
        _state.value = readSnapshot()
    }

    override fun clearLearnedTopics() {
        prefs.edit()
            .putString(KEY_LEARNED_TOPICS, "[]")
            .putString(KEY_IMPORTED_FILE_NAME, "")
            .putString(KEY_IMPORTED_INSTRUCTION, "")
            .putString(KEY_MANUAL_TOPIC, PreferencesSnapshot.MODE_AUTO)
            .apply()
        _state.value = readSnapshot()
    }

    override fun addLearnedExample(example: LearnedExample) {
        if (example.answer.isBlank()) return
        val current = readLearnedExamples().toMutableList()
        val previous = current.firstOrNull {
            it.id == example.id ||
                (it.heard.equals(example.heard, ignoreCase = true) && it.topic == example.topic)
        }
        val mergedRejected = (previous?.allRejected.orEmpty() + example.allRejected)
            .filter { it.isNotBlank() && it != example.answer.trim() }
            .distinct()
        val enrichedExample = example.copy(
            rejectedAnswers = mergedRejected,
            wrongAnswer = example.wrongAnswer.ifBlank { mergedRejected.firstOrNull().orEmpty() },
            isCorrection = example.isCorrection || mergedRejected.isNotEmpty(),
        )
        current.removeAll {
            it.id == example.id ||
                (it.heard.equals(example.heard, ignoreCase = true) && it.topic == example.topic)
        }
        current.add(0, enrichedExample)
        writeLearnedExamples(current.take(PreferencesSnapshot.MAX_LEARNED_EXAMPLES))
        _state.value = readSnapshot()
    }

    override fun updateLearnedExample(example: LearnedExample) {
        if (example.answer.isBlank()) return
        val current = readLearnedExamples().toMutableList()
        val idx = current.indexOfFirst { it.id == example.id }
        if (idx >= 0) {
            current[idx] = example
        } else {
            current.add(0, example)
        }
        writeLearnedExamples(current.take(PreferencesSnapshot.MAX_LEARNED_EXAMPLES))
        _state.value = readSnapshot()
    }

    override fun deleteLearnedExample(id: String) {
        val updated = readLearnedExamples().filterNot { it.id == id }
        writeLearnedExamples(updated)
        _state.value = readSnapshot()
    }

    override fun mergeLearnedExamples(examples: List<LearnedExample>) {
        if (examples.isEmpty()) return
        val merged = linkedMapOf<String, LearnedExample>()
        (examples + readLearnedExamples()).forEach { item ->
            val dedupeKey = "${item.topic.trim()}::${item.heard.trim()}"
            val existing = merged[dedupeKey]
            if (existing == null) {
                merged[dedupeKey] = item
            } else {
                val combinedRejected = (existing.allRejected + item.allRejected)
                    .filter { it != existing.answer }
                    .distinct()
                merged[dedupeKey] = existing.copy(
                    rejectedAnswers = combinedRejected,
                    isCorrection = existing.isCorrection || item.isCorrection || combinedRejected.isNotEmpty(),
                )
            }
        }
        val sorted = merged.values
            .sortedByDescending { it.timestamp }
            .take(PreferencesSnapshot.MAX_LEARNED_EXAMPLES)
        writeLearnedExamples(sorted)
        _state.value = readSnapshot()
    }

    override fun clearLearnedExamples() {
        prefs.edit().putString(KEY_LEARNED_EXAMPLES, "[]").apply()
        _state.value = readSnapshot()
    }

    private fun writeLearnedExamples(examples: List<LearnedExample>) {
        val serialized = memoryJsonUseCase.exportToJson(examples)
        prefs.edit().putString(KEY_LEARNED_EXAMPLES, serialized).apply()
    }

    private fun readLearnedExamples(): List<LearnedExample> {
        val raw = prefs.getString(KEY_LEARNED_EXAMPLES, "[]") ?: "[]"
        return memoryJsonUseCase.importFromJson(raw)
    }

    private fun writeLearnedTopics(
        topics: List<LearnedTopic>,
        fileName: String,
        guideInstruction: String,
    ) {
        val arr = JSONArray()
        topics.forEach { topic ->
            val patternsArr = JSONArray()
            topic.patterns.forEach { patternsArr.put(it) }
            arr.put(
                JSONObject().apply {
                    put("name", topic.name)
                    put("patterns", patternsArr)
                    put("hitCount", topic.hitCount)
                    put("fromFile", topic.fromFile)
                    put("description", topic.description)
                    put("answerFormat", topic.answerFormat)
                    put("letterRule", topic.letterRule)
                }
            )
        }
        prefs.edit()
            .putString(KEY_LEARNED_TOPICS, arr.toString())
            .putString(KEY_IMPORTED_FILE_NAME, fileName)
            .putString(KEY_IMPORTED_INSTRUCTION, guideInstruction)
            .apply()
    }

    private fun readSnapshot(): PreferencesSnapshot {
        val selectedProvider = AiProvider.fromPref(prefs.getString(KEY_SELECTED_PROVIDER, null))
        val apiKeys = AiProvider.entries.associateWith { provider ->
            prefs.getString(keyForProviderApiKey(provider), "")?.trim().orEmpty()
        }
        val models = AiProvider.entries.associateWith { provider ->
            prefs.getString(keyForProviderModel(provider), "")?.trim().orEmpty()
                .ifEmpty { provider.defaultModel }
        }
        return PreferencesSnapshot(
            removeHamza = prefs.getBoolean(KEY_REMOVE_HAMZA, false),
            selectedProvider = selectedProvider,
            providerApiKeys = apiKeys,
            providerModels = models,
            customBaseUrl = prefs.getString(KEY_CUSTOM_BASE_URL, "")?.trim().orEmpty(),
            voiceInputMode = VoiceInputMode.fromPref(prefs.getString(KEY_VOICE_INPUT_MODE, null)),
            showScreenshotInPill = prefs.getBoolean(KEY_SHOW_SCREENSHOT_IN_PILL, true),
            screenCaptureMode = ScreenCaptureMode.fromPref(prefs.getString(KEY_SCREEN_CAPTURE_MODE, null)),
            manualTopic = prefs.getString(KEY_MANUAL_TOPIC, PreferencesSnapshot.MODE_AUTO)
                ?.trim().orEmpty().ifEmpty { PreferencesSnapshot.MODE_AUTO },
            useGoogleSearch = prefs.getBoolean(KEY_USE_GOOGLE_SEARCH, true),
            thinkingMode = ThinkingMode.fromPref(prefs.getString(KEY_THINKING_MODE, null)),
            autoStopOnSilence = prefs.getBoolean(KEY_AUTO_STOP_SILENCE, true),
            history = readHistory(),
            learnedTopics = readLearnedTopics(),
            learnedExamples = readLearnedExamples(),
            importedFileName = prefs.getString(KEY_IMPORTED_FILE_NAME, "")?.trim().orEmpty(),
            importedGuideInstruction = prefs.getString(KEY_IMPORTED_INSTRUCTION, "")?.trim().orEmpty(),
        )
    }

    private fun readLearnedTopics(): List<LearnedTopic> {
        val raw = prefs.getString(KEY_LEARNED_TOPICS, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "").trim()
                    if (name.isNotEmpty()) {
                        val pArr = obj.optJSONArray("patterns")
                        val patterns = buildList {
                            if (pArr != null) {
                                for (j in 0 until pArr.length()) {
                                    val p = pArr.optString(j, "").trim()
                                    if (p.isNotEmpty()) add(p)
                                }
                            }
                        }
                        add(
                            LearnedTopic(
                                name = name,
                                patterns = patterns,
                                hitCount = obj.optInt("hitCount", 0),
                                fromFile = obj.optBoolean("fromFile", false),
                                description = obj.optString("description", "").trim(),
                                answerFormat = obj.optString("answerFormat", "").trim(),
                                letterRule = obj.optString("letterRule", "").trim(),
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun readHistory(): List<HistoryItem> {
        val raw = prefs.getString(KEY_ANSWER_HISTORY, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val answer = obj.optString("answer", "")
                    if (answer.isNotBlank()) {
                        add(
                            HistoryItem(
                                topic = obj.optString("topic", "عام"),
                                answer = answer,
                                elapsedMs = obj.optLong("elapsedMs", 0L),
                                heard = obj.optString("heard", "").trim(),
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun keyForProviderApiKey(provider: AiProvider): String = "api_key_${provider.prefValue}"
    private fun keyForProviderModel(provider: AiProvider): String = "model_name_${provider.prefValue}"

    companion object {
        private const val PREFS_NAME = "istraq_prefs"
        private const val KEY_REMOVE_HAMZA = "remove_hamza"
        private const val KEY_LEGACY_API_KEY = "api_key"
        private const val KEY_LEGACY_MODEL_NAME = "model_name"
        private const val KEY_SELECTED_PROVIDER = "selected_provider"
        private const val KEY_CUSTOM_BASE_URL = "custom_base_url"
        private const val KEY_VOICE_INPUT_MODE = "voice_input_mode"
        private const val KEY_SHOW_SCREENSHOT_IN_PILL = "show_screenshot_in_pill"
        private const val KEY_SCREEN_CAPTURE_MODE = "screen_capture_mode"
        private const val KEY_MANUAL_TOPIC = "manual_topic"
        private const val KEY_USE_GOOGLE_SEARCH = "use_google_search"
        private const val KEY_THINKING_MODE = "thinking_mode"
        private const val KEY_AUTO_STOP_SILENCE = "auto_stop_silence"
        private const val KEY_ANSWER_HISTORY = "answer_history"
        private const val KEY_LEARNED_TOPICS = "learned_topics"
        private const val KEY_LEARNED_EXAMPLES = "learned_examples"
        private const val KEY_IMPORTED_FILE_NAME = "imported_file_name"
        private const val KEY_IMPORTED_INSTRUCTION = "imported_guide_instruction"
        private const val MAX_LEARNED_TOPICS = 60
    }
}
