package com.example.data

import android.content.Context
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedTopic
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ThinkingMode
import com.example.domain.repository.PreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class PreferencesRepositoryImpl(context: Context) : PreferencesRepository {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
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
                    .take(8)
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
        }.takeLast(8)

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
        val fileName = prefs.getString(KEY_IMPORTED_FILE_NAME, "")?.trim().orEmpty()
        return PreferencesSnapshot(
            removeHamza = removeHamza,
            apiKey = apiKey,
            modelName = modelName,
            manualTopic = manualTopic,
            useGoogleSearch = useGoogleSearch,
            thinkingMode = thinkingMode,
            history = readHistory(),
            learnedTopics = readLearnedTopics(),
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
        private const val KEY_ANSWER_HISTORY = "answer_history"
        private const val KEY_LEARNED_TOPICS = "learned_topics"
        private const val KEY_IMPORTED_FILE_NAME = "imported_file_name"
        private const val MAX_LEARNED_TOPICS = 40
    }
}
