package lab.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import lab.app.ui.AttachmentKind
import lab.app.ui.AttachmentWorkspaceState
import lab.app.ui.ChatAttachment
import lab.app.ui.ChatBranchGroup
import lab.app.ui.ChatMessage
import lab.app.ui.ChatSession
import lab.app.ui.ChatToolInvocation
import lab.app.ui.MessageAuthor
import lab.app.ui.MessageDisplayKind
import lab.app.ui.ReasoningSummaryChunk
import lab.app.ui.ReasoningTrace
import lab.app.ui.syncActiveBranches
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private const val DraftSessionId = "draft"
private const val PersistedReasoningRawTextMaxChars = 12_000
private const val PersistedProviderPayloadJsonMaxChars = 120_000
private const val PersistedToolArgumentsJsonMaxChars = 24_000
private const val PersistedToolOutputJsonMaxChars = 72_000
private const val PersistedReasoningSummaryRawTextMaxChars = 4_000
private const val PersistedJsonStringValueMaxChars = 16_000

private val Context.chatDataStore by preferencesDataStore(name = "lab_chats")

data class PersistedChatState(
    val sessions: List<ChatSession> = emptyList(),
    val currentSessionId: String = DraftSessionId,
)

class ChatRepository(
    private val context: Context,
) {
    val chatState: Flow<PersistedChatState> = context.chatDataStore.data.map { preferences ->
        val sessions = parseChatSessions(preferences[SESSIONS_JSON].orEmpty())
        val storedSessionId = preferences[CURRENT_SESSION_ID] ?: DraftSessionId
        PersistedChatState(
            sessions = sessions,
            currentSessionId = storedSessionId
                .takeIf { id -> id == DraftSessionId || sessions.any { it.id == id } }
                ?: sessions.firstOrNull()?.id
                ?: DraftSessionId,
        )
    }

    suspend fun updateChatState(
        sessions: List<ChatSession>,
        currentSessionId: String,
    ) {
        context.chatDataStore.edit {
            it[SESSIONS_JSON] = serializeChatSessions(sessions)
            it[CURRENT_SESSION_ID] = currentSessionId
        }
    }

    private companion object {
        val SESSIONS_JSON = stringPreferencesKey("sessions_json")
        val CURRENT_SESSION_ID = stringPreferencesKey("current_session_id")
    }
}

internal fun parseChatSessions(rawValue: String): List<ChatSession> {
    if (rawValue.isBlank()) return emptyList()

    return runCatching {
        val sessions = JSONArray(rawValue)
        buildList {
            for (sessionIndex in 0 until sessions.length()) {
                val session = sessions.optJSONObject(sessionIndex) ?: continue
                val agentGoal = parseAgentGoal(session.optJSONObject("agentGoal"))
                add(
                    ChatSession(
                        id = session.optString("id").ifBlank { "session-$sessionIndex" },
                        title = session.optString("title"),
                        preview = session.optString("preview"),
                        hasCustomTitle = session.optBoolean("hasCustomTitle", false),
                        messages = parseMessages(session.optJSONArray("messages")),
                        selectedSkillIds = parseStringList(session.optJSONArray("selectedSkillIds")).ifEmpty {
                            parseActiveSkillContexts(session.optString("activeSkillsJson")).map { it.skillId }
                        },
                        activeSkills = parseActiveSkillContexts(session.optString("activeSkillsJson")),
                        activeMcpServerIds = parseStringList(session.optJSONArray("activeMcpServerIds")),
                        agentModeEnabled = session.optBoolean("agentModeEnabled", false),
                        agentGoal = agentGoal,
                        agentGoalAutoResumeEnabled = if (session.has("agentGoalAutoResumeEnabled")) {
                            session.optBoolean("agentGoalAutoResumeEnabled", false)
                        } else {
                            agentGoal?.isActive == true
                        },
                        selectedModelKey = session.optString("selectedModelKey"),
                    )
                )
            }
        }
    }.getOrElse { throwable ->
        listOf(corruptedChatStateSession(rawValue, throwable))
    }
}

private fun corruptedChatStateSession(
    rawValue: String,
    throwable: Throwable,
): ChatSession = ChatSession(
    id = "corrupt-chat-state-${rawValue.hashCode()}",
    title = "Chat storage needs recovery",
    preview = "Stored chat data could not be parsed.",
    hasCustomTitle = true,
    messages = listOf(
        ChatMessage(
            id = "agent-corrupt-chat-state-${rawValue.hashCode()}",
            author = MessageAuthor.Agent,
            text = "Lab could not read the stored chat history (${throwable.javaClass.simpleName}). " +
                "The app is showing this recovery placeholder instead of hiding the conversation list.",
            createdAtMillis = 0L,
        )
    ),
)

