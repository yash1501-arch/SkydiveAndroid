package com.skydive.android.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.security.MessageDigest

class SkyDiveAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var instance: SkyDiveAccessibilityService? = null
        @Volatile var eventVersion: Long = 0L
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        eventVersion++
        FrameSampler.noteAccessibilityEvent()
        ObservationBus.signal()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        eventVersion++
        // Accessibility changes are high-value visual sampling triggers.
        // Ask the adaptive sampler for an immediate frame so the fused
        // observation stays synchronized with the semantic UI tree.
        FrameSampler.noteAccessibilityEvent()
        ObservationBus.signal()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        instance = null
        eventVersion++
        ObservationBus.signal()
        super.onDestroy()
    }

    fun readUi(): List<UiElement> {
        val root = rootInActiveWindow ?: return emptyList()
        val out = mutableListOf<UiElement>()
        walk(root, out, "root", 0)
        return out
    }

    fun findAndClick(targetId: String?, text: String?, x: Int?, y: Int?): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = when {
            !targetId.isNullOrBlank() -> findNodeById(root, targetId)
            !text.isNullOrBlank() -> findNode(root, text)
            x != null && y != null -> findNodeAt(root, x, y)
            else -> null
        } ?: return false

        val clicked = clickNodeOrParent(node)
        node.recycle()
        return clicked
    }

    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = findEditable(root) ?: return false
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                text
            )
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        node.recycle()
        return ok
    }

    fun tap(x: Int, y: Int): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 80)
        return dispatchGesture(
            GestureDescription.Builder().addStroke(stroke).build(),
            null,
            null
        )
    }

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long): Boolean {
        val path = Path().apply {
            moveTo(x1.toFloat(), y1.toFloat())
            lineTo(x2.toFloat(), y2.toFloat())
        }
        val stroke = GestureDescription.StrokeDescription(
            path,
            0,
            durationMs.coerceIn(100, 3000)
        )
        return dispatchGesture(
            GestureDescription.Builder().addStroke(stroke).build(),
            null,
            null
        )
    }

    fun pressBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun launchPackage(packageName: String): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        return true
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        if (node.isEnabled && node.isClickable &&
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        ) return true

        val parent = node.parent ?: return false
        val ok = parent.isEnabled && parent.isClickable &&
            parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        parent.recycle()
        return ok
    }

    private fun findNodeById(root: AccessibilityNodeInfo, targetId: String): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val id = stableId(node)
            if (id == targetId && node.isVisibleToUser) {
                queue.forEach { it.recycle() }
                return node
            }
            val children = (0 until node.childCount).mapNotNull { node.getChild(it) }
            children.forEach(queue::add)
            if (node !== root) node.recycle()
        }
        return null
    }

    private fun findNode(root: AccessibilityNodeInfo, target: String): AccessibilityNodeInfo? {
        root.findAccessibilityNodeInfosByText(target.trim())
            .firstOrNull { it.isVisibleToUser }
            ?.let { return it }

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val text = node.text?.toString()
            val desc = node.contentDescription?.toString()
            if (node.isVisibleToUser &&
                ((text != null && text.contains(target, true)) ||
                 (desc != null && desc.contains(target, true)))
            ) {
                queue.forEach { it.recycle() }
                return node
            }
            val children = (0 until node.childCount).mapNotNull { node.getChild(it) }
            children.forEach(queue::add)
            if (node !== root) node.recycle()
        }
        return null
    }

    private fun findNodeAt(root: AccessibilityNodeInfo, x: Int, y: Int): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var best: AccessibilityNodeInfo? = null
        var bestArea = Long.MAX_VALUE

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val contains = node.isVisibleToUser && rect.contains(x, y)

            val children = (0 until node.childCount).mapNotNull { node.getChild(it) }
            children.forEach(queue::add)

            if (contains) {
                val area = rect.width().toLong() * rect.height().toLong()
                if (area < bestArea) {
                    best?.recycle()
                    best = node
                    bestArea = area
                } else if (node !== root) {
                    node.recycle()
                }
            } else if (node !== root) {
                node.recycle()
            }
        }
        return best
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
            val children = (0 until node.childCount).mapNotNull { node.getChild(it) }
            children.forEach(queue::add)
            if (node !== root) node.recycle()
        }
        return null
    }

    private fun walk(
        node: AccessibilityNodeInfo,
        out: MutableList<UiElement>,
        parentId: String,
        index: Int
    ) {
        if (out.size >= 500) return

        val id = stableId(node, parentId, index)
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val text = node.text?.toString()?.takeIf { it.isNotBlank() }
        val desc = node.contentDescription?.toString()?.takeIf { it.isNotBlank() }
        val role = when {
            node.isEditable -> "text_field"
            node.isScrollable -> "scroll_container"
            node.isClickable -> "button"
            else -> node.className?.toString()?.substringAfterLast('.')?.lowercase()
        }

        if (text != null || desc != null || node.isClickable || node.isEditable || node.isScrollable) {
            out += UiElement(
                id = id,
                text = text,
                contentDescription = desc,
                role = role,
                className = node.className?.toString(),
                packageName = node.packageName?.toString(),
                clickable = node.isClickable,
                editable = node.isEditable,
                enabled = node.isEnabled,
                scrollable = node.isScrollable,
                x = rect.left,
                y = rect.top,
                width = rect.width(),
                height = rect.height(),
                visible = node.isVisibleToUser
            )
        }

        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child ->
                walk(child, out, id, i)
                child.recycle()
            }
        }
    }

    private fun stableId(
        node: AccessibilityNodeInfo,
        parentId: String = "root",
        index: Int = 0
    ): String {
        val raw = listOf(
            node.viewIdResourceName.orEmpty(),
            node.className?.toString().orEmpty(),
            node.text?.toString().orEmpty(),
            node.contentDescription?.toString().orEmpty(),
            parentId,
            index.toString()
        ).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
