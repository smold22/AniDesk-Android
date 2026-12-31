package ru.anidesk.app.core.provider

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CircuitBreaker(
    private val failureThreshold: Int = 3,
    private val cooldownMs: Long = 10 * 60 * 1000L,
) {
    private val mutex = Mutex()
    private var failures = 0
    private var openedAt = 0L
    private var probing = false

    suspend fun isOpen(): Boolean = mutex.withLock {
        if (openedAt == 0L) return@withLock false
        if (System.currentTimeMillis() - openedAt < cooldownMs) return@withLock true
        openedAt = 0L
        failures = 0
        probing = true
        false
    }

    suspend fun isProbing(): Boolean = mutex.withLock { probing }

    suspend fun recordFailure(): Int = mutex.withLock {
        failures += 1
        probing = false
        if (failures >= failureThreshold) {
            openedAt = System.currentTimeMillis()
        }
        failures
    }

    suspend fun recordSuccess() = mutex.withLock {
        failures = 0
        openedAt = 0L
        probing = false
    }

    suspend fun reset() = mutex.withLock {
        failures = 0
        openedAt = 0L
        probing = false
    }
}
