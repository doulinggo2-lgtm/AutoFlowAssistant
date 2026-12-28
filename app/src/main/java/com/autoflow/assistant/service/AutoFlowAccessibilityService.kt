package com.autoflow.assistant.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import com.autoflow.assistant.data.model.LogLevel
import com.autoflow.assistant.data.model.NodeSelector
import com.autoflow.assistant.engine.AccessibilityBridge
import com.autoflow.assistant.engine.GestureController
import com.autoflow.assistant.engine.ScreenInspector
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AutoFlowAccessibilityService : AccessibilityService(), AccessibilityBridge {

    private lateinit var inspector: ScreenInspector
    private lateinit var gestures: GestureController

    override val ownPackageName: String
        get() = packageName

    override fun onServiceConnected() {
        super.onServiceConnected()
        inspector = ScreenInspector(this)
        gestures = GestureController(this, inspector)
        instance = this
        _connected.value = true
        onConnectionLog?.invoke(LogLevel.INFO, "AccessibilityService đã kết nối")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // State machine pulls fresh hierarchy via rootInActiveWindow when inspecting steps.
    }

    override fun onInterrupt() {
        onConnectionLog?.invoke(LogLevel.WARN, "AccessibilityService tạm gián đoạn")
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
            _connected.value = false
        }
        onConnectionLog?.invoke(LogLevel.INFO, "AccessibilityService đã ngắt kết nối")
        super.onDestroy()
    }

    override fun isConnected(): Boolean = _connected.value && instance === this

    override fun activePackageName(): String? = inspector.activePackageName()

    override fun launchApp(packageName: String, deepLink: String?): Boolean =
        inspector.openTarget(packageName, deepLink)

    override fun hasElement(selector: NodeSelector, fallbacks: List<NodeSelector>): Boolean =
        inspector.findWithFallback(selector, fallbacks) != null

    override suspend fun clickElement(
        selector: NodeSelector,
        fallbacks: List<NodeSelector>
    ): Boolean {
        val (node, _) = inspector.findWithFallback(selector, fallbacks) ?: return false
        return gestures.clickNode(node)
    }

    override suspend fun inputText(
        selector: NodeSelector,
        fallbacks: List<NodeSelector>,
        text: String,
        submit: Boolean,
        submitSelector: NodeSelector?
    ): Boolean {
        val (node, _) = inspector.findWithFallback(selector, fallbacks) ?: return false
        if (!gestures.setText(node, text)) return false
        if (!submit) return true

        delay(250L)
        if (submitSelector != null && !submitSelector.isBlank()) {
            val (btn, _) = inspector.findWithFallback(submitSelector) ?: return false
            return gestures.clickNode(btn)
        }
        if (!gestures.submitImeAction(node)) {
            onConnectionLog?.invoke(
                LogLevel.WARN,
                "ACTION_IME_ENTER không khả dụng trên thiết bị/ô nhập này; tiếp tục sau khi nhập văn bản."
            )
        }
        return true
    }

    override suspend fun scrollForward(): Boolean = gestures.scrollForward()

    override suspend fun back(): Boolean = gestures.back()

    companion object {
        @Volatile
        var instance: AutoFlowAccessibilityService? = null
            private set

        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected.asStateFlow()

        var onConnectionLog: ((LogLevel, String) -> Unit)? = null
    }
}
