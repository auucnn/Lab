package lab.app.ui

import lab.app.data.AgentGoal
import lab.app.data.AgentGoalEvaluation
import lab.app.data.AgentGoalStatus
import lab.app.data.canResumeByUser
import lab.app.data.canPauseByUser
import lab.app.data.lastRunActivityMillis

internal enum class AutonomousAgentPhase {
    Goal,
    Inspect,
    Act,
    Verify,
    Deliver,
}

internal data class AutonomousAgentPhaseUi(
    val phase: AutonomousAgentPhase,
    val label: String,
    val isActive: Boolean,
    val isDone: Boolean,
)

internal data class AutonomousAgentStatusUi(
    val title: String,
    val subtitle: String,
    val chips: List<String>,
    val phases: List<AutonomousAgentPhaseUi>,
)

internal enum class AutonomousAgentRecoveryTone {
    Active,
    Waiting,
    Paused,
    Complete,
    Limited,
}

internal data class AutonomousAgentRecoveryUi(
    val label: String,
    val detail: String,
    val tone: AutonomousAgentRecoveryTone,
)

internal data class AutonomousAgentMetricUi(
    val label: String,
    val value: String,
)

internal enum class AgentGoalPrimaryAction {
    Pause,
    Resume,
}

internal data class AgentGoalStatusUi(
    val statusLabel: String,
    val primaryActionLabel: String,
    val primaryAction: AgentGoalPrimaryAction?,
    val canEdit: Boolean,
    val detailLines: List<String>,
)

internal fun compactAgentGoalStatusLabel(
    goal: AgentGoal?,
    autoResumeEnabled: Boolean,
    isRunning: Boolean,
    isChinese: Boolean,
): String? {
    goal?.takeIf { it.isSet } ?: return null
    return when (goal.status) {
        AgentGoalStatus.Active -> when {
            isRunning && isChinese -> "目标执行中"
            isRunning -> "Goal running"
            autoResumeEnabled && isChinese -> "目标自恢复"
            autoResumeEnabled -> "Goal auto"
            isChinese -> "目标就绪"
            else -> "Goal ready"
        }

        AgentGoalStatus.Paused -> if (isChinese) "目标暂停" else "Goal paused"
        AgentGoalStatus.Complete -> if (isChinese) "已交付" else "Delivered"
        AgentGoalStatus.Blocked -> if (isChinese) "目标阻塞" else "Goal blocked"
        AgentGoalStatus.UsageLimited,
        AgentGoalStatus.BudgetLimited -> if (isChinese) "目标受限" else "Goal limited"
    }
}

