package com.autoflow.assistant.engine

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.view.accessibility.AccessibilityNodeInfo
import com.autoflow.assistant.data.model.NodeSelector

class ScreenInspector(private val service: AccessibilityService) {

    fun root(): AccessibilityNodeInfo? = service.rootInActiveWindow

    fun activePackageName(): String? = root()?.packageName?.toString()

    fun findNode(root: AccessibilityNodeInfo?, selector: NodeSelector): AccessibilityNodeInfo? {
        if (root == null || selector.isBlank()) return null

        // Fast path via AccessibilityNodeInfo API for exact viewId lookups.
        val viewId = selector.viewId?.trim()
        if (!viewId.isNullOrEmpty() && viewId.contains(":id/")) {
            val byId = runCatching { root.findAccessibilityNodeInfosByViewId(viewId) }.getOrNull()
            val matched = byId?.firstOrNull { matches(it, selector) }
            if (matched != null) return matched
        }

        // Fallback BFS scan handles short IDs, case-insensitive text, and contentDescription.
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val node = queue.removeFirst()
            visited++
            if (matches(node, selector)) {
                return node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    fun findWithFallback(
        primary: NodeSelector,
        fallbacks: List<NodeSelector> = emptyList()
    ): Pair<AccessibilityNodeInfo, NodeSelector>? {
        val currentRoot = root() ?: return null
        val candidates = listOf(primary) + fallbacks
        for (selector in candidates) {
            if (selector.isBlank()) continue
            val node = findNode(currentRoot, selector)
            if (node != null) return node to selector
        }
        return null
    }

    fun findScrollableNode(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (root == null) return null
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val node = queue.removeFirst()
            visited++
            if (node.isScrollable) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    /**
     * Launches the target app using an optional deep link URI, intent action, or launcher intent.
     */
    fun openTarget(packageName: String, deepLink: String? = null): Boolean {
        val pm = service.packageManager
        val link = deepLink?.trim()
        if (!link.isNullOrEmpty()) {
            val intent = if (link.contains("://")) {
                Intent(Intent.ACTION_VIEW, Uri.parse(link)).apply {
                    if (packageName.isNotBlank()) setPackage(packageName)
                }
            } else {
                Intent(link)
            }.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val launched = runCatching {
                service.startActivity(intent)
                true
            }.getOrDefault(false)
            if (launched) return true
        }

        val launchIntent = pm.getLaunchIntentForPackage(packageName) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching {
            service.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }

    internal fun matches(node: AccessibilityNodeInfo, selector: NodeSelector): Boolean {
        val expectedId = selector.viewId?.trim()
        if (!expectedId.isNullOrEmpty()) {
            val actualId = node.viewIdResourceName ?: return false
            val idMatch = if (selector.exactMatch || expectedId.contains(":id/")) {
                actualId.equals(expectedId, ignoreCase = true)
            } else {
                actualId.endsWith(":id/$expectedId", ignoreCase = true) ||
                    actualId.equals(expectedId, ignoreCase = true)
            }
            if (!idMatch) return false
        }

        val expectedText = selector.text?.trim()
        if (!expectedText.isNullOrEmpty()) {
            val actualText = node.text?.toString().orEmpty()
            val textMatch = if (selector.exactMatch) {
                actualText.equals(expectedText, ignoreCase = true)
            } else {
                actualText.contains(expectedText, ignoreCase = true)
            }
            if (!textMatch) return false
        }

        val expectedDesc = selector.contentDescription?.trim()
        if (!expectedDesc.isNullOrEmpty()) {
            val actualDesc = node.contentDescription?.toString().orEmpty()
            val descMatch = if (selector.exactMatch) {
                actualDesc.equals(expectedDesc, ignoreCase = true)
            } else {
                actualDesc.contains(expectedDesc, ignoreCase = true)
            }
            if (!descMatch) return false
        }

        return true
    }

    companion object {
        private const val MAX_NODES = 1_000
    }
}
