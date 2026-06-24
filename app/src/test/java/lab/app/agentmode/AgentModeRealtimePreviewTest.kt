package lab.app.agentmode

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentModeRealtimePreviewTest {
    @Test
    fun virtualDisplayKeepsCaptureSurfaceAndMirrorsPreviewFrames() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/agentmode/LabAgentModeShizukuService.kt",
        ).readText()

        assertTrue(source.contains("reader.setOnImageAvailableListener"))
        assertTrue(source.contains("mirrorLatestFrame"))
        assertTrue(source.contains("drawCachedFrameToPreviewLocked"))
        assertTrue(source.contains("drawPreviewPlaceholder"))
        assertTrue(source.contains("schedulePreviewRedraws"))
        assertTrue(source.contains("PreviewHeartbeatIntervalMillis"))
        assertTrue(source.contains("startPreviewHeartbeat"))
        assertTrue(source.contains("stopPreviewHeartbeat"))
        assertTrue(source.contains("previewHeartbeats"))
        assertTrue(source.contains("writeCachedFrameToFd"))
        assertTrue(source.contains("cache.lastFrameMillis > 0L"))
        assertFalse(source.contains(".setSurface("))
    }

    @Test
    fun agentModeInputIsProgrammaticAndExposesDirectGestures() {
        val root = findProjectRoot()
        val service = File(
            root,
            "app/src/main/java/lab/app/agentmode/LabAgentModeShizukuService.kt",
        ).readText()
        val aidl = File(
            root,
            "app/src/main/aidl/lab/app/agentmode/ILabAgentModeService.aidl",
        ).readText()
        val agent = File(
            root,
            "app/src/main/java/lab/app/data/LabAgent.kt",
        ).readText()

        assertFalse(service.contains("ProcessBuilder("))
        assertFalse(service.contains("runInputCommand"))
        assertFalse(service.contains("scrcpy"))
        assertFalse(service.contains("screenrecord"))
        assertFalse(service.contains("adb "))
        assertFalse(aidl.contains("runInputCommand"))
        assertTrue(aidl.contains("void longTap"))
        assertTrue(aidl.contains("void doubleTap"))
        assertTrue(service.contains("override fun longTap"))
        assertTrue(service.contains("override fun doubleTap"))
        assertTrue(agent.contains("long_tap"))
        assertTrue(agent.contains("double_tap"))
        assertTrue(agent.contains("internal input layer"))
        assertTrue(agent.contains("built-in live frame mirror"))
    }

    @Test
    fun agentModeActionsStayOnManagedVirtualDisplay() {
        val root = findProjectRoot()
        val service = File(
            root,
            "app/src/main/java/lab/app/agentmode/LabAgentModeShizukuService.kt",
        ).readText()
        val accessibility = File(
            root,
            "app/src/main/java/lab/app/runtime/LabAccessibilityService.kt",
        ).readText()
        val agent = File(
            root,
            "app/src/main/java/lab/app/data/LabAgent.kt",
        ).readText()

        assertTrue(service.contains("displayManager.createVirtualDisplay"))
        assertTrue(service.contains("options.launchDisplayId = displayId"))
        assertTrue(service.contains("ensureManagedDisplay(displayId)"))
        assertTrue(service.contains("injectMotionEvent(displayId"))
        assertTrue(service.contains("injectKeyEvent(displayId"))
        assertFalse(service.contains("Display.DEFAULT_DISPLAY"))
        assertFalse(accessibility.contains("dispatchGesture"))
        assertFalse(accessibility.contains("takeScreenshot"))
        assertFalse(accessibility.contains("rootInActiveWindow"))
        assertFalse(agent.contains("LabAccessibilityService."))
    }

    @Test
    fun composePreviewReattachesWhenDisplayIdentityChanges() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/ui/ConversationUi.kt",
        ).readText()

        assertTrue(source.contains("attachedDisplayKey"))
        assertTrue(source.contains("displayKey()"))
        assertTrue(source.contains("previewView"))
        assertTrue(source.contains("if (displayState.isActive) return@remember null"))
        assertTrue(source.contains("delay(500L)"))
        assertTrue(source.contains("if (displayState.isActive)"))
        assertTrue(source.contains("attach(view.surfaceTexture)"))
        assertTrue(source.contains("detach()"))
    }

    @Test
    fun agentModeActionsReturnScreenshotsForModelPerStep() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/data/AgentModeController.kt",
        ).readText()

        assertTrue(source.contains("\"status\" -> statusResult(settings, workspaceDirectory)"))
        assertTrue(source.contains("return captureAfterDelay(settings, workspaceDirectory, delayMillis = 0)"))
        assertTrue(source.contains("put(\"screenshot_base64\""))
        assertTrue(source.contains("put(\"screenshot_uri\", workspacePath)"))
        assertTrue(source.contains("put(\"display_active\", displayId != null)"))
        assertTrue(source.contains("put(\"last_updated_millis\", updatedAt)"))
        assertTrue(source.contains("put(\"visual_observation\", true)"))
        assertTrue(source.contains("put(\"screenshot_after_action\", true)"))
    }

    private fun findProjectRoot(): File {
        var current = File(System.getProperty("user.dir").orEmpty()).canonicalFile
        repeat(8) {
            if (File(current, "settings.gradle.kts").isFile && File(current, "app").isDirectory) {
                return current
            }
            current = current.parentFile ?: current
        }
        error("Project root not found from ${System.getProperty("user.dir")}")
    }
}