internal fun autonomousAgentStatusUi(
    goal: AgentGoal?,
    isRunning: Boolean,
    toolSlotCount: Int = 0,
    environmentControlAvailable: Boolean = false,
    isChinese: Boolean,
): AutonomousAgentStatusUi {
    val activePhase = resolveAutonomousAgentPhase(goal, isRunning)
    val activeIndex = AutonomousAgentPhase.entries.indexOf(activePhase).coerceAtLeast(0)
    val phaseLabels = autonomousAgentPhaseLabels(isChinese)
    val phases = AutonomousAgentPhase.entries.mapIndexed { index, phase ->
        AutonomousAgentPhaseUi(
            phase = phase,
            label = phaseLabels.getValue(phase),
            isActive = phase == activePhase,
            isDone = index < activeIndex || goal?.status == AgentGoalStatus.Complete,
        )
    }
    val safeToolCount = toolSlotCount.coerceAtLeast(0)
    val recoveryCount = goal?.recoveryAttemptCount?.coerceAtLeast(0) ?: 0
    val chips = buildList {
        add(if (goal?.isSet == true) {
            if (isChinese) "目标" else "Goal"
        } else if (isChinese) "手动" else "Manual")
        add(
            if (recoveryCount > 0) {
                if (isChinese) "恢复 $recoveryCount" else "Recover $recoveryCount"
            } else {
                if (goal?.isSet == true) {
                    if (isChinese) "可恢复" else "Recover"
                } else {
                    if (isChinese) "未开启" else "Off"
                }
            }
        )
        add(
            when {
                environmentControlAvailable -> if (isChinese) "控制" else "Control"
                safeToolCount > 0 -> if (isChinese) "工具 $safeToolCount" else "$safeToolCount tools"
                else -> if (isChinese) "按需" else "On demand"
            }
        )
        if (goal?.isSet == true) {
            add(if (isChinese) "验证" else "Verify")
        }
    }
    val title = when {
        (goal == null || !goal.isSet) && isRunning -> if (isChinese) "正在回复" else "Responding"
        goal == null || !goal.isSet -> if (isChinese) "目标未开启" else "Goal off"
        goal.status == AgentGoalStatus.Complete -> if (isChinese) "已交付" else "Delivered"
        goal.status == AgentGoalStatus.Paused -> if (isChinese) "已暂停" else "Paused"
        goal.status == AgentGoalStatus.Blocked -> if (isChinese) "等待解阻" else "Waiting on blocker"
        goal.status == AgentGoalStatus.UsageLimited -> if (isChinese) "用量受限" else "Usage limited"
        goal.status == AgentGoalStatus.BudgetLimited -> if (isChinese) "预算受限" else "Budget limited"
        isRunning -> if (isChinese) "正在执行" else "Running"
        recoveryCount > 0 -> if (isChinese) "待恢复" else "Recovery ready"
        else -> if (isChinese) "目标就绪" else "Goal ready"
    }
    val subtitle = when {
        (goal == null || !goal.isSet) && isRunning -> if (isChinese) {
            "普通对话；无目标。"
        } else {
            "Chat only; no Goal."
        }
        goal == null || !goal.isSet -> if (isChinese) {
            "点目标开启可恢复目标。"
        } else {
            "Tap Goal to enable recovery."
        }
        goal.status == AgentGoalStatus.Active && isRunning -> if (isChinese) {
            "调用工具推进，失败后续跑。"
        } else {
            "Uses tools and resumes after failures."
        }
        goal.status == AgentGoalStatus.Active && recoveryCount > 0 -> if (isChinese) {
            "从当前真机状态继续。"
        } else {
            "Continues from the current device state."
        }
        goal.status == AgentGoalStatus.Active -> if (isChinese) {
            "下次发送继续同一目标。"
        } else {
            "Next turn continues this goal."
        }
        goal.status == AgentGoalStatus.Complete -> if (isChinese) {
            "已验证，可开始新目标。"
        } else {
            "Verified; start a new goal."
        }
        goal.status == AgentGoalStatus.Paused -> if (isChinese) {
            "继续后从当前状态恢复。"
        } else {
            "Resume from the current state."
        }
        else -> if (isChinese) {
            "目标和恢复记录已保留。"
        } else {
            "Goal and recovery are kept."
        }
    }
    return AutonomousAgentStatusUi(
        title = title,
        subtitle = subtitle,
        chips = chips,
        phases = phases,
    )
}

private fun resolveAutonomousAgentPhase(
    goal: AgentGoal?,
    isRunning: Boolean,
): AutonomousAgentPhase = when {
    goal?.status == AgentGoalStatus.Complete -> AutonomousAgentPhase.Deliver
    goal?.status == AgentGoalStatus.Blocked ||
        goal?.status == AgentGoalStatus.UsageLimited ||
        goal?.status == AgentGoalStatus.BudgetLimited -> AutonomousAgentPhase.Verify
    goal?.status == AgentGoalStatus.Paused -> AutonomousAgentPhase.Goal
    isRunning && goal?.isActive == true -> AutonomousAgentPhase.Act
    goal?.isActive == true -> AutonomousAgentPhase.Inspect
    else -> AutonomousAgentPhase.Goal
}

private fun autonomousAgentPhaseLabels(
    isChinese: Boolean,
): Map<AutonomousAgentPhase, String> = if (isChinese) {
    mapOf(
        AutonomousAgentPhase.Goal to "定目标",
        AutonomousAgentPhase.Inspect to "探测",
        AutonomousAgentPhase.Act to "执行",
        AutonomousAgentPhase.Verify to "验证",
        AutonomousAgentPhase.Deliver to "交付",
    )
} else {
    mapOf(
        AutonomousAgentPhase.Goal to "Goal",
        AutonomousAgentPhase.Inspect to "Inspect",
        AutonomousAgentPhase.Act to "Act",
        AutonomousAgentPhase.Verify to "Verify",
        AutonomousAgentPhase.Deliver to "Deliver",
    )
}