internal fun serializeChatSessions(sessions: List<ChatSession>): String =
    JSONArray().apply {
        sessions.forEach { session ->
            put(session.toJson())
        }
    }.toString()

internal fun ChatSession.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("title", title)
    put("preview", preview)
    put("hasCustomTitle", hasCustomTitle)
    put("agentModeEnabled", agentModeEnabled)
    agentGoal?.let { put("agentGoal", it.toJson()) }
    if (agentGoalAutoResumeEnabled) {
        put("agentGoalAutoResumeEnabled", true)
    }
    put("selectedModelKey", selectedModelKey)
    put("selectedSkillIds", JSONArray().apply { selectedSkillIds.forEach(::put) })
    put("messages", JSONArray().apply { syncActiveBranches(messages).forEach { put(it.toJson()) } })
    put("activeSkillsJson", serializeActiveSkillContexts(activeSkills))
    put("activeMcpServerIds", JSONArray().apply { activeMcpServerIds.forEach(::put) })
}

private fun parseAgentGoal(json: JSONObject?): AgentGoal? {
    if (json == null) return null
    val objective = normalizeAgentGoalObjective(json.optString("objective"))
    if (objective.isBlank()) return null
    return AgentGoal(
        objective = objective,
        status = AgentGoalStatus.fromStorage(json.optString("status")),
        createdAtMillis = json.optLong("createdAtMillis").takeIf { it > 0L } ?: System.currentTimeMillis(),
        updatedAtMillis = json.optLong("updatedAtMillis").takeIf { it > 0L } ?: System.currentTimeMillis(),
        tokenBudget = parsePositiveLong(json, "tokenBudget") ?: parsePositiveLong(json, "token_budget"),
        tokensUsed = parseNonNegativeLong(json, "tokensUsed") ?: parseNonNegativeLong(json, "tokens_used") ?: 0L,
        timeUsedSeconds = parseNonNegativeLong(json, "timeUsedSeconds") ?: parseNonNegativeLong(json, "time_used_seconds") ?: 0L,
        statusDetail = json.optString("statusDetail"),
        activeRunId = normalizeAgentGoalRunId(json.optString("activeRunId")),
        activeRunStartedAtMillis = json.optLong("activeRunStartedAtMillis").takeIf { it > 0L } ?: 0L,
        activeRunUpdatedAtMillis = json.optLong("activeRunUpdatedAtMillis").takeIf { it > 0L } ?: 0L,
        recoveryAttemptCount = json.optInt("recoveryAttemptCount").coerceAtLeast(0),
        lastRecoveryError = normalizeAgentGoalRecoveryError(json.optString("lastRecoveryError")),
        lastEvaluation = parseAgentGoalEvaluation(
            json.optJSONObject("lastEvaluation")
                ?: json.optJSONObject("last_evaluation"),
        ),
    )
}

private fun parseAgentGoalEvaluation(json: JSONObject?): AgentGoalEvaluation? {
    json ?: return null
    return normalizeAgentGoalEvaluation(
        AgentGoalEvaluation(
            outcome = json.optString("outcome"),
            summary = json.optString("summary"),
            completedAtMillis = parseNonNegativeLong(json, "completedAtMillis")
                ?: parseNonNegativeLong(json, "completed_at_millis")
                ?: 0L,
            durationMillis = parseNonNegativeLong(json, "durationMillis")
                ?: parseNonNegativeLong(json, "duration_millis")
                ?: 0L,
            tokenDelta = parseNonNegativeLong(json, "tokenDelta")
                ?: parseNonNegativeLong(json, "token_delta")
                ?: 0L,
            toolCallCount = json.optInt("toolCallCount", json.optInt("tool_call_count")).coerceAtLeast(0),
            distinctToolCount = json.optInt("distinctToolCount", json.optInt("distinct_tool_count")).coerceAtLeast(0),
            toolNames = parseStringArray(json.optJSONArray("toolNames") ?: json.optJSONArray("tool_names")),
            failureMessage = json.optString("failureMessage").ifBlank {
                json.optString("failure_message")
            },
        )
    )
}

private fun parsePositiveLong(json: JSONObject, key: String): Long? =
    if (json.has(key)) json.optLong(key).takeIf { it > 0L } else null

private fun parseNonNegativeLong(json: JSONObject, key: String): Long? =
    if (json.has(key)) json.optLong(key).coerceAtLeast(0L) else null

