package com.autoflow.assistant.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class StepType {
    LAUNCH_APP,
    WAIT_FOR_ELEMENT,
    CLICK,
    SCROLL,
    INPUT_TEXT,
    BACK
}

enum class EngineState {
    IDLE,
    LAUNCHING_APP,
    DETECTING_SCREEN,
    EXECUTING_STEP,
    RECOVERING,
    PAUSED,
    STOPPED
}

enum class LogLevel {
    INFO,
    WARN,
    ERROR
}

@Serializable
data class NodeSelector(
    val viewId: String? = null,
    val text: String? = null,
    val contentDescription: String? = null,
    val exactMatch: Boolean = false
) {
    fun isBlank(): Boolean =
        viewId.isNullOrBlank() && text.isNullOrBlank() && contentDescription.isNullOrBlank()

    fun describe(): String = buildList {
        if (!viewId.isNullOrBlank()) add("id=$viewId")
        if (!text.isNullOrBlank()) add("text=\"$text\"")
        if (!contentDescription.isNullOrBlank()) add("desc=\"$contentDescription\"")
    }.joinToString(", ").ifEmpty { "empty" }
}

@Serializable
data class WorkflowStep(
    val id: String,
    val label: String,
    val type: StepType,
    val enabled: Boolean = true,
    val packageName: String? = null,
    val deepLink: String? = null,
    val selector: NodeSelector? = null,
    val fallbackSelectors: List<NodeSelector> = emptyList(),
    val expectedScreenMarker: NodeSelector? = null,
    val text: String? = null,
    val submit: Boolean = false,
    val submitSelector: NodeSelector? = null,
    val repeatCount: Int = 1,
    val delayMs: Long = 800L,
    val timeoutMs: Long = 8_000L
)

@Serializable
data class Workflow(
    val id: String,
    val name: String,
    val description: String = "",
    val targetPackage: String,
    val fallbackDeepLink: String? = null,
    val maxRetries: Int = 3,
    val watchPackage: Boolean = true,
    val steps: List<WorkflowStep> = emptyList()
)

data class LogEntry(
    val timestampMs: Long,
    val level: LogLevel,
    val tag: String,
    val message: String
)

data class EngineSnapshot(
    val state: EngineState = EngineState.IDLE,
    val workflowId: String? = null,
    val workflowName: String = "",
    val currentStepIndex: Int = 0,
    val totalSteps: Int = 0,
    val currentStepLabel: String = "",
    val elapsedMs: Long = 0L,
    val retryCount: Int = 0,
    val maxRetries: Int = 3,
    val lastLog: String = "Sẵn sàng",
    val errorMessage: String? = null,
    val completed: Boolean = false
)
