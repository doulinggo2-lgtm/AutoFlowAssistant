package com.autoflow.assistant.data.repository

import com.autoflow.assistant.data.model.SampleWorkflows
import com.autoflow.assistant.data.model.Workflow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class WorkflowRepository(private val storageFile: File) {

    private val _workflows = MutableStateFlow(loadOrSeed())
    val workflows: StateFlow<List<Workflow>> = _workflows.asStateFlow()

    private val _selectedWorkflowId = MutableStateFlow(_workflows.value.firstOrNull()?.id)
    val selectedWorkflowId: StateFlow<String?> = _selectedWorkflowId.asStateFlow()

    fun selectedWorkflow(): Workflow? =
        _workflows.value.firstOrNull { it.id == _selectedWorkflowId.value }
            ?: _workflows.value.firstOrNull()

    fun selectWorkflow(id: String) {
        if (_workflows.value.any { it.id == id }) {
            _selectedWorkflowId.value = id
        }
    }

    fun upsert(workflow: Workflow) {
        val current = _workflows.value.toMutableList()
        val index = current.indexOfFirst { it.id == workflow.id }
        if (index >= 0) {
            current[index] = workflow
        } else {
            current.add(workflow)
        }
        persist(current)
        _selectedWorkflowId.value = workflow.id
    }

    fun delete(workflowId: String) {
        val updated = _workflows.value.filterNot { it.id == workflowId }
        if (updated.isEmpty()) {
            persist(SampleWorkflows.defaults())
        } else {
            persist(updated)
        }
        if (_selectedWorkflowId.value == workflowId) {
            _selectedWorkflowId.value = _workflows.value.firstOrNull()?.id
        }
    }

    fun toggleStepEnabled(workflowId: String, stepId: String, enabled: Boolean) {
        val wf = _workflows.value.firstOrNull { it.id == workflowId } ?: return
        val updated = wf.copy(
            steps = wf.steps.map { step ->
                if (step.id == stepId) step.copy(enabled = enabled) else step
            }
        )
        upsert(updated)
    }

    fun toJson(workflow: Workflow): String = json.encodeToString(workflow)

    fun parseWorkflowJson(rawJson: String): Result<Workflow> = runCatching {
        val parsed = json.decodeFromString<Workflow>(rawJson)
        require(parsed.id.isNotBlank()) { "Trường 'id' không được để trống" }
        require(parsed.name.isNotBlank()) { "Trường 'name' không được để trống" }
        require(parsed.targetPackage.isNotBlank()) { "Trường 'targetPackage' không được để trống" }
        require(parsed.maxRetries in 0..20) { "maxRetries phải nằm trong khoảng 0..20" }
        parsed
    }

    private fun loadOrSeed(): List<Workflow> {
        if (storageFile.exists()) {
            val loaded = runCatching {
                json.decodeFromString<List<Workflow>>(storageFile.readText())
            }.getOrNull()
            if (!loaded.isNullOrEmpty()) return loaded
        }
        val defaults = SampleWorkflows.defaults()
        runCatching {
            storageFile.parentFile?.mkdirs()
            storageFile.writeText(json.encodeToString(defaults))
        }
        return defaults
    }

    private fun persist(list: List<Workflow>) {
        _workflows.value = list
        runCatching {
            storageFile.parentFile?.mkdirs()
            storageFile.writeText(json.encodeToString(list))
        }
    }

    companion object {
        val json: Json = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