private fun AgentGoal.toJson(): JSONObject = JSONObject().apply {
    put("objective", objective)
    put("status", status.storageValue)
    put("createdAtMillis", createdAtMillis)
    put("updatedAtMillis", updatedAtMillis)
    tokenBudget?.let { put("tokenBudget", it) }
    if (tokensUsed > 0L) put("tokensUsed", tokensUsed)
    if (timeUsedSeconds > 0L) put("timeUsedSeconds", timeUsedSeconds)
    put("statusDetail", statusDetail)
    if (activeRunId.isNotBlank()) put("activeRunId", activeRunId)
    if (activeRunStartedAtMillis > 0L) put("activeRunStartedAtMillis", activeRunStartedAtMillis)
    if (activeRunUpdatedAtMillis > 0L) put("activeRunUpdatedAtMillis", activeRunUpdatedAtMillis)
    if (recoveryAttemptCount > 0) put("recoveryAttemptCount", recoveryAttemptCount)
    if (lastRecoveryError.isNotBlank()) put("lastRecoveryError", lastRecoveryError)
    lastEvaluation?.let { put("lastEvaluation", it.toJson()) }
}

private fun AgentGoalEvaluation.toJson(): JSONObject = JSONObject().apply {
    put("outcome", outcome)
    if (summary.isNotBlank()) put("summary", summary)
    if (completedAtMillis > 0L) put("completedAtMillis", completedAtMillis)
    if (durationMillis > 0L) put("durationMillis", durationMillis)
    if (tokenDelta > 0L) put("tokenDelta", tokenDelta)
    if (toolCallCount > 0) put("toolCallCount", toolCallCount)
    if (distinctToolCount > 0) put("distinctToolCount", distinctToolCount)
    if (toolNames.isNotEmpty()) {
        put("toolNames", JSONArray().apply { toolNames.forEach(::put) })
    }
    if (failureMessage.isNotBlank()) put("failureMessage", failureMessage)
}

private fun parseStringArray(json: JSONArray?): List<String> {
    json ?: return emptyList()
    return buildList {
        for (index in 0 until json.length()) {
            json.optString(index).trim().takeIf(String::isNotBlank)?.let(::add)
        }
    }
}

private fun parseMessages(messages: JSONArray?): List<ChatMessage> {
    if (messages == null) return emptyList()

    return buildList {
        for (messageIndex in 0 until messages.length()) {
            val message = messages.optJSONObject(messageIndex) ?: continue
            add(
                ChatMessage(
                    id = message.optString("id").ifBlank { "message-$messageIndex" },
                    author = if (message.optString("author") == MessageAuthor.User.name) {
                        MessageAuthor.User
                    } else {
                        MessageAuthor.Agent
                    },
                    text = message.optString("text"),
                    createdAtMillis = message.optLong("createdAtMillis").takeIf { it > 0L }
                        ?: timestampFromMessageId(message.optString("id")),
                    attachments = parseAttachments(message.optJSONArray("attachments")),
                    toolInvocations = parseToolInvocations(message.optJSONArray("toolInvocations")),
                    thoughtDurationMillis = if (message.has("thoughtDurationMillis")) {
                        message.optLong("thoughtDurationMillis")
                    } else {
                        null
                    },
                    reasoningTrace = parseReasoningTrace(message.optJSONObject("reasoningTrace")),
                    branchGroup = parseBranchGroup(message.optJSONObject("branchGroup")),
                    responseGroupId = message.optString("responseGroupId").ifBlank { null },
                    assistantActionsHidden = message.optBoolean("assistantActionsHidden"),
                    providerPayloadJson = message.optString("providerPayloadJson"),
                    displayKind = MessageDisplayKind.entries.firstOrNull {
                        it.name == message.optString("displayKind")
                    } ?: MessageDisplayKind.Standard,
                )
            )
        }
    }
}

private fun ChatMessage.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("author", author.name)
    put("text", text)
    if (createdAtMillis > 0L) {
        put("createdAtMillis", createdAtMillis)
    }
    thoughtDurationMillis?.let { put("thoughtDurationMillis", it) }
    reasoningTrace?.let { put("reasoningTrace", it.toJson()) }
    branchGroup?.let { put("branchGroup", it.toJson()) }
    responseGroupId?.let { put("responseGroupId", it) }
    if (assistantActionsHidden) {
        put("assistantActionsHidden", true)
    }
    truncatePersistedText(providerPayloadJson, PersistedProviderPayloadJsonMaxChars)
        .takeIf { it.isNotBlank() }
        ?.let { put("providerPayloadJson", it) }
    if (displayKind != MessageDisplayKind.Standard) {
        put("displayKind", displayKind.name)
    }
    put("toolInvocations", JSONArray().apply { toolInvocations.forEach { put(it.toJson()) } })
    put("attachments", JSONArray().apply { attachments.forEach { put(it.toJson()) } })
}

