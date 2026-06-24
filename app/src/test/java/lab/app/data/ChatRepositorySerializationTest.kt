package lab.app.data

import lab.app.ui.AttachmentKind
import lab.app.ui.ChatAttachment
import lab.app.ui.ChatMessage
import lab.app.ui.ChatSession
import lab.app.ui.ChatToolInvocation
import lab.app.ui.MessageAuthor
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatRepositorySerializationTest {
    @Test
    fun serializationDropsInlineImageBytesButKeepsWorkspacePath() {
        val serialized = serializeChatSessions(
            listOf(
                ChatSession(
                    id = "session-1",
                    title = "Image",
                    preview = "Image",
                    messages = listOf(
                        ChatMessage(
                            id = "user-1",
                            author = MessageAuthor.User,
                            text = "see attached",
                            attachments = listOf(
                                ChatAttachment(
                                    id = "attachment-1",
                                    uri = "content://image",
                                    name = "image.png",
                                    mimeType = "image/png",
                                    sizeBytes = 1_024,
                                    kind = AttachmentKind.Image,
                                    workspacePath = "/workspace/image.png",
                                    inlineBase64 = "a".repeat(120_000),
                                )
                            ),
                        )
                    ),
                )
            )
        )

        val attachment = JSONArray(serialized)
            .getJSONObject(0)
            .getJSONArray("messages")
            .getJSONObject(0)
            .getJSONArray("attachments")
            .getJSONObject(0)

        assertFalse(attachment.has("inlineBase64"))
        assertEquals("/workspace/image.png", attachment.getString("workspacePath"))
    }

    @Test
    fun serializationCompactsLargeToolOutputJson() {
        val serialized = serializeChatSessions(
            listOf(
                ChatSession(
                    id = "session-1",
                    title = "Tool",
                    preview = "Tool",
                    messages = listOf(
                        ChatMessage(
                            id = "agent-1",
                            author = MessageAuthor.Agent,
                            text = "",
                            toolInvocations = listOf(
                                ChatToolInvocation(
                                    id = "tool-1",
                                    toolName = "bash",
                                    argumentsJson = JSONObject()
                                        .put("command", "yes")
                                        .toString(),
                                    outputJson = JSONObject()
                                        .put("ok", true)
                                        .put("stdout", "x".repeat(140_000))
                                        .toString(),
                                )
                            ),
                        )
                    ),
                )
            )
        )

        val outputJson = JSONArray(serialized)
            .getJSONObject(0)
            .getJSONArray("messages")
            .getJSONObject(0)
            .getJSONArray("toolInvocations")
            .getJSONObject(0)
            .getString("outputJson")
        val output = JSONObject(outputJson)

        assertTrue(output.getBoolean("labPersistedOutputTruncated"))
        assertTrue(output.getString("stdout").length < 40_000)
    }

    @Test
    fun serializationKeepsAgentGoal() {
        val goal = createAgentGoal(
            objective = "Finish the migration and keep tests green",
            nowMillis = 123L,
        )!!.withStatus(
            status = AgentGoalStatus.Paused,
            detail = "Paused by user",
            nowMillis = 456L,
        )
        val serialized = serializeChatSessions(
            listOf(
                ChatSession(
                    id = "session-1",
                    title = "Goal",
                    preview = "Goal",
                    messages = listOf(
                        ChatMessage(
                            id = "user-1",
                            author = MessageAuthor.User,
                            text = goal.objective,
                        )
                    ),
                    agentGoal = goal,
                )
            )
        )

        val parsedSession = parseChatSessions(serialized).single()
        val parsedGoal = parsedSession.agentGoal

        assertNotNull(parsedGoal)
        assertEquals("Finish the migration and keep tests green", parsedGoal!!.objective)
        assertEquals(AgentGoalStatus.Paused, parsedGoal.status)
        assertEquals(123L, parsedGoal.createdAtMillis)
        assertEquals(456L, parsedGoal.updatedAtMillis)
        assertEquals("Paused by user", parsedGoal.statusDetail)
        assertFalse(parsedSession.agentGoalAutoResumeEnabled)
    }

    @Test
    fun activeGoalMissingAutoResumeFlagDefaultsToAutoResume() {
        val goal = createAgentGoal(
            objective = "Resume without user intervention",
            nowMillis = 100L,
        )!!
        val serialized = JSONArray().put(
            ChatSession(
                id = "session-1",
                title = "Goal",
                preview = "Goal",
                messages = listOf(
                    ChatMessage(
                        id = "user-1",
                        author = MessageAuthor.User,
                        text = goal.objective,
                    )
                ),
                agentGoal = goal,
            ).toJson().apply {
                remove("agentGoalAutoResumeEnabled")
            }
        ).toString()

        val parsedSession = parseChatSessions(serialized).single()

        assertNotNull(parsedSession.agentGoal)
        assertTrue(parsedSession.agentGoal!!.isActive)
        assertTrue(parsedSession.agentGoalAutoResumeEnabled)
    }

    @Test
    fun serializationKeepsAgentGoalRecoveryCheckpoint() {
        val goal = createAgentGoal(
            objective = "Recover the active run",
            nowMillis = 100L,
        )!!.withRunCheckpoint(
            runId = "turn-100",
            nowMillis = 200L,
        ).withRecoveryFailure(
            error = "process stopped",
            nowMillis = 300L,
        ).withRunCheckpoint(
            runId = "turn-300",
            nowMillis = 400L,
        )

        val serialized = serializeChatSessions(
            listOf(
                ChatSession(
                    id = "session-1",
                    title = "Goal",
                    preview = "Goal",
                    messages = listOf(
                        ChatMessage(
                            id = "user-1",
                            author = MessageAuthor.User,
                            text = goal.objective,
                        )
                    ),
                    agentGoal = goal,
                )
            )
        )

        val parsedGoal = parseChatSessions(serialized).single().agentGoal
        val parsedSession = parseChatSessions(serialized).single()

        assertNotNull(parsedGoal)
        assertEquals("turn-300", parsedGoal!!.activeRunId)
        assertEquals(400L, parsedGoal.activeRunStartedAtMillis)
        assertEquals(400L, parsedGoal.activeRunUpdatedAtMillis)
        assertEquals(1, parsedGoal.recoveryAttemptCount)
        assertEquals("process stopped", parsedGoal.lastRecoveryError)
        assertTrue(parsedGoal.hasActiveRunCheckpoint)
        assertTrue(parsedSession.agentGoalAutoResumeEnabled)
    }

    @Test
    fun serializationKeepsAgentGoalEvaluationMemory() {
        val goal = createAgentGoal(
            objective = "Evaluate and keep improving",
            nowMillis = 100L,
        )!!.withEvaluation(
            AgentGoalEvaluation(
                outcome = "success",
                summary = "Tests and install passed.",
                completedAtMillis = 700L,
                durationMillis = 12_000L,
                tokenDelta = 321L,
                toolCallCount = 4,
                distinctToolCount = 3,
                toolNames = listOf("bash", "gradle", "installer"),
            ),
            nowMillis = 800L,
        )

        val serialized = serializeChatSessions(
            listOf(
                ChatSession(
                    id = "session-1",
                    title = "Goal",
                    preview = "Goal",
                    messages = listOf(
                        ChatMessage(
                            id = "user-1",
                            author = MessageAuthor.User,
                            text = goal.objective,
                        )
                    ),
                    agentGoal = goal,
                )
            )
        )

        val parsedGoal = parseChatSessions(serialized).single().agentGoal
        val evaluation = parsedGoal?.lastEvaluation

        assertNotNull(evaluation)
        assertEquals("success", evaluation!!.outcome)
        assertEquals("Tests and install passed.", evaluation.summary)
        assertEquals(700L, evaluation.completedAtMillis)
        assertEquals(12_000L, evaluation.durationMillis)
        assertEquals(321L, evaluation.tokenDelta)
        assertEquals(4, evaluation.toolCallCount)
        assertEquals(3, evaluation.distinctToolCount)
        assertEquals(listOf("bash", "gradle", "installer"), evaluation.toolNames)
    }

    @Test
    fun serializationKeepsAgentGoalAutoResumeFlag() {
        val goal = createAgentGoal(
            objective = "Keep going",
            nowMillis = 100L,
        )!!
        val serialized = serializeChatSessions(
            listOf(
                ChatSession(
                    id = "session-1",
                    title = "Goal",
                    preview = "Goal",
                    messages = listOf(
                        ChatMessage(
                            id = "user-1",
                            author = MessageAuthor.User,
                            text = goal.objective,
                        )
                    ),
                    agentGoal = goal,
                    agentGoalAutoResumeEnabled = true,
                )
            )
        )

        val parsedSession = parseChatSessions(serialized).single()

        assertTrue(parsedSession.agentGoalAutoResumeEnabled)
    }
}
