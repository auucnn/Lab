package lab.app.data

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionExecutionManagerGoalRecoveryPolicyTest {
    @Test
    fun pauseSessionSchedulesGoalRecoveryInsteadOfPausingGoal() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/data/SessionExecutionManager.kt",
        ).readText()

        val pauseSessionBody = source.substringAfter("fun pauseSession(sessionId: String)")
            .substringBefore("suspend fun startScheduledTask")

        assertTrue(pauseSessionBody.contains("sessionHasRecoverableActiveGoal(sessionId)"))
        assertTrue(pauseSessionBody.contains("scheduleGoalRecoveryAfterSessionInterrupt(sessionId)"))
        assertTrue(source.contains("reason = GoalRecoveryReason.Interrupted"))
        assertTrue(source.contains("Use /goal pause to stop auto-recovery"))
        assertFalse(pauseSessionBody.contains("AgentGoalStatus.Paused"))
        assertFalse(source.contains("Paused by user interrupt."))
    }

    @Test
    fun scheduledTaskDoesNotCreateGoalUnlessUserEnabledGoal() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/data/SessionExecutionManager.kt",
        ).readText()

        val scheduledBody = source.substringAfter("suspend fun startScheduledTask(task: ScheduledTask)")
            .substringBefore("private suspend fun runSession")

        assertFalse(scheduledBody.contains("withDefaultGoalForTurn("))
        assertFalse(scheduledBody.contains("objective = task.prompt"))
        assertFalse(scheduledBody.contains("agentGoalAutoResumeEnabled = true"))
        assertTrue(scheduledBody.contains("withRetainedGoalForTurn()"))
    }

    @Test
    fun systemBroadcastRescheduleAlsoTriggersGoalRecovery() {
        val root = findProjectRoot()
        val appSource = File(root, "app/src/main/java/lab/app/LabApplication.kt").readText()
        val receiverSource = File(root, "app/src/main/java/lab/app/ScheduledTaskRescheduleReceiver.kt").readText()

        val rescheduleBody = appSource.substringAfter("fun rescheduleScheduledTasks(")
            .substringBefore("private fun recoverInterruptedGoals")

        assertTrue(receiverSource.contains("context.labRuntime.rescheduleScheduledTasks(pendingResult)"))
        assertTrue(rescheduleBody.contains("scheduledTaskManager.rescheduleAll()"))
        assertTrue(rescheduleBody.contains("recoverInterruptedGoalsNow(source = \"system_broadcast\")"))
        assertTrue(appSource.contains("recoverInterruptedGoals(source = \"startup\")"))
        assertTrue(appSource.contains("sessionExecutionManager.recoverInterruptedGoals()"))
        assertTrue(appSource.contains("auto_recovery_started"))
        assertTrue(appSource.contains("auto_recovery_failed"))
    }

    @Test
    fun activeGoalRunHeartbeatIsRefreshedDuringVisibleActivity() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/data/SessionExecutionManager.kt",
        ).readText()

        assertTrue(source.contains("private fun markSessionGoalRunHeartbeat("))
        assertTrue(source.contains("goal.withRunHeartbeat("))
        assertTrue(source.contains("onToolEvent = { event ->"))
        assertTrue(source.contains("onAssistantTextDelta = { delta ->"))
        assertTrue(source.contains("onAssistantReasoningDelta = { delta ->"))
        assertTrue(source.contains("onAssistantReasoningSummaryDelta = { delta ->"))
        assertTrue(source.contains("onStreamingStatus = { status ->"))
        assertTrue(source.contains("onSkillActivated = { activeSkill ->"))
    }


    @Test
    fun foregroundReturnAlsoChecksInterruptedGoals() {
        val appSource = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/LabApplication.kt",
        ).readText()

        assertTrue(appSource.contains("recoverInterruptedGoalsWhenForegrounded()"))
        assertTrue(appSource.contains("appForegroundTracker.isForeground.collect"))
        assertTrue(appSource.contains("recoverInterruptedGoalsNow(source = \"foreground\")"))
    }

    @Test
    fun updateGoalBlockedDoesNotCountRepeatedToolCallsAsRecoveryTurns() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/data/LabAgent.kt",
        ).readText()
        val updateGoalBody = source.substringAfter("private suspend fun executeUpdateGoal")
            .substringBefore("private fun goalToolResponse")

        assertTrue(updateGoalBody.contains("withBlockedStatusAfterRecoveryAudit(blocker)"))
        assertTrue(updateGoalBody.contains("Repeated blocked calls in the same turn do not count as recovery turns"))
        assertFalse(updateGoalBody.contains("withRecoveryFailure(blocker)"))
    }

    @Test
    fun updateGoalSchemaAllowsDetailForCompletionAndBlockedAudit() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/data/LabAgent.kt",
        ).readText()

        val executeUpdateGoalBody = source.substringAfter("private suspend fun executeUpdateGoal")
            .substringBefore("private fun goalToolResponse")
        val updateGoalSchemaBody = source.substringAfter("private fun buildUpdateGoalToolDefinition")
            .substringBefore("private fun buildAgentModeToolDefinition")

        assertTrue(executeUpdateGoalBody.contains("arguments.optString(\"detail\")"))
        assertTrue(executeUpdateGoalBody.contains("arguments.optString(\"reason\")"))
        assertTrue(updateGoalSchemaBody.contains("put(\"detail\""))
        assertTrue(updateGoalSchemaBody.contains("put(\"reason\""))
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
