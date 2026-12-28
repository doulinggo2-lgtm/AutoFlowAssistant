package com.autoflow.assistant.ui

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.autoflow.assistant.ui.screens.LogViewerScreen
import com.autoflow.assistant.ui.screens.OnboardingScreen
import com.autoflow.assistant.ui.screens.WorkflowEditorScreen
import com.autoflow.assistant.ui.theme.AutoFlowTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AutoFlowTheme {
                AutoFlowRoot()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutoFlowRoot(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val permissions by vm.permissions.collectAsStateWithLifecycle()
    val workflows by vm.workflows.collectAsStateWithLifecycle()
    val selectedWorkflowId by vm.selectedWorkflowId.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    val engineSnapshot by vm.engineSnapshot.collectAsStateWithLifecycle()
    val overlayRunning by vm.overlayRunning.collectAsStateWithLifecycle()
    val accessibilityConnected by vm.accessibilityConnected.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable {
        mutableIntStateOf(if (permissions.requiredGranted) 1 else 0)
    }

    // Re-check permissions immediately when returning from system Settings.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun startOverlay(workflowId: String?) {
        if (!vm.startFloatingPanel(context, workflowId)) {
            currentTab = 0
            Toast.makeText(
                context,
                "Vui lòng cấp quyền Hiển thị trên ứng dụng khác",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("AutoFlow Assistant") })
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = currentTab == 0,
                    onClick = { currentTab = 0 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Quyền") }
                )
                NavigationBarItem(
                    selected = currentTab == 1,
                    onClick = { currentTab = 1 },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                    label = { Text("Kịch bản") }
                )
                NavigationBarItem(
                    selected = currentTab == 2,
                    onClick = { currentTab = 2 },
                    icon = { Icon(Icons.Default.Info, contentDescription = null) },
                    label = { Text("Nhật ký") }
                )
            }
        }
    ) { innerPadding ->
        val contentModifier = Modifier.padding(innerPadding)
        when (currentTab) {
            0 -> OnboardingScreen(
                permissions = permissions,
                accessibilityConnected = accessibilityConnected,
                overlayRunning = overlayRunning,
                onRefresh = vm::refreshPermissions,
                onStartOverlay = { startOverlay(selectedWorkflowId) },
                onStopOverlay = { vm.stopFloatingPanel(context) },
                modifier = contentModifier
            )

            1 -> WorkflowEditorScreen(
                workflows = workflows,
                selectedWorkflowId = selectedWorkflowId,
                engineSnapshot = engineSnapshot,
                overlayRunning = overlayRunning,
                canStartOverlay = permissions.requiredGranted,
                onSelect = vm::selectWorkflow,
                onSave = vm::saveWorkflow,
                onDelete = vm::deleteWorkflow,
                onToggleStep = vm::toggleStepEnabled,
                onStartOverlay = { wfId -> startOverlay(wfId) },
                onStopOverlay = { vm.stopFloatingPanel(context) },
                toJson = vm::workflowToJson,
                parseJson = vm::parseWorkflowJson,
                modifier = contentModifier
            )

            else -> LogViewerScreen(
                logs = logs,
                formatLine = vm::formatLogLine,
                exportText = vm::exportLogsText,
                onClear = vm::clearLogs,
                modifier = contentModifier
            )
        }
    }
}
