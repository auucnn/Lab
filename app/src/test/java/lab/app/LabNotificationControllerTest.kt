package lab.app

import lab.app.data.AgentGoal
import lab.app.data.SessionExecutionState
import lab.app.data.withRecoveryFailure
import lab.app.ui.ChatSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabNotificationControllerTest {
    @Test
    fun foregroundGateSkipsDuplicateAndFastUpdates() {
        val gate = ForegroundNotificationGate(minUpdateIntervalMillis = 800L)

        assertTrue(gate.shouldPost(key = "one", nowMillis = 1_000L))
        assertFalse(gate.shouldPost(key = "one", nowMillis = 1_100L))
        assertFalse(gate.shouldPost(key = "two", nowMillis = 1_500L))
        assertTrue(gate.shouldPost(key = "two", nowMillis = 1_900L))
        assertTrue(gate.shouldPost(key = "two", nowMillis = 2_000L, force = true))
    }

    @Test
    fun foregroundKeyUsesOnlyRunningSessions() {
        val sessions = listOf(
            ChatSession(id = "b", title = "Second", preview = "", messages = emptyList()),
            ChatSession(id = "a", title = "First", preview = "", messages = emptyList()),
        )
        val executionStates = mapOf(
            "a" to SessionExecutionState(sessionId = "a", isRunning = true),
            "b" to SessionExecutionState(sessionId = "b", isRunning = false),
        )

        assertEquals(
            "a:First",
            foregroundNotificationKey(
                sessions = sessions,
                executionStates = executionStates,
            ),
        )
        assertEquals(
            "idle",
            foregroundNotificationKey(
                sessions = sessions,
                executionStates = emptyMap(),
            ),
        )
    }

    @Test
    fun foregroundKeyIncludesGoalStateAndRecoveryStatus() {
        val session = ChatSession(
            id = "goal",
            title = "Ship",
            preview = "",
            messages = emptyList(),
            agentGoal = AgentGoal(objective = "Ship")
                .withRecoveryFailure("network closed"),
            agentGoalAutoResumeEnabled = true,
        )
        val running = mapOf(
            "goal" to SessionExecutionState(
                sessionId = "goal",
                isRunning = true,
                pendingStatusText = "Recovering Goal...",
            )
        )

        assertEquals(
            "goal:Ship · Goal running · recovery 1 · Recovering Goal...",
            foregroundNotificationKey(
                sessions = listOf(session),
                executionStates = running,
            ),
        )
    }

    @Test
    fun foregroundTextShowsAutonomousGoalSummary() {
        val runningGoal = ChatSession(
            id = "goal",
            title = "Build APK",
            preview = "",
            messages = emptyList(),
            agentGoal = AgentGoal(objective = "Build APK"),
            agentGoalAutoResumeEnabled = true,
        )
        val normalTask = ChatSession(
            id = "plain",
            title = "Plain",
            preview = "",
            messages = emptyList(),
        )

        val text = foregroundNotificationText(
            sessions = listOf(runningGoal, normalTask),
            executionStates = mapOf(
                "goal" to SessionExecutionState(sessionId = "goal", isRunning = true),
                "plain" to SessionExecutionState(sessionId = "plain", isRunning = true),
            ),
        )

        assertEquals("Lab is running 2 sessions", text.title)
        assertTrue(text.body.contains("Build APK · Goal running"))
        assertTrue(text.body.contains("Plain"))
        assertTrue(text.bigText.contains("- Build APK · Goal running"))
    }

    @Test
    fun completionTextShowsGoalStatusWhenAvailable() {
        val text = completionNotificationText(
            sessionTitle = "Build APK",
            summary = "Installed and cold-started.",
            failed = false,
            goalStatusLine = "Delivered · recovery 1",
        )

        assertEquals("Lab Goal update", text.title)
        assertEquals("Build APK · Delivered · recovery 1", text.body)
        assertEquals(
            "Build APK\nDelivered · recovery 1\nInstalled and cold-started.",
            text.bigText,
        )
    }

    @Test
    fun completionTextKeepsTaskFallbackWithoutGoalStatus() {
        val success = completionNotificationText(
            sessionTitle = "",
            summary = "",
            failed = false,
        )
        val failed = completionNotificationText(
            sessionTitle = "Build APK",
            summary = "Provider failed.",
            failed = true,
            goalStatusLine = "Goal blocked",
        )

        assertEquals("Lab task finished", success.title)
        assertEquals("Untitled chat", success.body)
        assertEquals("Untitled chat", success.bigText)
        assertEquals("Lab Goal needs attention", failed.title)
        assertEquals("Build APK · Goal blocked", failed.body)
    }
}
