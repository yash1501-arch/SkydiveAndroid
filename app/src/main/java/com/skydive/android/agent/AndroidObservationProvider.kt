package com.skydive.android.agent

import android.graphics.Bitmap
import android.graphics.Rect

class AndroidObservationProvider {
    fun observe(): Observation {
        val service = SkyDiveAccessibilityService.instance
        val elements = service?.readUi().orEmpty()
        val bitmap = ScreenCaptureService.latestBitmap

        val packageName = elements.firstOrNull()?.packageName
        val width = bitmap?.width ?: 0
        val height = bitmap?.height ?: 0

        return Observation(
            timestampMs = System.currentTimeMillis(),
            packageName = packageName,
            displayWidth = width,
            displayHeight = height,
            accessibilityElements = elements,
            screenshot = bitmap,
            accessibilityVersion = SkyDiveAccessibilityService.eventVersion,
            frameVersion = ScreenCaptureService.frameVersion
        )
    }

    fun hasObservationSources(): Boolean =
        SkyDiveAccessibilityService.instance != null ||
            ScreenCaptureService.latestBitmap != null

    fun hasVisualSource(): Boolean =
        ScreenCaptureService.running && ScreenCaptureService.latestBitmap != null
}
