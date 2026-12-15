package com.skydive.android.agent

data class UiElement(
    val text: String?,
    val contentDescription: String?,
    val className: String?,
    val packageName: String?,
    val clickable: Boolean,
    val editable: Boolean,
    val enabled: Boolean,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int
)