internal fun autonomousAgentRecoveryUi(
    goal: AgentGoal,
    autoResumeEnabled: Boolean,
    isRunning: Boolean,
    isChinese: Boolean,
): AutonomousAgentRecoveryUi {
    val canAutoRecover = goal.isActive && autoResumeEnabled
    return when {
        goal.status == AgentGoalStatus.Complete -> AutonomousAgentRecoveryUi(
            label = if (isChinese) "已完成" else "Complete",
            detail = if (isChinese) "已验证交付，可开新目标。" else "Verified and delivered.",
            tone = AutonomousAgentRecoveryTone.Complete,
        )
        goal.status == AgentGoalStatus.Paused -> AutonomousAgentRecoveryUi(
            label = if (isChinese) "已暂停" else "Paused",
            detail = if (isChinese) "继续后从当前状态恢复。" else "Resume from the current state.",
            tone = AutonomousAgentRecoveryTone.Paused,
        )
        goal.status == AgentGoalStatus.Blocked -> AutonomousAgentRecoveryUi(
            label = if (isChinese) "已阻塞" else "Blocked",
            detail = if (isChinese) "目标、上下文和恢复记录保留。" else "Goal, context, and recovery are kept.",
            tone = AutonomousAgentRecoveryTone.Limited,
        )
        goal.status == AgentGoalStatus.UsageLimited || goal.status == AgentGoalStatus.BudgetLimited -> AutonomousAgentRecoveryUi(
            label = if (isChinese) "受限" else "Limited",
            detail = if (isChinese) "解除限制后继续。" else "Continue after the limit clears.",
            tone = AutonomousAgentRecoveryTone.Limited,
        )
        isRunning && canAutoRecover -> AutonomousAgentRecoveryUi(
            label = if (isChinese) "续跑中" else "Running",
            detail = if (isChinese) "中断、断线或失败后继续。" else "Resumes after interruptions or failures.",
            tone = AutonomousAgentRecoveryTone.Active,
        )
        canAutoRecover -> AutonomousAgentRecoveryUi(
            label = if (isChinese) "自恢复" else "Auto-recover",
            detail = if (isChinese) "下一轮继续同一目标。" else "Next turn continues this goal.",
            tone = AutonomousAgentRecoveryTone.Active,
        )
        else -> AutonomousAgentRecoveryUi(
            label = if (isChinese) "待发送" else "Ready",
            detail = if (isChinese) "点目标后运行。" else "Tap Goal to run.",
            tone = AutonomousAgentRecoveryTone.Waiting,
        )
    }
}

internal fun autonomousAgentLiveMetricsUi(
    goal: AgentGoal,
    autoResumeEnabled: Boolean,
    isRunning: Boolean,
    liveElapsedMillis: Long?,
    pendingInputCount: Int,
    toolSlotCount: Int,
    environmentControlAvailable: Boolean,
    isChinese: Boolean,
): List<AutonomousAgentMetricUi> {
    val liveSeconds = if (isRunning) {
        liveElapsedMillis
            ?.coerceAtLeast(0L)
            ?.div(1_000L)
            ?: 0L
    } else {
        0L
    }
    val totalSeconds = goal.timeUsedSeconds.coerceAtLeast(0L) + liveSeconds
    val safePendingCount = pendingInputCount.coerceAtLeast(0)
    val safeToolSlotCount = toolSlotCount.coerceAtLeast(0)
    val recovery = autonomousAgentRecoveryUi(
        goal = goal,
        autoResumeEnabled = autoResumeEnabled,
        isRunning = isRunning,
        isChinese = isChinese,
    )
    return listOf(
        AutonomousAgentMetricUi(
            label = if (isChinese) "恢复" else "Recover",
            value = recovery.label,
        ),
        AutonomousAgentMetricUi(
            label = if (isChinese) "用时" else "Time",
            value = formatGoalElapsedSeconds(totalSeconds, isChinese),
        ),
        AutonomousAgentMetricUi(
            label = if (isChinese) "排队" else "Queue",
            value = when {
                safePendingCount == 0 -> if (isChinese) "无" else "Clear"
                isChinese -> "${safePendingCount} 条"
                safePendingCount == 1 -> "1 next"
                else -> "$safePendingCount next"
            },
        ),
        AutonomousAgentMetricUi(
            label = if (isChinese) "能力" else "Tools",
            value = when {
                environmentControlAvailable && safeToolSlotCount > 1 -> if (isChinese) "控制 + ${safeToolSlotCount - 1} 工具" else "Control + ${safeToolSlotCount - 1} tools"
                environmentControlAvailable -> if (isChinese) "控制" else "Control"
                safeToolSlotCount > 0 -> if (isChinese) "${safeToolSlotCount} 工具" else "$safeToolSlotCount tools"
                else -> if (isChinese) "按需" else "On demand"
            },
        ),
    )
}

