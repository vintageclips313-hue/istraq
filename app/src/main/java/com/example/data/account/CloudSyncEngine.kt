package com.example.data.account

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.PreferencesRepositoryImpl
import com.example.data.local.GuidePackEntity
import com.example.data.local.HistoryEntity
import com.example.data.local.IstraqDao
import com.example.data.local.LearnedExampleEntity
import com.example.data.local.LearnedTopicEntity
import com.example.domain.security.SecurityRedactor
import com.example.domain.sync.SyncMergeEngine
import com.example.domain.sync.SyncMeta
import com.example.domain.sync.SyncPhase
import com.example.domain.sync.SyncPreferences
import com.example.domain.sync.SyncUiState
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import org.json.JSONArray

/**
 * Full owner-isolated cloud sync engine backed by the explicitly provisioned Firestore database.
 * - Uses transactions on writes to prevent older devices from overwriting newer data.
 * - Uses soft-delete tombstones across history, examples, topics, and guides.
 * - Strictly excludes API keys, tokens, emails, OCR traineddata, Vosk models, and lexicons.
 * - Never auto-uploads one account's local data into a different account on sign-in switch.
 * - Supports offline queueing via Room syncPending flags and bounded retry.
 */
class CloudSyncEngine(
    context: Context,
    private val dao: IstraqDao,
    private val prefsRepo: PreferencesRepositoryImpl,
    private val settingsRepo: UserSyncSettingsRepository,
    private val firestoreProvider: () -> FirebaseFirestore = {
        val dbId = context.applicationContext.getString(R.string.firestore_database_id)
        FirebaseFirestore.getInstance(dbId)
    },
    private val uidProvider: () -> String? = {
        runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
    },
) {
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private val listeners = mutableListOf<ListenerRegistration>()
    private var activeListenerUid: String? = null
    private var debouncedSyncJob: Job? = null

    @Volatile
    private var isDeletionPending: Boolean = false

    private val _syncPreferences = MutableStateFlow(prefsRepo.getSyncPreferences())
    val syncPreferences: StateFlow<SyncPreferences> = _syncPreferences.asStateFlow()

    private val _syncUiState = MutableStateFlow(
        SyncUiState(
            phase = if (prefsRepo.getSyncPreferences().syncEnabled) SyncPhase.IDLE else SyncPhase.DISABLED,
            lastSyncedAtEpochMs = prefsRepo.getLastSyncedAtMs(),
        )
    )
    val syncUiState: StateFlow<SyncUiState> = _syncUiState.asStateFlow()

    init {
        prefsRepo.onLocalChangeListener = {
            if (!isDeletionPending && _syncPreferences.value.syncEnabled && !uidProvider().isNullOrBlank()) {
                scheduleSync()
            }
        }
    }

    fun markDeletionPending(pending: Boolean) {
        isDeletionPending = pending
        if (pending) {
            debouncedSyncJob?.cancel()
            stopRealtimeListeners()
        }
    }

    fun updateSyncPreferences(updated: SyncPreferences) {
        prefsRepo.setSyncPreferences(updated)
        _syncPreferences.value = updated
        if (!updated.syncEnabled) {
            debouncedSyncJob?.cancel()
            stopRealtimeListeners()
            _syncUiState.value = _syncUiState.value.copy(
                phase = SyncPhase.DISABLED,
                message = "المزامنة السحابية متوقفة. البيانات محفوظة محلياً فقط.",
            )
            return
        }
        val uid = uidProvider()
        if (uid.isNullOrBlank()) {
            _syncUiState.value = _syncUiState.value.copy(
                phase = SyncPhase.IDLE,
                message = "سجّل الدخول بحساب Google لتفعيل المزامنة.",
            )
            return
        }
        if (isDeletionPending) {
            _syncUiState.value = _syncUiState.value.copy(
                phase = SyncPhase.IDLE,
                message = "المزامنة متوقفة مؤقتاً لحين إكمال حذف الحساب.",
            )
            return
        }
        val lastUid = prefsRepo.getLastSyncedUid()
        if (!SyncMergeEngine.canAutoPushForAccount(lastUid, uid)) {
            stopRealtimeListeners()
            _syncUiState.value = _syncUiState.value.copy(
                phase = SyncPhase.IDLE,
                accountMismatchWarning = true,
                message = "تم اكتشاف حساب مختلف عن آخر مزامنة. اختر «استعادة من السحابة» قبل رفع البيانات.",
            )
            return
        }
        syncScope.launch {
            // Queue existing active local rows only after passing the account-switch barrier.
            if (updated.syncHistory) dao.markAllActiveHistoryPending()
            if (updated.syncExamples) dao.markAllActiveExamplesPending()
            if (updated.syncTopics) dao.markAllActiveTopicsPending()
            if (updated.syncGuides) dao.markActiveGuidePending()
            if (updated.syncSettings) prefsRepo.markSettingsPending()
            startRealtimeListenersIfEligible()
            syncNow(allowOnAccountMismatch = false)
        }
    }

    fun onSignedIn(userId: String) {
        isDeletionPending = false
        val lastUid = prefsRepo.getLastSyncedUid()
        if (!SyncMergeEngine.canAutoPushForAccount(lastUid, userId)) {
            // Safety barrier: never silently push Account A's local data into Account B.
            debouncedSyncJob?.cancel()
            stopRealtimeListeners()
            _syncUiState.value = _syncUiState.value.copy(
                phase = SyncPhase.IDLE,
                accountMismatchWarning = true,
                message = "تم اكتشاف حساب مختلف عن آخر مزامنة. اختر «استعادة من السحابة» لمزامنة هذا الحساب بأمان.",
            )
            return
        }
        _syncUiState.value = _syncUiState.value.copy(accountMismatchWarning = false)
        if (_syncPreferences.value.syncEnabled) {
            startRealtimeListenersIfEligible()
            scheduleSync()
        }
    }

    fun onSignedOut() {
        isDeletionPending = false
        debouncedSyncJob?.cancel()
        stopRealtimeListeners()
        _syncUiState.value = SyncUiState(
            phase = if (_syncPreferences.value.syncEnabled) SyncPhase.IDLE else SyncPhase.DISABLED,
            lastSyncedAtEpochMs = prefsRepo.getLastSyncedAtMs(),
            pendingCount = 0,
            message = "",
            accountMismatchWarning = false,
        )
    }

    fun scheduleSync(debounceMs: Long = 1200L) {
        if (isDeletionPending) return
        debouncedSyncJob?.cancel()
        debouncedSyncJob = syncScope.launch {
            delay(debounceMs)
            if (!isDeletionPending) {
                syncNow(allowOnAccountMismatch = false)
            }
        }
    }

    suspend fun restoreFromCloud(): Result<String> = syncMutex.withLock {
        val uid = uidProvider()?.takeIf { it.isNotBlank() }
            ?: return Result.failure(SecurityException("يلزم تسجيل الدخول لاستعادة البيانات."))
        val prefs = _syncPreferences.value
        _syncUiState.value = _syncUiState.value.copy(
            phase = SyncPhase.SYNCING,
            message = "جارٍ الاستعادة من السحابة...",
        )
        return try {
            val restoredCount = pullAndMergeInternal(uid, prefs, forceReplaceMismatch = true)
            prefsRepo.setLastSyncedUid(uid)
            val now = System.currentTimeMillis()
            prefsRepo.setLastSyncedAtMs(now)
            val pending = runCatching { dao.countPendingSyncOperations() }.getOrDefault(0)
            _syncUiState.value = SyncUiState(
                phase = SyncPhase.SYNCED,
                lastSyncedAtEpochMs = now,
                pendingCount = pending,
                message = "تمت الاستعادة ($restoredCount عنصر). مفاتيح API تبقى محلية فقط.",
                accountMismatchWarning = false,
            )
            if (_syncPreferences.value.syncEnabled) {
                startRealtimeListenersIfEligible()
            }
            Result.success("تمت الاستعادة ($restoredCount عنصر).")
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            handleSyncError(t)
            Result.failure(t)
        }
    }

    suspend fun syncNow(allowOnAccountMismatch: Boolean = false): Result<Unit> = syncMutex.withLock {
        val uid = uidProvider()?.takeIf { it.isNotBlank() }
            ?: return Result.failure(SecurityException("غير مسجّل الدخول."))
        if (isDeletionPending) {
            return Result.success(Unit)
        }
        val prefs = _syncPreferences.value
        if (!prefs.syncEnabled) {
            _syncUiState.value = _syncUiState.value.copy(phase = SyncPhase.DISABLED)
            return Result.success(Unit)
        }
        val lastUid = prefsRepo.getLastSyncedUid()
        if (!allowOnAccountMismatch && !SyncMergeEngine.canAutoPushForAccount(lastUid, uid)) {
            _syncUiState.value = _syncUiState.value.copy(
                phase = SyncPhase.IDLE,
                accountMismatchWarning = true,
                message = "تم إيقاف الرفع لاختلاف الحساب. اضغط «استعادة» أولاً أو سجّل الدخول بالحساب السابق.",
            )
            return Result.success(Unit)
        }

        _syncUiState.value = _syncUiState.value.copy(
            phase = SyncPhase.SYNCING,
            message = "جارٍ المزامنة...",
        )

        return try {
            withTransientRetry {
                pullAndMergeInternal(uid, prefs, forceReplaceMismatch = false)
                pushPendingInternal(uid, prefs)
            }
            if (uidProvider() == uid && !isDeletionPending) {
                prefsRepo.setLastSyncedUid(uid)
                val now = System.currentTimeMillis()
                prefsRepo.setLastSyncedAtMs(now)
                val pending = runCatching { dao.countPendingSyncOperations() }.getOrDefault(0)
                _syncUiState.value = SyncUiState(
                    phase = SyncPhase.SYNCED,
                    lastSyncedAtEpochMs = now,
                    pendingCount = pending,
                    message = if (pending == 0) "متزامن." else "متزامن مع $pending عنصر بانتظار الرفع.",
                    accountMismatchWarning = false,
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            handleSyncError(t)
            Result.failure(t)
        }
    }

    /**
     * Permanently deletes ALL cloud documents belonging to [userId] across every user subcollection.
     * Acquires [syncMutex] so no in-flight sync can write orphaned documents after deletion completes.
     * Fails loudly if any collection deletion fails so callers never report false deletion success.
     */
    suspend fun deleteAllUserCloudData(userId: String): Result<Unit> {
        if (userId.isBlank()) {
            return Result.failure(SecurityException("معرّف المستخدم غير صالح."))
        }
        debouncedSyncJob?.cancel()
        stopRealtimeListeners()
        isDeletionPending = true
        return syncMutex.withLock {
            try {
                val db = firestoreProvider()
                val userDoc = db.collection("users").document(userId)
                for (collectionName in USER_COLLECTIONS) {
                    deleteCollectionInBatches(db, userDoc.collection(collectionName))
                }
                Result.success(Unit)
            } catch (e: CancellationException) {
                isDeletionPending = false
                throw e
            } catch (t: Throwable) {
                // Allow retry or continued sync if cloud wipe itself failed (e.g., offline).
                isDeletionPending = false
                Result.failure(
                    FirestoreErrorHandler.handle(
                        error = t,
                        operationType = FirestoreOperationType.DELETE,
                        path = "users/$userId/*",
                    )
                )
            }
        }
    }

    fun startRealtimeListenersIfEligible() {
        val listenerUid = uidProvider()?.takeIf { it.isNotBlank() } ?: return
        val prefs = _syncPreferences.value
        if (isDeletionPending || !prefs.syncEnabled) return
        if (!SyncMergeEngine.canAutoPushForAccount(prefsRepo.getLastSyncedUid(), listenerUid)) return
        if (activeListenerUid == listenerUid && listeners.isNotEmpty()) return
        stopRealtimeListeners()
        activeListenerUid = listenerUid

        val db = firestoreProvider()
        val userDoc = db.collection("users").document(listenerUid)

        fun launchSafe(block: suspend () -> Unit) {
            syncScope.launch {
                if (isDeletionPending || activeListenerUid != listenerUid || uidProvider() != listenerUid) {
                    return@launch
                }
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w(TAG, SecurityRedactor.redact("Listener apply failed (${t.javaClass.simpleName})"))
                }
            }
        }

        if (prefs.syncSettings) {
            listeners += userDoc.collection("settings")
                .document(UserSyncSettings.DEFAULT_SETTING_ID)
                .addSnapshotListener { doc, err ->
                    if (err != null || doc == null || !doc.exists()) return@addSnapshotListener
                    if (doc.metadata.hasPendingWrites()) return@addSnapshotListener
                    launchSafe { applyRemoteSettingsDoc(doc.data) }
                }
        }
        if (prefs.syncHistory) {
            listeners += userDoc.collection("history")
                .addSnapshotListener { snap, err ->
                    if (err != null || snap == null || snap.metadata.hasPendingWrites()) return@addSnapshotListener
                    val changes = snap.documentChanges.map { it.document.id to it.document.data }
                    launchSafe {
                        changes.forEach { (id, data) -> applyRemoteHistoryDoc(id, data) }
                    }
                }
        }
        if (prefs.syncExamples) {
            listeners += userDoc.collection("examples")
                .addSnapshotListener { snap, err ->
                    if (err != null || snap == null || snap.metadata.hasPendingWrites()) return@addSnapshotListener
                    val changes = snap.documentChanges.map { it.document.id to it.document.data }
                    launchSafe {
                        changes.forEach { (id, data) -> applyRemoteExampleDoc(id, data) }
                    }
                }
        }
        if (prefs.syncTopics) {
            listeners += userDoc.collection("topics")
                .addSnapshotListener { snap, err ->
                    if (err != null || snap == null || snap.metadata.hasPendingWrites()) return@addSnapshotListener
                    val changes = snap.documentChanges.map { it.document.data }
                    launchSafe {
                        changes.forEach { data -> applyRemoteTopicDoc(data) }
                    }
                }
        }
        if (prefs.syncGuides) {
            listeners += userDoc.collection("guides")
                .document(ACTIVE_GUIDE_DOC_ID)
                .addSnapshotListener { doc, err ->
                    if (err != null || doc == null || !doc.exists()) return@addSnapshotListener
                    if (doc.metadata.hasPendingWrites()) return@addSnapshotListener
                    launchSafe { applyRemoteGuideDoc(doc.data) }
                }
        }
    }

    fun stopRealtimeListeners() {
        listeners.forEach { runCatching { it.remove() } }
        listeners.clear()
        activeListenerUid = null
    }

    private suspend fun deleteCollectionInBatches(
        db: FirebaseFirestore,
        collectionRef: com.google.firebase.firestore.CollectionReference,
    ) {
        while (true) {
            val snap = collectionRef.limit(SyncMergeEngine.MAX_BATCH_OPS.toLong()).get().await()
            if (snap.isEmpty) break
            val batch = db.batch()
            snap.documents.forEach { doc -> batch.delete(doc.reference) }
            batch.commit().await()
            if (snap.size() < SyncMergeEngine.MAX_BATCH_OPS) break
        }
    }

    private suspend fun pullAndMergeInternal(
        uid: String,
        prefs: SyncPreferences,
        forceReplaceMismatch: Boolean,
    ): Int {
        val db = firestoreProvider()
        val userDoc = db.collection("users").document(uid)
        var mergedCount = 0

        if (prefs.syncSettings) {
            val doc = userDoc.collection("settings")
                .document(UserSyncSettings.DEFAULT_SETTING_ID)
                .get()
                .await()
            if (doc.exists() && applyRemoteSettingsDoc(doc.data, force = forceReplaceMismatch)) {
                mergedCount++
            }
        }
        if (prefs.syncHistory) {
            val snap = userDoc.collection("history").get().await()
            for (doc in snap.documents) {
                if (applyRemoteHistoryDoc(doc.id, doc.data)) mergedCount++
            }
        }
        if (prefs.syncExamples) {
            val snap = userDoc.collection("examples").get().await()
            for (doc in snap.documents) {
                if (applyRemoteExampleDoc(doc.id, doc.data)) mergedCount++
            }
        }
        if (prefs.syncTopics) {
            val snap = userDoc.collection("topics").get().await()
            for (doc in snap.documents) {
                if (applyRemoteTopicDoc(doc.data)) mergedCount++
            }
        }
        if (prefs.syncGuides) {
            val doc = userDoc.collection("guides")
                .document(ACTIVE_GUIDE_DOC_ID)
                .get()
                .await()
            if (doc.exists() && applyRemoteGuideDoc(doc.data)) mergedCount++
        }
        return mergedCount
    }

    private suspend fun pushPendingInternal(uid: String, prefs: SyncPreferences) {
        val db = firestoreProvider()
        val userDoc = db.collection("users").document(uid)
        val deviceId = prefsRepo.getDeviceId()
        val nowMs = System.currentTimeMillis()

        fun ensureStillActiveOwner(): Boolean = !isDeletionPending && uidProvider() == uid

        if (!ensureStillActiveOwner()) return
        if (prefs.syncSettings && prefsRepo.isSettingsSyncPending()) {
            val expectedVer = prefsRepo.getSettingsSyncVersion()
            val settings = UserSyncSettings.fromSnapshot(
                snapshot = prefsRepo.currentSnapshot(),
                userId = uid,
                version = expectedVer,
                updatedAtClientMs = SyncMergeEngine.sanitizeClientTimestamp(prefsRepo.getSettingsUpdatedAtMs(), nowMs),
                deviceId = deviceId,
            )
            val appliedVer = settingsRepo.saveSettingsResolved(settings).getOrThrow()
            prefsRepo.markSettingsSynced(expectedVer, appliedVer ?: expectedVer)
        }

        if (prefs.syncHistory) {
            val pending = dao.getPendingHistory().take(SyncMergeEngine.MAX_SYNC_HISTORY * 3)
            for (row in pending) {
                if (!ensureStillActiveOwner()) return
                val docId = SyncMergeEngine.sanitizeIdOrHash("h", row.remoteId)
                val docRef = userDoc.collection("history").document(docId)
                val meta = SyncMeta(
                    updatedAtClientMs = SyncMergeEngine.sanitizeClientTimestamp(row.updatedAt.coerceAtLeast(row.timestamp), nowMs),
                    version = row.syncVersion.coerceAtLeast(1L),
                    deviceId = deviceId,
                    deleted = row.isDeleted,
                )
                val fields = mapOf(
                    "topic" to row.topic.take(80),
                    "answer" to row.answer.take(2000),
                    "heard" to row.heard.take(2000),
                    "elapsedMs" to row.elapsedMs.coerceIn(0L, 300_000L),
                    "deleted" to row.isDeleted,
                )
                val appliedVer = upsertWithConflictCheck(db, docRef, uid, meta, fields, preserveHistoryTombstone = true)
                if (appliedVer != null && appliedVer > row.syncVersion) {
                    dao.markHistorySyncedWithVersion(row.remoteId, row.syncVersion, appliedVer)
                } else {
                    dao.markHistorySynced(row.remoteId, row.syncVersion)
                }
            }
        }

        if (prefs.syncExamples) {
            val pending = dao.getPendingExamples().take(SyncMergeEngine.MAX_SYNC_EXAMPLES)
            for (row in pending) {
                if (!ensureStillActiveOwner()) return
                val docId = SyncMergeEngine.sanitizeIdOrHash("e", row.id)
                val docRef = userDoc.collection("examples").document(docId)
                val meta = SyncMeta(
                    updatedAtClientMs = SyncMergeEngine.sanitizeClientTimestamp(row.updatedAt.coerceAtLeast(row.timestamp), nowMs),
                    version = row.syncVersion.coerceAtLeast(1L),
                    deviceId = deviceId,
                    deleted = row.isDeleted,
                )
                val rejected = decodeJsonList(row.rejectedAnswersJson).take(20)
                val fields = mapOf(
                    "heard" to row.heard.take(2000),
                    "topic" to row.topic.take(80),
                    "answer" to row.answer.take(2000),
                    "wrongAnswer" to row.wrongAnswer.take(1000),
                    "rejectedAnswers" to rejected,
                    "correction" to row.isCorrection,
                    "deleted" to row.isDeleted,
                )
                val appliedVer = upsertWithConflictCheck(db, docRef, uid, meta, fields)
                if (appliedVer != null && appliedVer > row.syncVersion) {
                    dao.markExampleSyncedWithVersion(row.id, row.syncVersion, appliedVer)
                } else {
                    dao.markExampleSynced(row.id, row.syncVersion)
                }
            }
        }

        if (prefs.syncTopics) {
            val pending = dao.getPendingTopics().take(SyncMergeEngine.MAX_SYNC_TOPICS)
            for (row in pending) {
                if (!ensureStillActiveOwner()) return
                val docId = SyncMergeEngine.stableDocId("t", row.name)
                val docRef = userDoc.collection("topics").document(docId)
                val meta = SyncMeta(
                    updatedAtClientMs = SyncMergeEngine.sanitizeClientTimestamp(row.updatedAt.coerceAtLeast(0L), nowMs),
                    version = row.syncVersion.coerceAtLeast(1L),
                    deviceId = deviceId,
                    deleted = row.isDeleted,
                )
                val patterns = decodeJsonList(row.patternsJson).take(50)
                val fields = mapOf(
                    "name" to row.name.take(80),
                    "patterns" to patterns,
                    "hitCount" to row.hitCount.coerceIn(0, 1_000_000),
                    "fromFile" to row.fromFile,
                    "description" to row.description.take(1000),
                    "answerFormat" to row.answerFormat.take(400),
                    "letterRule" to row.letterRule.take(400),
                    "deleted" to row.isDeleted,
                )
                val appliedVer = upsertWithConflictCheck(db, docRef, uid, meta, fields)
                if (appliedVer != null && appliedVer > row.syncVersion) {
                    dao.markTopicSyncedWithVersion(row.name, row.syncVersion, appliedVer)
                } else {
                    dao.markTopicSynced(row.name, row.syncVersion)
                }
            }
        }

        if (prefs.syncGuides && ensureStillActiveOwner()) {
            val guide = dao.getActiveGuideIncludingDeleted()
            if (guide != null && guide.syncPending) {
                val docRef = userDoc.collection("guides").document(ACTIVE_GUIDE_DOC_ID)
                val meta = SyncMeta(
                    updatedAtClientMs = SyncMergeEngine.sanitizeClientTimestamp(guide.updatedAt.coerceAtLeast(0L), nowMs),
                    version = guide.syncVersion.coerceAtLeast(1L),
                    deviceId = deviceId,
                    deleted = guide.isDeleted,
                )
                val fields = mapOf(
                    "fileName" to guide.fileName.take(120),
                    "systemInstruction" to guide.systemInstruction.take(SyncMergeEngine.MAX_GUIDE_INSTRUCTION_CHARS),
                    "deleted" to guide.isDeleted,
                )
                val appliedVer = upsertWithConflictCheck(db, docRef, uid, meta, fields)
                if (appliedVer != null && appliedVer > guide.syncVersion) {
                    dao.markGuideSyncedWithVersion(guide.syncVersion, appliedVer)
                } else {
                    dao.markGuideSynced(guide.syncVersion)
                }
            }
        }
    }

    private suspend fun upsertWithConflictCheck(
        db: FirebaseFirestore,
        docRef: DocumentReference,
        userId: String,
        localMeta: SyncMeta,
        fields: Map<String, Any>,
        preserveHistoryTombstone: Boolean = false,
    ): Long? {
        return db.runTransaction { tx ->
            val snap = tx.get(docRef)
            if (snap.exists()) {
                val remoteDeleted = snap.getBoolean("deleted") ?: false
                if (preserveHistoryTombstone && remoteDeleted && !localMeta.deleted) {
                    return@runTransaction null
                }
                val remoteMeta = SyncMeta(
                    updatedAtClientMs = snap.getLong("updatedAtClientMs") ?: 0L,
                    version = snap.getLong("version") ?: 1L,
                    deviceId = snap.getString("deviceId").orEmpty(),
                    deleted = remoteDeleted,
                )
                // Only overwrite remote if local is strictly newer (never regress version or clobber newer edit).
                if (!SyncMergeEngine.shouldApplyRemote(remoteMeta, localMeta)) {
                    return@runTransaction null
                }
                val safeVersion = SyncMergeEngine.nextRemoteVersion(localMeta.version, remoteMeta.version)
                val updateMap = fields.toMutableMap().apply {
                    put("version", safeVersion)
                    put("updatedAtClientMs", localMeta.updatedAtClientMs)
                    put("deviceId", localMeta.deviceId.take(64))
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                tx.update(docRef, updateMap)
                safeVersion
            } else {
                val createVer = localMeta.version.coerceAtLeast(1L)
                val createMap = fields.toMutableMap().apply {
                    put("userId", userId)
                    put("version", createVer)
                    put("updatedAtClientMs", localMeta.updatedAtClientMs)
                    put("deviceId", localMeta.deviceId.take(64))
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                tx.set(docRef, createMap)
                createVer
            }
        }.await()
    }

    private fun applyRemoteSettingsDoc(data: Map<String, Any>?, force: Boolean = false): Boolean {
        if (data == null) return false
        val remoteMeta = SyncMeta(
            updatedAtClientMs = (data["updatedAtClientMs"] as? Number)?.toLong() ?: 0L,
            version = (data["version"] as? Number)?.toLong() ?: 1L,
            deviceId = (data["deviceId"] as? String).orEmpty(),
            deleted = false,
        )
        val localMeta = SyncMeta(
            updatedAtClientMs = prefsRepo.getSettingsUpdatedAtMs(),
            version = prefsRepo.getSettingsSyncVersion(),
            deviceId = prefsRepo.getSettingsLastDeviceId(),
            deleted = false,
        )
        if (!force && !SyncMergeEngine.shouldApplyRemote(localMeta, remoteMeta)) return false
        val settings = UserSyncSettings(
            userId = (data["userId"] as? String).orEmpty(),
            removeHamza = data["removeHamza"] as? Boolean ?: false,
            riddlesModeEnabled = data["riddlesModeEnabled"] as? Boolean ?: false,
            useGoogleSearch = data["useGoogleSearch"] as? Boolean ?: true,
            useLocalOcrForImages = data["useLocalOcrForImages"] as? Boolean ?: false,
            thinkingMode = (data["thinkingMode"] as? String).orEmpty(),
            voiceInputMode = (data["voiceInputMode"] as? String).orEmpty(),
            screenCaptureMode = (data["screenCaptureMode"] as? String).orEmpty(),
            autoStopOnSilence = data["autoStopOnSilence"] as? Boolean ?: true,
            manualTopic = (data["manualTopic"] as? String).orEmpty(),
            totalQuestionsCount = (data["totalQuestionsCount"] as? Number)?.toLong() ?: 0L,
            version = remoteMeta.version,
            updatedAtClientMs = remoteMeta.updatedAtClientMs,
            deviceId = remoteMeta.deviceId,
        )
        prefsRepo.applyRemoteSettings(settings)
        return true
    }

    private suspend fun applyRemoteHistoryDoc(docId: String, data: Map<String, Any>?): Boolean {
        if (data == null) return false
        val remoteMeta = SyncMeta(
            updatedAtClientMs = (data["updatedAtClientMs"] as? Number)?.toLong() ?: 0L,
            version = (data["version"] as? Number)?.toLong() ?: 1L,
            deviceId = (data["deviceId"] as? String).orEmpty(),
            deleted = data["deleted"] as? Boolean ?: false,
        )
        val localRow = dao.getHistoryByRemoteId(docId)
        val localMeta = localRow?.let {
            SyncMeta(it.updatedAt.coerceAtLeast(it.timestamp), it.syncVersion, prefsRepo.getDeviceId(), it.isDeleted)
        }
        if (!SyncMergeEngine.shouldApplyRemote(localMeta, remoteMeta)) return false
        val entity = HistoryEntity(
            id = localRow?.id ?: 0L,
            remoteId = docId,
            topic = (data["topic"] as? String).orEmpty().take(80),
            answer = (data["answer"] as? String).orEmpty().take(2000),
            elapsedMs = ((data["elapsedMs"] as? Number)?.toLong() ?: 0L).coerceIn(0L, 300_000L),
            heard = (data["heard"] as? String).orEmpty().take(2000),
            timestamp = localRow?.timestamp ?: remoteMeta.updatedAtClientMs.coerceAtLeast(0L),
            updatedAt = remoteMeta.updatedAtClientMs,
            isDeleted = remoteMeta.deleted,
            syncVersion = remoteMeta.version,
            syncPending = false,
        )
        dao.insertHistory(entity)
        return true
    }

    private suspend fun applyRemoteExampleDoc(docId: String, data: Map<String, Any>?): Boolean {
        if (data == null) return false
        val remoteMeta = SyncMeta(
            updatedAtClientMs = (data["updatedAtClientMs"] as? Number)?.toLong() ?: 0L,
            version = (data["version"] as? Number)?.toLong() ?: 1L,
            deviceId = (data["deviceId"] as? String).orEmpty(),
            deleted = data["deleted"] as? Boolean ?: false,
        )
        val localRow = dao.getExampleById(docId)
        val localMeta = localRow?.let {
            SyncMeta(it.updatedAt.coerceAtLeast(it.timestamp), it.syncVersion, prefsRepo.getDeviceId(), it.isDeleted)
        }
        if (!SyncMergeEngine.shouldApplyRemote(localMeta, remoteMeta)) return false
        val rejected = (data["rejectedAnswers"] as? List<*>).orEmpty().filterIsInstance<String>()
        val entity = LearnedExampleEntity(
            id = docId,
            heard = (data["heard"] as? String).orEmpty().take(2000),
            topic = (data["topic"] as? String).orEmpty().take(80),
            answer = (data["answer"] as? String).orEmpty().take(2000),
            wrongAnswer = (data["wrongAnswer"] as? String).orEmpty().take(1000),
            rejectedAnswersJson = encodeJsonList(rejected),
            isCorrection = data["correction"] as? Boolean ?: false,
            timestamp = localRow?.timestamp ?: remoteMeta.updatedAtClientMs.coerceAtLeast(0L),
            updatedAt = remoteMeta.updatedAtClientMs,
            isDeleted = remoteMeta.deleted,
            syncVersion = remoteMeta.version,
            syncPending = false,
        )
        dao.upsertExample(entity)
        return true
    }

    private suspend fun applyRemoteTopicDoc(data: Map<String, Any>?): Boolean {
        if (data == null) return false
        val name = (data["name"] as? String)?.trim()?.take(80).orEmpty()
        if (name.isEmpty()) return false
        val remoteMeta = SyncMeta(
            updatedAtClientMs = (data["updatedAtClientMs"] as? Number)?.toLong() ?: 0L,
            version = (data["version"] as? Number)?.toLong() ?: 1L,
            deviceId = (data["deviceId"] as? String).orEmpty(),
            deleted = data["deleted"] as? Boolean ?: false,
        )
        val localRow = dao.getTopicByName(name)
        val localMeta = localRow?.let {
            SyncMeta(it.updatedAt, it.syncVersion, prefsRepo.getDeviceId(), it.isDeleted)
        }
        if (!SyncMergeEngine.shouldApplyRemote(localMeta, remoteMeta)) return false
        val patterns = (data["patterns"] as? List<*>).orEmpty().filterIsInstance<String>()
        val entity = LearnedTopicEntity(
            name = name,
            patternsJson = encodeJsonList(patterns),
            hitCount = ((data["hitCount"] as? Number)?.toInt() ?: 0).coerceIn(0, 1_000_000),
            fromFile = data["fromFile"] as? Boolean ?: false,
            description = (data["description"] as? String).orEmpty().take(1000),
            answerFormat = (data["answerFormat"] as? String).orEmpty().take(400),
            letterRule = (data["letterRule"] as? String).orEmpty().take(400),
            updatedAt = remoteMeta.updatedAtClientMs,
            isDeleted = remoteMeta.deleted,
            syncVersion = remoteMeta.version,
            syncPending = false,
        )
        dao.upsertTopic(entity)
        return true
    }

    private suspend fun applyRemoteGuideDoc(data: Map<String, Any>?): Boolean {
        if (data == null) return false
        val remoteMeta = SyncMeta(
            updatedAtClientMs = (data["updatedAtClientMs"] as? Number)?.toLong() ?: 0L,
            version = (data["version"] as? Number)?.toLong() ?: 1L,
            deviceId = (data["deviceId"] as? String).orEmpty(),
            deleted = data["deleted"] as? Boolean ?: false,
        )
        val localRow = dao.getActiveGuideIncludingDeleted()
        val localMeta = localRow?.let {
            SyncMeta(it.updatedAt, it.syncVersion, prefsRepo.getDeviceId(), it.isDeleted)
        }
        if (!SyncMergeEngine.shouldApplyRemote(localMeta, remoteMeta)) return false
        dao.upsertGuide(
            GuidePackEntity(
                id = GuidePackEntity.ACTIVE_GUIDE_ID,
                fileName = (data["fileName"] as? String).orEmpty().take(120),
                systemInstruction = (data["systemInstruction"] as? String).orEmpty().take(SyncMergeEngine.MAX_GUIDE_INSTRUCTION_CHARS),
                updatedAt = remoteMeta.updatedAtClientMs,
                isDeleted = remoteMeta.deleted,
                syncVersion = remoteMeta.version,
                syncPending = false,
            )
        )
        return true
    }

    private suspend fun <T> withTransientRetry(maxRetries: Int = 2, block: suspend () -> T): T {
        var attempt = 0
        var backoffMs = 400L
        while (true) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (attempt >= maxRetries || !isTransientError(t)) throw t
                delay(backoffMs)
                backoffMs *= 2
                attempt++
            }
        }
    }

    private fun isTransientError(t: Throwable): Boolean {
        return t is FirebaseNetworkException ||
            (t is FirebaseFirestoreException && (
                t.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                    t.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
                    t.code == FirebaseFirestoreException.Code.ABORTED
                ))
    }

    private suspend fun handleSyncError(t: Throwable) {
        val pending = runCatching { dao.countPendingSyncOperations() }.getOrDefault(0)
        val offline = isTransientError(t)
        Log.w(TAG, SecurityRedactor.redact("Sync failed (${t.javaClass.simpleName}) offline=$offline"))
        _syncUiState.value = _syncUiState.value.copy(
            phase = if (offline) SyncPhase.OFFLINE else SyncPhase.ERROR,
            pendingCount = pending,
            message = if (offline) {
                "لا يوجد اتصال. التغييرات محفوظة محلياً وستُستكمل عند عودة الإنترنت."
            } else {
                "تعذّرت المزامنة حالياً. بياناتك المحلية محفوظة وآمنة."
            },
        )
    }

    private fun encodeJsonList(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { if (it.isNotBlank()) arr.put(it.trim()) }
        return arr.toString()
    }

    private fun decodeJsonList(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "").trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val TAG = "CloudSyncEngine"
        private const val ACTIVE_GUIDE_DOC_ID = "active"
        private val USER_COLLECTIONS = listOf("settings", "history", "examples", "topics", "guides")
    }
}
