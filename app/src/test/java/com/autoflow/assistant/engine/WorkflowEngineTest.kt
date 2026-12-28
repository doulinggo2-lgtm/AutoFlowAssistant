package com.autoflow.assistant.engine

import com.autoflow.assistant.data.model.EngineState
import com.autoflow.assistant.data.model.NodeSelector
import com.autoflow.assistant.data.model.SampleWorkflows
import com.autoflow.assistant.data.model.StepType
import com.autoflow.assistant.data.model.Workflow
import com.autoflow.assistant.data.model.WorkflowStep
import com.autoflow.assistant.data.repository.LogRepository
import com.autoflow.assistant.data.repository.WorkflowRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
class WorkflowEngineTest {

    @Test
    fun workflowJsonRoundTripAndValidation() {
        val tempFile = Files.createTempFile("workflows_test", ".json").toFile()
        try {
            val repo = WorkflowRepository(tempFile)
            val sample = SampleWorkflows.defaults().first()
            val encoded = repo.toJson(sample)
            val decoded = repo.parseWorkflowJson(encoded).getOrThrow()

            assertEquals(sample.id, decoded.id)
            assertEquals(sample.targetPackage, decoded.targetPackage)
            assertEquals(sample.steps.size, decoded.steps.size)

            val invalid = repo.parseWorkflowJson("""{"id":"","name":"x","targetPackage":"a"}""")
            assertTrue(invalid.isFailure)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun executesEnabledStepsAndSkipsDisabledOnes() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val bridge = FakeBridge(targetPackage = "com.test.app")
        val logs = LogRepository()
        val engine = WorkflowEngine(
            bridgeProvider = { bridge },
            logRepository = logs,
            dispatcher = dispatcher,
            pollIntervalMs = 50L,
            recoveryDelayMs = 100L
        )

        val workflow = Workflow(
            id = "wf1",
            name = "Happy Path",
            targetPackage = "com.test.app",
            steps = listOf(
                WorkflowStep(id = "1", label = "Launch", type = StepType.LAUNCH_APP, delayMs = 50L),
                WorkflowStep(
                    id = "2",
                    label = "Disabled Click",
                    type = StepType.CLICK,
                    enabled = false,
                    selector = NodeSelector(text = "SkipMe")
                ),
                WorkflowStep(
                    id = "3",
                    label = "Wait",
                    type = StepType.WAIT_FOR_ELEMENT,
                    selector = NodeSelector(text = "Ready"),
                    delayMs = 50L
                ),
                WorkflowStep(
                    id = "4",
                    label = "Input",
                    type = StepType.INPUT_TEXT,
                    selector = NodeSelector(viewId = "com.test.app:id/search"),
                    text = "hello",
                    submit = true,
                    delayMs = 50L
                ),
                WorkflowStep(id = "5", label = "Scroll", type = StepType.SCROLL, repeatCount = 2, delayMs = 50L),
                WorkflowStep(id = "6", label = "Back", type = StepType.BACK, delayMs = 50L)
            )
        )

        engine.start(workflow)
        advanceUntilIdle()

        val snap = engine.snapshot.value
        assertEquals(EngineState.STOPPED, snap.state)
        assertTrue(snap.completed)
        assertEquals(5, snap.totalSteps)
        assertEquals(
            listOf("launch:com.test.app", "input:hello:true", "scroll", "scroll", "back"),
            bridge.actions
        )
    }

    @Test
    fun watchdogRecoversAndResumesStepWhenAppSwitchesTemporarily() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val bridge = FakeBridge(targetPackage = "com.test.app").apply {
            activePackage = "com.unexpected.app"
            restoreTargetOnLaunch = true
        }
        val engine = WorkflowEngine(
            bridgeProvider = { bridge },
            logRepository = LogRepository(),
            dispatcher = dispatcher,
            pollIntervalMs = 50L,
            recoveryDelayMs = 100L
        )

        val workflow = Workflow(
            id = "wf_recover",
            name = "Recovery Test",
            targetPackage = "com.test.app",
            maxRetries = 3,
            steps = listOf(
                WorkflowStep(
                    id = "1",
                    label = "Tap Button",
                    type = StepType.CLICK,
                    selector = NodeSelector(text = "OK"),
                    delayMs = 50L
                )
            )
        )

        engine.start(workflow)
        advanceUntilIdle()

        val snap = engine.snapshot.value
        assertTrue(snap.completed)
        assertEquals(1, bridge.launchCount)
        assertTrue(bridge.actions.contains("click:OK"))
    }

