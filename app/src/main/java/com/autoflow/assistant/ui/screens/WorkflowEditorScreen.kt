package com.autoflow.assistant.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.autoflow.assistant.data.model.EngineSnapshot
import com.autoflow.assistant.data.model.NodeSelector
import com.autoflow.assistant.data.model.StepType
import com.autoflow.assistant.data.model.Workflow
import com.autoflow.assistant.data.model.WorkflowStep
import java.util.UUID

@Composable
fun WorkflowEditorScreen(
    workflows: List<Workflow>,
    selectedWorkflowId: String?,
    engineSnapshot: EngineSnapshot,
    overlayRunning: Boolean,
    canStartOverlay: Boolean,
    onSelect: (String) -> Unit,
    onSave: (Workflow) -> Unit,
    onDelete: (String) -> Unit,
    onToggleStep: (workflowId: String, stepId: String, enabled: Boolean) -> Unit,
    onStartOverlay: (String?) -> Unit,
    onStopOverlay: () -> Unit,
    toJson: (Workflow) -> String,
    parseJson: (String) -> Result<Workflow>,
    modifier: Modifier = Modifier
) {
    var editingWorkflow by remember { mutableStateOf<Workflow?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        // Quick status header.
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Trạng thái: ${engineSnapshot.state.name}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = engineSnapshot.errorMessage ?: engineSnapshot.lastLog,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                if (overlayRunning) {
                    OutlinedButton(onClick = onStopOverlay) {
                        Text("Tắt nút nổi")
                    }
                } else {
                    Button(
                        onClick = { onStartOverlay(selectedWorkflowId) },
                        enabled = canStartOverlay
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mở nút nổi")
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Kịch bản (${workflows.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Button(
                onClick = {
                    editingWorkflow = Workflow(
                        id = "wf_${UUID.randomUUID().toString().take(8)}",
                        name = "Kịch bản mới",
                        description = "Mô tả ngắn gọn mục đích kiểm thử",
                        targetPackage = "com.android.settings",
                        maxRetries = 3,
                        steps = listOf(
                            WorkflowStep(
                                id = "s_${UUID.randomUUID().toString().take(6)}",
                                label = "Mở ứng dụng",
                                type = StepType.LAUNCH_APP,
                                packageName = "com.android.settings",
                                delayMs = 1_500L
                            )
                        )
                    )
                }
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Tạo mới")
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(workflows, key = { it.id }) { workflow ->
                val isSelected = workflow.id == selectedWorkflowId
                WorkflowCard(
                    workflow = workflow,
                    selected = isSelected,
                    onSelect = { onSelect(workflow.id) },
                    onEdit = { editingWorkflow = workflow },
                    onDelete = { onDelete(workflow.id) },
                    onToggleStep = { stepId, enabled ->
                        onToggleStep(workflow.id, stepId, enabled)
                    }
                )
            }
        }
    }

    editingWorkflow?.let { initial ->
        WorkflowEditDialog(
            initial = initial,
            toJson = toJson,
            parseJson = parseJson,
            onDismiss = { editingWorkflow = null },
            onSave = { updated ->
                onSave(updated)
                editingWorkflow = null
            }
        )
    }
}

@Composable
private fun WorkflowCard(
    workflow: Workflow,
    selected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleStep: (stepId: String, enabled: Boolean) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (selected) "● ${workflow.name}" else workflow.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Package: ${workflow.targetPackage} • maxRetries=${workflow.maxRetries}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Sửa kịch bản")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Xóa kịch bản")
                }
            }

            if (workflow.description.isNotBlank()) {
                Text(
                    text = workflow.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
                )
            }

            HorizontalDivider()
            Spacer(Modifier.height(6.dp))

            workflow.steps.forEachIndexed { index, step ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${index + 1}. ${step.label}",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${step.type.name} • timeout=${step.timeoutMs}ms • delay=${step.delayMs}ms",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = step.enabled,
                        onCheckedChange = { onToggleStep(step.id, it) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkflowEditDialog(
    initial: Workflow,
    toJson: (Workflow) -> String,
    parseJson: (String) -> Result<Workflow>,
    onDismiss: () -> Unit,
    onSave: (Workflow) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf(initial.name) }
    var description by remember { mutableStateOf(initial.description) }
    var targetPackage by remember { mutableStateOf(initial.targetPackage) }
    var fallbackDeepLink by remember { mutableStateOf(initial.fallbackDeepLink.orEmpty()) }
    var maxRetriesText by remember { mutableStateOf(initial.maxRetries.toString()) }
    var watchPackage by remember { mutableStateOf(initial.watchPackage) }
    var steps by remember { mutableStateOf(initial.steps) }
    var jsonText by remember { mutableStateOf(toJson(initial)) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun buildFromForm(): Workflow = initial.copy(
        name = name.trim().ifEmpty { "Kịch bản chưa đặt tên" },
        description = description.trim(),
        targetPackage = targetPackage.trim(),
        fallbackDeepLink = fallbackDeepLink.trim().ifEmpty { null },
        maxRetries = maxRetriesText.toIntOrNull()?.coerceIn(0, 20) ?: 3,
        watchPackage = watchPackage,
        steps = steps
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .heightIn(max = 680.dp)
                .imePadding(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Chỉnh sửa kịch bản",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }

                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = {
                            if (selectedTab == 1) {
                                parseJson(jsonText).onSuccess { parsed ->
                                    name = parsed.name
                                    description = parsed.description
                                    targetPackage = parsed.targetPackage
                                    fallbackDeepLink = parsed.fallbackDeepLink.orEmpty()
                                    maxRetriesText = parsed.maxRetries.toString()
                                    watchPackage = parsed.watchPackage
                                    steps = parsed.steps
                                    errorMessage = null
                                    selectedTab = 0
                                }.onFailure { err ->
                                    errorMessage = "JSON chưa hợp lệ: ${err.message}"
                                }
                            }
                        },
                        text = { Text("Biểu mẫu") }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = {
                            jsonText = toJson(buildFromForm())
                            errorMessage = null
                            selectedTab = 1
                        },
                        text = { Text("JSON") }
                    )
                }

                errorMessage?.let { err ->
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectedTab == 0) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Tên kịch bản") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = targetPackage,
                            onValueChange = { targetPackage = it },
                            label = { Text("Package mục tiêu") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = fallbackDeepLink,
                            onValueChange = { fallbackDeepLink = it },
                            label = { Text("Deep link / Intent action dự phòng (tùy chọn)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = description,
                            onValueChange = { description = it },
                            label = { Text("Mô tả") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = maxRetriesText,
                                onValueChange = { maxRetriesText = it.filter(Char::isDigit) },
                                label = { Text("maxRetries") },
                                singleLine = true,
                                modifier = Modifier.width(120.dp)
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = watchPackage,
                                    onCheckedChange = { watchPackage = it }
                                )
                                Text("Watchdog gói ứng dụng", style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Các bước (${steps.size})", fontWeight = FontWeight.SemiBold)
                            TextButton(
                                onClick = {
                                    steps = steps + WorkflowStep(
                                        id = "s_${UUID.randomUUID().toString().take(6)}",
                                        label = "Bước mới",
                                        type = StepType.CLICK,
                                        selector = NodeSelector(text = ""),
                                        timeoutMs = 8_000L,
                                        delayMs = 800L
                                    )
                                }
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Thêm bước")
                            }
                        }

                        steps.forEachIndexed { idx, step ->
                            StepEditorItem(
                                index = idx,
                                step = step,
                                onChange = { updated ->
                                    steps = steps.toMutableList().also { it[idx] = updated }
                                },
                                onRemove = {
                                    steps = steps.filterIndexed { i, _ -> i != idx }
                                }
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = jsonText,
                            onValueChange = { jsonText = it },
                            label = { Text("Cấu hình JSON kịch bản") },
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                            minLines = 14,
                            maxLines = 24,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Hủy")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (selectedTab == 1) {
                                parseJson(jsonText).onSuccess { parsed ->
                                    onSave(parsed)
                                }.onFailure { err ->
                                    errorMessage = "JSON chưa hợp lệ: ${err.message}"
                                }
                            } else {
                                val candidate = buildFromForm()
                                if (candidate.targetPackage.isBlank()) {
                                    errorMessage = "Package mục tiêu không được để trống"
                                } else {
                                    onSave(candidate)
                                }
                            }
                        }
                    ) {
                        Text("Lưu")
                    }
                }
            }
        }
    }
}

@Composable
private fun StepEditorItem(
    index: Int,
    step: WorkflowStep,
    onChange: (WorkflowStep) -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "#${index + 1} • ${step.type.name}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        val types = StepType.entries
                        val next = types[(types.indexOf(step.type) + 1) % types.size]
                        onChange(step.copy(type = next))
                    }
                ) {
                    Text("Đổi loại")
                }
                Switch(
                    checked = step.enabled,
                    onCheckedChange = { onChange(step.copy(enabled = it)) }
                )
                IconButton(onClick = onRemove) {
                    Icon(Icons.Default.Delete, contentDescription = "Xóa bước")
                }
            }

            OutlinedTextField(
                value = step.label,
                onValueChange = { onChange(step.copy(label = it)) },
                label = { Text("Nhãn bước") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (step.type == StepType.LAUNCH_APP) {
                OutlinedTextField(
                    value = step.packageName.orEmpty(),
                    onValueChange = { onChange(step.copy(packageName = it.ifBlank { null })) },
                    label = { Text("packageName") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (step.type in setOf(StepType.WAIT_FOR_ELEMENT, StepType.CLICK, StepType.INPUT_TEXT)) {
                val sel = step.selector ?: NodeSelector()
                OutlinedTextField(
                    value = sel.text.orEmpty(),
                    onValueChange = {
                        onChange(step.copy(selector = sel.copy(text = it.ifBlank { null })))
                    },
                    label = { Text("Selector text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = sel.viewId.orEmpty(),
                    onValueChange = {
                        onChange(step.copy(selector = sel.copy(viewId = it.ifBlank { null })))
                    },
                    label = { Text("Selector viewIdResourceName") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (step.type == StepType.INPUT_TEXT) {
                OutlinedTextField(
                    value = step.text.orEmpty(),
                    onValueChange = { onChange(step.copy(text = it)) },
                    label = { Text("Nội dung cần nhập") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = step.submit,
                        onCheckedChange = { onChange(step.copy(submit = it)) }
                    )
                    Text("Gửi sau khi nhập", style = MaterialTheme.typography.bodySmall)
                }
            }

            if (step.type == StepType.SCROLL) {
                OutlinedTextField(
                    value = step.repeatCount.toString(),
                    onValueChange = {
                        val count = it.filter(Char::isDigit).toIntOrNull()?.coerceIn(1, 50) ?: 1
                        onChange(step.copy(repeatCount = count))
                    },
                    label = { Text("Số lần cuộn") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
