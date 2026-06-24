package lab.app.ui

import lab.app.data.AgentGoal
import lab.app.data.AgentGoalStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LabViewModelGoalReplacementPolicyTest {
    @Test
    fun openGoalsRequireConfirmationBeforeReplacement() {
        val confirmStatuses = listOf(
            AgentGoalStatus.Active,
            AgentGoalStatus.Paused,
            AgentGoalStatus.Blocked,
            AgentGoalStatus.UsageLimited,
            AgentGoalStatus.BudgetLimited,
        )

        confirmStatuses.forEach { status ->
            assertTrue(
                status.storageValue,
                shouldConfirmBeforeReplacingAgentGoal(AgentGoal(objective = "Ship", status = status)),
            )
        }

        assertFalse(shouldConfirmBeforeReplacingAgentGoal(null))
        assertFalse(shouldConfirmBeforeReplacingAgentGoal(AgentGoal(objective = "Ship", status = AgentGoalStatus.Complete)))
        assertFalse(shouldConfirmBeforeReplacingAgentGoal(AgentGoal(objective = "", status = AgentGoalStatus.Active)))
    }

    @Test
    fun onlyEditableGoalStatesCanUseGoalEditFlow() {
        val editableStatuses = listOf(
            AgentGoalStatus.Active,
            AgentGoalStatus.Paused,
            AgentGoalStatus.Blocked,
            AgentGoalStatus.UsageLimited,
        )
        val nonEditableStatuses = listOf(
            AgentGoalStatus.BudgetLimited,
            AgentGoalStatus.Complete,
        )

        editableStatuses.forEach { status ->
            assertTrue(status.storageValue, canEditAgentGoalObjective(AgentGoal(objective = "Ship", status = status)))
        }
        nonEditableStatuses.forEach { status ->
            assertFalse(status.storageValue, canEditAgentGoalObjective(AgentGoal(objective = "Ship", status = status)))
        }
        assertFalse(canEditAgentGoalObjective(null))
    }

    @Test
    fun replacementCreatesFreshGoalWithoutInheritedBudgetOrUsage() {
        val oldGoal = AgentGoal(
            objective = "Old",
            status = AgentGoalStatus.Complete,
            createdAtMillis = 10L,
            updatedAtMillis = 20L,
            tokenBudget = 100L,
            tokensUsed = 90L,
            timeUsedSeconds = 30L,
            recoveryAttemptCount = 2,
            lastRecoveryError = "stream closed",
        )

        val replacement = createFreshAgentGoalReplacement("  New target  ", nowMillis = 1_000L)

        assertNotNull(replacement)
        assertEquals("Old", oldGoal.objective)
        assertEquals("New target", replacement!!.objective)
        assertEquals(AgentGoalStatus.Active, replacement.status)
        assertEquals(1_000L, replacement.createdAtMillis)
        assertEquals(1_000L, replacement.updatedAtMillis)
        assertEquals(null, replacement.tokenBudget)
        assertEquals(0L, replacement.tokensUsed)
        assertEquals(0L, replacement.timeUsedSeconds)
        assertEquals(0, replacement.recoveryAttemptCount)
        assertEquals("", replacement.lastRecoveryError)
    }

    @Test
    fun submitFlowUsesConfirmationForReplacementAndFreshGoalForConfirmedNewTarget() {
        val source = File(findProjectRoot(), "app/src/main/java/lab/app/ui/LabViewModel.kt").readText()
        val submitBody = source.substringAfter("private fun submitCurrentMessage(")
            .substringBefore("private fun buildTitleGenerationInput(")

        assertTrue(submitBody.contains("isEditingCurrentAgentGoal(snapshot)"))
        assertTrue(submitBody.contains("confirmGoalReplacementIfNeeded(currentGoal, content)"))
        assertTrue(submitBody.contains("createFreshAgentGoalReplacement(content, now)"))
        assertFalse(submitBody.contains("updateCurrentAgentGoalObjective(content)\n            clearDraftAfterCommand()\n            return\n        }\n        if (isCompactCommand(content))"))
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
