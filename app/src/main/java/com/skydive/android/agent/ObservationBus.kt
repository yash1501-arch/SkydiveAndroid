package com.skydive.android.agent

object ObservationBus {
    @Volatile private var version: Long = 0L

    fun signal() {
        version++
    }

    fun currentVersion(): Long = version

    fun awaitChange(previousVersion: Long, timeoutMs: Long = 1000L): Long {
        val deadline = System.currentTimeMillis() + timeoutMs.coerceAtLeast(0L)
        var current = version
        while (current == previousVersion && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(50)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            }
            current = version
        }
        return current
    }
}
