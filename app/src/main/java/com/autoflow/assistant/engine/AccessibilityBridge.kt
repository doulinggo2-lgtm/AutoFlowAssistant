package com.autoflow.assistant.engine

import com.autoflow.assistant.data.model.NodeSelector

/**
 * Decouples [WorkflowEngine] from Android framework classes for unit testing.
 */
interface AccessibilityBridge {
    val ownPackageName: String
    fun isConnected(): Boolean
    fun activePackageName(): String?
    fun launchApp(packageName: String, deepLink: String? = null): Boolean
    fun hasElement(selector: NodeSelector, fallbacks: List<NodeSelector> = emptyList()): Boolean
    suspend fun clickElement(selector: NodeSelector, fallbacks: List<NodeSelector> = emptyList()): Boolean
    suspend fun inputText(
        selector: NodeSelector,
        fallbacks: List<NodeSelector> = emptyList(),
        text: String,
        submit: Boolean,
        submitSelector: NodeSelector? = null
    ): Boolean
    suspend fun scrollForward(): Boolean
    suspend fun back(): Boolean
}
