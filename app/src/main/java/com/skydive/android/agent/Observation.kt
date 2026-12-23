package com.skydive.android.agent

import android.graphics.Bitmap

data class Observation(
    val timestampMs: Long,
    val packageName: String?,
    val displayWidth: Int,
    val displayHeight: Int,
    val accessibilityElements: List<UiElement>,
    val screenshot: Bitmap?,
    val accessibilityVersion: Long,
    val frameVersion: Long
)
