package com.skydive.android.agent

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

class AgentController(
    private val onStatus: (String) -> Unit,
    private val onFinished: (String) -> Unit
) {
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var stopRequested = false

    fun start(goal: String, apiKey: String, model: String, baseUrl: String, format: AiApiFormat, maxSteps: Int = 12) {
        stopRequested = false
        executor.execute {
            try {
                val service = SkyDiveAccessibilityService.instance
                    ?: throw IllegalStateException("Enable SkyDive Accessibility first.")
                if (!ScreenCaptureService.running || ScreenCaptureService.latestBitmap == null)
                    throw IllegalStateException("Start screen capture first.")
                val agent = OpenAiVisionAgent(apiKey, model, baseUrl, format)

                for (step in 1..maxSteps) {
                    if (stopRequested) { finish("Stopped"); return@execute }
                    status("AI step " + step + "/" + maxSteps + " — observing")
                    Thread.sleep(500)
                    val beforeUi = service.readUi()
                    val beforeShot = ScreenCaptureService.latestBitmap
                    status("AI step " + step + "/" + maxSteps + " — thinking")
                    val action = agent.decide(goal, beforeUi, beforeShot)
                    status("AI chose: " + action.action + (action.text?.let { " — " + it } ?: ""))

                    when (action.action) {
                        "done" -> { finish(action.message ?: "Goal completed"); return@execute }
                        "tap_text" -> {
                            val text = action.text ?: error("tap_text needs text")
                            if (!service.findAndClick(text)) error("Could not tap: " + text)
                        }
                        "tap" -> if (!service.tap(action.x, action.y)) error("Tap failed")
                        "type_text" -> {
                            val text = action.text ?: error("type_text needs text")
                            if (text.length > 500) error("Text is too long")
                            if (!service.typeText(text)) error("No editable field found")
                        }
                        "swipe" -> if (!service.swipe(action.x1, action.y1, action.x2, action.y2, action.ms)) error("Swipe failed")
                        "back" -> service.pressBack()
                        "wait" -> Thread.sleep(action.ms)
                        else -> error("Unsupported action")
                    }

                    Thread.sleep(1000)
                    status("AI step " + step + "/" + maxSteps + " — verified")
                }
                finish("Reached the " + maxSteps + "-step safety limit.")
            } catch (t: Throwable) {
                finish("Agent error: " + (t.message ?: t.javaClass.simpleName))
            }
        }
    }

    fun stop() { stopRequested = true }

    private fun status(s: String) = Handler(Looper.getMainLooper()).post { onStatus(s) }
    private fun finish(s: String) = Handler(Looper.getMainLooper()).post { onFinished(s) }
}