private fun parseBranchGroup(json: JSONObject?): ChatBranchGroup? {
    if (json == null) return null
    val branchesJson = json.optJSONArray("branches") ?: return null
    val branches = buildList {
        for (index in 0 until branchesJson.length()) {
            add(parseMessages(branchesJson.optJSONArray(index)))
        }
    }.filter { it.isNotEmpty() }
    if (branches.size <= 1) return null
    return ChatBranchGroup(
        branches = branches,
        selectedIndex = json.optInt("selectedIndex", 0).coerceIn(0, branches.lastIndex),
    )
}

private fun ChatBranchGroup.toJson(): JSONObject = JSONObject().apply {
    val safeSelectedIndex = selectedIndex.coerceIn(0, branches.lastIndex.coerceAtLeast(0))
    put("selectedIndex", safeSelectedIndex)
    put(
        "branches",
        JSONArray().apply {
            branches.forEach { branch ->
                put(JSONArray().apply { branch.forEach { put(it.toJson()) } })
            }
        },
    )
}

private fun parseAttachments(attachments: JSONArray?): List<ChatAttachment> {
    if (attachments == null) return emptyList()

    return buildList {
        for (attachmentIndex in 0 until attachments.length()) {
            val attachment = attachments.optJSONObject(attachmentIndex) ?: continue
            val mimeType = attachment.optString("mimeType")
            val workspacePath = attachment.optString("workspacePath")
            add(
                ChatAttachment(
                    id = attachment.optString("id").ifBlank { "attachment-$attachmentIndex" },
                    uri = attachment.optString("uri"),
                    name = attachment.optString("name").ifBlank { "Attachment ${attachmentIndex + 1}" },
                    mimeType = mimeType,
                    sizeBytes = if (attachment.has("sizeBytes")) attachment.optLong("sizeBytes") else null,
                    kind = AttachmentKind.fromStored(
                        value = attachment.optString("kind"),
                        mimeType = mimeType,
                    ),
                    workspacePath = workspacePath,
                    workspaceState = if (workspacePath.isBlank()) {
                        AttachmentWorkspaceState.Failed
                    } else {
                        AttachmentWorkspaceState.Ready
                    },
                    workspaceError = if (workspacePath.isBlank()) {
                        "This attachment is missing its workspace copy."
                    } else {
                        ""
                    },
                    inlineBase64 = attachment.optString("inlineBase64"),
                )
            )
        }
    }
}

private fun ChatAttachment.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("uri", uri)
    put("name", name)
    put("mimeType", mimeType)
    put("kind", kind.name)
    put("workspacePath", workspacePath)
    sizeBytes?.let { put("sizeBytes", it) }
}

private fun parseReasoningTrace(json: JSONObject?): ReasoningTrace? {
    if (json == null) return null
    val id = json.optString("id").ifBlank { "reasoning-${json.optString("startedAtMillis")}" }
    return ReasoningTrace(
        id = id,
        rawText = json.optString("rawText"),
        chunks = parseReasoningSummaryChunks(json.optJSONArray("chunks")),
        toolInvocations = parseToolInvocations(json.optJSONArray("toolInvocations")),
        latestStatusText = json.optString("latestStatusText"),
        startedAtMillis = json.optLong("startedAtMillis"),
        completedAtMillis = if (json.has("completedAtMillis")) {
            json.optLong("completedAtMillis")
        } else {
            null
        },
    )
}

private fun ReasoningTrace.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("rawText", if (hasSummary) "" else truncatePersistedText(rawText, PersistedReasoningRawTextMaxChars))
    put("latestStatusText", latestStatusText)
    put("startedAtMillis", startedAtMillis)
    completedAtMillis?.let { put("completedAtMillis", it) }
    put("chunks", JSONArray().apply { chunks.forEach { put(it.toJson()) } })
    put("toolInvocations", JSONArray().apply { toolInvocations.forEach { put(it.toJson()) } })
}

