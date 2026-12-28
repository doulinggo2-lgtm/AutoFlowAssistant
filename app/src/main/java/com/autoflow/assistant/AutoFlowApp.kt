package com.autoflow.assistant

import android.app.Application
import com.autoflow.assistant.data.repository.LogRepository
import com.autoflow.assistant.data.repository.WorkflowRepository
import com.autoflow.assistant.engine.WorkflowEngine
import com.autoflow.assistant.service.AutoFlowAccessibilityService
import java.io.File

class AutoFlowApp : Application() {

    lateinit var logRepository: LogRepository
        private set

    lateinit var workflowRepository: WorkflowRepository
        private set

    lateinit var workflowEngine: WorkflowEngine
        private set

    override fun onCreate() {
        super.onCreate()
        logRepository = LogRepository(File(filesDir, "logs/autoflow.log"))
        workflowRepository = WorkflowRepository(File(filesDir, "workflows.json"))
        workflowEngine = WorkflowEngine(
            bridgeProvider = { AutoFlowAccessibilityService.instance },
            logRepository = logRepository
        )
        AutoFlowAccessibilityService.onConnectionLog = { level, message ->
            logRepository.add(level, "Accessibility", message)
        }
    }
}
