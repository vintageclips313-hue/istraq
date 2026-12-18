package com.example.data

import android.content.Context
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ThinkingMode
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
    private val _state = MutableStateFlow(readSnapshot())
    override val state: StateFlow<PreferencesSnapshot> = _state.asStateFlow()

    override fun currentSnapshot(): PreferencesSnapshot = readSnapshot()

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

    override fun saveApiSettings(apiKey: String, modelName: String) {
        val cleanModel = modelName.trim().ifEmpty { PreferencesSnapshot.DEFAULT_MODEL }
        prefs.edit()
            .putString(KEY_API_KEY, apiKey.trim())
            .putString(KEY_MODEL_NAME, cleanModel)
            .apply()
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

    override fun mergeImportedTopics(topics: List<LearnedTopic>, fileName: String) {
        if (topics.isEmpty()) return
        val map = readLearnedTopics().associateBy { it.name }.toMutableMap()
        topics.forEach { incoming ->
            val cleanName = incoming.name.trim()
            if (cleanName.isNotEmpty()) {
                val existing = map[cleanName]
                val mergedPatterns = ((existing?.patterns.orEmpty()) + incoming.patterns)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                map[cleanName] = LearnedTopic(
                    name = cleanName,
                    patterns = mergedPatterns,
                    hitCount = existing?.hitCount ?: 0,
                    fromFile = true,
                )
            }
        }
        writeLearnedTopics(map.values.toList(), fileName.trim())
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
        )
        val sorted = map.values
            .sortedWith(compareByDescending<LearnedTopic> { it.fromFile }.thenByDescending { it.hitCount })
            .take(MAX_LEARNED_TOPICS)
        writeLearnedTopics(sorted, prefs.getString(KEY_IMPORTED_FILE_NAME, "").orEmpty())
        _state.value = readSnapshot()
    }

    override fun clearLearnedTopics() {
        prefs.edit()
            .putString(KEY_LEARNED_TOPICS, "[]")
            .putString(KEY_IMPORTED_FILE_NAME, "")
            .putString(KEY_MANUAL_TOPIC, PreferencesSnapshot.MODE_AUTO)
            .apply()
        _state.value = readSnapshot()
    }

    override fun addLearnedExample(example: LearnedExample) {
        if (example.answer.isBlank()) return
        val current = readLearnedExamples().toMutableList()
        current.removeAll {
            it.id == example.id ||
                (it.heard.equals(example.heard, ignoreCase = true) && it.topic == example.topic)
        }
        current.add(0, example)
        writeLearnedExamples(current.take(MAX_LEARNED_EXAMPLES))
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
        writeLearnedExamples(current.take(MAX_LEARNED_EXAMPLES))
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
            if (!merged.containsKey(dedupeKey)) {
                merged[dedupeKey] = item
            }
        }
        val sorted = merged.values
            .sortedByDescending { it.timestamp }
            .take(MAX_LEARNED_EXAMPLES)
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

    private fun writeLearnedTopics(topics: List<LearnedTopic>, fileName: String) {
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
                }
            )
        }
        prefs.edit()
            .putString(KEY_LEARNED_TOPICS, arr.toString())
            .putString(KEY_IMPORTED_FILE_NAME, fileName)
            .apply()
    }

    private fun readSnapshot(): PreferencesSnapshot {
        val removeHamza = prefs.getBoolean(KEY_REMOVE_HAMZA, false)
        val apiKey = prefs.getString(KEY_API_KEY, "")?.trim().orEmpty()
        val modelName = prefs.getString(KEY_MODEL_NAME, PreferencesSnapshot.DEFAULT_MODEL)
            ?.trim().orEmpty().ifEmpty { PreferencesSnapshot.DEFAULT_MODEL }
        val manualTopic = prefs.getString(KEY_MANUAL_TOPIC, PreferencesSnapshot.MODE_AUTO)
            ?.trim().orEmpty().ifEmpty { PreferencesSnapshot.MODE_AUTO }
        val useGoogleSearch = prefs.getBoolean(KEY_USE_GOOGLE_SEARCH, true)
        val thinkingMode = ThinkingMode.fromPref(prefs.getString(KEY_THINKING_MODE, null))
        val autoStopOnSilence = prefs.getBoolean(KEY_AUTO_STOP_SILENCE, true)
        val fileName = prefs.getString(KEY_IMPORTED_FILE_NAME, "")?.trim().orEmpty()
        return PreferencesSnapshot(
            removeHamza = removeHamza,
            apiKey = apiKey,
            modelName = modelName,
            manualTopic = manualTopic,
            useGoogleSearch = useGoogleSearch,
            thinkingMode = thinkingMode,
            autoStopOnSilence = autoStopOnSilence,
            history = readHistory(),
            learnedTopics = readLearnedTopics(),
            learnedExamples = readLearnedExamples(),
            importedFileName = fileName,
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

    companion object {
        private const val PREFS_NAME = "istraq_prefs"
        private const val KEY_REMOVE_HAMZA = "remove_hamza"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_MODEL_NAME = "model_name"
        private const val KEY_MANUAL_TOPIC = "manual_topic"
        private const val KEY_USE_GOOGLE_SEARCH = "use_google_search"
        private const val KEY_THINKING_MODE = "thinking_mode"
        private const val KEY_AUTO_STOP_SILENCE = "auto_stop_silence"
        private const val KEY_ANSWER_HISTORY = "answer_history"
        private const val KEY_LEARNED_TOPICS = "learned_topics"
        private const val KEY_LEARNED_EXAMPLES = "learned_examples"
        private const val KEY_IMPORTED_FILE_NAME = "imported_file_name"
        private const val MAX_LEARNED_TOPICS = 40
        private const val MAX_LEARNED_EXAMPLES = 200
    }
}