private fun parseReasoningSummaryChunks(chunks: JSONArray?): List<ReasoningSummaryChunk> {
    if (chunks == null) return emptyList()
    return buildList {
        for (index in 0 until chunks.length()) {
            val chunk = chunks.optJSONObject(index) ?: continue
            add(
                ReasoningSummaryChunk(
                    id = chunk.optString("id").ifBlank { "reasoning-summary-$index" },
                    title = chunk.optString("title"),
                    detail = chunk.optString("detail"),
                    rawText = chunk.optString("rawText"),
                    isPending = chunk.optBoolean("isPending"),
                    createdAtMillis = chunk.optLong("createdAtMillis"),
                    timelineOrder = chunk.optLong("timelineOrder"),
                )
            )
        }
    }
}

private fun ReasoningSummaryChunk.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("title", title)
    put("detail", detail)
    put(
        "rawText",
        if (title.isNotBlank() || detail.isNotBlank()) {
            ""
        } else {
            truncatePersistedText(rawText, PersistedReasoningSummaryRawTextMaxChars)
        },
    )
    put("isPending", isPending)
    put("createdAtMillis", createdAtMillis)
    put("timelineOrder", timelineOrder)
}

private fun parseToolInvocations(toolInvocations: JSONArray?): List<ChatToolInvocation> {
    if (toolInvocations == null) return emptyList()

    return buildList {
        for (toolIndex in 0 until toolInvocations.length()) {
            val toolInvocation = toolInvocations.optJSONObject(toolIndex) ?: continue
            add(
                ChatToolInvocation(
                    id = toolInvocation.optString("id").ifBlank { "tool-$toolIndex" },
                    toolName = toolInvocation.optString("toolName"),
                    argumentsJson = toolInvocation.optString("argumentsJson"),
                    outputJson = toolInvocation.optString("outputJson"),
                    isRunning = toolInvocation.optBoolean("isRunning"),
                    startedAtUptimeMillis = toolInvocation.optLong("startedAtUptimeMillis"),
                    completedAtUptimeMillis = if (toolInvocation.has("completedAtUptimeMillis")) {
                        toolInvocation.optLong("completedAtUptimeMillis")
                    } else {
                        null
                    },
                    startedAtMillis = toolInvocation.optLong("startedAtMillis"),
                    completedAtMillis = if (toolInvocation.has("completedAtMillis")) {
                        toolInvocation.optLong("completedAtMillis")
                    } else {
                        null
                    },
                    timelineOrder = toolInvocation.optLong("timelineOrder"),
                )
            )
        }
    }
}

private fun ChatToolInvocation.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("toolName", toolName)
    put("argumentsJson", truncatePersistedJson(argumentsJson, PersistedToolArgumentsJsonMaxChars))
    put("outputJson", truncatePersistedJson(outputJson, PersistedToolOutputJsonMaxChars))
    put("isRunning", isRunning)
    put("startedAtUptimeMillis", startedAtUptimeMillis)
    completedAtUptimeMillis?.let { put("completedAtUptimeMillis", it) }
    put("startedAtMillis", startedAtMillis)
    completedAtMillis?.let { put("completedAtMillis", it) }
    put("timelineOrder", timelineOrder)
}

private fun parseStringList(array: JSONArray?): List<String> {
    if (array == null) return emptyList()
    return buildList {
        for (index in 0 until array.length()) {
            val value = array.optString(index).trim()
            if (value.isNotEmpty()) {
                add(value)
            }
        }
    }
}

private fun timestampFromMessageId(messageId: String): Long {
    val timestamp = messageId.substringAfterLast('-', missingDelimiterValue = "")
    return timestamp.toLongOrNull()?.takeIf { it > 0L } ?: 0L
}

private fun truncatePersistedText(
    value: String,
    maxChars: Int,
): String {
    if (value.length <= maxChars) return value
    val omittedChars = value.length - maxChars
    return value.take(maxChars) + "\n\n[... $omittedChars characters omitted from persisted chat storage]"
}

private fun truncatePersistedJson(
    value: String,
    maxChars: Int,
): String {
    if (value.length <= maxChars) return value
    val parsed = runCatching { JSONObject(value) }.getOrNull()
    if (parsed != null) {
        val compactedText = compactPersistedJsonObject(parsed).toString()
        if (compactedText.length <= maxChars) return compactedText
    }
    return JSONObject().apply {
        put("ok", false)
        put("truncated", true)
        put("text", truncatePersistedText(value, maxChars))
    }.toString()
}

private fun compactPersistedJsonObject(json: JSONObject): JSONObject {
    val compacted = JSONObject()
    json.keys().forEach { key ->
        val value = json.opt(key)
        compacted.put(
            key,
            if (value is String) {
                truncatePersistedText(value, PersistedJsonStringValueMaxChars)
            } else {
                value
            },
        )
    }
    compacted.put("labPersistedOutputTruncated", true)
    return compacted
}
