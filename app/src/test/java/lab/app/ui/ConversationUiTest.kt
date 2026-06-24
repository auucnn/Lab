package lab.app.ui

import androidx.compose.ui.unit.dp
import lab.app.data.AgentGoal
import lab.app.data.AgentGoalStatus
import lab.app.data.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationUiTest {
    @Test
    fun modelSelectorSubtitleReflectsActiveGoalState() {
        assertEquals(
            "deepseek · 目标执行中",
            conversationModelSelectorSubtitle(
                providerName = "deepseek",
                agentGoal = AgentGoal(objective = "Ship"),
                agentGoalAutoResumeEnabled = true,
                isSending = true,
                isChinese = true,
            ),
        )
        assertEquals(
            "AnyRouter",
            conversationModelSelectorSubtitle(
                providerName = "AnyRouter",
                agentGoal = null,
                agentGoalAutoResumeEnabled = false,
                isSending = false,
                isChinese = false,
            ),
        )
    }

    @Test
    fun composerPlaceholderKeepsGoalOptInByDefault() {
        assertEquals(
            "Describe a task, or tap Goal to set an objective",
            conversationComposerPlaceholderText(
                strings = labStringsFor(AppLanguage.English),
                hasText = false,
                hasAttachments = false,
                agentGoalSet = false,
            ),
        )
    }

    @Test
    fun goalCommandHelpAndSummaryFollowSelectedLanguage() {
        val goal = AgentGoal(
            objective = "Ship Lab",
            status = AgentGoalStatus.Paused,
            timeUsedSeconds = 12L,
            tokensUsed = 34L,
            tokenBudget = 100L,
            recoveryAttemptCount = 2,
        )

        assertTrue(goalModeHelpMessage(isChinese = true).contains("目标默认关闭"))
        assertTrue(goalModeHelpMessage(isChinese = false).contains("Goal is off by default"))
        assertEquals(
            "目标已暂停：Ship Lab · 用时 12秒 · 用量 34/100，剩余 66 · 恢复 2",
            agentGoalSummaryMessage(goal, isChinese = true),
        )
        assertEquals(
            "Goal paused: Ship Lab · time 12s · tokens 34/100, left 66 · recovery 2",
            agentGoalSummaryMessage(goal, isChinese = false),
        )
    }

    @Test
    fun goalCommandParserMatchesCodexCliControlSurface() {
        assertEquals(null, parseAgentGoalCommand("goal status"))
        assertEquals(AgentGoalCommandAction.View, parseAgentGoalCommand("/goal")!!.action)
        assertEquals(AgentGoalCommandAction.Pause, parseAgentGoalCommand("/goal pause")!!.action)
        assertEquals(AgentGoalCommandAction.Resume, parseAgentGoalCommand("/goal resume")!!.action)
        assertEquals(AgentGoalCommandAction.Clear, parseAgentGoalCommand("/goal clear")!!.action)
        assertEquals(AgentGoalCommandAction.Edit, parseAgentGoalCommand("/goal edit")!!.action)
        assertEquals(null, parseAgentGoalCommand("/goal status"))
        assertEquals(null, parseAgentGoalCommand("/goal help"))
        assertEquals(AgentGoalCommandAction.Set, parseAgentGoalCommand("/goal Ship Lab")!!.action)
        assertEquals("Ship Lab", parseAgentGoalCommand("/goal Ship Lab")!!.objective)
        assertEquals("Ship Lab", parseAgentGoalCommand("/goal set Ship Lab")!!.objective)
        assertEquals("Ship Lab", parseAgentGoalCommand("/goal replace Ship Lab")!!.objective)
        assertEquals("Ship Lab", parseAgentGoalCommand("/goal new Ship Lab")!!.objective)
        assertEquals(
            "目标：\n验收：本机执行通过才交付",
            parseAgentGoalCommand("""/goal 目标：
验收：本机执行通过才交付""")!!.objective,
        )
    }

    @Test
    fun composerPlaceholderExplainsAttachmentNotes() {
        assertEquals(
            "添加上下文备注",
            conversationComposerPlaceholderText(
                strings = labStringsFor(AppLanguage.SimplifiedChinese),
                hasText = false,
                hasAttachments = true,
                agentGoalSet = false,
            ),
        )
    }

    @Test
    fun goalComposerDoesNotExposeStaticPromptTemplate() {
        val sourceFile = listOf(
            java.io.File("app/src/main/java/lab/app/ui/ConversationUi.kt"),
            java.io.File("src/main/java/lab/app/ui/ConversationUi.kt"),
        ).first { it.exists() }
        val source = sourceFile.readText()

        assertFalse(source.contains("goalComposerPromptTemplate"))
        assertFalse(source.contains("appendComposerPromptTemplate"))
        assertFalse(source.contains("/goal 目标："))
        assertFalse(source.contains("/goal Goal:"))
    }

    @Test
    fun composerPlaceholderKeepsOnlyGoalAsChoice() {
        val strings = labStringsFor(AppLanguage.SimplifiedChinese)

        assertEquals(
            "描述任务，或点目标开启",
            conversationComposerPlaceholderText(
                strings = strings,
                hasText = false,
                hasAttachments = false,
                agentGoalSet = false,
            ),
        )
        assertEquals(
            "补充目标约束或下一步",
            conversationComposerPlaceholderText(
                strings = strings,
                hasText = false,
                hasAttachments = false,
                agentGoalSet = true,
            ),
        )
    }


    @Test
    fun visibleAgentToolSlotCountFollowsEnvironmentControl() {
        assertEquals(0, visibleAgentToolSlotCount(environmentControlAvailable = false))
        assertEquals(1, visibleAgentToolSlotCount(environmentControlAvailable = true))
    }

    @Test
    fun listTopPaddingKeepsMessagesBelowTopOverlayFade() {
        assertEquals(172.dp, conversationListTopPadding(100.dp))
    }

    @Test
    fun listBottomPaddingFollowsExpandedComposerSpace() {
        assertEquals(152.dp, conversationListBottomPadding(100.dp, 24.dp))
        assertEquals(28.dp, conversationListBottomPadding(Float.NaN.dp, (-4).dp))
    }

    @Test
    fun composerMeasuredTextHeightIsBoundedBeforeLayoutConstraints() {
        assertEquals(22.dp, boundedComposerMeasuredTextHeight(Float.NaN.dp))
        assertEquals(22.dp, boundedComposerMeasuredTextHeight((-100).dp))
        assertEquals(44.dp, boundedComposerMeasuredTextHeight(44.dp))
        assertEquals(132.dp, boundedComposerMeasuredTextHeight(300_000.dp))
    }

    @Test
    fun pendingIndicatorShowsThinkingAfterBodyTextResetsForToolCall() {
        val previousBlocks = listOf(
            AssistantResponseBlock.Text(
                id = "text-1",
                text = "I will inspect the file first.",
            ),
            AssistantResponseBlock.ToolGroup(
                id = "tools-1",
                toolInvocations = listOf(
                    ChatToolInvocation(
                        id = "call-1",
                        toolName = "read",
                        argumentsJson = """{"path":"README.md"}""",
                        isRunning = true,
                    )
                ),
            ),
        )

        assertTrue(previousBlocks.any { it is AssistantResponseBlock.Text && it.text.isNotBlank() })
        assertEquals(
            PendingGenerationIndicator.Thinking,
            pendingGenerationIndicator(
                isSending = true,
                pendingAssistantText = "",
                pendingStatusText = "",
                lastVisibleMessageAuthor = MessageAuthor.User,
            ),
        )
    }

    @Test
    fun pendingIndicatorHidesThinkingWhileBodyTextIsActive() {
        assertEquals(
            PendingGenerationIndicator.None,
            pendingGenerationIndicator(
                isSending = true,
                pendingAssistantText = "Streaming body text",
                pendingStatusText = "",
                lastVisibleMessageAuthor = MessageAuthor.User,
            ),
        )
    }

    @Test
    fun pendingIndicatorHidesThinkingAfterAgentMessageAppears() {
        assertEquals(
            PendingGenerationIndicator.None,
            pendingGenerationIndicator(
                isSending = true,
                pendingAssistantText = "",
                pendingStatusText = "",
                lastVisibleMessageAuthor = MessageAuthor.Agent,
            ),
        )
    }

    @Test
    fun pendingIndicatorHidesThinkingWhilePendingWorkIsVisible() {
        assertEquals(
            PendingGenerationIndicator.None,
            pendingGenerationIndicator(
                isSending = true,
                pendingAssistantText = "",
                pendingStatusText = "",
                hasVisiblePendingWork = true,
                lastVisibleMessageAuthor = MessageAuthor.User,
            ),
        )
    }

    @Test
    fun pendingIndicatorShowsThinkingForEmptyReasoningPlaceholder() {
        assertEquals(
            PendingGenerationIndicator.Thinking,
            pendingGenerationIndicator(
                isSending = true,
                pendingAssistantText = "",
                pendingStatusText = "",
                hasVisiblePendingReasoning = hasVisibleReasoningStatus(ReasoningTrace(id = "empty")),
                lastVisibleMessageAuthor = MessageAuthor.User,
            ),
        )
    }

    @Test
    fun pendingIndicatorHidesThinkingForVisibleReasoningStatus() {
        assertEquals(
            PendingGenerationIndicator.None,
            pendingGenerationIndicator(
                isSending = true,
                pendingAssistantText = "",
                pendingStatusText = "",
                hasVisiblePendingReasoning = hasVisibleReasoningStatus(
                    ReasoningTrace(id = "reasoning", latestStatusText = "Checking"),
                ),
                lastVisibleMessageAuthor = MessageAuthor.User,
            ),
        )
    }

    @Test
    fun pendingIndicatorShowsStatusWhenStatusTextExists() {
        assertEquals(
            PendingGenerationIndicator.Status,
            pendingGenerationIndicator(
                isSending = true,
                pendingAssistantText = "Streaming body text",
                pendingStatusText = "Reconnecting...",
                lastVisibleMessageAuthor = MessageAuthor.User,
            ),
        )
    }

    @Test
    fun pendingIndicatorHidesAfterTurnEnds() {
        assertEquals(
            PendingGenerationIndicator.None,
            pendingGenerationIndicator(
                isSending = false,
                pendingAssistantText = "",
                pendingStatusText = "",
                lastVisibleMessageAuthor = MessageAuthor.Agent,
            ),
        )
    }

    @Test
    fun pendingGenerationBlockHidesCommittedTextEcho() {
        val reply = "I'm doing great, thank you for asking!"

        assertEquals(
            false,
            shouldRenderPendingGenerationBlock(
                isSending = true,
                pendingResponseBlocks = listOf(
                    AssistantResponseBlock.Text(id = "pending-text", text = reply),
                ),
                pendingToolInvocations = emptyList(),
                pendingStatusText = "",
                lastVisibleAgentText = reply,
            ),
        )
    }

    @Test
    fun pendingGenerationBlockKeepsDistinctPendingText() {
        assertEquals(
            true,
            shouldRenderPendingGenerationBlock(
                isSending = true,
                pendingResponseBlocks = listOf(
                    AssistantResponseBlock.Text(id = "pending-text", text = "Still streaming"),
                ),
                pendingToolInvocations = emptyList(),
                pendingStatusText = "",
                lastVisibleAgentText = "Previous reply",
            ),
        )
    }

    @Test
    fun reasoningTimelineKeepsSummaryAndToolsInRecordedOrder() {
        val trace = ReasoningTrace(
            id = "reasoning-1",
            chunks = listOf(
                ReasoningSummaryChunk(
                    id = "summary-1",
                    title = "Planning",
                    detail = "I am checking the input first.",
                    timelineOrder = 1,
                ),
                ReasoningSummaryChunk(
                    id = "summary-2",
                    title = "Reviewing output",
                    detail = "I should inspect the command result.",
                    timelineOrder = 3,
                ),
            ),
            toolInvocations = listOf(
                ChatToolInvocation(
                    id = "tool-1",
                    toolName = "bash",
                    argumentsJson = """{"command":"pwd"}""",
                    timelineOrder = 2,
                ),
            ),
        )

        val items = reasoningTimelineItems(trace)

        assertEquals(
            listOf("summary-1", "tool-1", "summary-2"),
            items.map { item ->
                when (item) {
                    is ReasoningTimelineItem.Summary -> item.chunk.id
                    is ReasoningTimelineItem.Tool -> item.toolInvocation.id
                }
            },
        )
    }
}
