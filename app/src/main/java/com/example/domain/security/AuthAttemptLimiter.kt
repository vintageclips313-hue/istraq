package com.example.domain.security

/**
 * Client-side brute-force defense for authentication attempts (defense-in-depth alongside
 * server-side rate limiting). Applies exponential lockout per normalized identifier.
 */
class AuthAttemptLimiter(
    private val maxFailuresBeforeLockout: Int = 5,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    data class LockStatus(
        val isLocked: Boolean,
        val retryAfterSeconds: Long = 0L,
    )

    private data class Bucket(
        var consecutiveFailures: Int = 0,
        var lockedUntilMs: Long = 0L,
    )

    private val buckets = HashMap<String, Bucket>()
    private var globalFailures = 0
    private var globalLockedUntilMs = 0L

    @Synchronized
    fun check(identifier: String): LockStatus {
        val now = nowMs()
        if (globalLockedUntilMs > now) {
            return LockStatus(
                isLocked = true,
                retryAfterSeconds = ((globalLockedUntilMs - now) + 999L) / 1000L,
            )
        }
        val key = InputValidation.normalizeEmail(identifier)
        val bucket = buckets[key] ?: return LockStatus(isLocked = false)
        return if (bucket.lockedUntilMs > now) {
            LockStatus(
                isLocked = true,
                retryAfterSeconds = ((bucket.lockedUntilMs - now) + 999L) / 1000L,
            )
        } else {
            LockStatus(isLocked = false)
        }
    }

    @Synchronized
    fun recordFailure(identifier: String): LockStatus {
        val now = nowMs()
        val key = InputValidation.normalizeEmail(identifier)
        val bucket = buckets.getOrPut(key) { Bucket() }
        bucket.consecutiveFailures += 1
        globalFailures += 1

        if (bucket.consecutiveFailures >= maxFailuresBeforeLockout) {
            val exponent = (bucket.consecutiveFailures - maxFailuresBeforeLockout).coerceAtMost(3)
            val durationMs = LOCKOUT_STEPS_MS[exponent]
            bucket.lockedUntilMs = now + durationMs
        }
        if (globalFailures >= GLOBAL_FAILURE_THRESHOLD) {
            globalLockedUntilMs = now + GLOBAL_LOCKOUT_MS
            globalFailures = 0
        }
        return check(key)
    }

    @Synchronized
    fun recordSuccess(identifier: String) {
        val key = InputValidation.normalizeEmail(identifier)
        buckets.remove(key)
        if (globalFailures > 0) globalFailures -= 1
    }

    @Synchronized
    fun clear() {
        buckets.clear()
        globalFailures = 0
        globalLockedUntilMs = 0L
    }

    companion object {
        private val LOCKOUT_STEPS_MS = longArrayOf(
            30_000L,       // 30s
            120_000L,      // 2m
            600_000L,      // 10m
            1_800_000L,    // 30m
        )
        private const val GLOBAL_FAILURE_THRESHOLD = 15
        private const val GLOBAL_LOCKOUT_MS = 180_000L
    }
}
