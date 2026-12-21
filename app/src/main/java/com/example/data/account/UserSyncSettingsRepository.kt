package com.example.data.account

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import com.example.domain.sync.SyncMergeEngine
import com.example.domain.sync.SyncMeta
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Narrow per-user cloud sync document matching firestore.rules strictly.
 * NEVER includes API keys, tokens, emails, crash logs, or ghost fields.
 */
@Keep
@IgnoreExtraProperties
data class UserSyncSettings(
    val userId: String = "",
    val removeHamza: Boolean = false,
    val riddlesModeEnabled: Boolean = false,
    val useGoogleSearch: Boolean = true,
    val useLocalOcrForImages: Boolean = false,
    val thinkingMode: String = ThinkingMode.AUTO_SMART.prefValue,
    val voiceInputMode: String = VoiceInputMode.STT_FIRST.prefValue,
    val screenCaptureMode: String = ScreenCaptureMode.ACCESSIBILITY_FIRST.prefValue,
    val autoStopOnSilence: Boolean = true,
    val manualTopic: String = PreferencesSnapshot.MODE_AUTO,
    val totalQuestionsCount: Long = 0L,
    val version: Long = 1L,
    val updatedAtClientMs: Long = 0L,
    val deviceId: String = "android",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    /**
     * Produces the exact map permitted on create by firestore.rules (no extra fields, no id field).
     */
    fun toCreatePayload(authenticatedUserId: String): Map<String, Any> {
        val safeTopic = manualTopic.trim().ifEmpty { PreferencesSnapshot.MODE_AUTO }.take(MAX_TOPIC_LEN)
        val safeCount = totalQuestionsCount.coerceIn(0L, MAX_QUESTIONS_COUNT)
        val safeVersion = version.coerceIn(1L, MAX_VERSION)
        val safeClientMs = updatedAtClientMs.coerceAtLeast(0L)
        val safeDevice = deviceId.trim().ifEmpty { "android" }.take(MAX_DEVICE_ID_LEN)
        return mapOf(
            "userId" to authenticatedUserId,
            "removeHamza" to removeHamza,
            "riddlesModeEnabled" to riddlesModeEnabled,
            "useGoogleSearch" to useGoogleSearch,
            "useLocalOcrForImages" to useLocalOcrForImages,
            "thinkingMode" to normalizeThinkingMode(thinkingMode),
            "voiceInputMode" to normalizeVoiceInputMode(voiceInputMode),
            "screenCaptureMode" to normalizeScreenCaptureMode(screenCaptureMode),
            "autoStopOnSilence" to autoStopOnSilence,
            "manualTopic" to safeTopic,
            "totalQuestionsCount" to safeCount,
            "version" to safeVersion,
            "updatedAtClientMs" to safeClientMs,
            "deviceId" to safeDevice,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
    }

    /**
     * Produces the exact mutable subset permitted on update by firestore.rules.
     */
    fun toUpdatePayload(): Map<String, Any> {
        val safeTopic = manualTopic.trim().ifEmpty { PreferencesSnapshot.MODE_AUTO }.take(MAX_TOPIC_LEN)
        val safeCount = totalQuestionsCount.coerceIn(0L, MAX_QUESTIONS_COUNT)
        val safeVersion = version.coerceIn(1L, MAX_VERSION)
        val safeClientMs = updatedAtClientMs.coerceAtLeast(0L)
        val safeDevice = deviceId.trim().ifEmpty { "android" }.take(MAX_DEVICE_ID_LEN)
        return mapOf(
            "removeHamza" to removeHamza,
            "riddlesModeEnabled" to riddlesModeEnabled,
            "useGoogleSearch" to useGoogleSearch,
            "useLocalOcrForImages" to useLocalOcrForImages,
            "thinkingMode" to normalizeThinkingMode(thinkingMode),
            "voiceInputMode" to normalizeVoiceInputMode(voiceInputMode),
            "screenCaptureMode" to normalizeScreenCaptureMode(screenCaptureMode),
            "autoStopOnSilence" to autoStopOnSilence,
            "manualTopic" to safeTopic,
            "totalQuestionsCount" to safeCount,
            "version" to safeVersion,
            "updatedAtClientMs" to safeClientMs,
            "deviceId" to safeDevice,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
    }

    companion object {
        const val DEFAULT_SETTING_ID = "default"
        const val MAX_TOPIC_LEN = 60
        const val MAX_QUESTIONS_COUNT = 1_000_000L
        const val MAX_VERSION = 10_000_000L
        const val MAX_DEVICE_ID_LEN = 64

        val ALLOWED_KEYS: Set<String> = setOf(
            "userId",
            "removeHamza",
            "riddlesModeEnabled",
            "useGoogleSearch",
            "useLocalOcrForImages",
            "thinkingMode",
            "voiceInputMode",
            "screenCaptureMode",
            "autoStopOnSilence",
            "manualTopic",
            "totalQuestionsCount",
            "version",
            "updatedAtClientMs",
            "deviceId",
            "createdAt",
            "updatedAt",
        )

        val MUTABLE_KEYS: Set<String> = setOf(
            "removeHamza",
            "riddlesModeEnabled",
            "useGoogleSearch",
            "useLocalOcrForImages",
            "thinkingMode",
            "voiceInputMode",
            "screenCaptureMode",
            "autoStopOnSilence",
            "manualTopic",
            "totalQuestionsCount",
            "version",
            "updatedAtClientMs",
            "deviceId",
            "updatedAt",
        )

        fun fromSnapshot(
            snapshot: PreferencesSnapshot,
            userId: String,
            version: Long = 1L,
            updatedAtClientMs: Long = System.currentTimeMillis(),
            deviceId: String = "android",
        ): UserSyncSettings {
            return UserSyncSettings(
                userId = userId,
                removeHamza = snapshot.removeHamza,
                riddlesModeEnabled = snapshot.riddlesModeEnabled,
                useGoogleSearch = snapshot.useGoogleSearch,
                useLocalOcrForImages = snapshot.useLocalOcrForImages,
                thinkingMode = normalizeThinkingMode(snapshot.thinkingMode.prefValue),
                voiceInputMode = normalizeVoiceInputMode(snapshot.voiceInputMode.prefValue),
                screenCaptureMode = normalizeScreenCaptureMode(snapshot.screenCaptureMode.prefValue),
                autoStopOnSilence = snapshot.autoStopOnSilence,
                manualTopic = snapshot.manualTopic.trim().ifEmpty { PreferencesSnapshot.MODE_AUTO }.take(MAX_TOPIC_LEN),
                totalQuestionsCount = snapshot.history.size.toLong().coerceIn(0L, MAX_QUESTIONS_COUNT),
                version = version.coerceIn(1L, MAX_VERSION),
                updatedAtClientMs = updatedAtClientMs.coerceAtLeast(0L),
                deviceId = deviceId.trim().ifEmpty { "android" }.take(MAX_DEVICE_ID_LEN),
            )
        }

        fun normalizeThinkingMode(value: String): String =
            ThinkingMode.fromPref(value).prefValue

        fun normalizeVoiceInputMode(value: String): String =
            VoiceInputMode.fromPref(value).prefValue

        fun normalizeScreenCaptureMode(value: String): String =
            ScreenCaptureMode.fromPref(value).prefValue
    }
}

/**
 * Owner-isolated Firestore repository targeting the explicit provisioned database ID.
 * Never falls back to parameterless FirebaseFirestore.getInstance().
 */
class UserSyncSettingsRepository(
    context: Context,
    private val firestoreProvider: () -> FirebaseFirestore = {
        val dbId = context.applicationContext.getString(R.string.firestore_database_id)
        FirebaseFirestore.getInstance(dbId)
    },
    private val uidProvider: () -> String? = {
        runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
    },
) {
    private fun requireUserId(): String {
        return uidProvider()?.takeIf { it.isNotBlank() }
            ?: throw SecurityException("يلزم تسجيل الدخول للمزامنة السحابية.")
    }

    private fun settingsDoc(userId: String) = firestoreProvider()
        .collection("users")
        .document(userId)
        .collection("settings")
        .document(UserSyncSettings.DEFAULT_SETTING_ID)

    fun observeSettings(): Flow<UserSyncSettings?> {
        val userId = requireUserId()
        val path = "users/$userId/settings/${UserSyncSettings.DEFAULT_SETTING_ID}"
        return settingsDoc(userId)
            .snapshots()
            .map { doc ->
                if (!doc.exists()) null
                else doc.toObject(UserSyncSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                throw FirestoreErrorHandler.handle(error, FirestoreOperationType.GET, path)
            }
    }

    suspend fun getSettings(): Result<UserSyncSettings?> {
        val userId = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
        val path = "users/$userId/settings/${UserSyncSettings.DEFAULT_SETTING_ID}"
        return try {
            val doc = settingsDoc(userId).get().await()
            val value = if (!doc.exists()) null
            else doc.toObject(UserSyncSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            Result.success(value)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(FirestoreErrorHandler.handle(e, FirestoreOperationType.GET, path))
        }
    }

    suspend fun saveSettings(settings: UserSyncSettings): Result<Unit> {
        return saveSettingsResolved(settings).map { Unit }
    }

    /**
     * Saves settings using deterministic LWW conflict resolution inside a Firestore transaction.
     * Returns the strictly monotonic version written, or null if a newer remote document won.
     */
    suspend fun saveSettingsResolved(settings: UserSyncSettings): Result<Long?> {
        val userId = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
        val docRef = settingsDoc(userId)
        val path = "users/$userId/settings/${UserSyncSettings.DEFAULT_SETTING_ID}"
        val sanitizedClientMs = SyncMergeEngine.sanitizeClientTimestamp(settings.updatedAtClientMs)
        val localMeta = SyncMeta(
            updatedAtClientMs = sanitizedClientMs,
            version = settings.version.coerceAtLeast(1L),
            deviceId = settings.deviceId.trim().ifEmpty { "android" }.take(UserSyncSettings.MAX_DEVICE_ID_LEN),
            deleted = false,
        )
        return try {
            val db = firestoreProvider()
            val appliedVersion = db.runTransaction { tx ->
                val snapshot = tx.get(docRef)
                if (snapshot.exists()) {
                    val remoteMeta = SyncMeta(
                        updatedAtClientMs = snapshot.getLong("updatedAtClientMs") ?: 0L,
                        version = snapshot.getLong("version") ?: 1L,
                        deviceId = snapshot.getString("deviceId").orEmpty(),
                        deleted = false,
                    )
                    if (!SyncMergeEngine.shouldApplyRemote(remoteMeta, localMeta)) {
                        return@runTransaction null
                    }
                    val safeVer = SyncMergeEngine.nextRemoteVersion(localMeta.version, remoteMeta.version)
                    val payload = settings.copy(
                        version = safeVer,
                        updatedAtClientMs = sanitizedClientMs,
                        deviceId = localMeta.deviceId,
                    ).toUpdatePayload()
                    tx.update(docRef, payload)
                    safeVer
                } else {
                    val createVer = localMeta.version.coerceAtLeast(1L)
                    tx.set(
                        docRef,
                        settings.copy(
                            version = createVer,
                            updatedAtClientMs = sanitizedClientMs,
                            deviceId = localMeta.deviceId,
                        ).toCreatePayload(userId),
                    )
                    createVer
                }
            }.await()
            Result.success(appliedVersion)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(
                FirestoreErrorHandler.handle(e, FirestoreOperationType.WRITE, path)
            )
        }
    }

    suspend fun deleteSettings(): Result<Unit> {
        val userId = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
        val path = "users/$userId/settings/${UserSyncSettings.DEFAULT_SETTING_ID}"
        return try {
            settingsDoc(userId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(
                FirestoreErrorHandler.handle(e, FirestoreOperationType.DELETE, path)
            )
        }
    }
}
