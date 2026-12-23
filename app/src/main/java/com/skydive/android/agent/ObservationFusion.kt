package com.skydive.android.agent

import android.graphics.Bitmap
import android.graphics.Rect

/**
 * Fuses the semantic accessibility snapshot with the current visual frame.
 * It does not perform OCR or pretend that bitmap pixels have been semantically
 * interpreted; it provides deterministic cross-modal metadata for grounding.
 */
object ObservationFusion {
    fun fuse(
        timestampMs: Long,
        packageName: String?,
        displayWidth: Int,
        displayHeight: Int,
        accessibilityElements: List<UiElement>,
        screenshot: Bitmap?,
        accessibilityVersion: Long,
        frameVersion: Long
    ): Observation {
        val grounded = accessibilityElements
            .asSequence()
            .filter { it.visible }
            .map { element ->
                GroundedElement(
                    element = element,
                    groundingConfidence = baseConfidence(element, screenshot),
                    matchSignals = signals(element, screenshot)
                )
            }
            .sortedByDescending { it.groundingConfidence }
            .take(250)
            .toList()

        return Observation(
            timestampMs = timestampMs,
            packageName = packageName,
            displayWidth = displayWidth,
            displayHeight = displayHeight,
            accessibilityElements = accessibilityElements,
            groundedElements = grounded,
            screenshot = screenshot,
            visualConfidence = visualConfidence(screenshot),
            accessibilityVersion = accessibilityVersion,
            frameVersion = frameVersion
        )
    }

    private fun baseConfidence(element: UiElement, screenshot: Bitmap?): Double {
        var score = 0.45
        if (element.visible) score += 0.10
        if (element.enabled) score += 0.05
        if (element.clickable || element.editable || element.scrollable) score += 0.10
        if (!element.text.isNullOrBlank() || !element.contentDescription.isNullOrBlank()) score += 0.10
        if (element.width > 0 && element.height > 0) score += 0.05
        if (screenshot != null && boundsInside(element, screenshot)) score += 0.10
        return score.coerceIn(0.0, 1.0)
    }

    private fun signals(element: UiElement, screenshot: Bitmap?): List<String> = buildList {
        if (element.visible) add("visible")
        if (element.enabled) add("enabled")
        if (element.clickable) add("clickable")
        if (element.editable) add("editable")
        if (element.scrollable) add("scrollable")
        if (!element.text.isNullOrBlank()) add("text")
        if (!element.contentDescription.isNullOrBlank()) add("content_description")
        if (screenshot != null && boundsInside(element, screenshot)) add("inside_frame")
    }

    private fun boundsInside(element: UiElement, bitmap: Bitmap): Boolean {
        val rect = Rect(
            element.x,
            element.y,
            element.x + element.width,
            element.y + element.height
        )
        val frame = Rect(0, 0, bitmap.width, bitmap.height)
        return rect.width() > 0 && rect.height() > 0 && frame.contains(rect)
    }

    private fun visualConfidence(bitmap: Bitmap?): Double = when {
        bitmap == null || bitmap.isRecycled -> 0.0
        bitmap.width <= 0 || bitmap.height <= 0 -> 0.0
        else -> 0.75
    }
}
