package com.skydive.android.agent

enum class AgentActionType {
    TAP_ELEMENT,
    TAP_TEXT,
    TAP_COORDINATE,
    TYPE_TEXT,
    SWIPE,
    SCROLL,
    BACK,
    WAIT,
    LAUNCH_APP,
    DONE,
    ASK_USER,
    STOP
}

data class AgentAction(
    val type: AgentActionType,
    val targetId: String? = null,
    val targetText: String? = null,
    val text: String? = null,
    val x: Int? = null,
    val y: Int? = null,
    val x1: Int? = null,
    val y1: Int? = null,
    val x2: Int? = null,
    val y2: Int? = null,
    val durationMs: Long = 700L,
    val packageName: String? = null,
    val message: String? = null,
    val confidence: Double = 0.0
)