internal fun agentGoalStatusUi(
    goal: AgentGoal,
    isChinese: Boolean,
    nowMillis: Long = System.currentTimeMillis(),
): AgentGoalStatusUi {
    val statusLabel = when (goal.status) {
        AgentGoalStatus.Active -> if (isChinese) "执行中" else "Active"
        AgentGoalStatus.Paused -> if (isChinese) "已暂停" else "Paused"
        AgentGoalStatus.Blocked -> if (isChinese) "已阻塞" else "Blocked"
        AgentGoalStatus.UsageLimited -> if (isChinese) "用量受限" else "Usage limited"
        AgentGoalStatus.BudgetLimited -> if (isChinese) "预算已用完" else "Budget limited"
        AgentGoalStatus.Complete -> if (isChinese) "已完成" else "Complete"
    }
    val primaryActionLabel = when {
        goal.canPauseByUser() -> if (isChinese) "暂停" else "Pause"
        goal.canResumeByUser() && goal.status == AgentGoalStatus.Blocked -> if (isChinese) "重试" else "Retry"
        goal.canResumeByUser() -> if (isChinese) "继续" else "Resume"
        else -> ""
    }
    val primaryAction = when {
        goal.canPauseByUser() -> AgentGoalPrimaryAction.Pause
        goal.canResumeByUser() -> AgentGoalPrimaryAction.Resume
        else -> null
    }
    return AgentGoalStatusUi(
        statusLabel = statusLabel,
        primaryActionLabel = primaryActionLabel,
        primaryAction = primaryAction,
        canEdit = canEditAgentGoalObjective(goal),
        detailLines = agentGoalDetailLines(goal, isChinese, nowMillis),
    )
}

internal fun agentGoalDetailLines(
    goal: AgentGoal,
    isChinese: Boolean,
    nowMillis: Long = System.currentTimeMillis(),
): List<String> = buildList {
    val usage = agentGoalUsageLine(goal, isChinese)
    if (usage.isNotBlank()) {
        add(usage)
    }
    val detail = goal.statusDetail.trim()
    if (detail.isNotBlank()) {
        add(if (isChinese) "状态：${detail.take(180)}" else "Status: ${detail.take(180)}")
    }
    goal.lastEvaluation?.let { evaluation ->
        add(agentGoalEvaluationStatusLine(evaluation.outcome, isChinese))
        add(agentGoalEvaluationMetricLine(evaluation, isChinese))
        evaluation.summary.trim().takeIf(String::isNotBlank)?.let { summary ->
            add(if (isChinese) "说明：${summary.take(180)}" else "Note: ${summary.take(180)}")
        }
        evaluation.failureMessage.trim().takeIf(String::isNotBlank)?.let { failure ->
            add(if (isChinese) "失败：${failure.take(180)}" else "Failure: ${failure.take(180)}")
        }
    }
    val runId = goal.activeRunId.trim()
    if (runId.isNotBlank()) {
        add(if (isChinese) "运行：$runId" else "Run: $runId")
    }
    goal.lastRunActivityMillis()?.let { lastActivityMillis ->
        val ageMillis = (nowMillis - lastActivityMillis).coerceAtLeast(0L)
        val ageText = formatGoalRelativeMillis(ageMillis, isChinese)
        add(if (isChinese) "活动：$ageText" else "Activity: $ageText")
    }
    if (goal.recoveryAttemptCount > 0) {
        add(
            if (isChinese) {
                "恢复：${goal.recoveryAttemptCount}"
            } else {
                "Recovery: ${goal.recoveryAttemptCount}"
            }
        )
    }
    val recoveryError = goal.lastRecoveryError.trim()
    if (recoveryError.isNotBlank()) {
        add(if (isChinese) "错误：${recoveryError.take(180)}" else "Error: ${recoveryError.take(180)}")
    }
}

