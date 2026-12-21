package com.example.domain.sync

import java.security.MessageDigest

/**
 * Per-category opt-in cloud sync settings.
 * API keys, session tokens, local OCR files, Vosk models, and large lexicons are NEVER synced.
 */
data class SyncPreferences(
    val syncEnabled: Boolean = false,
    val syncSettings: Boolean = true,
    val syncHistory: Boolean = true,
    val syncExamples: Boolean = true,
    val syncTopics: Boolean = true,
    val syncGuides: Boolean = false,
)

enum class SyncPhase(val arabicLabel: String) {
    IDLE("جاهز"),
    DISABLED("متوقف"),
    SYNCING("جارٍ المزامنة..."),
    SYNCED("متزامن"),
    OFFLINE("بانتظار الإنترنت"),
    ERROR("تعذّرت المزامنة"),
}

data class SyncUiState(
    val phase: SyncPhase = SyncPhase.DISABLED,
    val lastSyncedAtEpochMs: Long = 0L,
    val pendingCount: Int = 0,
    val message: String = "",
    val accountMismatchWarning: Boolean = false,
)

/**
 * Sync version metadata used for deterministic conflict resolution across devices.
 */
data class SyncMeta(
    val updatedAtClientMs: Long,
    val version: Long,
    val deviceId: String,
    val deleted: Boolean = false,
)

/**
 * Pure deterministic conflict resolver (LWW + monotonic version + deviceId + tombstone tie-break).
 * Never lets older data overwrite newer data and never resurrects deleted items on exact ties.
 */
object SyncMergeEngine {
    const val MAX_SYNC_HISTORY = 10
    const val MAX_SYNC_EXAMPLES = 200
    const val MAX_SYNC_TOPICS = 60
    const val MAX_GUIDE_INSTRUCTION_CHARS = 16_000
    const val MAX_BATCH_OPS = 250
    const val MAX_FUTURE_CLOCK_SKEW_MS = 300_000L // 5 minutes ceiling matching firestore.rules

    /**
     * Clamps extreme future client timestamps (clock skew or tampering) so a skewed device
     * cannot permanently win LWW conflict resolution across all devices.
     */
    fun sanitizeClientTimestamp(rawClientMs: Long, nowMs: Long = System.currentTimeMillis()): Long {
        val maxAllowed = nowMs + MAX_FUTURE_CLOCK_SKEW_MS
        return rawClientMs.coerceIn(0L, maxAllowed)
    }

    /**
     * Ensures remote updates strictly increment the server document version (> existing remote version)
     * so firestore.rules can enforce incoming().version > existing().version without replay collisions.
     */
    fun nextRemoteVersion(localVersion: Long, remoteVersion: Long): Long {
        return maxOf(localVersion.coerceAtLeast(1L), remoteVersion.coerceAtLeast(0L) + 1L)
    }

    /**
     * Account-switch barrier: returns false when a different account previously synced local data.
     */
    fun canAutoPushForAccount(lastSyncedUid: String, currentUid: String): Boolean {
        if (currentUid.isBlank()) return false
        return lastSyncedUid.isBlank() || lastSyncedUid == currentUid
    }

    /**
     * Returns true strictly when [remote] should overwrite [local].
     */
    fun shouldApplyRemote(local: SyncMeta?, remote: SyncMeta): Boolean {
        if (local == null) return true
        if (remote.updatedAtClientMs != local.updatedAtClientMs) {
            return remote.updatedAtClientMs > local.updatedAtClientMs
        }
        if (remote.version != local.version) {
            return remote.version > local.version
        }
        if (remote.deleted != local.deleted) {
            return remote.deleted
        }
        return remote.deviceId.compareTo(local.deviceId) > 0
    }

    /**
     * Computes next monotonic version when writing a local change on top of existing/remote metadata.
     */
    fun nextVersion(currentVersion: Long, knownRemoteVersion: Long = 0L): Long {
        return maxOf(currentVersion, knownRemoteVersion).coerceAtLeast(0L) + 1L
    }

    /**
     * Sanitizes or hashes arbitrary keys (including Arabic topic names) into a safe Firestore ID
     * matching ^[A-Za-z0-9_-]{1,128}$.
     */
    fun stableDocId(prefix: String, rawKey: String): String {
        val cleanPrefix = prefix.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.ifEmpty { "doc" }
        val normalized = rawKey.trim().lowercase()
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
            .take(16)
            .joinToString("") { "%02x".format(it) }
        return "${cleanPrefix}_$hash"
    }

    fun sanitizeIdOrHash(prefix: String, candidate: String): String {
        val trimmed = candidate.trim()
        return if (trimmed.length in 1..120 && trimmed.all { it.isLetterOrDigit() || it == '_' || it == '-' }) {
            trimmed
        } else {
            stableDocId(prefix, trimmed)
        }
    }
}
