package lab.app.ui

import lab.app.data.AgentGoal
import lab.app.data.AgentGoalEvaluation
import lab.app.data.AgentGoalStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentGoalUiStateTest {
    @Test
    fun compactGoalLabelShowsRunningBeforeAutoResume() {
        val goal = AgentGoal(objective = "Ship")

        assertEquals(
            "目标执行中",
            compactAgentGoalStatusLabel(
                goal = goal,
                autoResumeEnabled = true,
                isRunning = true,
                isChinese = true,
            ),
        )
        assertEquals(
            "Goal auto",
            compactAgentGoalStatusLabel(
                goal = goal,
                autoResumeEnabled = true,
                isRunning = false,
                isChinese = false,
            ),
        )
    }

    @Test
    fun compactGoalLabelCoversTerminalStates() {
        assertEquals(
            "Delivered",
            compactAgentGoalStatusLabel(
                goal = AgentGoal(objective = "Ship", status = AgentGoalStatus.Complete),
                autoResumeEnabled = false,
                isRunning = false,
                isChinese = false,
            ),
        )
        assertEquals(
            "目标受限",
            compactAgentGoalStatusLabel(
                goal = AgentGoal(objective = "Ship", status = AgentGoalStatus.UsageLimited),
                autoResumeEnabled = false,
                isRunning = false,
                isChinese = true,
            ),
        )
    }

    @Test
    fun autonomousAgentEmptyStateShowsOptInGoal() {
        val ui = autonomousAgentStatusUi(
            goal = null,
            isRunning = false,
            isChinese = true,
        )

        assertEquals("目标未开启", ui.title)
        assertEquals("点目标开启可恢复目标。", ui.subtitle)
        assertEquals(
            listOf("定目标", "探测", "执行", "验证", "交付"),
            ui.phases.map { it.label },
        )
        assertEquals(AutonomousAgentPhase.Goal, ui.phases.first { it.isActive }.phase)
        assertEquals(listOf("手动", "未开启", "按需"), ui.chips)
        assertFalse(ui.chips.contains("验证"))
    }

    @Test
    fun autonomousAgentRunningGoalHighlightsActionPhase() {
        val ui = autonomousAgentStatusUi(
            goal = AgentGoal(objective = "Ship"),
            isRunning = true,
            toolSlotCount = 3,
            environmentControlAvailable = true,
            isChinese = false,
        )

        assertEquals("Running", ui.title)
        assertEquals(AutonomousAgentPhase.Act, ui.phases.first { it.isActive }.phase)
        assertTrue(ui.phases.first { it.phase == AutonomousAgentPhase.Goal }.isDone)
        assertTrue(ui.chips.contains("Control"))
    }

    @Test
    fun autonomousAgentRunningWithoutGoalStaysNormalChat() {
        val ui = autonomousAgentStatusUi(
            goal = null,
            isRunning = true,
            isChinese = true,
        )

        assertEquals("正在回复", ui.title)
        assertEquals(AutonomousAgentPhase.Goal, ui.phases.first { it.isActive }.phase)
        assertEquals("普通对话；无目标。", ui.subtitle)
    }

    @Test
    fun autonomousAgentRecoveryStateIsVisible() {
        val ui = autonomousAgentStatusUi(
            goal = AgentGoal(
                objective = "Ship",
                recoveryAttemptCount = 2,
                lastRecoveryError = "stream closed",
            ),
            isRunning = false,
            isChinese = true,
        )

        assertEquals("待恢复", ui.title)
        assertEquals(AutonomousAgentPhase.Inspect, ui.phases.first { it.isActive }.phase)
        assertTrue(ui.subtitle.contains("当前真机状态"))
        assertTrue(ui.chips.contains("恢复 2"))
    }

    @Test
    fun autonomousAgentRecoveryBannerExplainsResumeBehavior() {
        val running = autonomousAgentRecoveryUi(
            goal = AgentGoal(objective = "Ship"),
            autoResumeEnabled = true,
            isRunning = true,
            isChinese = true,
        )
        val paused = autonomousAgentRecoveryUi(
            goal = AgentGoal(objective = "Ship", status = AgentGoalStatus.Paused),
            autoResumeEnabled = true,
            isRunning = false,
            isChinese = false,
        )
        val complete = autonomousAgentRecoveryUi(
            goal = AgentGoal(objective = "Ship", status = AgentGoalStatus.Complete),
            autoResumeEnabled = false,
            isRunning = false,
            isChinese = false,
        )

        assertEquals("续跑中", running.label)
        assertEquals(AutonomousAgentRecoveryTone.Active, running.tone)
        assertTrue(running.detail.contains("继续"))
        assertEquals("Paused", paused.label)
        assertEquals(AutonomousAgentRecoveryTone.Paused, paused.tone)
        assertEquals("Complete", complete.label)
        assertEquals(AutonomousAgentRecoveryTone.Complete, complete.tone)
    }

    @Test
    fun autonomousAgentCompleteGoalShowsDeliveredPhase() {
        val ui = autonomousAgentStatusUi(
            goal = AgentGoal(
                objective = "Ship",
                status = AgentGoalStatus.Complete,
            ),
            isRunning = false,
            isChinese = false,
        )

        assertEquals("Delivered", ui.title)
        assertEquals(AutonomousAgentPhase.Deliver, ui.phases.first { it.isActive }.phase)
        assertTrue(ui.phases.all { it.isDone })
    }

    @Test
    fun activeGoalShowsPauseAction() {
        val ui = agentGoalStatusUi(
            goal = AgentGoal(objective = "Ship"),
            isChinese = true,
        )

        assertEquals("执行中", ui.statusLabel)
        assertEquals("暂停", ui.primaryActionLabel)
        assertEquals(AgentGoalPrimaryAction.Pause, ui.primaryAction)
        assertTrue(ui.canEdit)
    }

    @Test
    fun terminalGoalActionsAreSpecificAndReadable() {
        val completeUi = agentGoalStatusUi(
            goal = AgentGoal(objective = "Ship", status = AgentGoalStatus.Complete),
            isChinese = true,
        )
        val blockedUi = agentGoalStatusUi(
            goal = AgentGoal(objective = "Ship", status = AgentGoalStatus.Blocked),
            isChinese = false,
        )

        assertEquals("已完成", completeUi.statusLabel)
        assertEquals("", completeUi.primaryActionLabel)
        assertEquals(null, completeUi.primaryAction)
        assertFalse(completeUi.canEdit)
        assertEquals("Blocked", blockedUi.statusLabel)
        assertEquals("Retry", blockedUi.primaryActionLabel)
        assertEquals(AgentGoalPrimaryAction.Resume, blockedUi.primaryAction)
        assertTrue(blockedUi.canEdit)
    }

    @Test
    fun goalDetailLinesExposeRecoveryState() {
        val ui = agentGoalStatusUi(
            goal = AgentGoal(
                objective = "Ship",
                status = AgentGoalStatus.Active,
                statusDetail = "recovering after interruption",
                activeRunId = "turn-42",
                activeRunStartedAtMillis = 1_000L,
                activeRunUpdatedAtMillis = 7_000L,
                recoveryAttemptCount = 2,
                lastRecoveryError = "stream closed",
            ),
            isChinese = true,
            nowMillis = 10_000L,
        )

        assertTrue(ui.detailLines.contains("状态：recovering after interruption"))
        assertTrue(ui.detailLines.contains("运行：turn-42"))
        assertTrue(ui.detailLines.contains("活动：3秒前"))
        assertTrue(ui.detailLines.contains("恢复：2"))
        assertTrue(ui.detailLines.contains("错误：stream closed"))
        assertFalse(ui.detailLines.any { line -> line.contains("/goal") })
    }

    @Test
    fun goalDetailLinesExposeEvaluationMemory() {
        val ui = agentGoalStatusUi(
            goal = AgentGoal(
                objective = "Ship",
                lastEvaluation = AgentGoalEvaluation(
                    outcome = "success",
                    summary = "Installed APK matched build hash.",
                    durationMillis = 65_000L,
                    tokenDelta = 120L,
                    toolCallCount = 5,
                    distinctToolCount = 4,
                    toolNames = listOf("gradle", "installer"),
                ),
            ),
            isChinese = true,
        )

        assertTrue(ui.detailLines.contains("结果：通过"))
        assertTrue(ui.detailLines.any { it.contains("5 工具") && it.contains("gradle, installer") })
        assertTrue(ui.detailLines.contains("说明：Installed APK matched build hash."))
    }

    @Test
    fun budgetLimitedGoalShowsUsageAndNoPrimaryAction() {
        val ui = agentGoalStatusUi(
            goal = AgentGoal(
                objective = "Ship",
                status = AgentGoalStatus.BudgetLimited,
                tokenBudget = 80_000L,
                tokensUsed = 82_000L,
            ),
            isChinese = false,
        )

        assertEquals("Budget limited", ui.statusLabel)
        assertEquals(null, ui.primaryAction)
        assertFalse(ui.canEdit)
        assertTrue(ui.detailLines.contains("Usage: 82.0K / 80.0K, 0 left"))
        assertFalse(ui.detailLines.any { line -> line.contains("/goal") })
    }

    @Test
    fun goalEditAvailabilityMatchesEditableStatesOnly() {
        val editableStatuses = listOf(
            AgentGoalStatus.Active,
            AgentGoalStatus.Paused,
            AgentGoalStatus.Blocked,
            AgentGoalStatus.UsageLimited,
        )
        val lockedStatuses = listOf(
            AgentGoalStatus.BudgetLimited,
            AgentGoalStatus.Complete,
        )

        editableStatuses.forEach { status ->
            val ui = agentGoalStatusUi(
                goal = AgentGoal(objective = "Ship", status = status),
                isChinese = false,
            )

            assertTrue(status.storageValue, ui.canEdit)
            assertFalse(status.storageValue, ui.detailLines.any { line -> line.contains("/goal") })
        }
        lockedStatuses.forEach { status ->
            val ui = agentGoalStatusUi(
                goal = AgentGoal(objective = "Ship", status = status),
                isChinese = false,
            )

            assertFalse(status.storageValue, ui.canEdit)
            assertFalse(status.storageValue, ui.detailLines.any { line -> line.contains("/goal") })
        }
    }

    @Test
    fun recoveryBannerAndMetricsExposeLiveAutonomy() {
        val goal = AgentGoal(
            objective = "Ship",
            timeUsedSeconds = 5L,
        )
        val recovery = autonomousAgentRecoveryUi(
            goal = goal,
            autoResumeEnabled = true,
            isRunning = true,
            isChinese = true,
        )
        val metrics = autonomousAgentLiveMetricsUi(
            goal = goal,
            autoResumeEnabled = true,
            isRunning = true,
            liveElapsedMillis = 70_000L,
            pendingInputCount = 2,
            toolSlotCount = 3,
            environmentControlAvailable = true,
            isChinese = false,
        )

        assertEquals("续跑中", recovery.label)
        assertEquals(AutonomousAgentRecoveryTone.Active, recovery.tone)
        assertEquals("Running", metrics.first { it.label == "Recover" }.value)
        assertEquals("1m 15s", metrics.first { it.label == "Time" }.value)
        assertEquals("2 next", metrics.first { it.label == "Queue" }.value)
        assertEquals("Control + 2 tools", metrics.first { it.label == "Tools" }.value)
    }

}
