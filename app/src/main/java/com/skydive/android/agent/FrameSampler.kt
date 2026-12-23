package com.skydive.android.agent

/**
 * Adaptive gate for MediaProjection frames.
 * The ImageReader may receive frames at display refresh rate, but only sampled
 * frames are converted to Bitmaps and published to the agent.
 */
object FrameSampler {
    private const val ACTIVE_INTERVAL_MS = 180L
    private const val STABLE_INTERVAL_MS = 1200L
    private const val ACTIVE_WINDOW_MS = 900L

    private val lock = Any()
    private var nextSampleAt = 0L
    private var activeUntil = 0L
    private var forceNext = true

    fun shouldSample(nowMs: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        forceNext || nowMs >= nextSampleAt
    }

    fun onSampleCaptured(nowMs: Long = System.currentTimeMillis()) = synchronized(lock) {
        forceNext = false
        val interval = if (nowMs < activeUntil) ACTIVE_INTERVAL_MS else STABLE_INTERVAL_MS
        nextSampleAt = nowMs + interval
    }

    fun requestImmediate() = synchronized(lock) {
        forceNext = true
        nextSampleAt = 0L
    }

    fun noteAccessibilityEvent(nowMs: Long = System.currentTimeMillis()) = synchronized(lock) {
        activeUntil = maxOf(activeUntil, nowMs + ACTIVE_WINDOW_MS)
        forceNext = true
        nextSampleAt = 0L
    }

    fun noteAgentActivity(nowMs: Long = System.currentTimeMillis()) = synchronized(lock) {
        activeUntil = maxOf(activeUntil, nowMs + ACTIVE_WINDOW_MS)
        forceNext = true
        nextSampleAt = 0L
    }

    fun reset(nowMs: Long = System.currentTimeMillis()) = synchronized(lock) {
        activeUntil = nowMs
        nextSampleAt = nowMs + STABLE_INTERVAL_MS
        forceNext = false
    }
}
