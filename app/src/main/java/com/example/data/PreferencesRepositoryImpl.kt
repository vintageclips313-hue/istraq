package com.example.data

import android.content.Context
import android.util.Log
import com.example.data.local.GuidePackEntity
import com.example.data.local.HistoryEntity
import com.example.data.local.IstraqDao
import com.example.data.local.IstraqDatabase
import com.example.data.local.LearnedExampleEntity
import com.example.data.local.LearnedTopicEntity
import com.example.data.security.ApiKeyCipherStore
import com.example.domain.model.AiProvider
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ProviderTier
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import com.example.domain.repository.PreferencesRepository
import com.example.data.account.UserSyncSettings
import com.example.domain.security.EndpointUrlValidator
import com.example.domain.security.InputValidation
import com.example.domain.sync.SyncPreferences
import com.example.domain.usecase.LearnedMemoryJsonUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.json.JSONArray

class PreferencesRepositoryImpl(
    context: Context,
    private val dao: IstraqDao = IstraqDatabase.getInstance(context).istraqDao(),
    private val keyCipherStore: ApiKeyCipherStore = ApiKeyCipherStore(context),
) : PreferencesRepository {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val memoryJsonUseCase = LearnedMemoryJsonUseCase()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var cachedHistory: List<HistoryItem> = emptyList()

    @Volatile
    private var cachedTopics: List<LearnedTopic> = emptyList()

    @Volatile
    private var cachedExamples: List<LearnedExample> = emptyList()

    @Volatile
    private var cachedFileName: String = ""

    @Volatile
    private var cachedGuideInstruction: String = ""

    @Volatile
    var onLocalChangeListener: (() -> Unit)? = null

    private val _state = MutableStateFlow(PreferencesSnapshot())
    override val state: StateFlow<PreferencesSnapshot> = _state.asStateFlow()

    init {
        migrateLegacyKeysToCipherStore()
        seedLegacyDataIntoMemoryCache()
        _state.value = buildSnapshotFromCache()
        startRoomSyncAndMigration()
    }

    override fun currentSnapshot(): PreferencesSnapshot = _state.value

    private fun migrateLegacyKeysToCipherStore() {
        val legacyKey = prefs.getString(KEY_LEGACY_API_KEY, "")?.trim().orEmpty()
        if (legacyKey.isNotEmpty() && keyCipherStore.getApiKey(AiProvider.GEMINI).isEmpty()) {
            keyCipherStore.saveApiKey(AiProvider.GEMINI, legacyKey)
        }
        val legacyModel = prefs.getString(KEY_LEGACY_MODEL_NAME, "")?.trim().orEmpty()
        if (legacyModel.isNotEmpty() && prefs.getString(keyForProviderModel(AiProvider.GEMINI), null).isNullOrEmpty()) {
            prefs.edit().putString(keyForProviderModel(AiProvider.GEMINI), legacyModel).apply()
        }

        val editor = prefs.edit()
            .remove(KEY_LEGACY_API_KEY)
            .remove(KEY_LEGACY_MODEL_NAME)
        AiProvider.entries.forEach { provider ->
            val plainKeyPref = keyForProviderApiKey(provider)
            val legacyPlain = prefs.getString(plainKeyPref, "")?.trim().orEmpty()
            if (legacyPlain.isNotEmpty() && keyCipherStore.getApiKey(provider).isEmpty()) {
                keyCipherStore.saveApiKey(provider, legacyPlain)
            }
            editor.remove(plainKeyPref)
        }
        editor.apply()
    }

    private fun seedLegacyDataIntoMemoryCache() {
        if (prefs.getBoolean(KEY_ROOM_MIGRATED_V1, false)) return
        cachedHistory = readLegacyHistory()
        cachedTopics = readLegacyTopics()
        cachedExamples = readLegacyExamples()
        cachedFileName = prefs.getString(KEY_IMPORTED_FILE_NAME, "")?.trim().orEmpty()
        cachedGuideInstruction = prefs.getString(KEY_IMPORTED_INSTRUCTION, "")?.trim().orEmpty()
    }

    private fun startRoomSyncAndMigration() {
        ioScope.launch {
            runCatching {
                if (!prefs.getBoolean(KEY_ROOM_MIGRATED_V1, false)) {
                    val examplesToMigrate = readLegacyExamples()
                    if (examplesToMigrate.isNotEmpty()) {
                        dao.upsertExamples(examplesToMigrate.map { LearnedExampleEntity.fromDomain(it) })
                    }
                    val topicsToMigrate = readLegacyTopics()
                    val legacyFileName = prefs.getString(KEY_IMPORTED_FILE_NAME, "")?.trim().orEmpty()
                    val legacyInstruction = prefs.getString(KEY_IMPORTED_INSTRUCTION, "")?.trim().orEmpty()
                    if (topicsToMigrate.isNotEmpty()) {
                        dao.upsertTopics(topicsToMigrate.map { LearnedTopicEntity.fromDomain(it) })
                    }
                    if (legacyFileName.isNotEmpty() || legacyInstruction.isNotEmpty()) {
                        dao.upsertGuide(
                            GuidePackEntity(
                                id = GuidePackEntity.ACTIVE_GUIDE_ID,
                                fileName = legacyFileName,
                                systemInstruction = legacyInstruction,
                                updatedAt = System.currentTimeMillis(),
                            )
                        )
                    }
                    val historyToMigrate = readLegacyHistory()
                    if (historyToMigrate.isNotEmpty()) {
                        val now = System.currentTimeMillis()
                        dao.insertHistoryList(
                            historyToMigrate.mapIndexed { idx, item ->
                                HistoryEntity(
                                    topic = item.topic,
                                    answer = item.answer,
                                    elapsedMs = item.elapsedMs,
                                    heard = item.heard,
                                    timestamp = now - idx,
                                )
                            }
                        )
                    }
                    prefs.edit()
                        .putBoolean(KEY_ROOM_MIGRATED_V1, true)
                        .remove(KEY_ANSWER_HISTORY)
                        .remove(KEY_LEARNED_TOPICS)
                        .remove(KEY_LEARNED_EXAMPLES)
                        .remove(KEY_IMPORTED_FILE_NAME)
                        .remove(KEY_IMPORTED_INSTRUCTION)
                        .apply()
                }
            }.onFailure { err ->
                Log.e(TAG, "Room migration failed", err)
            }

            combine(
                dao.observeHistory(PreferencesSnapshot.MAX_HISTORY),
                dao.observeLearnedTopics(),
                dao.observeLearnedExamples(PreferencesSnapshot.MAX_LEARNED_EXAMPLES),
                dao.observeActiveGuide(),
            ) { historyEntities, topicEntities, exampleEntities, guide ->
                cachedHistory = historyEntities.map { it.toDomain() }
                cachedTopics = topicEntities.map { it.toDomain() }
                cachedExamples = exampleEntities.map { it.toDomain() }
                cachedFileName = guide?.fileName.orEmpty()
                cachedGuideInstruction = guide?.systemInstruction.orEmpty()
                buildSnapshotFromCache()
            }.collect { updatedSnapshot ->
                _state.value = updatedSnapshot
            }
        }
    }

    suspend fun findSimilarExamplesForQuery(topic: String, keyword: String, limit: Int = 8): List<LearnedExample> {
        return runCatching {
            dao.findSimilarExamples(topic = topic.trim(), keyword = keyword.trim(), limit = limit)
                .map { it.toDomain() }
        }.getOrDefault(emptyList())
    }

    override fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, completed).apply()
        _state.value = buildSnapshotFromCache()
    }

    override fun setDarkTheme(isDark: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_THEME, isDark).apply()
        _state.value = buildSnapshotFromCache()
    }

    fun getDeviceId(): String {
        val existing = prefs.getString(KEY_SYNC_DEVICE_ID, null)?.trim().orEmpty()
        if (existing.isNotEmpty()) return existing
        val generated = "dev_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        prefs.edit().putString(KEY_SYNC_DEVICE_ID, generated).apply()
        return generated
    }

    fun getSyncPreferences(): SyncPreferences = SyncPreferences(
        syncEnabled = prefs.getBoolean(KEY_SYNC_ENABLED, false),
        syncSettings = prefs.getBoolean(KEY_SYNC_SETTINGS, true),
        syncHistory = prefs.getBoolean(KEY_SYNC_HISTORY, true),
        syncExamples = prefs.getBoolean(KEY_SYNC_EXAMPLES, true),
        syncTopics = prefs.getBoolean(KEY_SYNC_TOPICS, true),
        syncGuides = prefs.getBoolean(KEY_SYNC_GUIDES, false),
    )

    fun setSyncPreferences(syncPrefs: SyncPreferences) {
        prefs.edit()
            .putBoolean(KEY_SYNC_ENABLED, syncPrefs.syncEnabled)
            .putBoolean(KEY_SYNC_SETTINGS, syncPrefs.syncSettings)
            .putBoolean(KEY_SYNC_HISTORY, syncPrefs.syncHistory)
            .putBoolean(KEY_SYNC_EXAMPLES, syncPrefs.syncExamples)
            .putBoolean(KEY_SYNC_TOPICS, syncPrefs.syncTopics)
            .putBoolean(KEY_SYNC_GUIDES, syncPrefs.syncGuides)
            .apply()
    }

    fun getLastSyncedUid(): String = prefs.getString(KEY_LAST_SYNCED_UID, "").orEmpty().trim()
    fun setLastSyncedUid(uid: String) {
        prefs.edit().putString(KEY_LAST_SYNCED_UID, uid.trim()).apply()
    }

    fun getLastSyncedAtMs(): Long = prefs.getLong(KEY_LAST_SYNCED_AT_MS, 0L)
    fun setLastSyncedAtMs(ms: Long) {
        prefs.edit().putLong(KEY_LAST_SYNCED_AT_MS, ms.coerceAtLeast(0L)).apply()
    }

    fun getSettingsSyncVersion(): Long = prefs.getLong(KEY_SETTINGS_SYNC_VERSION, 1L).coerceAtLeast(1L)
    fun getSettingsUpdatedAtMs(): Long = prefs.getLong(KEY_SETTINGS_UPDATED_AT_MS, 0L).coerceAtLeast(0L)
    fun getSettingsLastDeviceId(): String =
        prefs.getString(KEY_SETTINGS_LAST_DEVICE_ID, null)?.trim().orEmpty().ifEmpty { getDeviceId() }
    fun isSettingsSyncPending(): Boolean = prefs.getBoolean(KEY_SETTINGS_SYNC_PENDING, false)

    fun markSettingsPending() {
        val nextVer = getSettingsSyncVersion() + 1L
        prefs.edit()
            .putLong(KEY_SETTINGS_SYNC_VERSION, nextVer)
            .putLong(KEY_SETTINGS_UPDATED_AT_MS, System.currentTimeMillis())
            .putString(KEY_SETTINGS_LAST_DEVICE_ID, getDeviceId())
            .putBoolean(KEY_SETTINGS_SYNC_PENDING, true)
            .apply()
    }

    fun markSettingsSynced(expectedVersion: Long, appliedVersion: Long = expectedVersion) {
        val current = getSettingsSyncVersion()
        if (current == expectedVersion) {
            prefs.edit()
                .putLong(KEY_SETTINGS_SYNC_VERSION, maxOf(current, appliedVersion))
                .putBoolean(KEY_SETTINGS_SYNC_PENDING, false)
                .apply()
        }
    }

    fun applyRemoteSettings(settings: UserSyncSettings) {
        val safeDevice = settings.deviceId.trim().ifEmpty { "android" }.take(UserSyncSettings.MAX_DEVICE_ID_LEN)
        prefs.edit()
            .putBoolean(KEY_REMOVE_HAMZA, settings.removeHamza)
            .putBoolean(KEY_RIDDLES_MODE_ENABLED, settings.riddlesModeEnabled)
            .putBoolean(KEY_USE_GOOGLE_SEARCH, settings.useGoogleSearch)
            .putString(KEY_THINKING_MODE, UserSyncSettings.normalizeThinkingMode(settings.thinkingMode))
            .putString(KEY_VOICE_INPUT_MODE, UserSyncSettings.normalizeVoiceInputMode(settings.voiceInputMode))
            .putString(KEY_SCREEN_CAPTURE_MODE, UserSyncSettings.normalizeScreenCaptureMode(settings.screenCaptureMode))
            .putBoolean(KEY_AUTO_STOP_SILENCE, settings.autoStopOnSilence)
            .putString(KEY_MANUAL_TOPIC, settings.manualTopic.trim().ifEmpty { PreferencesSnapshot.MODE_AUTO }.take(UserSyncSettings.MAX_TOPIC_LEN))
            .putLong(KEY_SETTINGS_SYNC_VERSION, settings.version.coerceAtLeast(1L))
            .putLong(KEY_SETTINGS_UPDATED_AT_MS, settings.updatedAtClientMs.coerceAtLeast(0L))
            .putString(KEY_SETTINGS_LAST_DEVICE_ID, safeDevice)
            .putBoolean(KEY_SETTINGS_SYNC_PENDING, false)
            .apply()
        _state.value = buildSnapshotFromCache()
    }

    private fun notifySyncSettingChanged() {
        markSettingsPending()
        _state.value = buildSnapshotFromCache()
        onLocalChangeListener?.invoke()
    }

    override fun setRemoveHamza(removeHamza: Boolean) {
        prefs.edit().putBoolean(KEY_REMOVE_HAMZA, removeHamza).apply()
        notifySyncSettingChanged()
    }

    override fun setRiddlesModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_RIDDLES_MODE_ENABLED, enabled).apply()
        notifySyncSettingChanged()
    }

    override fun setMultiAnswerModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MULTI_ANSWER_MODE_ENABLED, enabled).apply()
        _state.value = buildSnapshotFromCache()
    }

    override fun setProviderTier(tier: ProviderTier) {
        prefs.edit().putString(KEY_PROVIDER_TIER, tier.prefValue).apply()
        _state.value = buildSnapshotFromCache()
    }

    override fun setManualTopic(topic: String) {
        val sanitized = topic.trim().ifEmpty { PreferencesSnapshot.MODE_AUTO }
        prefs.edit().putString(KEY_MANUAL_TOPIC, sanitized).apply()
        notifySyncSettingChanged()
    }

    override fun setUseGoogleSearch(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_USE_GOOGLE_SEARCH, enabled).apply()
        notifySyncSettingChanged()
    }

    override fun setThinkingMode(mode: ThinkingMode) {
        prefs.edit().putString(KEY_THINKING_MODE, mode.prefValue).apply()
        notifySyncSettingChanged()
    }

    override fun setAutoStopOnSilence(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_STOP_SILENCE, enabled).apply()
        notifySyncSettingChanged()
    }

    override fun setVoiceInputMode(mode: VoiceInputMode) {
        prefs.edit().putString(KEY_VOICE_INPUT_MODE, mode.prefValue).apply()
        notifySyncSettingChanged()
    }

    override fun setScreenCaptureMode(mode: ScreenCaptureMode) {
        prefs.edit().putString(KEY_SCREEN_CAPTURE_MODE, mode.prefValue).apply()
        notifySyncSettingChanged()
    }

    override fun setShowScreenshotInPill(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_SCREENSHOT_IN_PILL, enabled).apply()
        _state.value = buildSnapshotFromCache()
    }

    override fun setPillScale(scale: Float) {
        val clamped = scale.coerceIn(0.75f, 1.35f)
        prefs.edit().putFloat(KEY_PILL_SCALE, clamped).apply()
        _state.value = buildSnapshotFromCache()
    }

    override fun setPillAlpha(alpha: Float) {
        val clamped = alpha.coerceIn(0.35f, 1.0f)
        prefs.edit().putFloat(KEY_PILL_ALPHA, clamped).apply()
        _state.value = buildSnapshotFromCache()
    }

    override fun setSelectedProvider(provider: AiProvider) {
        prefs.edit().putString(KEY_SELECTED_PROVIDER, provider.prefValue).apply()
        _state.value = buildSnapshotFromCache()
    }

    override fun saveProviderConfig(
        provider: AiProvider,
        apiKey: String,
        modelName: String,
        customBaseUrl: String,
    ) {
        keyCipherStore.saveApiKey(provider, apiKey)
        val rawModel = modelName.trim()
        val sanitizedModel = InputValidation.sanitizeModelName(rawModel)
        val cleanModel = if (provider == AiProvider.GEMINI) sanitizedModel else sanitizedModel.ifEmpty { provider.defaultModel }
        val editor = prefs.edit()
            .putString(KEY_SELECTED_PROVIDER, provider.prefValue)
            .putString(keyForProviderModel(provider), cleanModel)
        if (provider == AiProvider.CUSTOM) {
            val trimmedUrl = customBaseUrl.trim()
            val safeUrl = if (trimmedUrl.isEmpty()) {
                ""
            } else {
                when (val check = EndpointUrlValidator.validateHttpsEndpoint(trimmedUrl)) {
                    is EndpointUrlValidator.Result.Valid -> check.normalizedUrl
                    is EndpointUrlValidator.Result.Invalid -> {
                        Log.w(TAG, "Rejected unsafe custom base URL: ${check.arabicReason}")
                        ""
                    }
                }
            }
            editor.putString(KEY_CUSTOM_BASE_URL, safeUrl)
        }
        editor.apply()
        _state.value = buildSnapshotFromCache()
    }

    override fun saveFetchedModels(
        provider: AiProvider,
        models: List<String>,
        fetchedAtMs: Long,
    ) {
        val clean = models.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val json = JSONArray().apply { clean.forEach { put(it) } }.toString()
        prefs.edit()
            .putString(keyForProviderFetchedModels(provider), json)
            .putLong(keyForProviderFetchedModelsAt(provider), fetchedAtMs.coerceAtLeast(0L))
            .apply()
        _state.value = buildSnapshotFromCache()
    }

    override fun addHistoryItem(item: HistoryItem) {
        if (item.answer.isBlank()) return
        val now = System.currentTimeMillis()
        cachedHistory = (listOf(item) + cachedHistory).take(PreferencesSnapshot.MAX_HISTORY)
        _state.value = buildSnapshotFromCache()
        ioScope.launch {
            runCatching {
                dao.insertHistory(
                    HistoryEntity(
                        remoteId = HistoryEntity.newRemoteId(),
                        topic = item.topic,
                        answer = item.answer,
                        elapsedMs = item.elapsedMs,
                        heard = item.heard,
                        timestamp = now,
                        updatedAt = now,
                        isDeleted = false,
                        syncVersion = 1L,
                        syncPending = true,
                    )
                )
                dao.softTrimHistory(PreferencesSnapshot.MAX_HISTORY, now)
                onLocalChangeListener?.invoke()
            }
        }
    }

    override fun clearHistory() {
        val now = System.currentTimeMillis()
        cachedHistory = emptyList()
        _state.value = buildSnapshotFromCache()
        ioScope.launch {
            runCatching {
                dao.softClearHistory(now)
                onLocalChangeListener?.invoke()
            }
        }
    }

    override fun mergeImportedTopics(
        topics: List<LearnedTopic>,
        fileName: String,
        guideInstruction: String,
    ) {
        if (topics.isEmpty() && guideInstruction.isBlank()) return
        val runtimeMap = cachedTopics
            .filterNot { it.fromFile }
            .associateBy { it.name }
            .toMutableMap()

        val incomingEntities = mutableListOf<LearnedTopicEntity>()
        topics.forEach { incoming ->
            val cleanName = incoming.name.trim()
            if (cleanName.isNotEmpty()) {
                val existing = runtimeMap[cleanName]
                val mergedPatterns = (incoming.patterns + existing?.patterns.orEmpty())
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                val topicModel = LearnedTopic(
                    name = cleanName,
                    patterns = mergedPatterns,
                    hitCount = existing?.hitCount ?: 0,
                    fromFile = true,
                    description = incoming.description,
                    answerFormat = incoming.answerFormat,
                    letterRule = incoming.letterRule,
                )
                runtimeMap[cleanName] = topicModel
                incomingEntities.add(LearnedTopicEntity.fromDomain(topicModel))
            }
        }

        val cleanFile = fileName.trim()
        val cleanInstr = guideInstruction.trim()
        cachedTopics = runtimeMap.values
            .sortedWith(compareByDescending<LearnedTopic> { it.fromFile }.thenByDescending { it.hitCount })
        cachedFileName = cleanFile
        cachedGuideInstruction = cleanInstr
        prefs.edit().putString(KEY_MANUAL_TOPIC, PreferencesSnapshot.MODE_AUTO).apply()
        _state.value = buildSnapshotFromCache()

        ioScope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                val versionedTopics = incomingEntities.map { entity ->
                    val prevVer = dao.getTopicByName(entity.name)?.syncVersion ?: 0L
                    entity.copy(
                        updatedAt = now,
                        isDeleted = false,
                        syncVersion = prevVer + 1L,
                        syncPending = true,
                    )
                }
                dao.replaceGuidePack(
                    topics = versionedTopics,
                    guide = GuidePackEntity(
                        id = GuidePackEntity.ACTIVE_GUIDE_ID,
                        fileName = cleanFile,
                        systemInstruction = cleanInstr,
                        updatedAt = now,
                        isDeleted = false,
                        syncVersion = (dao.getActiveGuideIncludingDeleted()?.syncVersion ?: 0L) + 1L,
                        syncPending = true,
                    ),
                    nowMs = now,
                )
                onLocalChangeListener?.invoke()
            }
        }
    }

    override fun recordLearnedQuestion(topic: String, pattern: String) {
        val cleanName = topic.trim()
        if (cleanName.isEmpty() || cleanName == PreferencesSnapshot.MODE_AUTO) return

        val map = cachedTopics.associateBy { it.name }.toMutableMap()
        val existing = map[cleanName]
        val updatedPatterns = buildList {
            if (existing != null) addAll(existing.patterns)
            val cleanPattern = pattern.trim()
            if (cleanPattern.isNotEmpty() && cleanPattern !in this) {
                add(cleanPattern)
            }
        }
        val updatedTopic = LearnedTopic(
            name = cleanName,
            patterns = updatedPatterns,
            hitCount = (existing?.hitCount ?: 0) + 1,
            fromFile = existing?.fromFile ?: false,
            description = existing?.description.orEmpty(),
            answerFormat = existing?.answerFormat.orEmpty(),
            letterRule = existing?.letterRule.orEmpty(),
        )
        map[cleanName] = updatedTopic
        cachedTopics = map.values
            .sortedWith(compareByDescending<LearnedTopic> { it.fromFile }.thenByDescending { it.hitCount })
            .take(MAX_LEARNED_TOPICS)
        _state.value = buildSnapshotFromCache()

        ioScope.launch {
            runCatching {
                val prevVer = dao.getTopicByName(cleanName)?.syncVersion ?: 0L
                dao.upsertTopic(
                    LearnedTopicEntity.fromDomain(
                        topic = updatedTopic,
                        updatedAt = System.currentTimeMillis(),
                        isDeleted = false,
                        syncVersion = prevVer + 1L,
                        syncPending = true,
                    )
                )
                onLocalChangeListener?.invoke()
            }
        }
    }

    override fun clearLearnedTopics() {
        val now = System.currentTimeMillis()
        cachedTopics = emptyList()
        cachedFileName = ""
        cachedGuideInstruction = ""
        prefs.edit().putString(KEY_MANUAL_TOPIC, PreferencesSnapshot.MODE_AUTO).apply()
        _state.value = buildSnapshotFromCache()
        ioScope.launch {
            runCatching {
                dao.clearGuideAndTopics(now)
                onLocalChangeListener?.invoke()
            }
        }
    }

    override fun addLearnedExample(example: LearnedExample) {
        if (example.answer.isBlank()) return
        val current = cachedExamples.toMutableList()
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
        cachedExamples = current.take(PreferencesSnapshot.MAX_LEARNED_EXAMPLES)
        _state.value = buildSnapshotFromCache()

        ioScope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                dao.softDeleteDuplicateExamples(enrichedExample.heard, enrichedExample.topic, enrichedExample.id, now)
                val prevVer = dao.getExampleById(enrichedExample.id)?.syncVersion ?: 0L
                dao.upsertExample(
                    LearnedExampleEntity.fromDomain(
                        example = enrichedExample,
                        updatedAt = now,
                        isDeleted = false,
                        syncVersion = prevVer + 1L,
                        syncPending = true,
                    )
                )
                onLocalChangeListener?.invoke()
            }
        }
    }

    override fun updateLearnedExample(example: LearnedExample) {
        if (example.answer.isBlank()) return
        val current = cachedExamples.toMutableList()
        val idx = current.indexOfFirst { it.id == example.id }
        if (idx >= 0) {
            current[idx] = example
        } else {
            current.add(0, example)
        }
        cachedExamples = current.take(PreferencesSnapshot.MAX_LEARNED_EXAMPLES)
        _state.value = buildSnapshotFromCache()

        ioScope.launch {
            runCatching {
                val prevVer = dao.getExampleById(example.id)?.syncVersion ?: 0L
                dao.upsertExample(
                    LearnedExampleEntity.fromDomain(
                        example = example,
                        updatedAt = System.currentTimeMillis(),
                        isDeleted = false,
                        syncVersion = prevVer + 1L,
                        syncPending = true,
                    )
                )
                onLocalChangeListener?.invoke()
            }
        }
    }

    override fun deleteLearnedExample(id: String) {
        val now = System.currentTimeMillis()
        cachedExamples = cachedExamples.filterNot { it.id == id }
        _state.value = buildSnapshotFromCache()
        ioScope.launch {
            runCatching {
                dao.softDeleteExampleById(id, now)
                onLocalChangeListener?.invoke()
            }
        }
    }

    override fun mergeLearnedExamples(examples: List<LearnedExample>) {
        if (examples.isEmpty()) return
        val merged = linkedMapOf<String, LearnedExample>()
        (examples + cachedExamples).forEach { item ->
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
        cachedExamples = sorted
        _state.value = buildSnapshotFromCache()

        ioScope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                sorted.forEach { ex ->
                    dao.softDeleteDuplicateExamples(ex.heard, ex.topic, ex.id, now)
                }
                dao.upsertExamples(
                    sorted.map { ex ->
                        val prevVer = dao.getExampleById(ex.id)?.syncVersion ?: 0L
                        LearnedExampleEntity.fromDomain(
                            example = ex,
                            updatedAt = now,
                            isDeleted = false,
                            syncVersion = prevVer + 1L,
                            syncPending = true,
                        )
                    }
                )
                onLocalChangeListener?.invoke()
            }
        }
    }

    override fun clearLearnedExamples() {
        val now = System.currentTimeMillis()
        cachedExamples = emptyList()
        _state.value = buildSnapshotFromCache()
        ioScope.launch {
            runCatching {
                dao.softDeleteAllExamples(now)
                onLocalChangeListener?.invoke()
            }
        }
    }

    override suspend fun clearAllLocalData(): Boolean {
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            runCatching {
                dao.clearAllUserData()
                keyCipherStore.clearAll()
                cachedHistory = emptyList()
                cachedTopics = emptyList()
                cachedExamples = emptyList()
                cachedFileName = ""
                cachedGuideInstruction = ""
                prefs.edit().clear().commit()
                _state.value = buildSnapshotFromCache()
                true
            }.getOrDefault(false)
        }
    }

    private fun buildSnapshotFromCache(): PreferencesSnapshot {
        val selectedProvider = AiProvider.fromPref(prefs.getString(KEY_SELECTED_PROVIDER, null))
        val apiKeys = keyCipherStore.getAllKeys()
        val models = AiProvider.entries.associateWith { provider ->
            val stored = prefs.getString(keyForProviderModel(provider), "")?.trim().orEmpty()
            if (provider == AiProvider.GEMINI || provider == AiProvider.OPENROUTER) {
                stored
            } else {
                stored.ifEmpty { provider.defaultModel }
            }
        }
        val fetchedModelsMap = AiProvider.entries.associateWith { provider ->
            readFetchedModels(provider)
        }
        val fetchedAtMap = AiProvider.entries.associateWith { provider ->
            prefs.getLong(keyForProviderFetchedModelsAt(provider), 0L).coerceAtLeast(0L)
        }
        return PreferencesSnapshot(
            isOnboardingCompleted = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false),
            isDarkTheme = prefs.getBoolean(KEY_DARK_THEME, false),
            removeHamza = prefs.getBoolean(KEY_REMOVE_HAMZA, false),
            riddlesModeEnabled = prefs.getBoolean(KEY_RIDDLES_MODE_ENABLED, false),
            multiAnswerModeEnabled = prefs.getBoolean(KEY_MULTI_ANSWER_MODE_ENABLED, false),
            providerTier = ProviderTier.fromPref(prefs.getString(KEY_PROVIDER_TIER, null)),
            selectedProvider = selectedProvider,
            providerApiKeys = apiKeys,
            providerModels = models,
            providerFetchedModels = fetchedModelsMap,
            providerModelsFetchedAtMs = fetchedAtMap,
            customBaseUrl = prefs.getString(KEY_CUSTOM_BASE_URL, "")?.trim().orEmpty(),
            voiceInputMode = VoiceInputMode.fromPref(prefs.getString(KEY_VOICE_INPUT_MODE, null)),
            screenCaptureMode = ScreenCaptureMode.fromPref(prefs.getString(KEY_SCREEN_CAPTURE_MODE, null)),
            showScreenshotInPill = prefs.getBoolean(KEY_SHOW_SCREENSHOT_IN_PILL, true),
            pillScale = prefs.getFloat(KEY_PILL_SCALE, 1.0f).coerceIn(0.75f, 1.35f),
            pillAlpha = prefs.getFloat(KEY_PILL_ALPHA, 0.94f).coerceIn(0.35f, 1.0f),
            manualTopic = prefs.getString(KEY_MANUAL_TOPIC, PreferencesSnapshot.MODE_AUTO)
                ?.trim().orEmpty().ifEmpty { PreferencesSnapshot.MODE_AUTO },
            useGoogleSearch = prefs.getBoolean(KEY_USE_GOOGLE_SEARCH, true),
            thinkingMode = ThinkingMode.fromPref(prefs.getString(KEY_THINKING_MODE, null)),
            autoStopOnSilence = prefs.getBoolean(KEY_AUTO_STOP_SILENCE, true),
            history = cachedHistory,
            learnedTopics = cachedTopics,
            learnedExamples = cachedExamples,
            importedFileName = cachedFileName,
            importedGuideInstruction = cachedGuideInstruction,
        )
    }

    private fun readFetchedModels(provider: AiProvider): List<String> {
        val raw = prefs.getString(keyForProviderFetchedModels(provider), null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i, "").trim()
                    if (id.isNotEmpty() && id !in this) add(id)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun readLegacyExamples(): List<LearnedExample> {
        val raw = prefs.getString(KEY_LEARNED_EXAMPLES, "[]") ?: "[]"
        return memoryJsonUseCase.importFromJson(raw)
    }

    private fun readLegacyTopics(): List<LearnedTopic> {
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

    private fun readLegacyHistory(): List<HistoryItem> {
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
    private fun keyForProviderFetchedModels(provider: AiProvider): String = "fetched_models_${provider.prefValue}"
    private fun keyForProviderFetchedModelsAt(provider: AiProvider): String = "fetched_models_at_${provider.prefValue}"

    companion object {
        private const val TAG = "PreferencesRepoImpl"
        private const val PREFS_NAME = "istraq_prefs"
        private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
        private const val KEY_DARK_THEME = "is_dark_theme"
        private const val KEY_ROOM_MIGRATED_V1 = "room_migrated_v1"
        private const val KEY_REMOVE_HAMZA = "remove_hamza"
        private const val KEY_RIDDLES_MODE_ENABLED = "riddles_mode_enabled"
        private const val KEY_MULTI_ANSWER_MODE_ENABLED = "multi_answer_mode_enabled"
        private const val KEY_PROVIDER_TIER = "provider_tier"
        private const val KEY_LEGACY_API_KEY = "api_key"
        private const val KEY_LEGACY_MODEL_NAME = "model_name"
        private const val KEY_SELECTED_PROVIDER = "selected_provider"
        private const val KEY_CUSTOM_BASE_URL = "custom_base_url"
        private const val KEY_VOICE_INPUT_MODE = "voice_input_mode"
        private const val KEY_SCREEN_CAPTURE_MODE = "screen_capture_mode"
        private const val KEY_SHOW_SCREENSHOT_IN_PILL = "show_screenshot_in_pill"
        private const val KEY_PILL_SCALE = "pill_scale"
        private const val KEY_PILL_ALPHA = "pill_alpha"
        private const val KEY_MANUAL_TOPIC = "manual_topic"
        private const val KEY_USE_GOOGLE_SEARCH = "use_google_search"
        private const val KEY_THINKING_MODE = "thinking_mode"
        private const val KEY_AUTO_STOP_SILENCE = "auto_stop_silence"
        private const val KEY_ANSWER_HISTORY = "answer_history"
        private const val KEY_LEARNED_TOPICS = "learned_topics"
        private const val KEY_LEARNED_EXAMPLES = "learned_examples"
        private const val KEY_IMPORTED_FILE_NAME = "imported_file_name"
        private const val KEY_IMPORTED_INSTRUCTION = "imported_guide_instruction"
        private const val KEY_SYNC_DEVICE_ID = "sync_device_id"
        private const val KEY_SYNC_ENABLED = "sync_enabled"
        private const val KEY_SYNC_SETTINGS = "sync_settings"
        private const val KEY_SYNC_HISTORY = "sync_history"
        private const val KEY_SYNC_EXAMPLES = "sync_examples"
        private const val KEY_SYNC_TOPICS = "sync_topics"
        private const val KEY_SYNC_GUIDES = "sync_guides"
        private const val KEY_LAST_SYNCED_UID = "last_synced_uid"
        private const val KEY_LAST_SYNCED_AT_MS = "last_synced_at_ms"
        private const val KEY_SETTINGS_SYNC_VERSION = "settings_sync_version"
        private const val KEY_SETTINGS_UPDATED_AT_MS = "settings_updated_at_ms"
        private const val KEY_SETTINGS_LAST_DEVICE_ID = "settings_last_device_id"
        private const val KEY_SETTINGS_SYNC_PENDING = "settings_sync_pending"
        private const val MAX_LEARNED_TOPICS = 60
    }
}