    @Test
    fun watchdogStopsSafelyAfterMaxRetries() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val bridge = FakeBridge(targetPackage = "com.test.app").apply {
            activePackage = "com.other.app"
            restoreTargetOnLaunch = false
        }
        val engine = WorkflowEngine(
            bridgeProvider = { bridge },
            logRepository = LogRepository(),
            dispatcher = dispatcher,
            pollIntervalMs = 50L,
            recoveryDelayMs = 100L
        )

        val workflow = Workflow(
            id = "wf_fail",
            name = "Retry Limit",
            targetPackage = "com.test.app",
            maxRetries = 3,
            steps = listOf(
                WorkflowStep(
                    id = "1",
                    label = "Tap Button",
                    type = StepType.CLICK,
                    selector = NodeSelector(text = "OK"),
                    timeoutMs = 150L
                )
            )
        )

        engine.start(workflow)
        advanceUntilIdle()

        val snap = engine.snapshot.value
        assertEquals(EngineState.STOPPED, snap.state)
        assertEquals(false, snap.completed)
        assertNotNull(snap.errorMessage)
        assertEquals(3, bridge.launchCount)
    }

    @Test
    fun pauseAndResumeHoldExecutionCleanly() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val bridge = FakeBridge(targetPackage = "com.test.app")
        val engine = WorkflowEngine(
            bridgeProvider = { bridge },
            logRepository = LogRepository(),
            dispatcher = dispatcher,
            pollIntervalMs = 50L,
            recoveryDelayMs = 100L
        )

        val workflow = Workflow(
            id = "wf_pause",
            name = "Pause Test",
            targetPackage = "com.test.app",
            steps = listOf(
                WorkflowStep(id = "1", label = "Launch", type = StepType.LAUNCH_APP, delayMs = 600L),
                WorkflowStep(id = "2", label = "Back", type = StepType.BACK, delayMs = 50L)
            )
        )

        engine.start(workflow)
        runCurrent()
        engine.pause()
        advanceTimeBy(1_000L)
        runCurrent()

        assertEquals(EngineState.PAUSED, engine.snapshot.value.state)
        assertEquals(listOf("launch:com.test.app"), bridge.actions)

        engine.resume()
        advanceUntilIdle()

        assertTrue(engine.snapshot.value.completed)
        assertEquals(listOf("launch:com.test.app", "back"), bridge.actions)
    }

    private class FakeBridge(targetPackage: String) : AccessibilityBridge {
        override val ownPackageName: String = "com.autoflow.assistant"
        var activePackage: String? = targetPackage
        var restoreTargetOnLaunch: Boolean = true
        var launchCount: Int = 0
        val actions = mutableListOf<String>()
        private val defaultTarget = targetPackage

        override fun isConnected(): Boolean = true
        override fun activePackageName(): String? = activePackage

        override fun launchApp(packageName: String, deepLink: String?): Boolean {
            launchCount++
            actions.add("launch:$packageName")
            if (restoreTargetOnLaunch) activePackage = defaultTarget
            return true
        }

        override fun hasElement(selector: NodeSelector, fallbacks: List<NodeSelector>): Boolean = true

        override suspend fun clickElement(selector: NodeSelector, fallbacks: List<NodeSelector>): Boolean {
            actions.add("click:${selector.text ?: selector.viewId}")
            return true
        }

        override suspend fun inputText(
            selector: NodeSelector,
            fallbacks: List<NodeSelector>,
            text: String,
            submit: Boolean,
            submitSelector: NodeSelector?
        ): Boolean {
            actions.add("input:$text:$submit")
            return true
        }

        override suspend fun scrollForward(): Boolean {
            actions.add("scroll")
            return true
        }

        override suspend fun back(): Boolean {
            actions.add("back")
            return true
        }
    }
}
