package com.example.domain.security

import java.util.ArrayDeque

/**
 * Thread-safe sliding-window rate limiter to protect AI and STT API quotas from runaway bursts.
 */
class RequestRateLimiter(
    private val maxRequests: Int,
    private val windowMs: Long,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private val timestamps = ArrayDeque<Long>()

    @Synchronized
    fun tryAcquire(): Boolean {
        val now = nowMs()
        pruneExpired(now)
        if (timestamps.size >= maxRequests) {
            return false
        }
        timestamps.addLast(now)
        return true
    }

    @Synchronized
    fun retryAfterMs(): Long {
        val now = nowMs()
        pruneExpired(now)
        if (timestamps.size < maxRequests) return 0L
        val oldest = timestamps.peekFirst() ?: return 0L
        return (windowMs - (now - oldest)).coerceAtLeast(0L)
    }

    @Synchronized
    fun reset() {
        timestamps.clear()
    }

    private fun pruneExpired(now: Long) {
        val cutoff = now - windowMs
        while (timestamps.isNotEmpty()) {
            val head = timestamps.peekFirst() ?: break
            if (head <= cutoff) {
                timestamps.removeFirst()
            } else {
                break
            }
        }
    }
}
