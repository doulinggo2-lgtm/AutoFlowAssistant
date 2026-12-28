package com.autoflow.assistant.engine

import com.autoflow.assistant.data.model.EngineSnapshot
import com.autoflow.assistant.data.model.EngineState
import com.autoflow.assistant.data.model.LogLevel
import com.autoflow.assistant.data.model.NodeSelector
import com.autoflow.assistant.data.model.StepType
import com.autoflow.assistant.data.model.Workflow
import com.autoflow.assistant.data.model.WorkflowStep
import com.autoflow.assistant.data.repository.LogRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class WorkflowEngine(
    private val bridgeProvider: () -> AccessibilityBridge?,
    private val logRepository: LogRepository,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val pollIntervalMs: Long = 300L,
    private val recoveryDelayMs: Long = 1_500L,
    private val clockMs: () -> Long = System::currentTimeMillis
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val _snapshot = MutableStateFlow(EngineSnapshot())
    val snapshot: StateFlow<EngineSnapshot> = _snapshot.asStateFlow()

    private val _paused = MutableStateFlow(false)
    private var runJob: Job? = null
    private var lastActiveState: EngineState = EngineState.EXECUTING_STEP
    private var activeElapsedMs: Long = 0L

    fun start(workflow: Workflow) {
        cancelJobs()
        _paused.value = false
        activeElapsedMs = 0L

        val enabledSteps = workflow.steps.filter { it.enabled }
        if (enabledSteps.isEmpty()) {
            finishStopped(
                workflow = workflow,
                message = "Kịch bản không có bước nào đang bật",
                isError = true,
                completed = false
            )
            return
        }

        val bridge = bridgeProvider()
        if (bridge == null || !bridge.isConnected()) {
            finishStopped(
                workflow = workflow,
                message = "Chưa bật Dịch vụ hỗ trợ tiếp cận (AccessibilityService)",
                isError = true,
                completed = false
            )
            return
        }

        _snapshot.value = EngineSnapshot(
            state = EngineState.LAUNCHING_APP,
            workflowId = workflow.id,
            workflowName = workflow.name,
            currentStepIndex = 1,
            totalSteps = enabledSteps.size,
            currentStepLabel = enabledSteps.first().label,
            elapsedMs = 0L,
            retryCount = 0,
            maxRetries = workflow.maxRetries,
            lastLog = "Bắt đầu kịch bản '${workflow.name}'"
        )
        log(LogLevel.INFO, "Bắt đầu kịch bản '${workflow.name}' (${enabledSteps.size} bước)")

        lateinit var currentJob: Job
        currentJob = scope.launch {
            val timerJob = launchTimer()
            try {
                executeLoop(workflow, enabledSteps, bridge)
            } catch (_: CancellationException) {
                // Handled by stop() / replacement start().
            } catch (ex: Exception) {
                finishStopped(
                    workflow = workflow,
                    message = "Lỗi không mong muốn: ${ex.message ?: ex::class.simpleName}",
                    isError = true,
                    completed = false
                )
            } finally {
                timerJob.cancel()
                if (runJob === currentJob) {
                    _paused.value = false
                }
            }
        }
        runJob = currentJob
    }

    fun pause() {
        val current = _snapshot.value.state
        if (current == EngineState.IDLE || current == EngineState.STOPPED || _paused.value) return
        lastActiveState = current
        _paused.value = true
        setState(EngineState.PAUSED, "Đã tạm dừng kịch bản")
        log(LogLevel.INFO, "Đã tạm dừng ở bước ${_snapshot.value.currentStepIndex}/${_snapshot.value.totalSteps}")
    }

    fun resume() {
        if (!_paused.value) return
        _paused.value = false
        setState(lastActiveState, "Tiếp tục chạy kịch bản")
        log(LogLevel.INFO, "Tiếp tục kịch bản")
    }

    fun togglePause() {
        if (_paused.value) resume() else pause()
    }

    fun stop(reason: String = "Đã dừng bởi người dùng") {
        val wasActive = runJob?.isActive == true
        cancelJobs()
        _paused.value = false
        if (wasActive || _snapshot.value.state != EngineState.STOPPED) {
            log(LogLevel.INFO, reason)
            _snapshot.update {
                it.copy(
                    state = EngineState.STOPPED,
                    lastLog = reason,
                    completed = false
                )
            }
        }
    }

    fun isRunning(): Boolean = runJob?.isActive == true

    private suspend fun executeLoop(
        workflow: Workflow,
        steps: List<WorkflowStep>,
        bridge: AccessibilityBridge
    ) {
        var stepIndex = 0
        var retryCount = 0
        var activeTargetPackage = workflow.targetPackage

        while (stepIndex < steps.size && currentCoroutineContext().isActive) {
            awaitIfPaused()
            val step = steps[stepIndex]

            _snapshot.update {
                it.copy(
                    currentStepIndex = stepIndex + 1,
                    totalSteps = steps.size,
                    currentStepLabel = step.label,
                    retryCount = retryCount
                )
            }

            if (step.type == StepType.LAUNCH_APP) {
                activeTargetPackage = step.packageName?.takeIf { it.isNotBlank() } ?: workflow.targetPackage
            }

            when (val result = runStep(workflow, activeTargetPackage, step, bridge)) {
                StepResult.Success -> {
                    log(LogLevel.INFO, "Hoàn tất bước ${stepIndex + 1}/${steps.size}: ${step.label}")
                    retryCount = 0
                    stepIndex++
                }

                is StepResult.FatalError -> {
                    finishStopped(
                        workflow = workflow,
                        message = result.reason,
                        isError = true,
                        completed = false
                    )
                    return
                }

                is StepResult.NeedsRecovery -> {
                    log(LogLevel.WARN, "Watchdog cảnh báo: ${result.reason}")
                    retryCount++
                    if (retryCount > workflow.maxRetries) {
                        finishStopped(
                            workflow = workflow,
                            message = "Vượt quá ${workflow.maxRetries} lần thử lại: ${result.reason}",
                            isError = true,
                            completed = false
                        )
                        return
                    }

                    setState(
                        EngineState.RECOVERING,
                        "Phục hồi ($retryCount/${workflow.maxRetries}): mở lại $activeTargetPackage"
                    )
                    _snapshot.update { it.copy(retryCount = retryCount) }
                    log(
                        LogLevel.WARN,
                        "Đang phục hồi lần $retryCount/${workflow.maxRetries} — mở lại $activeTargetPackage"
                    )
                    bridge.launchApp(activeTargetPackage, workflow.fallbackDeepLink)
                    delayPauseAware(recoveryDelayMs)
                }
            }
        }

        if (stepIndex >= steps.size) {
            log(LogLevel.INFO, "Hoàn thành kịch bản '${workflow.name}'")
            _snapshot.update {
                it.copy(
                    state = EngineState.STOPPED,
                    currentStepLabel = "Hoàn thành",
                    retryCount = 0,
                    lastLog = "Hoàn thành kịch bản '${workflow.name}'",
                    errorMessage = null,
                    completed = true
                )
            }
        }
    }

    private suspend fun runStep(
        workflow: Workflow,
        targetPackage: String,
        step: WorkflowStep,
        bridge: AccessibilityBridge
    ): StepResult {
        if (!bridge.isConnected()) {
            return StepResult.FatalError("AccessibilityService bị ngắt kết nối")
        }

        return when (step.type) {
            StepType.LAUNCH_APP -> {
                setState(EngineState.LAUNCHING_APP, "Mở ứng dụng $targetPackage")
                val launched = bridge.launchApp(targetPackage, step.deepLink ?: workflow.fallbackDeepLink)
                if (!launched) {
                    StepResult.NeedsRecovery("Không thể mở ứng dụng $targetPackage")
                } else {
                    delayPauseAware(step.delayMs)
                    StepResult.Success
                }
            }

            StepType.WAIT_FOR_ELEMENT -> {
                val selector = step.selector?.takeUnless { it.isBlank() }
                    ?: return StepResult.FatalError("Bước '${step.label}' thiếu selector")
                val check = verifyScreenAndWatchdog(workflow, targetPackage, step, bridge)
                if (check != null) return check

                setState(EngineState.DETECTING_SCREEN, "Đang chờ: ${selector.describe()}")
                val found = pollWithWatchdog(
                    workflow = workflow,
                    targetPackage = targetPackage,
                    timeoutMs = step.timeoutMs,
                    bridge = bridge,
                    predicate = { bridge.hasElement(selector, step.fallbackSelectors) },
                    timeoutReason = "Hết thời gian chờ phần tử ${selector.describe()}"
                )
                if (found != null) return found
                delayPauseAware(step.delayMs)
                StepResult.Success
            }

            StepType.CLICK -> {
                val selector = step.selector?.takeUnless { it.isBlank() }
                    ?: return StepResult.FatalError("Bước '${step.label}' thiếu selector")
                val check = verifyScreenAndWatchdog(workflow, targetPackage, step, bridge)
                if (check != null) return check

                setState(EngineState.DETECTING_SCREEN, "Tìm nút: ${selector.describe()}")
                val found = pollWithWatchdog(
                    workflow = workflow,
                    targetPackage = targetPackage,
                    timeoutMs = step.timeoutMs,
                    bridge = bridge,
                    predicate = { bridge.hasElement(selector, step.fallbackSelectors) },
                    timeoutReason = "Không tìm thấy nút ${selector.describe()}"
                )
                if (found != null) return found

                setState(EngineState.EXECUTING_STEP, "Nhấn: ${step.label}")
                val clicked = bridge.clickElement(selector, step.fallbackSelectors)
                if (!clicked) {
                    StepResult.NeedsRecovery("Nhấn thất bại: ${selector.describe()}")
                } else {
                    delayPauseAware(step.delayMs)
                    StepResult.Success
                }
            }

            StepType.INPUT_TEXT -> {
                val selector = step.selector?.takeUnless { it.isBlank() }
                    ?: return StepResult.FatalError("Bước '${step.label}' thiếu selector ô nhập")
                val inputValue = step.text
                    ?: return StepResult.FatalError("Bước '${step.label}' thiếu nội dung văn bản")
                val check = verifyScreenAndWatchdog(workflow, targetPackage, step, bridge)
                if (check != null) return check

                setState(EngineState.DETECTING_SCREEN, "Tìm ô nhập: ${selector.describe()}")
                val found = pollWithWatchdog(
                    workflow = workflow,
                    targetPackage = targetPackage,
                    timeoutMs = step.timeoutMs,
                    bridge = bridge,
                    predicate = { bridge.hasElement(selector, step.fallbackSelectors) },
                    timeoutReason = "Không tìm thấy ô nhập ${selector.describe()}"
                )
                if (found != null) return found

                setState(EngineState.EXECUTING_STEP, "Nhập văn bản: ${step.label}")
                val ok = bridge.inputText(
                    selector = selector,
                    fallbacks = step.fallbackSelectors,
                    text = inputValue,
                    submit = step.submit,
                    submitSelector = step.submitSelector
                )
                if (!ok) {
                    StepResult.NeedsRecovery("Không thể nhập/gửi văn bản tại ${selector.describe()}")
                } else {
                    delayPauseAware(step.delayMs)
                    StepResult.Success
                }
            }

            StepType.SCROLL -> {
                val times = step.repeatCount.coerceAtLeast(1)
                for (i in 1..times) {
                    awaitIfPaused()
                    val check = verifyScreenAndWatchdog(workflow, targetPackage, step, bridge)
                    if (check != null) return check

                    setState(EngineState.EXECUTING_STEP, "Cuộn ($i/$times): ${step.label}")
                    val ok = bridge.scrollForward()
                    if (!ok) {
                        return StepResult.NeedsRecovery("Thao tác cuộn thất bại")
                    }
                    delayPauseAware(step.delayMs)
                }
                StepResult.Success
            }

            StepType.BACK -> {
                val check = verifyScreenAndWatchdog(workflow, targetPackage, step, bridge)
                if (check != null) return check

                setState(EngineState.EXECUTING_STEP, "Quay lại: ${step.label}")
                val ok = bridge.back()
                if (!ok) {
                    StepResult.NeedsRecovery("GLOBAL_ACTION_BACK thất bại")
                } else {
                    delayPauseAware(step.delayMs)
                    StepResult.Success
                }
            }
        }
    }

    private suspend fun verifyScreenAndWatchdog(
        workflow: Workflow,
        targetPackage: String,
        step: WorkflowStep,
        bridge: AccessibilityBridge
    ): StepResult.NeedsRecovery? {
        if (workflow.watchPackage) {
            val activePkg = bridge.activePackageName()
            if (activePkg != null && isUnexpectedPackage(activePkg, targetPackage, bridge.ownPackageName)) {
                return StepResult.NeedsRecovery(
                    "Đang ở ứng dụng '$activePkg' thay vì '$targetPackage'"
                )
            }
        }

        val marker = step.expectedScreenMarker
        if (marker != null && !marker.isBlank()) {
            setState(EngineState.DETECTING_SCREEN, "Kiểm tra màn hình: ${marker.describe()}")
            return pollWithWatchdog(
                workflow = workflow,
                targetPackage = targetPackage,
                timeoutMs = step.timeoutMs,
                bridge = bridge,
                predicate = { bridge.hasElement(marker) },
                timeoutReason = "Không đúng màn hình mong đợi (${marker.describe()})"
            )
        }
        return null
    }

    private suspend fun pollWithWatchdog(
        workflow: Workflow,
        targetPackage: String,
        timeoutMs: Long,
        bridge: AccessibilityBridge,
        predicate: () -> Boolean,
        timeoutReason: String
    ): StepResult.NeedsRecovery? {
        val safeTimeout = timeoutMs.coerceAtLeast(pollIntervalMs)
        var waitedMs = 0L
        while (waitedMs <= safeTimeout && currentCoroutineContext().isActive) {
            awaitIfPaused()
            if (workflow.watchPackage) {
                val activePkg = bridge.activePackageName()
                if (activePkg != null && isUnexpectedPackage(activePkg, targetPackage, bridge.ownPackageName)) {
                    return StepResult.NeedsRecovery(
                        "Ứng dụng đích bị đóng hoặc chuyển sang '$activePkg'"
                    )
                }
            }
            if (predicate()) return null
            delay(pollIntervalMs)
            waitedMs += pollIntervalMs
        }
        return StepResult.NeedsRecovery("$timeoutReason (>${safeTimeout}ms)")
    }

    private fun isUnexpectedPackage(
        activePkg: String,
        targetPkg: String,
        ownPkg: String
    ): Boolean {
        if (activePkg == targetPkg || activePkg == ownPkg) return false
        if (activePkg == "com.android.systemui" || activePkg.contains("inputmethod", ignoreCase = true)) {
            return false
        }
        return true
    }

    private suspend fun delayPauseAware(totalMs: Long) {
        var remaining = totalMs.coerceAtLeast(0L)
        while (remaining > 0L && currentCoroutineContext().isActive) {
            awaitIfPaused()
            val chunk = minOf(remaining, PAUSE_SLICE_MS)
            delay(chunk)
            remaining -= chunk
        }
    }

    private suspend fun awaitIfPaused() {
        if (_paused.value) {
            _paused.first { !it }
        }
    }

    private fun launchTimer(): Job = scope.launch {
        var lastTick = clockMs()
        while (isActive) {
            delay(TIMER_TICK_MS)
            val now = clockMs()
            if (!_paused.value) {
                activeElapsedMs += (now - lastTick).coerceAtLeast(0L)
                _snapshot.update { it.copy(elapsedMs = activeElapsedMs) }
            }
            lastTick = now
        }
    }

    private fun setState(state: EngineState, statusText: String) {
        if (state != EngineState.PAUSED) {
            lastActiveState = state
        }
        _snapshot.update {
            it.copy(
                state = state,
                lastLog = statusText
            )
        }
    }

    private fun finishStopped(
        workflow: Workflow,
        message: String,
        isError: Boolean,
        completed: Boolean
    ) {
        log(if (isError) LogLevel.ERROR else LogLevel.INFO, message)
        _snapshot.update {
            it.copy(
                state = EngineState.STOPPED,
                workflowId = workflow.id,
                workflowName = workflow.name,
                lastLog = message,
                errorMessage = if (isError) message else null,
                completed = completed
            )
        }
    }

    private fun log(level: LogLevel, message: String) {
        logRepository.add(level, TAG, message, clockMs())
    }

    private fun cancelJobs() {
        runJob?.cancel()
        runJob = null
    }

    private sealed interface StepResult {
        data object Success : StepResult
        data class NeedsRecovery(val reason: String) : StepResult
        data class FatalError(val reason: String) : StepResult
    }

    companion object {
        private const val TAG = "WorkflowEngine"
        private const val PAUSE_SLICE_MS = 200L
        private const val TIMER_TICK_MS = 500L
    }
}