private fun agentGoalEvaluationStatusLine(
    outcome: String,
    isChinese: Boolean,
): String {
    val normalized = outcome.trim().lowercase()
    val label = when (normalized) {
        "success" -> if (isChinese) "通过" else "passed"
        "failure" -> if (isChinese) "失败" else "failed"
        "validationerror" -> if (isChinese) "校验失败" else "validation failed"
        "neutral" -> if (isChinese) "中断" else "interrupted"
        else -> normalized.ifBlank { if (isChinese) "未知" else "unknown" }
    }
    return if (isChinese) "结果：$label" else "Result: $label"
}

private fun agentGoalEvaluationMetricLine(
    evaluation: AgentGoalEvaluation,
    isChinese: Boolean,
): String {
    val duration = formatGoalElapsedSeconds((evaluation.durationMillis + 999L) / 1_000L, isChinese)
    val tokenText = formatGoalTokens(evaluation.tokenDelta)
    val toolText = if (evaluation.toolNames.isNotEmpty()) {
        evaluation.toolNames.take(3).joinToString(", ")
    } else if (isChinese) {
        "无"
    } else {
        "none"
    }
    return if (isChinese) {
        "检查：${evaluation.toolCallCount} 工具 · $duration · $tokenText · $toolText"
    } else {
        "Check: ${evaluation.toolCallCount} tools · $duration · $tokenText · $toolText"
    }
}

private fun formatGoalRelativeMillis(
    ageMillis: Long,
    isChinese: Boolean,
): String {
    val seconds = (ageMillis / 1_000L).coerceAtLeast(0L)
    return when {
        seconds < 60L -> if (isChinese) "${seconds}秒前" else "${seconds}s ago"
        seconds < 3_600L -> if (isChinese) "${seconds / 60L}分钟前" else "${seconds / 60L}m ago"
        seconds < 86_400L -> if (isChinese) "${seconds / 3_600L}小时前" else "${seconds / 3_600L}h ago"
        else -> if (isChinese) "${seconds / 86_400L}天前" else "${seconds / 86_400L}d ago"
    }
}

private fun agentGoalUsageLine(
    goal: AgentGoal,
    isChinese: Boolean,
): String {
    val time = formatGoalElapsedSeconds(goal.timeUsedSeconds, isChinese)
    val tokenBudget = goal.tokenBudget
    return when {
        tokenBudget != null -> if (isChinese) {
            "用量：${formatGoalTokens(goal.tokensUsed)} / ${formatGoalTokens(tokenBudget)}，剩余 ${formatGoalTokens(goal.remainingTokens ?: 0L)}"
        } else {
            "Usage: ${formatGoalTokens(goal.tokensUsed)} / ${formatGoalTokens(tokenBudget)}, ${formatGoalTokens(goal.remainingTokens ?: 0L)} left"
        }
        goal.tokensUsed > 0L && goal.timeUsedSeconds > 0L -> if (isChinese) {
            "用量：${formatGoalTokens(goal.tokensUsed)}，用时 $time"
        } else {
            "Usage: ${formatGoalTokens(goal.tokensUsed)}, time $time"
        }
        goal.tokensUsed > 0L -> if (isChinese) {
            "用量：${formatGoalTokens(goal.tokensUsed)}"
        } else {
            "Usage: ${formatGoalTokens(goal.tokensUsed)}"
        }
        goal.timeUsedSeconds > 0L -> if (isChinese) {
            "用时：$time"
        } else {
            "Time: $time"
        }
        else -> ""
    }
}

private fun formatGoalTokens(value: Long): String {
    val safe = value.coerceAtLeast(0L)
    return when {
        safe >= 1_000_000L -> "${safe / 100_000L / 10.0}M"
        safe >= 1_000L -> "${safe / 100L / 10.0}K"
        else -> safe.toString()
    }
}

private fun formatGoalElapsedSeconds(
    seconds: Long,
    isChinese: Boolean,
): String {
    val safe = seconds.coerceAtLeast(0L)
    val hours = safe / 3_600L
    val minutes = (safe % 3_600L) / 60L
    val remainingSeconds = safe % 60L
    return when {
        hours > 0L -> if (isChinese) "${hours}小时${minutes}分" else "${hours}h ${minutes}m"
        minutes > 0L -> if (isChinese) "${minutes}分${remainingSeconds}秒" else "${minutes}m ${remainingSeconds}s"
        else -> if (isChinese) "${remainingSeconds}秒" else "${remainingSeconds}s"
    }
}
