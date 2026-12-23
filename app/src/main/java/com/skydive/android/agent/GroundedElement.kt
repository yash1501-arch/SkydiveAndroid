package com.skydive.android.agent

data class GroundedElement(
    val element: UiElement,
    val groundingConfidence: Double,
    val matchSignals: List<String>
)
