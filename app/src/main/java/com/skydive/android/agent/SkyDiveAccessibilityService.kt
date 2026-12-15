package com.skydive.android.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class SkyDiveAccessibilityService : AccessibilityService() {
    companion object { @Volatile var instance: SkyDiveAccessibilityService? = null }

    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { instance = null; super.onDestroy() }

    fun readUi(): List<UiElement> {
        val root = rootInActiveWindow ?: return emptyList()
        val out = mutableListOf<UiElement>()
        walk(root, out, 0)
        return out
    }

    fun findAndClick(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = findNode(root, text) ?: return false
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            node.recycle()
            return true
        }
        val parent = node.parent
        val ok = parent?.isClickable == true && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        parent?.recycle()
        node.recycle()
        return ok
    }

    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = findEditable(root) ?: return false
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        node.recycle()
        return ok
    }

    fun tap(x: Int, y: Int): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 80)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long): Boolean {
        val path = Path().apply { moveTo(x1.toFloat(), y1.toFloat()); lineTo(x2.toFloat(), y2.toFloat()) }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(100, 3000))
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun pressBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    private fun findNode(root: AccessibilityNodeInfo, target: String): AccessibilityNodeInfo? {
        root.findAccessibilityNodeInfosByText(target.trim()).firstOrNull { it.isVisibleToUser }?.let { return it }
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val t = node.text?.toString()
            val d = node.contentDescription?.toString()
            if (node.isVisibleToUser && ((t != null && t.contains(target, true)) || (d != null && d.contains(target, true)))) {
                queue.forEach { it.recycle() }
                return node
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
            if (node !== root) node.recycle()
        }
        return null
    }

    private fun findEditable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.isVisibleToUser && node.isEditable && node.isEnabled) {
                queue.forEach { it.recycle() }
                return node
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
            if (node !== root) node.recycle()
        }
        return null
    }

    private fun walk(n: AccessibilityNodeInfo, out: MutableList<UiElement>, depth: Int) {
        if (depth > 18) return
        val text = n.text?.toString()?.takeIf { it.isNotBlank() }
        val desc = n.contentDescription?.toString()?.takeIf { it.isNotBlank() }
        val rect = Rect()
        n.getBoundsInScreen(rect)
        if (text != null || desc != null || n.isClickable || n.isEditable) {
            out += UiElement(text, desc, n.className?.toString(), n.packageName?.toString(),
                n.isClickable, n.isEditable, n.isEnabled, rect.left, rect.top, rect.width(), rect.height())
        }
        for (i in 0 until n.childCount) n.getChild(i)?.let { child -> walk(child, out, depth + 1); child.recycle() }
    }
}
