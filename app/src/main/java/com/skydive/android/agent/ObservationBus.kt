package com.skydive.android.agent

object ObservationBus {
    private val monitor = Object()

    @Volatile
    private var version: Long = 0L

    fun signal() {
        synchronized(monitor) {
            version++
            monitor.notifyAll()
        }
    }

    fun currentVersion(): Long = version

    fun awaitChange(previousVersion: Long, timeoutMs: Long = 1000L): Long {
        val timeout = timeoutMs.coerceAtLeast(0L)
        val deadline = System.currentTimeMillis() + timeout

        synchronized(monitor) {
            while (version == previousVersion) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0L) break
                try {
                    monitor.wait(remaining.coerceAtMost(250L))
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
            }
            return version
        }
    }
}
