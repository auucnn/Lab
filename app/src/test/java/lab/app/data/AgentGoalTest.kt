package lab.app.data

import lab.app.ui.ChatMessage
import lab.app.ui.ChatSession
import lab.app.ui.MessageAuthor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentGoalTest {
    @Test
    fun createAgentGoalNormalizesObjectiveAndStartsActive() {
        val goal = createAgentGoal("  Finish setup and verify tests  ", nowMillis = 123L)

        assertNotNull(goal)
        assertEquals("Finish setup and verify tests", goal!!.objective)
        assertEquals(AgentGoalStatus.Active, goal.status)
        assertEquals(123L, goal.createdAtMillis)
        assertEquals(123L, goal.updatedAtMillis)
        assertTrue(goal.isActive)
    }

    @Test
    fun createAgentGoalRejectsBlankObjective() {
        assertNull(createAgentGoal("   "))
    }

    @Test
    fun retainedAgentGoalForTurnDoesNotCreateGoalWhenMissing() {
        val goal = retainedAgentGoalForTurn(existingGoal = null)

        assertNull(goal)
    }

    @Test
    fun retainedAgentGoalForTurnKeepsExistingGoal() {
        val existing = createAgentGoal("Original objective", nowMillis = 100L)!!
            .withStatus(AgentGoalStatus.Paused, nowMillis = 200L)

        val goal = retainedAgentGoalForTurn(existingGoal = existing)

        assertEquals(existing, goal)
    }

    @Test
    fun retainedAgentGoalForTurnKeepsUnmetGoalStatuses() {
        val statuses = listOf(
            AgentGoalStatus.Blocked,
            AgentGoalStatus.UsageLimited,
            AgentGoalStatus.BudgetLimited,
        )

        statuses.forEach { status ->
            val existing = createAgentGoal("Original objective", nowMillis = 100L)!!
                .withStatus(status, nowMillis = 200L)
            val goal = retainedAgentGoalForTurn(existingGoal = existing)

            assertEquals(status.storageValue, existing, goal)
        }
    }

    @Test
    fun retainedAgentGoalForTurnDoesNotCreateNewGoalAfterTerminalStatus() {
        val completeGoal = createAgentGoal("Original objective", nowMillis = 100L)!!
            .withStatus(AgentGoalStatus.Complete, nowMillis = 200L)
        val nextGoal = retainedAgentGoalForTurn(existingGoal = completeGoal)

        assertNull(nextGoal)
    }

    @Test
    fun goalStatusUpdatesKeepObjectiveAndDetail() {
        val goal = createAgentGoal("Ship goal mode", nowMillis = 100L)!!
            .withStatus(
                status = AgentGoalStatus.Blocked,
                detail = "Needs input",
                nowMillis = 200L,
            )

        assertEquals("Ship goal mode", goal.objective)
        assertEquals(AgentGoalStatus.Blocked, goal.status)
        assertEquals("Needs input", goal.statusDetail)
        assertEquals(200L, goal.updatedAtMillis)
    }

    @Test
    fun runCheckpointTracksRecoverableActiveTurn() {
        val goal = createAgentGoal("Recover after restart", nowMillis = 100L)!!
            .withRunCheckpoint(
                runId = " turn-1 ",
                nowMillis = 200L,
            )

        assertEquals("turn-1", goal.activeRunId)
        assertEquals(200L, goal.activeRunStartedAtMillis)
        assertEquals(200L, goal.activeRunUpdatedAtMillis)
        assertEquals(200L, goal.updatedAtMillis)
        assertTrue(goal.hasActiveRunCheckpoint)
    }

    @Test
    fun runHeartbeatUpdatesRecentActivityOnlyAfterThrottle() {
        val checkpoint = createAgentGoal("Recover with live heartbeat", nowMillis = 100L)!!
            .withRunCheckpoint("turn-1", nowMillis = 200L)

        val tooSoon = checkpoint.withRunHeartbeat("turn-1", nowMillis = 4_000L)
        val updated = checkpoint.withRunHeartbeat("turn-1", nowMillis = 5_500L)
        val wrongRun = updated.withRunHeartbeat("turn-2", nowMillis = 20_000L)
        val paused = updated
            .withStatus(AgentGoalStatus.Paused, nowMillis = 21_000L)
            .withRunHeartbeat("turn-1", nowMillis = 30_000L)

        assertEquals(checkpoint, tooSoon)
        assertEquals(5_500L, updated.activeRunUpdatedAtMillis)
        assertEquals(5_500L, updated.updatedAtMillis)
        assertEquals(updated, wrongRun)
        assertEquals(0L, paused.activeRunUpdatedAtMillis)
        assertEquals(AgentGoalStatus.Paused, paused.status)
    }

    @Test
    fun recoveryFailureClearsCheckpointAndBacksOff() {
        val goal = createAgentGoal("Retry until complete", nowMillis = 100L)!!
            .withRunCheckpoint("turn-1", nowMillis = 200L)
            .withRecoveryFailure(
                error = "  stream closed before response.completed  ",
                nowMillis = 300L,
            )

        assertEquals("", goal.activeRunId)
        assertEquals(0L, goal.activeRunStartedAtMillis)
        assertEquals(0L, goal.activeRunUpdatedAtMillis)
        assertEquals(1, goal.recoveryAttemptCount)
        assertEquals("stream closed before response.completed", goal.lastRecoveryError)
        assertEquals(5_000L, resolveAgentGoalRecoveryDelayMillis(goal.recoveryAttemptCount))
    }

    @Test
    fun terminalStatusClearsRecoveryState() {
        val goal = createAgentGoal("Finish", nowMillis = 100L)!!
            .withRunCheckpoint("turn-1", nowMillis = 200L)
            .withRecoveryFailure("failed once", nowMillis = 300L)
            .withStatus(AgentGoalStatus.Complete, nowMillis = 400L)

        assertEquals(AgentGoalStatus.Complete, goal.status)
        assertEquals("", goal.activeRunId)
        assertEquals(0, goal.recoveryAttemptCount)
        assertEquals("", goal.lastRecoveryError)
    }

    @Test
    fun recoveryDelaySaturatesAtLastBackoff() {
        assertEquals(
            AgentGoalRecoveryDelayScheduleMillis.last(),
            resolveAgentGoalRecoveryDelayMillis(AgentGoalRecoveryDelayScheduleMillis.size + 10),
        )
    }

    @Test
    fun blockRequiresRepeatedRecoveryAudit() {
        val firstFailure = createAgentGoal("Never give up early", nowMillis = 100L)!!
            .withRecoveryFailure("route failed", nowMillis = 200L)
        val secondFailure = firstFailure
            .withRecoveryFailure("route failed", nowMillis = 300L)
        val thirdFailure = secondFailure
            .withRecoveryFailure("route failed", nowMillis = 400L)

        assertTrue(!firstFailure.canBlockAfterRecoveryAudit())
        assertTrue(!secondFailure.canBlockAfterRecoveryAudit())
        assertTrue(thirdFailure.canBlockAfterRecoveryAudit())
        assertTrue(thirdFailure.canBlockAfterRecoveryAudit("route failed"))
        assertTrue(!thirdFailure.canBlockAfterRecoveryAudit("different blocker"))
    }

    @Test
    fun blockedStatusUpdateRequiresExistingRecoveryAuditAndDoesNotCountToolRetries() {
        val firstFailure = createAgentGoal("Do not block from repeated tool calls", nowMillis = 100L)!!
            .withRecoveryFailure("route failed", nowMillis = 200L)

        assertNull(firstFailure.withBlockedStatusAfterRecoveryAudit("route failed", nowMillis = 250L))
        assertEquals(1, firstFailure.recoveryAttemptCount)
        assertEquals("route failed", firstFailure.lastRecoveryError)

        val thirdFailure = firstFailure
            .withRecoveryFailure("route failed", nowMillis = 300L)
            .withRecoveryFailure("route failed", nowMillis = 400L)
        val blocked = thirdFailure.withBlockedStatusAfterRecoveryAudit("route failed", nowMillis = 500L)

        assertNotNull(blocked)
        assertEquals(AgentGoalStatus.Blocked, blocked!!.status)
        assertEquals("route failed", blocked.statusDetail)
        assertEquals(0, blocked.recoveryAttemptCount)
        assertEquals("", blocked.lastRecoveryError)
        assertNull(thirdFailure.withBlockedStatusAfterRecoveryAudit("different route failed", nowMillis = 600L))
    }

    @Test
    fun recoveryAuditResetsWhenBlockerChanges() {
        val goal = createAgentGoal("Keep trying until truly blocked", nowMillis = 100L)!!
            .withRecoveryFailure("network down", nowMillis = 200L)
            .withRecoveryFailure("network down", nowMillis = 300L)
            .withRecoveryFailure("permission missing", nowMillis = 400L)

        assertEquals(1, goal.recoveryAttemptCount)
        assertEquals("permission missing", goal.lastRecoveryError)
        assertTrue(!goal.canBlockAfterRecoveryAudit())
    }

    @Test
    fun userPauseResumeAvailabilityMatchesGoalMenuSemantics() {
        val active = createAgentGoal("Ship", nowMillis = 100L)!!
        val paused = active.withStatus(AgentGoalStatus.Paused, nowMillis = 200L)
        val blocked = active.withStatus(AgentGoalStatus.Blocked, nowMillis = 200L)
        val usageLimited = active.withStatus(AgentGoalStatus.UsageLimited, nowMillis = 200L)
        val budgetLimited = active.withStatus(AgentGoalStatus.BudgetLimited, nowMillis = 200L)
        val complete = active.withStatus(AgentGoalStatus.Complete, nowMillis = 200L)

        assertTrue(active.canPauseByUser())
        assertTrue(!active.canResumeByUser())
        assertTrue(!paused.canPauseByUser())
        assertTrue(paused.canResumeByUser())
        assertTrue(blocked.canResumeByUser())
        assertTrue(usageLimited.canResumeByUser())
        assertTrue(!budgetLimited.canPauseByUser())
        assertTrue(!budgetLimited.canResumeByUser())
        assertTrue(!complete.canPauseByUser())
        assertTrue(!complete.canResumeByUser())
    }

    @Test
    fun sessionRetainedGoalForTurnKeepsGoalOffWhenMissing() {
        val session = ChatSession(
            id = "session-existing",
            title = "Existing",
            preview = "Existing",
            messages = emptyList(),
        )

        val updated = session.withRetainedGoalForTurn()

        assertEquals(session, updated)
        assertNull(updated.agentGoal)
        assertTrue(!updated.agentGoalAutoResumeEnabled)
        assertTrue(!updated.hasActiveAutoResumeGoal())
    }

    @Test
    fun sessionRetainedGoalForTurnKeepsExistingOpenGoal() {
        val existingGoal = createAgentGoal("Original", nowMillis = 100L)!!
            .withStatus(AgentGoalStatus.Paused, nowMillis = 200L)
        val session = ChatSession(
            id = "session-existing",
            title = "Existing",
            preview = "Existing",
            messages = emptyList(),
            agentGoal = existingGoal,
            agentGoalAutoResumeEnabled = false,
        )

        val updated = session.withRetainedGoalForTurn()

        assertEquals(existingGoal, updated.agentGoal)
        assertTrue(!updated.agentGoalAutoResumeEnabled)
        assertTrue(!updated.hasActiveAutoResumeGoal())
    }

    @Test
    fun interruptedGoalRecoveryKeepsGoalActiveUnlessExplicitlyPaused() {
        val activeGoal = createAgentGoal("Recover after any interruption", nowMillis = 100L)!!
        val checkpointGoal = activeGoal.withRunCheckpoint("turn-1", nowMillis = 200L)
        val checkpointSession = ChatSession(
            id = "session-checkpoint",
            title = "Goal",
            preview = "Goal",
            messages = emptyList(),
            agentGoal = checkpointGoal,
            agentGoalAutoResumeEnabled = false,
        )
        val autoResumeSession = checkpointSession.copy(
            id = "session-auto",
            agentGoal = activeGoal,
            agentGoalAutoResumeEnabled = true,
        )
        val pausedSession = checkpointSession.copy(
            agentGoal = checkpointGoal.withStatus(AgentGoalStatus.Paused, nowMillis = 300L),
            agentGoalAutoResumeEnabled = true,
        )

        assertTrue(checkpointSession.hasRecoverableGoalAfterInterruption())
        assertTrue(autoResumeSession.hasRecoverableGoalAfterInterruption())
        assertTrue(!pausedSession.hasRecoverableGoalAfterInterruption())
    }

    @Test
    fun activeAutoResumeGoalRequiresActiveGoalAndFlag() {
        val session = ChatSession(
            id = "session-1",
            title = "Goal",
            preview = "Goal",
            messages = listOf(
                ChatMessage(
                    id = "user-1",
                    author = MessageAuthor.User,
                    text = "Finish",
                )
            ),
            agentGoal = createAgentGoal("Finish", nowMillis = 100L),
            agentGoalAutoResumeEnabled = true,
        )

        assertTrue(session.hasActiveAutoResumeGoal())
        assertTrue(!session.copy(agentGoalAutoResumeEnabled = false).hasActiveAutoResumeGoal())
        assertTrue(!session.copy(agentGoal = session.agentGoal!!.withStatus(AgentGoalStatus.Complete)).hasActiveAutoResumeGoal())
    }

    @Test
    fun recoveryPromptStartsWithRequiredPhraseAndToolRule() {
        val goal = createAgentGoal("Build and verify locally", nowMillis = 100L)!!
            .withRunCheckpoint("turn-9", nowMillis = 1_000L)
            .withRunHeartbeat("turn-9", nowMillis = 7_500L)
        val prompt = buildAgentGoalRecoveryPrompt(
            goal = goal,
            trigger = AgentGoalRecoveryTrigger.Interrupted,
            recoveryCount = 2,
            previousSummary = "Process stopped",
            nowMillis = 10_000L,
        )

        assertTrue(prompt.startsWith(AgentGoalRecoveryPhrase))
        assertTrue(prompt.contains("Build and verify locally"))
        assertTrue(prompt.contains("interrupted"))
        assertTrue(prompt.contains("Process stopped"))
        assertTrue(prompt.contains("- Active run id: turn-9"))
        assertTrue(prompt.contains("- Active run started unix_ms: 1000"))
        assertTrue(prompt.contains("- Last run activity unix_ms: 7500"))
        assertTrue(prompt.contains("- Last run activity age_ms: 2500"))
        assertTrue(prompt.contains("call update_goal with status \"complete\""))
        assertTrue(prompt.contains("at least three consecutive goal turns"))
        assertTrue(prompt.contains("Goal mode is opt-in"))
        assertTrue(prompt.contains("app restarts, stream disconnects, provider failures"))
        assertTrue(prompt.contains(AgentGoalRecoveryPhrase))
    }

    @Test
    fun agentGoalContextTagEscapesObjectiveText() {
        val goal = createAgentGoal(
            objective = "Inspect <file> & never close </agent_goal>",
            nowMillis = 100L,
        )!!

        val tag = buildAgentGoalContextTag(goal)

        assertTrue(tag.contains("status=\"active\""))
        assertTrue(tag.contains("Inspect &lt;file&gt; &amp; never close &lt;/agent_goal&gt;"))
        assertTrue(!tag.contains("Inspect <file>"))
        assertTrue(!tag.contains("never close </agent_goal>"))
    }

    @Test
    fun usageAccountingMarksBudgetLimited() {
        val goal = createAgentGoal(
            objective = "Stay inside budget",
            nowMillis = 100L,
            tokenBudget = 100L,
        )!!.withTurnUsage(
            tokens = 120L,
            elapsedMillis = 1_250L,
            nowMillis = 200L,
        )

        assertEquals(AgentGoalStatus.BudgetLimited, goal.status)
        assertEquals(120L, goal.tokensUsed)
        assertEquals(2L, goal.timeUsedSeconds)
        assertEquals(0L, goal.remainingTokens)
        assertEquals("Token budget reached.", goal.statusDetail)
    }

    @Test
    fun evaluationMemoryIsNormalizedAndIncludedInContinuationPrompt() {
        val goal = createAgentGoal("Keep improving the agent", nowMillis = 100L)!!
            .withEvaluation(
                AgentGoalEvaluation(
                    outcome = " Success ",
                    summary = "Verified realtime feedback.".repeat(40),
                    completedAtMillis = 500L,
                    durationMillis = 12_345L,
                    tokenDelta = 456L,
                    toolCallCount = 3,
                    distinctToolCount = 2,
                    toolNames = listOf("bash", "bash", "runtime_action", "x".repeat(120)),
                    failureMessage = "",
                ),
                nowMillis = 600L,
            )

        val evaluation = goal.lastEvaluation
        val prompt = buildAgentGoalContinuationPrompt(goal)

        assertNotNull(evaluation)
        assertEquals("success", evaluation!!.outcome)
        assertEquals(3, evaluation.toolNames.size)
        assertEquals(80, evaluation.toolNames.last().length)
        assertEquals(600, evaluation.summary.length)
        assertTrue(prompt.contains("Last evaluation memory:"))
        assertTrue(prompt.contains("- Outcome: success"))
        assertTrue(prompt.contains("- Tool calls: 3"))
        assertTrue(prompt.contains("- Tools: bash, runtime_action"))
    }

}
