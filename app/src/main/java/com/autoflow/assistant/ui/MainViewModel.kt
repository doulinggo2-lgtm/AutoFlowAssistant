package com.autoflow.assistant.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import com.autoflow.assistant.AutoFlowApp
import com.autoflow.assistant.data.model.EngineSnapshot
import com.autoflow.assistant.data.model.LogEntry
import com.autoflow.assistant.data.model.LogLevel
import com.autoflow.assistant.data.model.Workflow
import com.autoflow.assistant.service.AutoFlowAccessibilityService
import com.autoflow.assistant.service.FloatingControlService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AutoFlowApp

    val workflows: StateFlow<List<Workflow>> = app.workflowRepository.workflows
    val selectedWorkflowId: StateFlow<String?> = app.workflowRepository.selectedWorkflowId
    val logs: StateFlow<List<LogEntry>> = app.logRepository.logs
    val engineSnapshot: StateFlow<EngineSnapshot> = app.workflowEngine.snapshot
    val overlayRunning: StateFlow<Boolean> = FloatingControlService.running
    val accessibilityConnected: StateFlow<Boolean> = AutoFlowAccessibilityService.connected

    private val _permissions = MutableStateFlow(PermissionUtils.checkStatus(application))
    val permissions: StateFlow<PermissionStatus> = _permissions.asStateFlow()

    fun refreshPermissions() {
        _permissions.value = PermissionUtils.checkStatus(getApplication())
    }

    fun selectWorkflow(id: String) {
        app.workflowRepository.selectWorkflow(id)
    }

    fun saveWorkflow(workflow: Workflow) {
        app.workflowRepository.upsert(workflow)
        app.logRepository.add(LogLevel.INFO, "Editor", "Đã lưu kịch bản '${workflow.name}'")
    }

    fun deleteWorkflow(workflowId: String) {
        app.workflowRepository.delete(workflowId)
        app.logRepository.add(LogLevel.INFO, "Editor", "Đã xóa kịch bản ($workflowId)")
    }

    fun toggleStepEnabled(workflowId: String, stepId: String, enabled: Boolean) {
        app.workflowRepository.toggleStepEnabled(workflowId, stepId, enabled)
    }

    fun workflowToJson(workflow: Workflow): String = app.workflowRepository.toJson(workflow)

    fun parseWorkflowJson(rawJson: String): Result<Workflow> =
        app.workflowRepository.parseWorkflowJson(rawJson)

    fun startFloatingPanel(context: Context, workflowId: String? = null): Boolean {
        refreshPermissions()
        if (!_permissions.value.overlayGranted) {
            app.logRepository.add(
                LogLevel.WARN,
                "UI",
                "Cần cấp quyền Hiển thị trên ứng dụng khác trước khi bật bảng điều khiển nổi."
            )
            return false
        }
        FloatingControlService.start(context, workflowId)
        return true
    }

    fun stopFloatingPanel(context: Context) {
        app.workflowEngine.stop("Đã dừng từ ứng dụng chính")
        FloatingControlService.stop(context)
    }

    fun clearLogs() {
        app.logRepository.clear()
    }

    fun exportLogsText(): String = app.logRepository.exportAsText()

    fun formatLogLine(entry: LogEntry): String = app.logRepository.formatLine(entry)
}
