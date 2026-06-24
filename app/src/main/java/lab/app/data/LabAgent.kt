package lab.app.data

import android.os.SystemClock
import lab.app.termux.TermuxBashTool
import lab.app.termux.TermuxFilesystemTool
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private const val MaxAnalyzeImageBytes = 5 * 1024 * 1024
private const val MaxSkillResourceBytes = 1024 * 1024
private const val DefaultSkillResourceMaxChars = 20_000
private const val MaxSleepDurationMillis = 10 * 60 * 1000L

private data class RuntimeGuiCapture(
    val ok: Boolean,
    val reason: String,
    val gui: JSONObject,
    val artifacts: JSONArray = JSONArray(),
    val screenshotBase64: String = "",
    val screenshotMimeType: String = "",
)

private data class RuntimeWebPageState(
    val requestUrl: String,
    val finalUrl: String,
    val title: String,
    val contentType: String,
    val statusCode: Int,
    val requestMethod: String,
    val text: String,
    val links: List<FetchedWebLink>,
    val forms: List<FetchedWebForm>,
    val truncated: Boolean,
    val updatedAtMillis: Long,
    val snapshotUri: String = "",
    val screenshotUri: String = "",
    val screenshotBase64: String = "",
    val screenshotMimeType: String = "",
    val engine: String = "okhttp_jsoup",
    val renderedBrowser: Boolean = false,
    val playwright: Boolean = false,
    val javascriptExecution: Boolean = false,
)

private data class RuntimeWebArtifacts(
    val ok: Boolean,
    val reason: String,
    val page: RuntimeWebPageState,
    val artifacts: JSONArray,
)

private data class RuntimeSshBinding(
    val arguments: JSONObject,
)

private data class RuntimeFtpBinding(
    val arguments: JSONObject,
)

private data class RuntimeSshTtyOpenResult(
    val ttyId: String,
    val output: JSONObject,
)

internal fun shouldForceLabToolUseForText(latestUserText: String): Boolean {
    val normalized = latestUserText.lowercase()
    if (normalized.isBlank()) return false

    return listOf(
        "bash",
        "shell",
        "ssh",
        "sftp",
        "ftp",
        "scp",
        "remote machine",
        "remote server",
        "shell",
        "termux",
        "terminal",
        "run pwd",
        "run ls",
        "run cat",
        "execute ",
        "command ",
        "read ",
        "open file",
        "edit file",
        "modify file",
        "write file",
        "create file",
        "overwrite file",
        "grep ",
        "search files",
        "find file",
        "list directory",
        "analyze image",
        "inspect image",
        "search the web",
        "search web",
        "browse the web",
        "browse web",
        "look up online",
        "fetch url",
        "web url",
        "tavily",
        "https://",
        "http://",
        "本机执行",
        "真机",
        "执行",
        "命令",
        "终端",
        "读取",
        "读文件",
        "打开文件",
        "编辑",
        "修改",
        "写入",
        "创建文件",
        "搜索文件",
        "查找文件",
        "列出目录",
        "分析图片",
        "检查图片",
        "联网搜索",
        "搜索网页",
        "网页",
        "网址",
        "远程机器",
        "远程服务器",
        "连接远程",
        "编译",
        "打包",
        "安装",
        "验证",
    ).any(normalized::contains)
}

fun systemInstructionsForProvider(settings: AppSettings): String = settings.systemPrompt

internal fun buildLabModelInstructions(
    systemPrompt: String,
    activeSkills: List<ActiveSkillContext> = emptyList(),
    agentGoal: AgentGoal? = null,
): String = buildString {
    fun appendSection(text: String) {
        val cleaned = text.trim()
        if (cleaned.isBlank()) return
        if (isNotEmpty()) append("\n\n")
        append(cleaned)
    }

    appendSection(systemPrompt)

    agentGoal
        ?.takeIf { it.objective.isNotBlank() }
        ?.let { goal -> appendSection(buildLabGoalInstructionSection(goal)) }

    if (activeSkills.isNotEmpty()) {
        appendSection(buildActiveSkillInstructionSection(activeSkills))
    }
}

private fun buildLabGoalInstructionSection(goal: AgentGoal): String = buildString {
    append("Goal mode is enabled for this chat because the user selected Goal or used /goal. ")
    append("The goal text is a persistent objective and the completion criteria for this larger task. ")
    append("Continue autonomously with all safe authorized tools until verified complete, paused, cleared, budget-limited, or strictly blocked. ")
    when (goal.status) {
        AgentGoalStatus.Active -> append(buildAgentGoalContinuationPrompt(goal))
        AgentGoalStatus.Paused -> append(
            "This goal is paused. Keep it in mind as saved context, but do not actively pursue it unless the user resumes it or explicitly asks for goal-related work."
        )
        AgentGoalStatus.Blocked -> append(
            "This goal is marked blocked. Explain the blocker only if relevant, and do not keep retrying the same blocked path without new user input."
        )
        AgentGoalStatus.UsageLimited -> append(
            "This goal is usage-limited. Do not keep retrying the same provider route until the user resumes it or usage availability changes."
        )
        AgentGoalStatus.BudgetLimited -> append(buildAgentGoalBudgetLimitPrompt(goal))
        AgentGoalStatus.Complete -> append(
            "This goal is already marked complete. Do not reopen it unless the user asks to resume or edit it."
        )
    }
    append("\n")
    append(buildAgentGoalContextTag(goal))
}

private fun buildActiveSkillInstructionSection(activeSkills: List<ActiveSkillContext>): String = buildString {
    append("The following Agent Skills are already active for this chat session and must remain in effect:")
    activeSkills.forEach { skill ->
        append("\n<active_skill name=\"")
        append(skill.name.replace("\"", "'"))
        append("\">")
        if (skill.description.isNotBlank()) {
            append("\n<description>")
            append(skill.description)
            append("</description>")
        }
        if (skill.compatibility.isNotBlank()) {
            append("\n<compatibility>")
            append(skill.compatibility)
            append("</compatibility>")
        }
        if (skill.allowedTools.isNotEmpty()) {
            append("\n<allowed_tools>")
            skill.allowedTools.forEach { tool ->
                append("\n- ")
                append(tool)
            }
            append("\n</allowed_tools>")
        }
        append("\n<skill_root>")
        append(skill.skillRootPath)
        append("</skill_root>")
        if (skill.resourceEntries.isNotEmpty()) {
            append("\n<resources>")
            skill.resourceEntries.forEach { resource ->
                append("\n- ")
                append(resource.relativePath)
                append(" (")
                append(resource.kind.storageValue)
                append(')')
            }
            append("\n</resources>")
            append("\nUse read_skill_resource to read only the specific bundled files needed for the task.")
        }
        append("\n<instructions>\n")
        append(skill.bodyMarkdown)
        append("\n</instructions>")
        append("\n</active_skill>")
    }
}

data class LabAgentTurnResult(
    val assistantText: String,
    val tokenUsage: LlmTokenUsage? = null,
)

class LabAgent(
    private val client: OpenAiCompatibleClient,
    private val bashTool: TermuxBashTool,
    private val workspaceFileBridge: WorkspaceFileBridge,
    private val agentModeController: AgentModeController,
    private val skillManager: AgentSkillManager,
    private val mcpClientManager: McpClientManager,
    private val webToolsClient: WebToolsClient,
    private val renderedWebToolsClient: RenderedWebToolsClient? = null,
    private val selfManagementTool: LabSelfManagementTool,
    private val sshTool: LabSshTool = LabSshTool(),
    private val ftpTool: LabFtpTool = LabFtpTool(),
    private val diagnosticLogger: LabDiagnosticLogger = LabDiagnosticLogger.NoOp,
    private val onParallelToolCallsUnsupported: suspend (String) -> Unit = {},
) {
    private val filesystemTool = TermuxFilesystemTool(bashTool)
    private val rawRuntimeSessionStore = RawAgentRuntimeSessionStore()
    private val runtimeWebSessions = ConcurrentHashMap<String, RuntimeWebPageState>()
    private val runtimeWebClients = ConcurrentHashMap<String, WebToolsClient>()
    private val runtimeGuiSnapshots = ConcurrentHashMap<String, JSONObject>()
    private val runtimeSshBindings = ConcurrentHashMap<String, RuntimeSshBinding>()
    private val runtimeSshTtyIds = ConcurrentHashMap<String, String>()
    private val runtimeSshSnapshots = ConcurrentHashMap<String, JSONObject>()
    private val runtimeFtpBindings = ConcurrentHashMap<String, RuntimeFtpBinding>()

    suspend fun runTurn(
        settings: AppSettings,
        messages: List<LlmMessage>,
        workspaceDirectory: String,
        availableSkills: List<InstalledSkill> = emptyList(),
        activeSkills: List<ActiveSkillContext> = emptyList(),
        mcpToolBindings: List<McpToolBinding> = emptyList(),
        agentModeEnabled: Boolean = false,
        agentGoal: AgentGoal? = null,
        providerConfigs: List<LlmProviderConfig> = emptyList(),
        onToolEvent: suspend (AgentToolEvent) -> Unit = {},
        onAssistantTextDelta: suspend (String) -> Unit = {},
        onAssistantReasoningDelta: suspend (String) -> Unit = {},
        onAssistantReasoningSummaryDelta: suspend (String) -> Unit = {},
        onAssistantTextReset: suspend () -> Unit = {},
        onStreamingStatus: suspend (StreamingStatus?) -> Unit = {},
        onSkillActivated: suspend (ActiveSkillContext) -> Unit = {},
        onGoalUpdated: suspend (AgentGoal?) -> Unit = {},
        pollInjectedUserMessages: suspend () -> List<LlmMessage> = { emptyList() },
    ): Result<LabAgentTurnResult> {
        diagnosticLogger.event(
            category = "agent",
            event = "turn_start",
            details = mapOf(
                "provider" to settings.provider.storageValue,
                "model" to settings.modelId,
                "base_url" to DiagnosticRedactor.sanitizedBaseUrl(settings.baseUrl),
                "message_count" to messages.size,
                "available_skill_count" to availableSkills.size,
                "active_skill_count" to activeSkills.size,
                "mcp_tool_count" to mcpToolBindings.size,
                "agent_mode_enabled" to agentModeEnabled,
                "agent_goal_status" to (agentGoal?.status?.storageValue ?: "none"),
            ),
        )
        return try {
        val conversation = client.buildConversation(
            settings = settings,
            messages = messages,
        ).toMutableList()
        val resolvedAvailableSkills = availableSkills
            .filter { it.isEnabled }
            .sortedBy { it.name.lowercase() }
        val resolvedActiveSkills = activeSkills.toMutableList()
        val goalReference = AtomicReference(agentGoal)
        val useBasicToolCompatibility = settings.basicFunctionCallingCompatibilityMode
        val baseTools = buildList {
            add(buildReadToolDefinition())
            add(buildEditToolDefinition())
            add(buildWriteToolDefinition())
            add(buildGrepToolDefinition())
            add(buildFindToolDefinition())
            add(buildLsToolDefinition())
            add(buildBashToolDefinition())
            add(buildFetchBashOutputToolDefinition())
            add(buildKillBashToolDefinition())
            add(buildGetTimeToolDefinition())
            add(buildSleepToolDefinition())
            add(buildAnalyzeImageToolDefinition())
            add(buildTavilySearchToolDefinition())
            add(RawAgentRuntimeStandard.runtimeActionToolDefinition())
            addAll(selfManagementTool.toolDefinitions())
            add(buildGetGoalToolDefinition())
            add(buildCreateGoalToolDefinition())
            add(buildUpdateGoalToolDefinition())
            if (useBasicToolCompatibility) {
                add(sshTool.toolDefinition())
                add(ftpTool.toolDefinition())
                add(buildFetchWebUrlToolDefinition())
                if (agentModeEnabled) add(buildAgentModeToolDefinition())
            }
        }
        val hasMcpCatalog = mcpToolBindings.isNotEmpty() ||
            mcpClientManager.snapshots().any { it.resources.isNotEmpty() || it.prompts.isNotEmpty() }
        val exposeNamespacedMcpTools =
            !useBasicToolCompatibility &&
            settings.provider in setOf(
                LlmProvider.OpenAiResponses,
                LlmProvider.OpenAiCompatible,
                LlmProvider.GrokChat,
                LlmProvider.DeepSeekChat,
                LlmProvider.AnyRouter,
            ) && mcpToolBindings.isNotEmpty()
        var lastAssistantText = ""
        var tokenUsage: LlmTokenUsage? = null
        var lastVisualScreenshotMessageIndex: Int? = null
        val latestUserText = messages.lastOrNull { it.role == "user" }
            ?.contentParts
            ?.filterIsInstance<LlmTextPart>()
            ?.joinToString("\n") { it.text }
            .orEmpty()
        val initialToolChoice = if (shouldForceToolUse(latestUserText)) "required" else "auto"
        val parallelToolCallSupportKey = settings.parallelToolCallSupportKey()
        var parallelToolCallsEnabled = settings.supportsNativeParallelToolCallsForActiveModel()

        var round = 0
        while (true) {
            val injectedMessages = pollInjectedUserMessages()
            if (injectedMessages.isNotEmpty()) {
                lastAssistantText = ""
                conversation += client.buildConversation(
                    settings = settings,
                    messages = injectedMessages,
                )
            }
            val systemPrompt = buildAgentInstructions(
                systemPrompt = LabSystemInstructions.expandDynamicPlaceholders(systemInstructionsForProvider(settings)),
                activeSkills = resolvedActiveSkills,
                agentGoal = goalReference.get(),
            )
            val tools = buildList {
                addAll(baseTools)
                if (!parallelToolCallsEnabled && !useBasicToolCompatibility) {
                    add(buildRunToolBatchToolDefinition())
                }
                if (resolvedAvailableSkills.isNotEmpty()) {
                    add(buildActivateSkillToolDefinition())
                }
                if (resolvedAvailableSkills.isNotEmpty() || resolvedActiveSkills.isNotEmpty()) {
                    add(buildReadSkillResourceToolDefinition())
                }
            }
            val effectiveTools = if (hasMcpCatalog) {
                tools +
                    buildMcpGenericToolDefinitions() +
                    if (exposeNamespacedMcpTools) {
                        mcpToolBindings.map(::buildMcpToolDefinition)
                    } else {
                        emptyList()
                    }
            } else {
                tools
            }
            val response = try {
                streamChatCompletionWithReconnect(
                    settings = settings,
                    systemPrompt = systemPrompt,
                    conversation = conversation,
                    tools = effectiveTools,
                    toolChoice = if (useBasicToolCompatibility) {
                        "auto"
                    } else if (round == 0) {
                        initialToolChoice
                    } else {
                        "auto"
                    },
                    parallelToolCallsEnabled = parallelToolCallsEnabled,
                    localWorkingDirectory = workspaceDirectory,
                    onParallelToolCallsUnsupported = {
                        parallelToolCallsEnabled = false
                        onParallelToolCallsUnsupported(parallelToolCallSupportKey)
                    },
                    onTextDelta = onAssistantTextDelta,
                    onReasoningDelta = onAssistantReasoningDelta,
                    onReasoningSummaryDelta = onAssistantReasoningSummaryDelta,
                    onTextReset = onAssistantTextReset,
                    onStreamingStatus = onStreamingStatus,
                )
            } catch (_: ParallelToolCallsUnsupportedRestart) {
                continue
            }

            conversation += response.assistantMessage
            response.tokenUsage?.let { usage ->
                tokenUsage = tokenUsage?.plus(usage) ?: usage
            }

            if (response.assistantText.isNotBlank()) {
                lastAssistantText = response.assistantText
            }

            if (response.toolCalls.isEmpty()) {
                val trailingInjectedMessages = pollInjectedUserMessages()
                if (trailingInjectedMessages.isNotEmpty()) {
                    lastAssistantText = ""
                    conversation += client.buildConversation(
                        settings = settings,
                        messages = trailingInjectedMessages,
                    )
                    round += 1
                    continue
                }
                break
            }

            onAssistantTextReset()
            var pendingVisualScreenshotMessage: LlmMessage? = null
            val toolResults = executeToolCalls(
                toolCalls = response.toolCalls,
                settings = settings,
                workspaceDirectory = workspaceDirectory,
                availableSkills = resolvedAvailableSkills,
                activeSkills = resolvedActiveSkills,
                round = round,
                parallelToolCallsEnabled = parallelToolCallsEnabled,
                providerConfigs = providerConfigs,
                goalReference = goalReference,
                onToolEvent = onToolEvent,
                onSkillActivated = onSkillActivated,
                onGoalUpdated = onGoalUpdated,
            )
            toolResults.forEach { result ->
                buildToolScreenshotMessage(result.rawOutput)?.let { screenshotMessage ->
                    pendingVisualScreenshotMessage = screenshotMessage
                }
            }
            conversation += client.buildToolResultMessages(
                settings = settings,
                results = toolResults.map { result ->
                    ChatCompletionToolResult(
                        callId = result.id,
                        name = result.name,
                        output = result.visibleOutput,
                    )
                },
            )
            pendingVisualScreenshotMessage?.let { screenshotMessage ->
                lastVisualScreenshotMessageIndex?.let { index ->
                    if (index in conversation.indices) {
                        conversation.removeAt(index)
                    }
                }
                lastVisualScreenshotMessageIndex = null
                conversation += client.buildConversation(
                    settings = settings,
                    messages = listOf(screenshotMessage),
                )
                lastVisualScreenshotMessageIndex = conversation.lastIndex
            }
            round += 1
        }
        Result.success(
            LabAgentTurnResult(
                assistantText = lastAssistantText.ifBlank {
                    "The model finished without returning any assistant text."
                },
                tokenUsage = tokenUsage?.withMissingTotalResolved(),
            )
        ).also {
            diagnosticLogger.event(
                category = "agent",
                event = "turn_end",
                details = mapOf("ok" to true),
            )
        }
        } catch (cancellationException: CancellationException) {
            throw cancellationException
        } catch (throwable: Throwable) {
            diagnosticLogger.exception(
                category = "agent",
                event = "turn_failed",
                throwable = throwable,
            )
            Result.failure(throwable)
        }
    }

    private suspend fun executeToolCalls(
        toolCalls: List<ChatCompletionToolCall>,
        settings: AppSettings,
        workspaceDirectory: String,
        availableSkills: List<InstalledSkill>,
        activeSkills: MutableList<ActiveSkillContext>,
        round: Int,
        parallelToolCallsEnabled: Boolean,
        providerConfigs: List<LlmProviderConfig>,
        goalReference: AtomicReference<AgentGoal?>,
        onToolEvent: suspend (AgentToolEvent) -> Unit,
        onSkillActivated: suspend (ActiveSkillContext) -> Unit,
        onGoalUpdated: suspend (AgentGoal?) -> Unit,
    ): List<ExecutedToolCallResult> {
        val results = mutableListOf<ExecutedToolCallResult>()
        var index = 0
        while (index < toolCalls.size) {
            val current = IndexedToolCall(
                toolCall = toolCalls[index],
                id = toolCalls[index].id.ifBlank { "tool-$round-$index" },
            )
            if (!parallelToolCallsEnabled || !canRunToolCallInParallel(current.toolCall.name, current.toolCall.arguments)) {
                onToolStarted(current, onToolEvent)
                val result = executeToolCall(
                    indexedToolCall = current,
                    settings = settings,
                    workspaceDirectory = workspaceDirectory,
                    availableSkills = availableSkills,
                    activeSkills = activeSkills,
                    providerConfigs = providerConfigs,
                    goalReference = goalReference,
                    onSkillActivated = onSkillActivated,
                    onGoalUpdated = onGoalUpdated,
                )
                onToolCompleted(result, onToolEvent)
                results += result
                index += 1
                continue
            }

            val batch = mutableListOf(current)
            index += 1
            while (
                index < toolCalls.size &&
                canRunToolCallInParallel(toolCalls[index].name, toolCalls[index].arguments)
            ) {
                batch += IndexedToolCall(
                    toolCall = toolCalls[index],
                    id = toolCalls[index].id.ifBlank { "tool-$round-$index" },
                )
                index += 1
            }

            batch.forEach { onToolStarted(it, onToolEvent) }
            val indexedBatchResults = coroutineScope {
                batch.mapIndexed { batchIndex, item ->
                    async {
                        val result = executeToolCall(
                            indexedToolCall = item,
                            settings = settings,
                            workspaceDirectory = workspaceDirectory,
                            availableSkills = availableSkills,
                            activeSkills = activeSkills,
                            providerConfigs = providerConfigs,
                            goalReference = goalReference,
                            onSkillActivated = onSkillActivated,
                            onGoalUpdated = onGoalUpdated,
                        )
                        onToolCompleted(result, onToolEvent)
                        batchIndex to result
                    }
                }.map { it.await() }
            }
            results += indexedBatchResults
                .sortedBy { it.first }
                .map { it.second }
        }
        return results
    }

    private suspend fun onToolStarted(
        indexedToolCall: IndexedToolCall,
        onToolEvent: suspend (AgentToolEvent) -> Unit,
    ) {
        diagnosticLogger.event(
            category = "tool",
            event = "tool_start",
            requestId = indexedToolCall.id,
            details = mapOf(
                "tool_name" to indexedToolCall.toolCall.name,
                "argument_chars" to indexedToolCall.toolCall.arguments.length,
            ),
        )
        onToolEvent(
            AgentToolEvent(
                id = indexedToolCall.id,
                name = indexedToolCall.toolCall.name,
                argumentsJson = indexedToolCall.toolCall.arguments,
            )
        )
    }

    private suspend fun onToolCompleted(
        result: ExecutedToolCallResult,
        onToolEvent: suspend (AgentToolEvent) -> Unit,
    ) {
        val output = runCatching { JSONObject(result.rawOutput) }.getOrNull()
        val ok = output?.optBoolean("ok", true) ?: true
        diagnosticLogger.event(
            category = "tool",
            event = "tool_end",
            level = if (ok) "info" else "warn",
            requestId = result.id,
            details = mapOf(
                "tool_name" to result.name,
                "ok" to ok,
                "output_chars" to result.visibleOutput.length,
                "message" to output?.optString("errmsg").orEmpty().ifBlank {
                    output?.optString("error").orEmpty()
                },
            ),
        )
        onToolEvent(
            AgentToolEvent(
                id = result.id,
                name = result.name,
                argumentsJson = result.argumentsJson,
                outputJson = result.visibleOutput,
            )
        )
    }

    private suspend fun executeToolCall(
        indexedToolCall: IndexedToolCall,
        settings: AppSettings,
        workspaceDirectory: String,
        availableSkills: List<InstalledSkill>,
        activeSkills: MutableList<ActiveSkillContext>,
        providerConfigs: List<LlmProviderConfig>,
        goalReference: AtomicReference<AgentGoal?>,
        onSkillActivated: suspend (ActiveSkillContext) -> Unit,
        onGoalUpdated: suspend (AgentGoal?) -> Unit,
    ): ExecutedToolCallResult {
        val toolCall = indexedToolCall.toolCall
        val rawOutput = malformedToolArgumentsOutput(toolCall.name, toolCall.arguments)
            ?: try {
                executeFunctionCall(
                    toolCall = toolCall,
                    settings = settings,
                    workspaceDirectory = workspaceDirectory,
                    availableSkills = availableSkills,
                    activeSkills = activeSkills,
                    providerConfigs = providerConfigs,
                    goalReference = goalReference,
                    onSkillActivated = onSkillActivated,
                    onGoalUpdated = onGoalUpdated,
                )
            } catch (cancellationException: CancellationException) {
                throw cancellationException
            } catch (throwable: Throwable) {
                diagnosticLogger.exception(
                    category = "tool",
                    event = "tool_failed",
                    requestId = indexedToolCall.id,
                    throwable = throwable,
                    details = mapOf("tool_name" to toolCall.name),
                )
                JSONObject().apply {
                    put("ok", false)
                    put("errmsg", throwable.message ?: "Tool execution failed.")
                }.toString()
            }
        val visibleOutput = sanitizeToolOutputForConversation(toolCall.name, rawOutput)
        return ExecutedToolCallResult(
            id = indexedToolCall.id,
            name = toolCall.name,
            argumentsJson = toolCall.arguments,
            rawOutput = rawOutput,
            visibleOutput = visibleOutput,
        )
    }

    private suspend fun executeFunctionCall(
        toolCall: ChatCompletionToolCall,
        settings: AppSettings,
        workspaceDirectory: String,
        availableSkills: List<InstalledSkill>,
        activeSkills: MutableList<ActiveSkillContext>,
        providerConfigs: List<LlmProviderConfig>,
        goalReference: AtomicReference<AgentGoal?>,
        onSkillActivated: suspend (ActiveSkillContext) -> Unit,
        onGoalUpdated: suspend (AgentGoal?) -> Unit,
    ): String {
        return when (toolCall.name) {
            "read" -> filesystemTool.executeRead(
                injectDefaultWorkingDirectory(toolCall.arguments, workspaceDirectory)
            )
            "edit" -> filesystemTool.executeEdit(
                injectDefaultWorkingDirectory(toolCall.arguments, workspaceDirectory)
            )
            "write" -> filesystemTool.executeWrite(
                injectDefaultWorkingDirectory(toolCall.arguments, workspaceDirectory)
            )
            "grep" -> filesystemTool.executeGrep(
                injectDefaultWorkingDirectory(toolCall.arguments, workspaceDirectory)
            )
            "find" -> filesystemTool.executeFind(
                injectDefaultWorkingDirectory(toolCall.arguments, workspaceDirectory)
            )
            "ls" -> filesystemTool.executeLs(
                injectDefaultWorkingDirectory(toolCall.arguments, workspaceDirectory)
            )
            "bash" -> bashTool.execute(
                injectDefaultWorkingDirectory(toolCall.arguments, workspaceDirectory)
            )
            "fetch_bash_output" -> bashTool.fetchExecution(toolCall.arguments)
            "kill_bash" -> bashTool.killExecution(toolCall.arguments)
            "ssh" -> sshTool.execute(toolCall.arguments)
            "ftp" -> ftpTool.execute(toolCall.arguments)
            "get_time" -> executeGetTime(toolCall.arguments)
            "sleep" -> executeSleep(toolCall.arguments)
            "activate_skill" -> executeActivateSkill(
                argumentsJson = toolCall.arguments,
                availableSkills = availableSkills,
                activeSkills = activeSkills,
                onSkillActivated = onSkillActivated,
            )
            "read_skill_resource" -> executeReadSkillResource(
                argumentsJson = toolCall.arguments,
                activeSkills = activeSkills,
            )
            "fetch_web_url" -> executeFetchWebUrl(toolCall.arguments)
            "tavily_search" -> executeTavilySearch(
                settings = settings,
                argumentsJson = toolCall.arguments,
            )
            "runtime_action" -> executeRuntimeAction(
                argumentsJson = toolCall.arguments,
                settings = settings,
                workspaceDirectory = workspaceDirectory,
            )
            "lab_config_get",
            "lab_config_set",
            "lab_skill_manage",
            "lab_mcp_manage",
            "lab_termux_manage",
            "lab_agent_mode_manage",
            "lab_scheduled_task_manage",
            "lab_diagnostics_manage",
            "lab_developer_manage" -> selfManagementTool.execute(
                toolName = toolCall.name,
                argumentsJson = toolCall.arguments,
            )
            "get_goal" -> executeGetGoal(
                goalReference = goalReference,
            )
            "create_goal" -> executeCreateGoal(
                argumentsJson = toolCall.arguments,
                goalReference = goalReference,
                onGoalUpdated = onGoalUpdated,
            )
            "update_goal" -> executeUpdateGoal(
                argumentsJson = toolCall.arguments,
                goalReference = goalReference,
                onGoalUpdated = onGoalUpdated,
            )
            "run_tool_batch" -> executeRunToolBatch(
                argumentsJson = toolCall.arguments,
                settings = settings,
                workspaceDirectory = workspaceDirectory,
                availableSkills = availableSkills,
                activeSkills = activeSkills,
                providerConfigs = providerConfigs,
                goalReference = goalReference,
                onSkillActivated = onSkillActivated,
                onGoalUpdated = onGoalUpdated,
            )
            "mcp_list_tools" -> executeMcpListTools(toolCall.arguments)
            "mcp_call_tool" -> executeMcpCallTool(toolCall.arguments)
            "mcp_list_resources" -> executeMcpListResources(toolCall.arguments)
            "mcp_read_resource" -> executeMcpReadResource(toolCall.arguments)
            "mcp_list_prompts" -> executeMcpListPrompts(toolCall.arguments)
            "mcp_get_prompt" -> executeMcpGetPrompt(toolCall.arguments)
            "analyze_image" -> executeAnalyzeImage(
                settings = settings,
                providerConfigs = providerConfigs,
                argumentsJson = injectDefaultWorkingDirectory(toolCall.arguments, workspaceDirectory),
            )
            "agent_display" -> agentModeController.execute(
                settings = settings,
                workspaceDirectory = workspaceDirectory,
                argumentsJson = toolCall.arguments,
            )
            else -> if (looksLikeMcpToolCallName(toolCall.name)) {
                mcpClientManager.callToolByName(toolCall.name, toolCall.arguments)
                    .getOrElse { throwable -> toolFailureOutput(throwable, "MCP tool call failed.") }
            } else {
                JSONObject().apply {
                    put("ok", false)
                    put("error", "Unknown tool '${toolCall.name}'.")
                }.toString()
            }
        }
    }

    private fun sanitizeToolOutputForConversation(
        toolName: String,
        output: String,
    ): String {
        if (toolName != "agent_display" && toolName != "runtime_action") return output
        val parsed = runCatching { JSONObject(output) }.getOrNull() ?: return output
        if (!parsed.has("screenshot_base64")) return output
        parsed.remove("screenshot_base64")
        parsed.put("screenshot_injected_into_next_model_request", true)
        return parsed.toString()
    }

    private fun buildToolScreenshotMessage(output: String): LlmMessage? {
        val parsed = runCatching { JSONObject(output) }.getOrNull() ?: return null
        val base64Data = parsed.optString("screenshot_base64").takeIf { it.isNotBlank() }
            ?: return null
        val mimeType = parsed.optString("screenshot_mime_type").ifBlank { "image/png" }
        val tool = parsed.optString("tool").ifBlank {
            if (parsed.has("display_id")) "agent_display" else "visual tool"
        }
        val displayId = parsed.opt("display_id")?.toString().orEmpty()
        return LlmMessage(
            role = "user",
            contentParts = listOf(
                LlmTextPart(
                    "Latest visual observation screenshot for $tool" +
                        if (displayId.isNotBlank() && displayId != "null") " on display $displayId." else "."
                ),
                LlmImagePart(
                    mimeType = mimeType,
                    base64Data = base64Data,
                ),
            ),
        )
    }

    private fun toolFailureOutput(
        throwable: Throwable,
        fallbackMessage: String,
        configure: JSONObject.() -> Unit = {},
    ): String {
        if (throwable is CancellationException) throw throwable
        return JSONObject().apply {
            put("ok", false)
            configure()
            put("errmsg", throwable.message ?: fallbackMessage)
        }.toString()
    }

    private suspend fun executeRunToolBatch(
        argumentsJson: String,
        settings: AppSettings,
        workspaceDirectory: String,
        availableSkills: List<InstalledSkill>,
        activeSkills: MutableList<ActiveSkillContext>,
        providerConfigs: List<LlmProviderConfig>,
        goalReference: AtomicReference<AgentGoal?>,
        onSkillActivated: suspend (ActiveSkillContext) -> Unit,
        onGoalUpdated: suspend (AgentGoal?) -> Unit,
    ): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrNull()
            ?: return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Arguments were not valid JSON.")
            }.toString()
        val mode = arguments.optString("mode").trim().lowercase()
        val runInParallel = when (mode) {
            "parallel", "concurrent", "simultaneous" -> true
            "sequential", "serial", "ordered" -> false
            else -> return JSONObject().apply {
                put("ok", false)
                put("errmsg", "mode must be either 'parallel' or 'sequential'.")
            }.toString()
        }
        val parseResult = parseRunToolBatchCalls(arguments.optJSONArray("calls"))
        if (parseResult.errorMessage.isNotBlank()) {
            return JSONObject().apply {
                put("ok", false)
                put("error", "invalid_tool_batch")
                put("errmsg", parseResult.errorMessage)
            }.toString()
        }
        val calls = parseResult.calls
        if (calls.isEmpty()) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "calls must contain at least one tool call.")
            }.toString()
        }
        val nestedCall = calls.firstOrNull { it.toolName == "run_tool_batch" }
        if (nestedCall != null) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "run_tool_batch cannot call itself.")
            }.toString()
        }
        if (runInParallel) {
            val blockedCall = calls.firstOrNull {
                !canRunInsideExplicitParallelBatch(it.toolName, it.argumentsJson)
            }
            if (blockedCall != null) {
                return JSONObject().apply {
                    put("ok", false)
                    put("errmsg", "${blockedCall.toolName} ${toolParallelSafetyLabel(blockedCall.toolName, blockedCall.argumentsJson)} must be run sequentially, not inside a parallel batch.")
                }.toString()
            }
        }

        val results = if (runInParallel) {
            coroutineScope {
                calls.mapIndexed { index, batchCall ->
                    async {
                        index to executeBatchToolCall(
                            batchCall = batchCall,
                            settings = settings,
                            workspaceDirectory = workspaceDirectory,
                            availableSkills = availableSkills,
                            activeSkills = activeSkills,
                            providerConfigs = providerConfigs,
                            goalReference = goalReference,
                            onSkillActivated = onSkillActivated,
                            onGoalUpdated = onGoalUpdated,
                        )
                    }
                }.map { it.await() }
                    .sortedBy { it.first }
                    .map { it.second }
            }
        } else {
            calls.map { batchCall ->
                executeBatchToolCall(
                    batchCall = batchCall,
                    settings = settings,
                    workspaceDirectory = workspaceDirectory,
                    availableSkills = availableSkills,
                    activeSkills = activeSkills,
                    providerConfigs = providerConfigs,
                    goalReference = goalReference,
                    onSkillActivated = onSkillActivated,
                    onGoalUpdated = onGoalUpdated,
                )
            }
        }

        return JSONObject().apply {
            put("ok", results.all { it.optBoolean("ok", true) })
            put("mode", if (runInParallel) "parallel" else "sequential")
            put("results", JSONArray().apply { results.forEach(::put) })
        }.toString()
    }

    private suspend fun executeBatchToolCall(
        batchCall: BatchToolCall,
        settings: AppSettings,
        workspaceDirectory: String,
        availableSkills: List<InstalledSkill>,
        activeSkills: MutableList<ActiveSkillContext>,
        providerConfigs: List<LlmProviderConfig>,
        goalReference: AtomicReference<AgentGoal?>,
        onSkillActivated: suspend (ActiveSkillContext) -> Unit,
        onGoalUpdated: suspend (AgentGoal?) -> Unit,
    ): JSONObject {
        val rawOutput = malformedToolArgumentsOutput(batchCall.toolName, batchCall.argumentsJson)
            ?: try {
                executeFunctionCall(
                    toolCall = ChatCompletionToolCall(
                        id = "",
                        name = batchCall.toolName,
                        arguments = batchCall.argumentsJson,
                    ),
                    settings = settings,
                    workspaceDirectory = workspaceDirectory,
                    availableSkills = availableSkills,
                    activeSkills = activeSkills,
                    providerConfigs = providerConfigs,
                    goalReference = goalReference,
                    onSkillActivated = onSkillActivated,
                    onGoalUpdated = onGoalUpdated,
                )
            } catch (cancellationException: CancellationException) {
                throw cancellationException
            } catch (throwable: Throwable) {
                toolFailureOutput(throwable, "Tool execution failed.")
            }
        val visibleOutput = sanitizeToolOutputForConversation(batchCall.toolName, rawOutput)
        return JSONObject().apply {
            put("ok", inferToolOutputOk(visibleOutput))
            put("tool_name", batchCall.toolName)
            put("arguments", runCatching { JSONObject(batchCall.argumentsJson) }.getOrDefault(JSONObject()))
            put("output", visibleOutput)
        }
    }

    private fun inferToolOutputOk(output: String): Boolean {
        val parsed = runCatching { JSONObject(output) }.getOrNull() ?: return true
        return parsed.optBoolean("ok", !parsed.optBoolean("err", false))
    }

    private fun canRunInsideExplicitParallelBatch(
        toolName: String,
        argumentsJson: String,
    ): Boolean = canRunToolCallInParallel(toolName, argumentsJson)

    private suspend fun streamChatCompletionWithReconnect(
        settings: AppSettings,
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject>,
        toolChoice: String?,
        parallelToolCallsEnabled: Boolean,
        localWorkingDirectory: String? = null,
        onParallelToolCallsUnsupported: suspend () -> Unit,
        onTextDelta: suspend (String) -> Unit,
        onReasoningDelta: suspend (String) -> Unit,
        onReasoningSummaryDelta: suspend (String) -> Unit,
        onTextReset: suspend () -> Unit,
        onStreamingStatus: suspend (StreamingStatus?) -> Unit,
    ): ChatCompletionResult {
        var reconnectFailures = 0
        var reconnectStatusVisible = false
        var currentParallelToolCallsEnabled = parallelToolCallsEnabled

        while (true) {
            var receivedTextThisAttempt = false
            val result = streamChatCompletionAttempt(
                settings = settings,
                systemPrompt = systemPrompt,
                conversation = conversation,
                tools = tools,
                toolChoice = toolChoice,
                parallelToolCallsEnabled = currentParallelToolCallsEnabled,
                localWorkingDirectory = localWorkingDirectory,
                onTextDelta = { delta ->
                    if (delta.isNotEmpty()) {
                        receivedTextThisAttempt = true
                    }
                    onTextDelta(delta)
                },
                onReasoningDelta = onReasoningDelta,
                onReasoningSummaryDelta = onReasoningSummaryDelta,
                onStreamActivity = {
                    if (reconnectStatusVisible) {
                        reconnectStatusVisible = false
                        onStreamingStatus(null)
                    }
                },
            )

            result.onSuccess {
                if (reconnectStatusVisible) {
                    reconnectStatusVisible = false
                    onStreamingStatus(null)
                }
                return it
            }

            val failure = result.exceptionOrNull() ?: error("Streaming request failed without an exception.")
            if (currentParallelToolCallsEnabled && isParallelToolCallsUnsupportedFailure(failure)) {
                diagnosticLogger.event(
                    category = "llm",
                    event = "parallel_tool_calls_unsupported",
                    level = "warn",
                    details = mapOf(
                        "provider" to settings.provider.storageValue,
                        "model" to settings.modelId,
                        "message" to failure.message.orEmpty(),
                    ),
                )
                if (receivedTextThisAttempt) {
                    onTextReset()
                }
                onParallelToolCallsUnsupported()
                throw ParallelToolCallsUnsupportedRestart()
            }
            if (!shouldReconnectLlmRequest(failure)) {
                if (reconnectStatusVisible) {
                    reconnectStatusVisible = false
                    onStreamingStatus(null)
                }
                throw failure
            }

            if (receivedTextThisAttempt) {
                onTextReset()
            }
            val attemptNumber = reconnectFailures + 1
            val reconnectDelayMillis = resolveReconnectDelayMillis(failure, reconnectFailures)
            diagnosticLogger.exception(
                category = "llm",
                event = "request_reconnect_scheduled",
                level = "warn",
                throwable = failure,
                details = mapOf(
                    "provider" to settings.provider.storageValue,
                    "model" to settings.modelId,
                    "attempt" to attemptNumber,
                    "max_attempts" to "unlimited",
                    "delay_millis" to reconnectDelayMillis,
                    "received_text_this_attempt" to receivedTextThisAttempt,
                ),
            )
            reconnectStatusVisible = true
            onStreamingStatus(
                StreamingStatus(
                    text = "Reconnecting... $attemptNumber",
                    detail = formatReconnectFailureDetail(
                        throwable = failure,
                        attemptNumber = attemptNumber,
                        delayMillis = reconnectDelayMillis,
                    ),
                )
            )
            delay(reconnectDelayMillis)
            reconnectFailures += 1
        }
    }

    private fun formatReconnectFailureDetail(
        throwable: Throwable,
        attemptNumber: Int,
        delayMillis: Long,
    ): String = buildString {
        appendLine("Attempt $attemptNumber failed. Auto reconnect stays on until the request succeeds or is paused.")
        appendLine("Retry delay: ${formatReconnectDelay(delayMillis)}")
        append("Error: ")
        append(formatThrowableSummary(throwable))

        var cause = throwable.cause
        var depth = 0
        while (cause != null && cause !== throwable && depth < 3) {
            appendLine()
            append("Cause: ")
            append(formatThrowableSummary(cause))
            cause = cause.cause
            depth += 1
        }
    }

    private fun formatReconnectDelay(delayMillis: Long): String =
        if (delayMillis % 1000L == 0L) {
            "${delayMillis / 1000L}s"
        } else {
            "${delayMillis}ms"
        }

    private fun formatThrowableSummary(throwable: Throwable): String {
        val type = throwable.javaClass.simpleName.ifBlank { "Throwable" }
        val statusPrefix = (throwable as? LlmHttpException)?.let { "HTTP ${it.statusCode}: " }.orEmpty()
        val message = throwable.message?.trim().orEmpty()
        return if (message.isBlank()) {
            "$statusPrefix$type"
        } else {
            "$statusPrefix$type: $message"
        }
    }

    private suspend fun streamChatCompletionAttempt(
        settings: AppSettings,
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject>,
        toolChoice: String?,
        parallelToolCallsEnabled: Boolean,
        localWorkingDirectory: String? = null,
        onTextDelta: suspend (String) -> Unit,
        onReasoningDelta: suspend (String) -> Unit,
        onReasoningSummaryDelta: suspend (String) -> Unit,
        onStreamActivity: suspend () -> Unit,
    ): Result<ChatCompletionResult> = coroutineScope {
        val timeoutMillis = settings.llmInactivityReconnectTimeoutSeconds * 1000L
        val lastActivityAt = AtomicReference(SystemClock.elapsedRealtime())
        val inactivityFailure = AtomicReference<LlmInactivityTimeoutException?>(null)
        val responseJob = async {
            client.streamChatCompletion(
                settings = settings,
                systemPrompt = systemPrompt,
                conversation = conversation,
                tools = tools,
                toolChoice = toolChoice,
                parallelToolCalls = if (parallelToolCallsEnabled && settings.provider.supportsParallelToolCallParameter) {
                    true
                } else {
                    null
                },
                localWorkingDirectory = localWorkingDirectory,
                onTextDelta = onTextDelta,
                onReasoningDelta = onReasoningDelta,
                onReasoningSummaryDelta = onReasoningSummaryDelta,
                onStreamActivity = {
                    lastActivityAt.set(SystemClock.elapsedRealtime())
                    onStreamActivity()
                },
            )
        }
        val watchdogJob = launch {
            val checkIntervalMillis = timeoutMillis.coerceAtMost(5_000L).coerceAtLeast(1_000L)
            while (responseJob.isActive) {
                delay(checkIntervalMillis)
                if (!responseJob.isActive) break
                if (SystemClock.elapsedRealtime() - lastActivityAt.get() >= timeoutMillis) {
                    val failure = LlmInactivityTimeoutException(timeoutMillis)
                    inactivityFailure.compareAndSet(null, failure)
                    responseJob.cancel(
                        LlmInactivityTimeoutCancellationException(
                            failure.message ?: "LLM inactivity timeout."
                        )
                    )
                    break
                }
            }
        }

        try {
            responseJob.await()
        } catch (cancellationException: CancellationException) {
            inactivityFailure.get()?.let { return@coroutineScope Result.failure(it) }
            throw cancellationException
        } finally {
            watchdogJob.cancelAndJoin()
        }
    }

    private suspend fun executeMcpListTools(argumentsJson: String): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrDefault(JSONObject())
        return mcpClientManager.listTools(
            serverId = extractMcpServerId(arguments),
        ).getOrElse { throwable -> toolFailureOutput(throwable, "Couldn't list MCP tools.") }
    }

    private suspend fun executeMcpCallTool(argumentsJson: String): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrNull()
            ?: return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Arguments were not valid JSON.")
            }.toString()
        val serverId = extractMcpServerId(arguments)
        val toolName = arguments.optString("tool_name").trim().ifBlank {
            arguments.optString("toolName").trim()
        }
        val toolArguments = arguments.optJSONObject("arguments") ?: JSONObject()
        if (serverId.isBlank() || toolName.isBlank()) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Both 'server_id' and 'tool_name' are required.")
            }.toString()
        }
        return mcpClientManager.callTool(serverId, toolName, toolArguments)
            .getOrElse { throwable -> toolFailureOutput(throwable, "Couldn't call the MCP tool.") }
    }

    private suspend fun executeMcpListResources(argumentsJson: String): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrDefault(JSONObject())
        return mcpClientManager.listResources(
            serverId = extractMcpServerId(arguments),
        ).getOrElse { throwable -> toolFailureOutput(throwable, "Couldn't list MCP resources.") }
    }

    private suspend fun executeMcpReadResource(argumentsJson: String): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrNull()
            ?: return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Arguments were not valid JSON.")
            }.toString()
        val serverId = extractMcpServerId(arguments)
        val uri = arguments.optString("uri").trim()
        if (serverId.isBlank() || uri.isBlank()) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Both 'server_id' and 'uri' are required.")
            }.toString()
        }
        return mcpClientManager.readResource(serverId, uri)
            .getOrElse { throwable -> toolFailureOutput(throwable, "Couldn't read MCP resource.") }
    }

    private suspend fun executeMcpListPrompts(argumentsJson: String): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrDefault(JSONObject())
        return mcpClientManager.listPrompts(
            serverId = extractMcpServerId(arguments),
        ).getOrElse { throwable -> toolFailureOutput(throwable, "Couldn't list MCP prompts.") }
    }

    private suspend fun executeMcpGetPrompt(argumentsJson: String): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrNull()
            ?: return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Arguments were not valid JSON.")
            }.toString()
        val serverId = extractMcpServerId(arguments)
        val promptName = arguments.optString("name").trim()
        val promptArguments = arguments.optJSONObject("arguments") ?: JSONObject()
        if (serverId.isBlank() || promptName.isBlank()) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Both 'server_id' and 'name' are required.")
            }.toString()
        }
        return mcpClientManager.getPrompt(serverId, promptName, promptArguments)
            .getOrElse { throwable -> toolFailureOutput(throwable, "Couldn't fetch the MCP prompt.") }
    }

    private suspend fun executeActivateSkill(
        argumentsJson: String,
        availableSkills: List<InstalledSkill>,
        activeSkills: MutableList<ActiveSkillContext>,
        onSkillActivated: suspend (ActiveSkillContext) -> Unit,
    ): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrNull()
            ?: return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Arguments were not valid JSON.")
            }.toString()
        val requestedName = arguments.optString("name").trim()
        if (requestedName.isBlank()) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Missing required 'name' argument.")
            }.toString()
        }
        val skill = availableSkills.firstOrNull {
            it.name.equals(requestedName, ignoreCase = true) ||
                it.id.equals(requestedName, ignoreCase = true)
        } ?: return JSONObject().apply {
            put("ok", false)
                put("errmsg", "No installed enabled skill matched '$requestedName'.")
            put(
                "available_skills",
                JSONArray().apply { availableSkills.take(32).forEach { put(it.name) } },
            )
        }.toString()

        val activeSkill = skillManager.buildActiveSkillContext(skill).getOrElse { throwable ->
            return toolFailureOutput(throwable, "Couldn't activate ${skill.name}.")
        }

        val existingIndex = activeSkills.indexOfFirst { it.skillId == activeSkill.skillId }
        if (existingIndex >= 0) {
            activeSkills[existingIndex] = activeSkill
        } else {
            activeSkills += activeSkill
        }
        onSkillActivated(activeSkill)

        return JSONObject().apply {
            put("ok", true)
            put("name", activeSkill.name)
            put("skill_id", activeSkill.skillId)
            put("description", activeSkill.description)
            put("compatibility", activeSkill.compatibility)
            put("skill_root_path", activeSkill.skillRootPath)
            put("body_markdown", activeSkill.bodyMarkdown)
            put("allowed_tools", JSONArray().apply { activeSkill.allowedTools.forEach(::put) })
            put(
                "resources",
                JSONArray().apply {
                    activeSkill.resourceEntries.forEach { resource ->
                        put(
                            JSONObject().apply {
                                put("path", resource.relativePath)
                                put("kind", resource.kind.storageValue)
                            }
                        )
                    }
                },
            )
            put(
                "stdout",
                "Activated Agent Skill ${activeSkill.name} with ${activeSkill.resourceEntries.size} bundled files.",
            )
        }.toString()
    }

    private fun executeReadSkillResource(
        argumentsJson: String,
        activeSkills: List<ActiveSkillContext>,
    ): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrNull()
            ?: return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Arguments were not valid JSON.")
            }.toString()
        val requestedSkill = arguments.optString("skill").trim().ifBlank {
            arguments.optString("name").trim().ifBlank {
                arguments.optString("skill_id").trim()
            }
        }
        val requestedPath = arguments.optString("relative_path").trim().ifBlank {
            arguments.optString("path").trim()
        }
        if (requestedSkill.isBlank() || requestedPath.isBlank()) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Both 'skill' and 'relative_path' are required.")
            }.toString()
        }
        val skill = activeSkills.firstOrNull {
            it.name.equals(requestedSkill, ignoreCase = true) ||
                it.skillId.equals(requestedSkill, ignoreCase = true)
        } ?: return JSONObject().apply {
            put("ok", false)
            put("errmsg", "No active skill matched '$requestedSkill'. Call activate_skill first.")
            put("active_skills", JSONArray().apply { activeSkills.forEach { put(it.name) } })
        }.toString()

        val normalizedPath = requestedPath.replace('\\', '/').trim('/')
        if (
            normalizedPath.isBlank() ||
            normalizedPath.startsWith("../") ||
            normalizedPath.contains("/../") ||
            File(normalizedPath).isAbsolute
        ) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "relative_path must stay inside the active skill directory.")
            }.toString()
        }

        val root = runCatching { File(skill.skillRootPath).canonicalFile }.getOrNull()
            ?: return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Skill root is not readable.")
            }.toString()
        val file = runCatching { File(root, normalizedPath).canonicalFile }.getOrNull()
            ?: return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Skill resource path could not be resolved.")
            }.toString()
        if (!file.path.startsWith(root.path + File.separator) || !file.isFile) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Skill resource was not found inside the active skill directory.")
            }.toString()
        }
        if (file.length() > MaxSkillResourceBytes) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Skill resource is too large to read in one tool call.")
                put("size_bytes", file.length())
                put("max_bytes", MaxSkillResourceBytes)
            }.toString()
        }

        val bytes = runCatching { file.readBytes() }.getOrElse { throwable ->
            return toolFailureOutput(throwable, "Couldn't read skill resource.")
        }
        val maxChars = arguments.optInt("max_chars", DefaultSkillResourceMaxChars)
            .coerceIn(1, 100_000)
        val isText = isLikelyTextResource(file.name, bytes)
        return JSONObject().apply {
            put("ok", true)
            put("skill", skill.name)
            put("skill_id", skill.skillId)
            put("relative_path", normalizedPath)
            put("size_bytes", bytes.size)
            if (isText) {
                val text = bytes.toString(Charsets.UTF_8)
                val truncated = text.length > maxChars
                put("content", if (truncated) text.take(maxChars) else text)
                put("truncated", truncated)
                put("encoding", "utf-8")
            } else {
                put("base64", Base64.getEncoder().encodeToString(bytes))
                put("encoding", "base64")
            }
        }.toString()
    }

    private fun executeGetGoal(
        goalReference: AtomicReference<AgentGoal?>,
    ): String = goalToolResponse(
        goal = goalReference.get(),
        includeCompletionBudgetReport = false,
    ).toString()

    private suspend fun executeCreateGoal(
        argumentsJson: String,
        goalReference: AtomicReference<AgentGoal?>,
        onGoalUpdated: suspend (AgentGoal?) -> Unit,
    ): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrNull()
            ?: return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Arguments were not valid JSON.")
            }.toString()
        val currentGoal = goalReference.get()
        if (currentGoal?.isSet == true) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "cannot create a new goal because this thread already has a goal; use update_goal only when the existing goal is complete")
                put("goal", currentGoal.toToolJson())
            }.toString()
        }
        val objective = arguments.optString("objective").trim()
        val tokenBudget = parseGoalTokenBudget(arguments)
        if (arguments.has("token_budget") || arguments.has("tokenBudget")) {
            if (tokenBudget == null) {
                return JSONObject().apply {
                    put("ok", false)
                    put("errmsg", "token_budget must be a positive integer when provided.")
                }.toString()
            }
        }
        val goal = createAgentGoal(
            objective = objective,
            tokenBudget = tokenBudget,
        ) ?: return JSONObject().apply {
            put("ok", false)
            put("errmsg", "goal objective must not be empty")
        }.toString()
        goalReference.set(goal)
        onGoalUpdated(goal)
        return goalToolResponse(
            goal = goal,
            includeCompletionBudgetReport = false,
        ).toString()
    }

    private suspend fun executeUpdateGoal(
        argumentsJson: String,
        goalReference: AtomicReference<AgentGoal?>,
        onGoalUpdated: suspend (AgentGoal?) -> Unit,
    ): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrNull()
            ?: return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Arguments were not valid JSON.")
            }.toString()
        val currentGoal = goalReference.get()
            ?: return JSONObject().apply {
                put("ok", false)
                put("errmsg", "cannot update goal because this thread has no goal")
            }.toString()
        val status = arguments.optString("status").trim()
        val detail = arguments.optString("detail").trim()
            .ifBlank { arguments.optString("reason").trim() }
        val updatedGoal = when (status.lowercase(Locale.US)) {
            "complete" -> currentGoal.withStatus(
                status = AgentGoalStatus.Complete,
                detail = detail,
            )
            "blocked" -> {
                val blocker = detail.ifBlank { currentGoal.lastRecoveryError }
                if (blocker.isBlank()) {
                    return JSONObject().apply {
                        put("ok", false)
                        put("errmsg", "blocked status requires the same blocking condition to be observed for at least three consecutive goal turns")
                        put("goal", currentGoal.toToolJson())
                        put("recovery_attempt_count", currentGoal.recoveryAttemptCount)
                        put("required_recovery_attempts", MinAgentGoalBlockRecoveryAttempts)
                    }.toString()
                }
                val blockedGoal = currentGoal.withBlockedStatusAfterRecoveryAudit(blocker)
                if (blockedGoal == null) {
                    return JSONObject().apply {
                        put("ok", false)
                        put(
                            "errmsg",
                            "update_goal can mark blocked only after at least $MinAgentGoalBlockRecoveryAttempts consecutive goal turns with the same blocker. Repeated blocked calls in the same turn do not count as recovery turns; keep the goal active and try another route.",
                        )
                        put("goal", currentGoal.toToolJson())
                        put("recovery_attempt_count", currentGoal.recoveryAttemptCount)
                        put("required_recovery_attempts", MinAgentGoalBlockRecoveryAttempts)
                        put("last_recovery_error", currentGoal.lastRecoveryError)
                        put("blocker", blocker)
                    }.toString()
                }
                blockedGoal
            }
            else -> return JSONObject().apply {
                put("ok", false)
                put("errmsg", "update_goal can only mark the existing goal complete or blocked; pause, resume, budget-limited, and usage-limited status changes are controlled by the user or system")
            }.toString()
        }
        goalReference.set(updatedGoal)
        onGoalUpdated(updatedGoal)
        return goalToolResponse(
            goal = updatedGoal,
            includeCompletionBudgetReport = updatedGoal.status == AgentGoalStatus.Complete,
        ).toString()
    }

    private fun goalToolResponse(
        goal: AgentGoal?,
        includeCompletionBudgetReport: Boolean,
    ): JSONObject = JSONObject().apply {
        put("ok", true)
        if (goal == null) {
            put("goal", JSONObject.NULL)
            put("remainingTokens", JSONObject.NULL)
            put("remaining_tokens", JSONObject.NULL)
        } else {
            put("goal", goal.toToolJson())
            goal.remainingTokens?.let { remaining ->
                put("remainingTokens", remaining)
                put("remaining_tokens", remaining)
            } ?: run {
                put("remainingTokens", JSONObject.NULL)
                put("remaining_tokens", JSONObject.NULL)
            }
            if (includeCompletionBudgetReport && goal.status == AgentGoalStatus.Complete) {
                goalCompletionBudgetReport(goal)?.let {
                    put("completionBudgetReport", it)
                    put("completion_budget_report", it)
                }
            }
        }
    }

    private fun goalCompletionBudgetReport(goal: AgentGoal): String? =
        if (goal.tokenBudget == null && goal.timeUsedSeconds <= 0L) {
            null
        } else {
            "Goal achieved. Report final usage from this tool result's structured goal fields. If goal.tokenBudget is present, include token usage from goal.tokensUsed and goal.tokenBudget. If goal.timeUsedSeconds is greater than 0, summarize elapsed time in a concise, human-friendly form appropriate to the response language."
        }

    private fun parseGoalTokenBudget(arguments: JSONObject): Long? = when {
        arguments.has("token_budget") -> arguments.optLong("token_budget").takeIf { it > 0L }
        arguments.has("tokenBudget") -> arguments.optLong("tokenBudget").takeIf { it > 0L }
        else -> null
    }

    private fun AgentGoal.toToolJson(): JSONObject = JSONObject().apply {
        put("objective", objective)
        put("status", status.apiValue)
        tokenBudget?.let {
            put("tokenBudget", it)
            put("token_budget", it)
        }
        put("tokensUsed", tokensUsed)
        put("tokens_used", tokensUsed)
        put("timeUsedSeconds", timeUsedSeconds)
        put("time_used_seconds", timeUsedSeconds)
        put("createdAt", createdAtMillis / 1_000L)
        put("updatedAt", updatedAtMillis / 1_000L)
        put("created_at_millis", createdAtMillis)
        put("updated_at_millis", updatedAtMillis)
        put("detail", statusDetail)
        put("recovery_attempt_count", recoveryAttemptCount)
        put("last_recovery_error", lastRecoveryError)
        lastEvaluation?.let { evaluation ->
            put(
                "last_evaluation",
                JSONObject().apply {
                    put("outcome", evaluation.outcome)
                    put("summary", evaluation.summary)
                    put("completed_at_millis", evaluation.completedAtMillis)
                    put("duration_millis", evaluation.durationMillis)
                    put("token_delta", evaluation.tokenDelta)
                    put("tool_call_count", evaluation.toolCallCount)
                    put("distinct_tool_count", evaluation.distinctToolCount)
                    put("tool_names", JSONArray().apply { evaluation.toolNames.forEach(::put) })
                    put("failure_message", evaluation.failureMessage)
                },
            )
        }
    }

    private suspend fun executeAnalyzeImage(
        settings: AppSettings,
        providerConfigs: List<LlmProviderConfig>,
        argumentsJson: String,
    ): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrNull()
            ?: return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Arguments were not valid JSON.")
            }.toString()

        val path = arguments.optString("path").trim()
        val workingDirectory = arguments.optString("working_directory").trim()
            .ifBlank { arguments.optString("workingDirectory").trim() }
        val prompt = arguments.optString("prompt").trim().ifBlank {
            "Describe the image and answer any relevant details needed for the task."
        }
        val preferredModelKey = arguments.optString("model_key").trim()
            .ifBlank { arguments.optString("modelKey").trim() }
            .ifBlank { arguments.optString("model").trim() }
        val analysisSettings = resolveModelSettings(
            baseSettings = settings,
            providerConfigs = providerConfigs,
            preferredModelKey = preferredModelKey,
            fallbackModelKey = resolveDefaultChatModelKey(settings, providerConfigs),
        )

        if (path.isBlank()) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Missing required 'path' argument.")
            }.toString()
        }

        val payload = workspaceFileBridge.readWorkspaceFile(
            path = path,
            workingDirectory = workingDirectory,
            byteLimit = MaxAnalyzeImageBytes,
        ).getOrElse { throwable ->
            return toolFailureOutput(throwable, "Couldn't read the image from the workspace.") {
                put("path", workspaceFileBridge.resolveTermuxPath(path, workingDirectory))
            }
        }

        val mimeType = guessImageMimeType(payload.absolutePath)
            ?: return JSONObject().apply {
                put("ok", false)
                put("path", payload.absolutePath)
                put("errmsg", "The selected file does not look like a supported image.")
            }.toString()
        if (payload.bytes.isEmpty()) {
            return JSONObject().apply {
                put("ok", false)
                put("path", payload.absolutePath)
                put("errmsg", "The selected image is empty.")
            }.toString()
        }

        val response = client.createChatCompletion(
            settings = analysisSettings,
            systemPrompt = "You are an image analysis helper for an Android coding agent. Answer only with observations and conclusions grounded in the image and the prompt.",
            conversation = client.buildConversation(
                settings = analysisSettings,
                messages = listOf(
                    LlmMessage(
                        role = "user",
                        contentParts = listOf(
                            LlmTextPart(prompt),
                            LlmImagePart(
                                mimeType = mimeType,
                                base64Data = Base64.getEncoder().encodeToString(payload.bytes),
                            ),
                        ),
                    ),
                ),
            ),
            localWorkingDirectory = workingDirectory,
        ).getOrElse { throwable ->
            return toolFailureOutput(throwable, "Image analysis request failed.") {
                put("path", payload.absolutePath)
            }
        }

        return JSONObject().apply {
            put("ok", true)
            put("path", payload.absolutePath)
            put("prompt", prompt)
            put("model", analysisSettings.modelId)
            put("analysis", response.assistantText)
            put("stdout", response.assistantText)
        }.toString()
    }

    private suspend fun executeFetchWebUrl(argumentsJson: String): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrNull()
            ?: return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Arguments were not valid JSON.")
            }.toString()

        val url = arguments.optString("url").trim()
        if (url.isBlank()) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Missing required 'url' argument.")
            }.toString()
        }

        val maxChars = when {
            arguments.has("max_chars") -> arguments.optInt("max_chars")
            arguments.has("maxChars") -> arguments.optInt("maxChars")
            else -> 20_000
        }

        val page = webToolsClient.fetchUrlAsMarkdown(
            url = url,
            maxChars = maxChars,
        ).getOrElse { throwable ->
            return toolFailureOutput(throwable, "Couldn't fetch the URL.") {
                put("url", url)
            }
        }

        return JSONObject().apply {
            put("ok", true)
            put("request_url", page.requestUrl)
            put("final_url", page.finalUrl)
            put("title", page.title)
            put("content_type", page.contentType)
            put("status_code", page.statusCode)
            put("method", page.requestMethod)
            put("markdown", page.markdown)
            put("truncated", page.wasTruncated)
            put(
                "links",
                JSONArray().apply {
                    page.links.forEach { link ->
                        put(
                            JSONObject()
                                .put("index", link.index)
                                .put("text", link.text)
                                .put("url", link.url)
                        )
                    }
                },
            )
            put(
                "forms",
                JSONArray().apply {
                    page.forms.forEach { form ->
                        put(
                            JSONObject()
                                .put("index", form.index)
                                .put("method", form.method)
                                .put("action", form.action)
                                .put("text", form.text)
                        )
                    }
                },
            )
            put(
                "stdout",
                buildString {
                    append("Fetched ")
                    append(page.title.ifBlank { page.finalUrl })
                    if (page.wasTruncated) {
                        append(" (truncated)")
                    }
                },
            )
        }.toString()
    }

    private suspend fun executeRuntimeAction(
        argumentsJson: String,
        settings: AppSettings,
        workspaceDirectory: String,
    ): String {
        val startedAt = SystemClock.elapsedRealtime()
        val action = runCatching { JSONObject(argumentsJson) }.getOrElse {
            return RawAgentRuntimeStandard.standardObservation(
                ok = false,
                reason = "action_json_invalid",
                sessionId = "",
                tool = "runtime_action",
                durationMs = elapsedSince(startedAt),
            ).toString()
        }
        val validation = RawAgentRuntimeStandard.validateAction(action)
        val tool = validation.tool
        val toolName = tool?.wireName ?: action.optString("tool").ifBlank { "runtime_action" }

        if (!validation.ok) {
            val durationMs = elapsedSince(startedAt)
            val hasKnownSession = validation.sessionId.isNotBlank() &&
                rawRuntimeSessionStore.exists(validation.sessionId)
            val sessionState = if (hasKnownSession) {
                runtimeSessionStateJson(validation.sessionId)
            } else {
                JSONObject()
            }
            val ttyState = if (hasKnownSession) runtimeSshStateJson(validation.sessionId) else JSONObject()
            val guiState = if (hasKnownSession) runtimeGuiStateJson(validation.sessionId) else JSONObject()
            val webState = if (hasKnownSession) runtimeWebSessionStateJson(validation.sessionId) else JSONObject()
            val ftpState = if (hasKnownSession) runtimeFtpStateJson(validation.sessionId) else JSONObject()
            val artifacts = if (hasKnownSession) {
                rawRuntimeSessionStore.sessionStateArtifacts(validation.sessionId)
            } else {
                JSONArray()
            }
            recordRejectedRuntimeAction(
                validation = validation,
                toolName = toolName,
                reason = validation.reason,
                durationMs = durationMs,
                session = sessionState,
                tty = ttyState,
                gui = guiState,
                web = webState,
                ftp = ftpState,
                artifacts = artifacts,
            )
            return RawAgentRuntimeStandard.standardObservation(
                ok = false,
                reason = validation.reason,
                sessionId = validation.sessionId,
                tool = toolName,
                session = sessionState,
                tty = ttyState,
                gui = guiState,
                web = webState,
                ftp = ftpState,
                artifacts = artifacts,
                durationMs = durationMs,
            ).toString()
        }

        if (tool != RawAgentRuntimeTool.SessionCreate && !rawRuntimeSessionStore.exists(validation.sessionId)) {
            return RawAgentRuntimeStandard.standardObservation(
                ok = false,
                reason = "session_unknown",
                sessionId = validation.sessionId,
                tool = toolName,
                durationMs = elapsedSince(startedAt),
            ).toString()
        }
        if (
            tool != null &&
            tool != RawAgentRuntimeTool.SessionCreate &&
            rawRuntimeSessionStore.isStopped(validation.sessionId) &&
            !tool.canRunWhileRuntimeSessionStopped()
        ) {
            return runtimeObservation(
                ok = false,
                reason = "session_stopped",
                validation = validation,
                startedAt = startedAt,
                session = runtimeSessionStateJson(validation.sessionId),
                tty = runtimeSshStateJson(validation.sessionId),
                gui = runtimeGuiStateJson(validation.sessionId),
                web = runtimeWebSessionStateJson(validation.sessionId),
                ftp = runtimeFtpStateJson(validation.sessionId),
            )
        }

        return when (tool) {
            RawAgentRuntimeTool.SessionCreate -> executeRuntimeSessionCreate(validation, startedAt)
            RawAgentRuntimeTool.SessionObserve -> runtimeObservation(
                ok = true,
                reason = "ok",
                validation = validation,
                startedAt = startedAt,
                session = runtimeSessionStateJson(
                    sessionId = validation.sessionId,
                    includeAudit = !validation.arguments.has("include_audit") ||
                        validation.arguments.optBoolean("include_audit", true),
                    maxAudit = validation.arguments.intValue("max_audit", "maxAudit"),
                ),
                tty = runtimeSshStateJson(validation.sessionId),
                gui = runtimeGuiStateJson(validation.sessionId),
                web = runtimeWebSessionStateJson(validation.sessionId),
                ftp = runtimeFtpStateJson(validation.sessionId),
            )
            RawAgentRuntimeTool.SessionDestroy -> {
                executeRuntimeSessionDestroy(validation, startedAt)
            }
            RawAgentRuntimeTool.SessionStop -> executeRuntimeSessionStop(validation, startedAt)
            RawAgentRuntimeTool.SessionReset -> executeRuntimeSessionReset(validation, startedAt)
            RawAgentRuntimeTool.WebRead -> executeRuntimeWebRead(validation, startedAt)
            RawAgentRuntimeTool.GuiScreenshot,
            RawAgentRuntimeTool.GuiClick,
            RawAgentRuntimeTool.GuiObserve,
            RawAgentRuntimeTool.GuiType,
            RawAgentRuntimeTool.GuiKey,
            RawAgentRuntimeTool.GuiHotkey -> executeRuntimeGuiAction(
                validation = validation,
                settings = settings,
                workspaceDirectory = workspaceDirectory,
                startedAt = startedAt,
            )
            RawAgentRuntimeTool.SshExec,
            RawAgentRuntimeTool.SshTtyWrite,
            RawAgentRuntimeTool.SshTtyRead -> executeRuntimeSshAction(validation, startedAt)
            RawAgentRuntimeTool.FtpAction -> executeRuntimeFtpAction(validation, startedAt)
            RawAgentRuntimeTool.WebAction,
            RawAgentRuntimeTool.WebState -> executeRuntimeWebAction(validation, startedAt)
            RawAgentRuntimeTool.ArtifactList,
            RawAgentRuntimeTool.ArtifactRead,
            RawAgentRuntimeTool.ArtifactWrite,
            RawAgentRuntimeTool.ArtifactExport -> executeRuntimeArtifactAction(validation, startedAt)
            null -> RawAgentRuntimeStandard.standardObservation(
                ok = false,
                reason = "tool_unknown",
                sessionId = validation.sessionId,
                tool = toolName,
                durationMs = elapsedSince(startedAt),
            ).toString()
        }
    }

    private fun executeRuntimeSessionCreate(
        validation: RawAgentActionValidation,
        startedAt: Long,
    ): String {
        val sessionId = rawRuntimeSessionStore.createSession(
            label = validation.arguments.stringValue("label"),
            surfaces = validation.arguments.optJSONArray("surfaces"),
            action = validation.arguments,
        )
        validation.arguments.optJSONObject("ssh")?.takeIf { it.length() > 0 }?.let { ssh ->
            runtimeSshBindings[sessionId] = RuntimeSshBinding(arguments = JSONObject(ssh.toString()))
            runtimeSshSnapshots[sessionId] = runtimeSshStateJson(sessionId)
        }
        validation.arguments.optJSONObject("ftp")?.takeIf { it.length() > 0 }?.let { ftp ->
            runtimeFtpBindings[sessionId] = RuntimeFtpBinding(arguments = JSONObject(ftp.toString()))
        }
        if (validation.arguments.optJSONArray("surfaces").containsRuntimeSurface("web")) {
            runtimeWebClient(sessionId)
        }
        return RawAgentRuntimeStandard.standardObservation(
            ok = true,
            reason = "ok",
            sessionId = sessionId,
            tool = RawAgentRuntimeTool.SessionCreate.wireName,
            session = runtimeSessionStateJson(sessionId),
            tty = runtimeSshStateJson(sessionId),
            gui = runtimeGuiStateJson(sessionId),
            web = runtimeWebSessionStateJson(sessionId),
            ftp = runtimeFtpStateJson(sessionId),
            artifacts = rawRuntimeSessionStore.sessionStateArtifacts(sessionId),
            durationMs = elapsedSince(startedAt),
        ).toString()
    }

    private suspend fun executeRuntimeSessionDestroy(
        validation: RawAgentActionValidation,
        startedAt: Long,
    ): String {
        val durationMs = elapsedSince(startedAt)
        val session = runtimeSessionStateJson(validation.sessionId)
        val tty = runtimeSshStateJson(validation.sessionId)
        val gui = runtimeGuiStateJson(validation.sessionId)
        val web = runtimeWebSessionStateJson(validation.sessionId)
        val ftp = runtimeFtpStateJson(validation.sessionId)
        val artifacts = rawRuntimeSessionStore.sessionStateArtifacts(validation.sessionId)
        rawRuntimeSessionStore.recordAction(
            sessionId = validation.sessionId,
            tool = validation.tool?.wireName.orEmpty(),
            ok = true,
            reason = "ok",
            durationMs = durationMs,
            action = validation.arguments,
            sessionObservation = session,
            tty = tty,
            gui = gui,
            web = web,
            ftp = ftp,
            artifacts = artifacts,
        )
        runtimeWebSessions.remove(validation.sessionId)
        runtimeWebClients.remove(validation.sessionId)
        runtimeGuiSnapshots.remove(validation.sessionId)
        closeRuntimeSshTty(validation.sessionId)
        runtimeSshBindings.remove(validation.sessionId)
        runtimeSshSnapshots.remove(validation.sessionId)
        runtimeFtpBindings.remove(validation.sessionId)
        rawRuntimeSessionStore.destroySession(validation.sessionId)
        return RawAgentRuntimeStandard.standardObservation(
            ok = true,
            reason = "ok",
            sessionId = validation.sessionId,
            tool = validation.tool?.wireName.orEmpty(),
            session = session,
            tty = tty,
            gui = gui,
            web = web,
            ftp = ftp,
            artifacts = artifacts,
            durationMs = durationMs,
        ).toString()
    }

    private fun executeRuntimeSessionStop(
        validation: RawAgentActionValidation,
        startedAt: Long,
    ): String {
        val result = rawRuntimeSessionStore.stopSession(
            sessionId = validation.sessionId,
            reason = validation.arguments.stringValue("reason"),
            action = validation.arguments,
        )
        return RawAgentRuntimeStandard.standardObservation(
            ok = result.ok,
            reason = result.reason,
            sessionId = validation.sessionId,
            tool = validation.tool?.wireName.orEmpty(),
            session = runtimeSessionStateJson(validation.sessionId),
            tty = runtimeSshStateJson(validation.sessionId),
            gui = runtimeGuiStateJson(validation.sessionId),
            web = runtimeWebSessionStateJson(validation.sessionId),
            ftp = runtimeFtpStateJson(validation.sessionId),
            artifacts = result.artifacts,
            durationMs = elapsedSince(startedAt),
        ).toString()
    }

    private suspend fun executeRuntimeSessionReset(
        validation: RawAgentActionValidation,
        startedAt: Long,
    ): String {
        val result = rawRuntimeSessionStore.resetSession(
            sessionId = validation.sessionId,
            clearArtifacts = !validation.arguments.has("clear_artifacts") ||
                validation.arguments.optBoolean("clear_artifacts", true),
            reason = validation.arguments.stringValue("reason"),
            action = validation.arguments,
        )
        if (result.ok) {
            runtimeWebSessions.remove(validation.sessionId)
            runtimeWebClients.remove(validation.sessionId)
            runtimeGuiSnapshots.remove(validation.sessionId)
            closeRuntimeSshTty(validation.sessionId)
            runtimeSshSnapshots.remove(validation.sessionId)
        }
        return RawAgentRuntimeStandard.standardObservation(
            ok = result.ok,
            reason = result.reason,
            sessionId = validation.sessionId,
            tool = validation.tool?.wireName.orEmpty(),
            session = runtimeSessionStateJson(validation.sessionId),
            tty = runtimeSshStateJson(validation.sessionId),
            gui = runtimeGuiStateJson(validation.sessionId),
            web = runtimeWebSessionStateJson(validation.sessionId),
            ftp = runtimeFtpStateJson(validation.sessionId),
            artifacts = result.artifacts,
            durationMs = elapsedSince(startedAt),
        ).toString()
    }

    private suspend fun executeRuntimeGuiAction(
        validation: RawAgentActionValidation,
        settings: AppSettings,
        workspaceDirectory: String,
        startedAt: Long,
    ): String {
        if (!settings.agentModeAuthorizationEnabled) {
            return runtimeObservation(
                ok = false,
                reason = "gui_virtual_screen_required",
                validation = validation,
                startedAt = startedAt,
                gui = JSONObject()
                    .put("driver", "built_in_agent_display")
                    .put("virtual_screen_required", true)
                    .put("display_active", agentModeController.displayState.value.isActive),
            )
        }

        return executeRuntimeVirtualGuiAction(
            validation = validation,
            settings = settings,
            workspaceDirectory = workspaceDirectory,
            startedAt = startedAt,
        )
    }

    private suspend fun executeRuntimeVirtualGuiAction(
        validation: RawAgentActionValidation,
        settings: AppSettings,
        workspaceDirectory: String,
        startedAt: Long,
    ): String {
        val arguments = runtimeVirtualGuiArguments(validation)
            ?: return runtimeObservation(
                ok = false,
                reason = "gui_action_not_mapped",
                validation = validation,
                startedAt = startedAt,
                gui = JSONObject()
                    .put("driver", "built_in_agent_display")
                    .put("display_active", agentModeController.displayState.value.isActive),
            )
        val rawOutput = agentModeController.execute(
            settings = settings,
            workspaceDirectory = workspaceDirectory,
            argumentsJson = arguments.toString(),
        )
        val output = runCatching { JSONObject(rawOutput) }.getOrNull()
            ?: return runtimeObservation(
                ok = false,
                reason = "gui_virtual_display_invalid_output",
                validation = validation,
                startedAt = startedAt,
                gui = JSONObject().put("driver", "built_in_agent_display"),
            )
        val capture = runtimeVirtualGuiCapture(
            validation = validation,
            output = output,
        )
        val actionOk = output.optBoolean("ok", false)
        val ok = actionOk && capture.ok
        return runtimeObservation(
            ok = ok,
            reason = when {
                !actionOk -> output.optString("reason").ifBlank {
                    output.optString("errmsg").ifBlank { "gui_virtual_display_failed" }
                }
                capture.ok -> "ok"
                else -> capture.reason
            },
            validation = validation,
            startedAt = startedAt,
            gui = capture.gui,
            artifacts = capture.artifacts,
            screenshotBase64 = capture.screenshotBase64,
            screenshotMimeType = capture.screenshotMimeType,
        )
    }

    private fun runtimeVirtualGuiArguments(validation: RawAgentActionValidation): JSONObject? {
        val state = agentModeController.displayState.value
        return when (validation.tool) {
            RawAgentRuntimeTool.GuiObserve -> JSONObject().put("action", "screenshot")
            RawAgentRuntimeTool.GuiScreenshot -> JSONObject().put("action", "screenshot")
            RawAgentRuntimeTool.GuiClick -> JSONObject()
                .put("action", "tap")
                .put(
                    "x",
                    runtimeGuiPixelToAgentCoordinate(
                        value = validation.arguments.optInt("x"),
                        size = state.width,
                    ),
                )
                .put(
                    "y",
                    runtimeGuiPixelToAgentCoordinate(
                        value = validation.arguments.optInt("y"),
                        size = state.height,
                    ),
                )
            RawAgentRuntimeTool.GuiType -> JSONObject()
                .put("action", "text")
                .put("text", validation.arguments.stringValue("text"))
            RawAgentRuntimeTool.GuiKey -> JSONObject()
                .put("action", "key")
                .put("key", validation.arguments.stringValue("key"))
            RawAgentRuntimeTool.GuiHotkey -> {
                val keys = validation.arguments.stringArrayValue("keys")
                JSONObject()
                    .put("action", "key")
                    .put("key", keys.joinToString("+"))
            }
            else -> null
        }
    }

    private fun runtimeGuiPixelToAgentCoordinate(
        value: Int,
        size: Int,
    ): Int {
        if (size <= 0) return value.coerceIn(0, 1_000)
        return ((value.coerceAtLeast(0).toDouble() / size.toDouble()) * 1_000.0)
            .roundToInt()
            .coerceIn(0, 1_000)
    }

    private fun runtimeVirtualGuiCapture(
        validation: RawAgentActionValidation,
        output: JSONObject,
    ): RuntimeGuiCapture {
        val screenshotBase64 = output.optString("screenshot_base64")
        val screenshotMimeType = output.optString("screenshot_mime_type").ifBlank { "image/jpeg" }
        val pathPrefix = validation.tool?.wireName ?: "gui_virtual"
        val safePrefix = pathPrefix.replace(Regex("""[^A-Za-z0-9_.-]"""), "_")
        val artifact = if (screenshotBase64.isNotBlank()) {
            rawRuntimeSessionStore.writeArtifact(
                sessionId = validation.sessionId,
                path = "screenshots/$safePrefix-${System.currentTimeMillis()}.jpg",
                content = "",
                contentBase64 = screenshotBase64,
            )
        } else {
            RawAgentRuntimeStoreResult(ok = false, reason = "gui_virtual_screenshot_required")
        }
        val artifactUri = artifact.artifacts.optJSONObject(0)?.optString("uri").orEmpty()
        val fallbackScreenshot = output.optString("screenshot_uri").ifBlank {
            output.optString("screenshot_path")
        }
        val screenshotUri = artifactUri.ifBlank { fallbackScreenshot }
        val screenSize = output.optJSONArray("screen_size")
            ?: JSONArray()
                .put(output.optInt("width", agentModeController.displayState.value.width))
                .put(output.optInt("height", agentModeController.displayState.value.height))
        val gui = JSONObject()
            .put("driver", "built_in_agent_display")
            .put("active_window", "GUI Control display")
            .put("screen_size", screenSize)
            .put("screenshot", screenshotUri)
            .put("screenshot_uri", screenshotUri)
            .put("display_id", output.opt("display_id") ?: JSONObject.NULL)
            .put(
                "display_active",
                output.optBoolean("display_active", output.optBoolean("active", false)),
            )
            .put(
                "live",
                output.optBoolean("visual_observation", false) ||
                    output.optBoolean("display_active", false) ||
                    output.optBoolean("active", false),
            )
            .put(
                "observed_at_ms",
                output.optLong("last_updated_millis", System.currentTimeMillis()),
            )
            .put(
                "screenshot_after_action",
                output.optBoolean(
                    "screenshot_after_action",
                    validation.tool != RawAgentRuntimeTool.GuiScreenshot &&
                        validation.tool != RawAgentRuntimeTool.GuiObserve,
                ),
            )
            .put("visual_observation_required", true)
            .apply {
                if (!artifact.ok) put("screenshot_error", artifact.reason)
            }
        return RuntimeGuiCapture(
            ok = artifact.ok,
            reason = artifact.reason,
            gui = gui,
            artifacts = artifact.artifacts,
            screenshotBase64 = screenshotBase64,
            screenshotMimeType = screenshotMimeType,
        )
    }

    private suspend fun executeRuntimeSshAction(
        validation: RawAgentActionValidation,
        startedAt: Long,
    ): String {
        val binding = runtimeSshBindings[validation.sessionId]
            ?: return runtimeObservation(
                ok = false,
                reason = "ssh_session_unbound",
                validation = validation,
                startedAt = startedAt,
                tty = runtimeSshStateJson(validation.sessionId),
            )
        return when (validation.tool) {
            RawAgentRuntimeTool.SshExec -> executeRuntimeSshExec(validation, binding, startedAt)
            RawAgentRuntimeTool.SshTtyWrite -> executeRuntimeSshTtyWrite(validation, binding, startedAt)
            RawAgentRuntimeTool.SshTtyRead -> executeRuntimeSshTtyRead(validation, binding, startedAt)
            else -> runtimeObservation(
                ok = false,
                reason = "ssh_tool_invalid",
                validation = validation,
                startedAt = startedAt,
                tty = runtimeSshStateJson(validation.sessionId),
            )
        }
    }

    private suspend fun executeRuntimeSshExec(
        validation: RawAgentActionValidation,
        binding: RuntimeSshBinding,
        startedAt: Long,
    ): String {
        val arguments = runtimeSshArguments(binding)
            .put("action", "exec")
            .put("command", validation.arguments.stringValue("command"))
        validation.arguments.stringValue("cwd").takeIf(String::isNotBlank)?.let { cwd ->
            arguments.put("workdir", cwd)
        }
        validation.arguments.intValue("timeout_ms", "timeoutMs")?.let { timeoutMs ->
            arguments.put("timeout_ms", timeoutMs)
        }
        val output = executeRuntimeSshTool(arguments)
        return runtimeSshObservation(
            validation = validation,
            startedAt = startedAt,
            output = output,
            fallbackCwd = validation.arguments.stringValue("cwd"),
            defaultFailureReason = "ssh_exec_failed",
        )
    }

    private suspend fun executeRuntimeSshTtyWrite(
        validation: RawAgentActionValidation,
        binding: RuntimeSshBinding,
        startedAt: Long,
    ): String {
        val tty = ensureRuntimeSshTty(validation.sessionId, binding)
        if (tty.ttyId.isBlank()) {
            runtimeSshSnapshots[validation.sessionId] = runtimeSshOutputJson(tty.output).put("running", false)
            return runtimeObservation(
                ok = false,
                reason = runtimeSshReason(tty.output, "ssh_tty_open_failed"),
                validation = validation,
                startedAt = startedAt,
                tty = runtimeSshOutputJson(tty.output).put("running", false),
            )
        }
        val output = executeRuntimeSshTool(
            JSONObject()
                .put("action", "tty_write")
                .put("tty_id", tty.ttyId)
                .put("text", validation.arguments.stringValue("text"))
        )
        return runtimeSshObservation(
            validation = validation,
            startedAt = startedAt,
            output = output,
            defaultFailureReason = "ssh_tty_write_failed",
        )
    }

    private suspend fun executeRuntimeSshTtyRead(
        validation: RawAgentActionValidation,
        binding: RuntimeSshBinding,
        startedAt: Long,
    ): String {
        val tty = ensureRuntimeSshTty(validation.sessionId, binding)
        if (tty.ttyId.isBlank()) {
            runtimeSshSnapshots[validation.sessionId] = runtimeSshOutputJson(tty.output).put("running", false)
            return runtimeObservation(
                ok = false,
                reason = runtimeSshReason(tty.output, "ssh_tty_open_failed"),
                validation = validation,
                startedAt = startedAt,
                tty = runtimeSshOutputJson(tty.output).put("running", false),
            )
        }
        val maxChars = (validation.arguments.intValue("max_chars", "maxChars") ?: 20_000)
            .coerceIn(1, 200_000)
        val output = executeRuntimeSshTool(
            JSONObject()
                .put("action", "tty_read")
                .put("tty_id", tty.ttyId)
                .put("max_output_chars", maxChars)
        )
        return runtimeSshObservation(
            validation = validation,
            startedAt = startedAt,
            output = output,
            defaultFailureReason = "ssh_tty_read_failed",
        )
    }

    private suspend fun ensureRuntimeSshTty(
        sessionId: String,
        binding: RuntimeSshBinding,
    ): RuntimeSshTtyOpenResult {
        runtimeSshTtyIds[sessionId]?.takeIf(String::isNotBlank)?.let { ttyId ->
            return RuntimeSshTtyOpenResult(
                ttyId = ttyId,
                output = JSONObject().put("ok", true).put("tty_id", ttyId).put("running", true),
            )
        }
        val output = executeRuntimeSshTool(
            runtimeSshArguments(binding).put("action", "tty_open")
        )
        if (!output.optBoolean("ok", false)) return RuntimeSshTtyOpenResult("", output)
        val ttyId = output.optString("tty_id").trim()
        if (ttyId.isBlank()) return RuntimeSshTtyOpenResult("", output)
        runtimeSshTtyIds[sessionId] = ttyId
        runtimeSshSnapshots[sessionId] = runtimeSshOutputJson(output).put("running", true)
        return RuntimeSshTtyOpenResult(ttyId, output)
    }

    private suspend fun closeRuntimeSshTty(sessionId: String) {
        val ttyId = runtimeSshTtyIds.remove(sessionId) ?: return
        runCatching {
            sshTool.execute(
                JSONObject()
                    .put("action", "tty_close")
                    .put("tty_id", ttyId)
                    .toString()
            )
        }
    }

    private fun runtimeSshArguments(binding: RuntimeSshBinding): JSONObject =
        JSONObject(binding.arguments.toString()).apply {
            remove("action")
            remove("command")
            remove("workdir")
            remove("cwd")
            remove("text")
            remove("tty_id")
            remove("max_chars")
            remove("maxChars")
            remove("max_output_chars")
        }

    private suspend fun executeRuntimeSshTool(arguments: JSONObject): JSONObject =
        runCatching { JSONObject(sshTool.execute(arguments.toString())) }
            .getOrElse { throwable ->
                JSONObject()
                    .put("ok", false)
                    .put("errmsg", throwable.message ?: "SSH operation failed.")
            }

    private fun runtimeSshObservation(
        validation: RawAgentActionValidation,
        startedAt: Long,
        output: JSONObject,
        fallbackCwd: String = "",
        defaultFailureReason: String,
    ): String {
        val ttyState = runtimeSshOutputJson(output, fallbackCwd)
        runtimeSshSnapshots[validation.sessionId] = JSONObject(ttyState.toString())
        return runtimeObservation(
            ok = output.optBoolean("ok", false),
            reason = runtimeSshReason(output, defaultFailureReason),
            validation = validation,
            startedAt = startedAt,
            tty = ttyState,
        )
    }

    private fun runtimeSshReason(
        output: JSONObject,
        defaultFailureReason: String,
    ): String {
        if (output.optBoolean("ok", false)) return "ok"
        return output.optString("errmsg")
            .ifBlank { output.optString("reason") }
            .ifBlank {
                val exitCode = output.opt("exit_code")
                if (exitCode != null && exitCode != JSONObject.NULL) "ssh_exit_code_$exitCode" else defaultFailureReason
            }
    }

    private fun runtimeSshOutputJson(
        output: JSONObject,
        fallbackCwd: String = "",
    ): JSONObject {
        val exitCode = when {
            output.has("exit_code") -> output.opt("exit_code")
            else -> JSONObject.NULL
        }
        return JSONObject()
            .put("action", output.optString("action"))
            .put("tty_id", output.optString("tty_id"))
            .put("command", output.optString("command"))
            .put("stdout", output.optString("stdout"))
            .put("stderr", output.optString("stderr"))
            .put("cwd", output.optString("cwd").ifBlank { fallbackCwd })
            .put("running", output.optBoolean("running", false))
            .put("exit_code", exitCode)
            .put("timed_out", output.optBoolean("timed_out", false))
            .put("stdout_truncated", output.optBoolean("stdout_truncated", false))
            .put("stderr_truncated", output.optBoolean("stderr_truncated", false))
            .put("bytes_written", output.optLong("bytes_written", 0L))
            .put("driver", RawAgentRuntimeDriver.SshPty.storageValue)
            .put("session_active", true)
    }

    private fun runtimeSshStateJson(sessionId: String): JSONObject =
        JSONObject(runtimeSshSnapshots[sessionId]?.toString() ?: "{}")
            .put("running", runtimeSshTtyIds.containsKey(sessionId))
            .put("tty_id", runtimeSshTtyIds[sessionId].orEmpty())
            .put("driver", RawAgentRuntimeDriver.SshPty.storageValue)
            .put("session_active", runtimeSshBindings.containsKey(sessionId))

    private suspend fun executeRuntimeFtpAction(
        validation: RawAgentActionValidation,
        startedAt: Long,
    ): String {
        val binding = runtimeFtpBindings[validation.sessionId]
            ?: return runtimeObservation(
                ok = false,
                reason = "ftp_session_unbound",
                validation = validation,
                startedAt = startedAt,
                ftp = runtimeFtpStateJson(validation.sessionId),
            )
        val arguments = runtimeFtpArguments(binding).apply {
            put("action", validation.arguments.stringValue("action"))
            copyRuntimeFtpArgument(validation.arguments, "path")
            copyRuntimeFtpArgument(validation.arguments, "destination_path")
            copyRuntimeFtpArgument(validation.arguments, "local_path")
            copyRuntimeFtpArgument(validation.arguments, "content")
            copyRuntimeFtpArgument(validation.arguments, "content_base64")
            copyRuntimeFtpArgument(validation.arguments, "passive")
            copyRuntimeFtpArgument(validation.arguments, "timeout_ms")
            copyRuntimeFtpArgument(validation.arguments, "max_output_chars")
            copyRuntimeFtpArgument(validation.arguments, "max_entries")
        }
        val output = executeRuntimeFtpTool(arguments)
        return runtimeObservation(
            ok = output.optBoolean("ok", false),
            reason = runtimeFtpReason(output),
            validation = validation,
            startedAt = startedAt,
            ftp = runtimeFtpOutputJson(output),
        )
    }

    private fun runtimeFtpArguments(binding: RuntimeFtpBinding): JSONObject =
        JSONObject(binding.arguments.toString()).apply {
            remove("action")
            remove("path")
            remove("destination_path")
            remove("local_path")
            remove("content")
            remove("content_base64")
            remove("max_output_chars")
            remove("max_entries")
        }

    private fun JSONObject.copyRuntimeFtpArgument(
        source: JSONObject,
        key: String,
    ) {
        if (source.has(key) && !source.isNull(key)) {
            put(key, source.opt(key))
        }
    }

    private suspend fun executeRuntimeFtpTool(arguments: JSONObject): JSONObject =
        runCatching { JSONObject(ftpTool.execute(arguments.toString())) }
            .getOrElse { throwable ->
                JSONObject()
                    .put("ok", false)
                    .put("errmsg", throwable.message ?: "FTP operation failed.")
            }

    private fun runtimeFtpReason(output: JSONObject): String =
        if (output.optBoolean("ok", false)) {
            "ok"
        } else {
            output.optString("errmsg").ifBlank { output.optString("reason") }.ifBlank { "ftp_action_failed" }
        }

    private fun runtimeFtpOutputJson(output: JSONObject): JSONObject =
        JSONObject()
            .put("action", output.optString("action"))
            .put("status", output.optString("status"))
            .put("cwd", output.optString("cwd"))
            .put("path", output.optString("path"))
            .put("destination_path", output.optString("destination_path"))
            .put("local_path", output.optString("local_path"))
            .put("content", output.optString("content"))
            .put("content_truncated", output.optBoolean("content_truncated", false))
            .put("entries", output.optJSONArray("entries") ?: JSONArray())
            .put("truncated", output.optBoolean("truncated", false))
            .put("bytes_written", output.optLong("bytes_written", 0L))
            .put("bytes_uploaded", output.optLong("bytes_uploaded", 0L))
            .put("bytes_downloaded", output.optLong("bytes_downloaded", 0L))
            .put("driver", RawAgentRuntimeDriver.Ftp.storageValue)
            .put("session_active", true)

    private fun runtimeFtpStateJson(sessionId: String): JSONObject =
        JSONObject()
            .put("driver", RawAgentRuntimeDriver.Ftp.storageValue)
            .put("session_active", runtimeFtpBindings.containsKey(sessionId))

    private fun runtimeGuiStateJson(sessionId: String): JSONObject {
        val displayState = agentModeController.displayState.value
        return JSONObject(runtimeGuiSnapshots[sessionId]?.toString() ?: "{}")
            .put("driver", RawAgentRuntimeDriver.AgentDisplay.storageValue)
            .put(
                "display_active",
                displayState.isActive ||
                    runtimeGuiSnapshots[sessionId]?.optBoolean("display_active", false) == true,
            )
            .put(
                "screen_size",
                runtimeGuiSnapshots[sessionId]?.optJSONArray("screen_size")
                    ?: JSONArray()
                        .put(displayState.width.coerceAtLeast(0))
                        .put(displayState.height.coerceAtLeast(0)),
            )
            .put("session_active", runtimeGuiSnapshots.containsKey(sessionId))
    }

    private fun runtimeSessionStateJson(
        sessionId: String,
        includeAudit: Boolean = true,
        maxAudit: Int? = null,
    ): JSONObject =
        rawRuntimeSessionStore.sessionStateJson(
            sessionId = sessionId,
            includeAudit = includeAudit,
            maxAudit = maxAudit,
        )
            .put("ssh_bound", runtimeSshBindings.containsKey(sessionId))
            .put("ftp_bound", runtimeFtpBindings.containsKey(sessionId))
            .put("gui_active", runtimeGuiSnapshots.containsKey(sessionId) || agentModeController.displayState.value.isActive)
            .put("web_active", runtimeWebSessions.containsKey(sessionId) || runtimeWebClients.containsKey(sessionId))

    private suspend fun executeRuntimeWebRead(
        validation: RawAgentActionValidation,
        startedAt: Long,
    ): String {
        val url = validation.arguments.stringValue("url").ifBlank {
            runtimeWebSessions[validation.sessionId]?.finalUrl.orEmpty()
        }
        if (url.isBlank()) {
            return runtimeObservation(
                ok = false,
                reason = "web_url_required",
                validation = validation,
                startedAt = startedAt,
                web = JSONObject().put("driver", RawAgentRuntimeDriver.Web.storageValue),
            )
        }
        val maxChars = (validation.arguments.intValue("max_chars", "maxChars") ?: 20_000)
            .coerceIn(1, 200_000)
        val fetchedPage = fetchRuntimeWebPage(
            sessionId = validation.sessionId,
            url = url,
            maxChars = maxChars,
        ).getOrElse { throwable ->
            return runtimeObservation(
                ok = false,
                reason = throwable.message?.takeIf(String::isNotBlank) ?: "web_read_failed",
                validation = validation,
                startedAt = startedAt,
                web = JSONObject()
                    .put("url", url)
                    .put("driver", RawAgentRuntimeDriver.Web.storageValue),
            )
        }
        val artifacts = writeRuntimeWebArtifacts(
            sessionId = validation.sessionId,
            pathPrefix = RawAgentRuntimeTool.WebRead.wireName,
            page = fetchedPage,
        )
        val page = artifacts.page
        runtimeWebSessions[validation.sessionId] = page

        return runtimeObservation(
            ok = artifacts.ok,
            reason = if (artifacts.ok) "ok" else artifacts.reason,
            validation = validation,
            startedAt = startedAt,
            web = runtimeWebStateJson(page),
            artifacts = artifacts.artifacts,
        )
    }

    private suspend fun executeRuntimeWebAction(
        validation: RawAgentActionValidation,
        startedAt: Long,
    ): String {
        if (validation.tool == RawAgentRuntimeTool.WebState) {
            val state = runtimeWebSessions[validation.sessionId]
            return runtimeObservation(
                ok = state != null,
                reason = if (state != null) "ok" else "web_session_empty",
                validation = validation,
                startedAt = startedAt,
                web = state?.let(::runtimeWebStateJson) ?: runtimeWebSessionStateJson(validation.sessionId),
            )
        }
        if (validation.tool != RawAgentRuntimeTool.WebAction) {
            return runtimeObservation(
                ok = false,
                reason = "web_tool_invalid",
                validation = validation,
                startedAt = startedAt,
                web = runtimeWebSessionStateJson(validation.sessionId),
            )
        }

        val action = validation.arguments.stringValue("action").trim().lowercase(Locale.US)
        val maxChars = (validation.arguments.intValue("max_chars", "maxChars") ?: 20_000)
            .coerceIn(1, 200_000)
        val target = validation.arguments.stringValue("target").ifBlank {
            validation.arguments.stringValue("url")
        }
        val value = validation.arguments.stringValue("value")
        val currentState = runtimeWebSessions[validation.sessionId]
        val currentUrl = currentState?.finalUrl.orEmpty()
        val webRequest = when (action) {
            "navigate", "open", "goto", "read" -> runtimeWebReadRequest(
                url = target.ifBlank { value },
                maxChars = maxChars,
            )
            "click", "follow" -> runtimeWebReadRequest(
                url = resolveRuntimeWebLink(currentState, target.ifBlank { value }),
                maxChars = maxChars,
            )
            "reload", "refresh" -> runtimeWebReadRequest(
                url = currentUrl,
                maxChars = maxChars,
            )
            "submit", "form", "request", "post", "put", "patch", "delete" -> runtimeWebSubmitRequest(
                arguments = validation.arguments,
                action = action,
                state = currentState,
                target = target,
                value = value,
                maxChars = maxChars,
            )
            else -> {
                val fallbackUrl = target.ifBlank { value }
                if (validation.arguments.hasUsableValue("method") ||
                    validation.arguments.hasUsableValue("body") ||
                    validation.arguments.hasUsableValue("body_base64") ||
                    validation.arguments.hasUsableValue("bodyBase64") ||
                    validation.arguments.optJSONObject("fields") != null
                ) {
                    runtimeWebSubmitRequest(
                        arguments = validation.arguments,
                        action = action,
                        state = currentState,
                        target = fallbackUrl,
                        value = "",
                        maxChars = maxChars,
                    )
                } else {
                    runtimeWebReadRequest(
                        url = fallbackUrl,
                        maxChars = maxChars,
                    )
                }
            }
        }
        if (webRequest.url.isBlank()) {
            return runtimeObservation(
                ok = false,
                reason = when (action) {
                    "reload", "refresh", "click", "follow" -> "web_session_empty_or_target_not_found"
                    "submit", "form" -> "web_form_not_found"
                    else -> "web_url_required"
                },
                validation = validation,
                startedAt = startedAt,
                web = runtimeWebSessions[validation.sessionId]?.let(::runtimeWebStateJson)
                    ?: runtimeWebSessionStateJson(validation.sessionId),
            )
        }

        val fetchedPage = fetchRuntimeWebPage(
            sessionId = validation.sessionId,
            request = webRequest,
        ).getOrElse { throwable ->
            return runtimeObservation(
                ok = false,
                reason = throwable.message?.takeIf(String::isNotBlank) ?: "web_action_failed",
                validation = validation,
                startedAt = startedAt,
                web = JSONObject()
                    .put("url", webRequest.url)
                    .put("driver", RawAgentRuntimeDriver.Web.storageValue),
            )
        }
        val artifacts = writeRuntimeWebArtifacts(
            sessionId = validation.sessionId,
            pathPrefix = "${RawAgentRuntimeTool.WebAction.wireName}_$action",
            page = fetchedPage,
        )
        val page = artifacts.page
        runtimeWebSessions[validation.sessionId] = page
        return runtimeObservation(
            ok = artifacts.ok,
            reason = if (artifacts.ok) "ok" else artifacts.reason,
            validation = validation,
            startedAt = startedAt,
            web = runtimeWebStateJson(page).put("action", action),
            artifacts = artifacts.artifacts,
        )
    }

    private fun runtimeWebReadRequest(
        url: String,
        maxChars: Int,
    ): WebFetchRequest =
        WebFetchRequest(
            url = url,
            maxChars = maxChars,
        )

    private fun runtimeWebSubmitRequest(
        arguments: JSONObject,
        action: String,
        state: RuntimeWebPageState?,
        target: String,
        value: String,
        maxChars: Int,
    ): WebFetchRequest {
        val form = resolveRuntimeWebForm(
            state = state,
            target = arguments.stringValue("form").ifBlank { target },
            formIndex = arguments.intValue("form_index", "formIndex"),
        )
        val actionUrl = arguments.stringValue("url")
            .ifBlank { target.takeIf { it.contains("://") }.orEmpty() }
            .ifBlank { value.takeIf { it.contains("://") }.orEmpty() }
            .ifBlank { form?.action.orEmpty() }
            .ifBlank { state?.finalUrl.orEmpty() }
        val method = arguments.stringValue("method").ifBlank {
            when (action) {
                "post" -> "POST"
                "put" -> "PUT"
                "patch" -> "PATCH"
                "delete" -> "DELETE"
                "submit", "form" -> form?.method.orEmpty().ifBlank { "POST" }
                else -> "GET"
            }
        }
        val formFields = form
            ?.inputs
            ?.filter { it.name.isNotBlank() }
            ?.associate { input -> input.name to input.value }
            .orEmpty()
        val fields = formFields + arguments.stringObjectValue("fields")
        return WebFetchRequest(
            url = actionUrl,
            method = method,
            headers = arguments.stringObjectValue("headers"),
            body = arguments.stringValue("body"),
            bodyBase64 = arguments.stringValue("body_base64", "bodyBase64"),
            contentType = arguments.stringValue("content_type", "contentType"),
            fields = fields,
            maxChars = maxChars,
        )
    }

    private suspend fun fetchRuntimeWebPage(
        sessionId: String,
        url: String,
        maxChars: Int,
    ): Result<RuntimeWebPageState> =
        fetchRuntimeWebPage(
            sessionId = sessionId,
            request = runtimeWebReadRequest(
                url = url,
                maxChars = maxChars,
            ),
        )

    private suspend fun fetchRuntimeWebPage(
        sessionId: String,
        request: WebFetchRequest,
    ): Result<RuntimeWebPageState> {
        val renderedResult = if (request.canUseRenderedWebEngine()) {
            renderedWebToolsClient?.read(request)
        } else {
            null
        }
        val pageResult = renderedResult
            ?.recoverCatching {
                runtimeWebClient(sessionId).requestUrlAsMarkdown(request).getOrThrow()
            }
            ?: runtimeWebClient(sessionId).requestUrlAsMarkdown(request)
        return pageResult.map { page ->
            RuntimeWebPageState(
                requestUrl = page.requestUrl,
                finalUrl = page.finalUrl,
                title = page.title,
                contentType = page.contentType,
                statusCode = page.statusCode,
                requestMethod = page.requestMethod,
                text = page.markdown,
                links = page.links,
                forms = page.forms,
                truncated = page.wasTruncated,
                updatedAtMillis = System.currentTimeMillis(),
                screenshotBase64 = page.screenshotBase64,
                screenshotMimeType = page.screenshotMimeType,
                engine = page.engine,
                renderedBrowser = page.renderedBrowser,
                playwright = page.playwright,
                javascriptExecution = page.javascriptExecution,
            )
        }
    }

    private fun runtimeWebClient(sessionId: String): WebToolsClient =
        runtimeWebClients.getOrPut(sessionId) { WebToolsClient() }

    private fun WebFetchRequest.canUseRenderedWebEngine(): Boolean {
        val normalizedMethod = method.ifBlank { "GET" }.uppercase(Locale.US)
        return normalizedMethod == "GET" &&
            body.isBlank() &&
            bodyBase64.isBlank() &&
            fields.isEmpty()
    }

    private fun runtimeWebSessionStateJson(sessionId: String): JSONObject =
        runtimeWebSessions[sessionId]?.let(::runtimeWebStateJson)
            ?: emptyRuntimeWebStateJson(
                sessionActive = runtimeWebSessions.containsKey(sessionId) || runtimeWebClients.containsKey(sessionId),
            )

    private fun resolveRuntimeWebForm(
        state: RuntimeWebPageState?,
        target: String,
        formIndex: Int?,
    ): FetchedWebForm? {
        val forms = state?.forms.orEmpty()
        if (forms.isEmpty()) return null
        formIndex?.let { index ->
            return forms.firstOrNull { it.index == index }
        }
        val trimmedTarget = target.trim()
        trimmedTarget.toIntOrNull()?.let { index ->
            return forms.firstOrNull { it.index == index }
        }
        if (trimmedTarget.isBlank() && forms.size == 1) {
            return forms.first()
        }
        val normalizedTarget = trimmedTarget.lowercase(Locale.US)
        return forms.firstOrNull { form ->
            form.action.equals(trimmedTarget, ignoreCase = true) ||
                form.text.lowercase(Locale.US).contains(normalizedTarget) ||
                form.inputs.any { input ->
                    input.name.equals(trimmedTarget, ignoreCase = true) ||
                        input.label.lowercase(Locale.US).contains(normalizedTarget)
                }
        }
    }

    private fun runtimeWebStateJson(page: RuntimeWebPageState): JSONObject =
        JSONObject()
            .put("url", page.finalUrl)
            .put("request_url", page.requestUrl)
            .put("title", page.title)
            .put("text", page.text)
            .put("content_type", page.contentType)
            .put("status_code", page.statusCode)
            .put("method", page.requestMethod)
            .put("snapshot", page.snapshotUri)
            .put("snapshot_uri", page.snapshotUri)
            .put("screenshot", page.screenshotUri)
            .put("screenshot_uri", page.screenshotUri)
            .put("truncated", page.truncated)
            .put("driver", RawAgentRuntimeDriver.Web.storageValue)
            .put("engine", page.engine)
            .put("rendered_browser", page.renderedBrowser)
            .put("playwright", page.playwright)
            .put("javascript_execution", page.javascriptExecution)
            .put("capabilities", RawAgentRuntimeStandard.webDriverCapabilitiesJson())
            .put("session_active", true)
            .put(
                "links",
                JSONArray().apply {
                    page.links.forEach { link ->
                        put(
                            JSONObject()
                                .put("index", link.index)
                                .put("text", link.text)
                                .put("url", link.url)
                        )
                    }
                },
            )
            .put(
                "forms",
                JSONArray().apply {
                    page.forms.forEach { form ->
                        put(
                            JSONObject()
                                .put("index", form.index)
                                .put("method", form.method)
                                .put("action", form.action)
                                .put("text", form.text)
                                .put(
                                    "inputs",
                                    JSONArray().apply {
                                        form.inputs.forEach { input ->
                                            put(
                                                JSONObject()
                                                    .put("index", input.index)
                                                    .put("name", input.name)
                                                    .put("type", input.type)
                                                    .put("value", input.value)
                                                    .put("label", input.label)
                                                    .put("required", input.required)
                                                    .put(
                                                        "options",
                                                        JSONArray().apply { input.options.forEach(::put) },
                                                    )
                                            )
                                        }
                                    },
                                )
                        )
                    }
                },
            )
            .put("observed_at_ms", page.updatedAtMillis)

    private fun emptyRuntimeWebStateJson(sessionActive: Boolean = false): JSONObject =
        JSONObject()
            .put("url", "")
            .put("title", "")
            .put("text", "")
            .put("links", JSONArray())
            .put("forms", JSONArray())
            .put("snapshot", "")
            .put("snapshot_uri", "")
            .put("screenshot", "")
            .put("screenshot_uri", "")
            .put("driver", RawAgentRuntimeDriver.Web.storageValue)
            .put("engine", RawAgentRuntimeStandard.webDriverCapabilitiesJson().getString("engine"))
            .put("rendered_browser", RawAgentRuntimeStandard.webDriverCapabilitiesJson().getBoolean("rendered_browser"))
            .put("playwright", false)
            .put("javascript_execution", RawAgentRuntimeStandard.webDriverCapabilitiesJson().getBoolean("javascript_execution"))
            .put("capabilities", RawAgentRuntimeStandard.webDriverCapabilitiesJson())
            .put("session_active", sessionActive)

    private fun resolveRuntimeWebLink(
        state: RuntimeWebPageState?,
        target: String,
    ): String {
        val trimmedTarget = target.trim()
        if (trimmedTarget.isBlank()) return ""
        if (trimmedTarget.contains("://")) return trimmedTarget
        val index = trimmedTarget.toIntOrNull()
        if (index != null) {
            return state?.links?.firstOrNull { it.index == index }?.url.orEmpty()
        }
        val normalizedTarget = trimmedTarget.lowercase(Locale.US)
        return state
            ?.links
            ?.firstOrNull { link ->
                link.text.equals(trimmedTarget, ignoreCase = true) ||
                    link.url.equals(trimmedTarget, ignoreCase = true) ||
                    link.text.lowercase(Locale.US).contains(normalizedTarget) ||
                    link.url.lowercase(Locale.US).contains(normalizedTarget)
            }
            ?.url
            .orEmpty()
    }

    private fun writeRuntimeWebSnapshotArtifact(
        sessionId: String,
        pathPrefix: String,
        page: RuntimeWebPageState,
    ): RawAgentRuntimeStoreResult {
        val safePrefix = pathPrefix.replace(Regex("""[^A-Za-z0-9_.-]"""), "_")
        return rawRuntimeSessionStore.writeArtifact(
            sessionId = sessionId,
            path = "web/$safePrefix-${System.currentTimeMillis()}.md",
            content = buildRuntimeWebSnapshotContent(page),
            contentBase64 = "",
        )
    }

    private fun writeRuntimeWebArtifacts(
        sessionId: String,
        pathPrefix: String,
        page: RuntimeWebPageState,
    ): RuntimeWebArtifacts {
        val snapshot = writeRuntimeWebSnapshotArtifact(
            sessionId = sessionId,
            pathPrefix = pathPrefix,
            page = page,
        )
        val artifacts = JSONArray()
        snapshot.artifacts.copyInto(artifacts)
        val screenshot = if (page.screenshotBase64.isNotBlank()) {
            val safePrefix = pathPrefix.replace(Regex("""[^A-Za-z0-9_.-]"""), "_")
            rawRuntimeSessionStore.writeArtifact(
                sessionId = sessionId,
                path = "web/$safePrefix-${System.currentTimeMillis()}.jpg",
                content = "",
                contentBase64 = page.screenshotBase64,
            )
        } else {
            RawAgentRuntimeStoreResult(ok = true, reason = "ok")
        }
        screenshot.artifacts.copyInto(artifacts)
        val snapshotUri = snapshot.artifacts.optJSONObject(0)?.optString("uri").orEmpty()
        val screenshotUri = screenshot.artifacts.optJSONObject(0)?.optString("uri").orEmpty()
        val ok = snapshot.ok && screenshot.ok
        val reason = when {
            ok -> "ok"
            !snapshot.ok -> snapshot.reason.ifBlank { "web_snapshot_write_failed" }
            else -> screenshot.reason.ifBlank { "web_screenshot_write_failed" }
        }
        return RuntimeWebArtifacts(
            ok = ok,
            reason = reason,
            page = page.copy(
                snapshotUri = snapshotUri,
                screenshotUri = screenshotUri,
            ),
            artifacts = artifacts,
        )
    }

    private fun JSONArray.copyInto(target: JSONArray) {
        for (index in 0 until length()) {
            target.put(opt(index))
        }
    }

    private fun buildRuntimeWebSnapshotContent(page: RuntimeWebPageState): String = buildString {
        appendLine("# ${page.title.ifBlank { page.finalUrl }}")
        appendLine()
        appendLine("request_url: ${page.requestUrl}")
        appendLine("url: ${page.finalUrl}")
        appendLine("status_code: ${page.statusCode}")
        appendLine("method: ${page.requestMethod}")
        appendLine("content_type: ${page.contentType}")
        appendLine("truncated: ${page.truncated}")
        appendLine("observed_at_ms: ${page.updatedAtMillis}")
        appendLine()
        append(page.text)
    }.take(200_000)

    private fun executeRuntimeArtifactAction(
        validation: RawAgentActionValidation,
        startedAt: Long,
    ): String {
        val result = when (validation.tool) {
            RawAgentRuntimeTool.ArtifactList -> rawRuntimeSessionStore.listArtifacts(validation.sessionId)
            RawAgentRuntimeTool.ArtifactRead -> rawRuntimeSessionStore.readArtifact(
                sessionId = validation.sessionId,
                uri = validation.arguments.stringValue("uri"),
            )
            RawAgentRuntimeTool.ArtifactWrite -> rawRuntimeSessionStore.writeArtifact(
                sessionId = validation.sessionId,
                path = validation.arguments.stringValue("path"),
                content = validation.arguments.stringValue("content"),
                contentBase64 = validation.arguments.stringValue("content_base64", "contentBase64"),
            )
            RawAgentRuntimeTool.ArtifactExport -> rawRuntimeSessionStore.exportArtifacts(
                sessionId = validation.sessionId,
                format = validation.arguments.stringValue("format").ifBlank { "zip" },
            )
            else -> RawAgentRuntimeStoreResult(ok = false, reason = "artifact_tool_invalid")
        }
        return runtimeObservation(
            ok = result.ok,
            reason = result.reason,
            validation = validation,
            startedAt = startedAt,
            artifacts = result.artifacts,
        )
    }

    private fun runtimeObservation(
        ok: Boolean,
        reason: String,
        validation: RawAgentActionValidation,
        startedAt: Long,
        session: JSONObject = JSONObject(),
        tty: JSONObject = JSONObject(),
        gui: JSONObject = JSONObject(),
        web: JSONObject = JSONObject(),
        ftp: JSONObject = JSONObject(),
        artifacts: JSONArray = JSONArray(),
        screenshotBase64: String = "",
        screenshotMimeType: String = "",
    ): String {
        val durationMs = elapsedSince(startedAt)
        val tool = validation.tool
        val observedAtMillis = System.currentTimeMillis()
        val effectiveSession = if (tool?.surface == RawAgentRuntimeSurface.Session) {
            session.takeIf { it.length() > 0 } ?: runtimeSessionStateJson(validation.sessionId)
        } else {
            session
        }
        val effectiveTty = tty.withLiveMeta(tool, RawAgentRuntimeSurface.Ssh, observedAtMillis)
        val effectiveGui = gui.withLiveMeta(tool, RawAgentRuntimeSurface.Gui, observedAtMillis)
        val effectiveWeb = web.withLiveMeta(tool, RawAgentRuntimeSurface.Web, observedAtMillis)
        val effectiveFtp = ftp.withLiveMeta(tool, RawAgentRuntimeSurface.Ftp, observedAtMillis)
        if (tool?.surface == RawAgentRuntimeSurface.Gui && effectiveGui.length() > 0) {
            runtimeGuiSnapshots[validation.sessionId] = JSONObject(effectiveGui.toString())
        }
        rawRuntimeSessionStore.recordAction(
            sessionId = validation.sessionId,
            tool = tool?.wireName.orEmpty(),
            ok = ok,
            reason = reason,
            durationMs = durationMs,
            action = validation.arguments,
            sessionObservation = effectiveSession,
            tty = effectiveTty,
            gui = effectiveGui,
            web = effectiveWeb,
            ftp = effectiveFtp,
            artifacts = artifacts,
        )
        val observation = RawAgentRuntimeStandard.standardObservation(
            ok = ok,
            reason = reason,
            sessionId = validation.sessionId,
            tool = tool?.wireName ?: "",
            session = effectiveSession.withLiveMeta(tool, RawAgentRuntimeSurface.Session, observedAtMillis),
            tty = effectiveTty,
            gui = effectiveGui,
            web = effectiveWeb,
            ftp = effectiveFtp,
            artifacts = artifacts.appendRuntimeArtifacts(
                rawRuntimeSessionStore.sessionStateArtifacts(validation.sessionId)
            ),
            durationMs = durationMs,
        )
        if (screenshotBase64.isNotBlank()) {
            observation.put("screenshot_base64", screenshotBase64)
            observation.put("screenshot_mime_type", screenshotMimeType.ifBlank { "image/png" })
        }
        return observation.toString()
    }

    private fun recordRejectedRuntimeAction(
        validation: RawAgentActionValidation,
        toolName: String,
        reason: String,
        durationMs: Long,
        session: JSONObject,
        tty: JSONObject = JSONObject(),
        gui: JSONObject = JSONObject(),
        web: JSONObject = JSONObject(),
        ftp: JSONObject = JSONObject(),
        artifacts: JSONArray = JSONArray(),
    ) {
        if (validation.sessionId.isBlank() || !rawRuntimeSessionStore.exists(validation.sessionId)) return
        rawRuntimeSessionStore.recordAction(
            sessionId = validation.sessionId,
            tool = toolName,
            ok = false,
            reason = reason,
            durationMs = durationMs,
            action = validation.arguments,
            sessionObservation = session,
            tty = tty,
            gui = gui,
            web = web,
            ftp = ftp,
            artifacts = artifacts,
        )
    }

    private fun elapsedSince(startedAt: Long): Long =
        SystemClock.elapsedRealtime() - startedAt

    private suspend fun executeTavilySearch(
        settings: AppSettings,
        argumentsJson: String,
    ): String {
        if (settings.tavilyApiKey.isBlank()) {
            return JSONObject().apply {
                put("ok", false)
                put(
                    "errmsg",
                    "Tavily API key is not configured. Add it in Settings > Web Tools before using tavily_search.",
                )
            }.toString()
        }

        val arguments = runCatching { JSONObject(argumentsJson) }.getOrNull()
            ?: return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Arguments were not valid JSON.")
            }.toString()

        val query = arguments.optString("query").trim()
        if (query.isBlank()) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Missing required 'query' argument.")
            }.toString()
        }

        val response = webToolsClient.searchTavily(
            apiKey = settings.tavilyApiKey,
            baseUrl = settings.tavilyBaseUrl,
            request = TavilySearchRequest(
                query = query,
                topic = arguments.stringValue("topic").ifBlank { "general" },
                searchDepth = arguments.stringValue("search_depth", "searchDepth").ifBlank { "basic" },
                maxResults = arguments.intValue("max_results", "maxResults") ?: 5,
                timeRange = arguments.stringValue("time_range", "timeRange").ifBlank { null },
                includeAnswer = arguments.booleanValue("include_answer", "includeAnswer") ?: true,
                includeRawContent = arguments.booleanValue("include_raw_content", "includeRawContent") ?: false,
                includeDomains = arguments.stringArrayValue("include_domains", "includeDomains"),
                excludeDomains = arguments.stringArrayValue("exclude_domains", "excludeDomains"),
                country = arguments.stringValue("country").ifBlank { null },
                startDate = arguments.stringValue("start_date", "startDate").ifBlank { null },
                endDate = arguments.stringValue("end_date", "endDate").ifBlank { null },
            ),
        ).getOrElse { throwable ->
            return toolFailureOutput(throwable, "Tavily search failed.") {
                put("query", query)
            }
        }

        response.put("ok", true)
        response.put("stdout", buildTavilySearchSummary(response))
        return response.toString()
    }

    private fun executeGetTime(argumentsJson: String): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrDefault(JSONObject())
        val requestedZone = arguments.optString("timezone")
            .trim()
            .takeIf(String::isNotBlank)
        val zone = requestedZone
            ?.let { zoneId -> runCatching { ZoneId.of(zoneId) }.getOrNull() }
            ?: ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone)
        val utcNow = now.toInstant().atZone(ZoneId.of("UTC"))
        return JSONObject().apply {
            put("ok", true)
            put("timezone", zone.id)
            put("current_datetime", now.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
            put("current_date", now.toLocalDate().toString())
            put("current_time", now.toLocalTime().withNano(0).toString())
            put("utc_datetime", utcNow.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
            put("unix_timestamp", now.toEpochSecond())
            put("unix_timestamp_ms", now.toInstant().toEpochMilli())
            put("offset", now.offset.toString())
        }.toString()
    }

    private suspend fun executeSleep(argumentsJson: String): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrNull()
            ?: return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Arguments were not valid JSON.")
            }.toString()

        val durationMillis = arguments.takeIf { it.has("duration_ms") }?.optLong("duration_ms")
            ?: arguments.takeIf { it.has("durationMs") }?.optLong("durationMs")
            ?: -1L

        if (durationMillis < 0L) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "Missing required 'duration_ms' argument.")
            }.toString()
        }
        if (durationMillis > MaxSleepDurationMillis) {
            return JSONObject().apply {
                put("ok", false)
                put("errmsg", "'duration_ms' must be between 0 and $MaxSleepDurationMillis.")
            }.toString()
        }

        delay(durationMillis)
        return JSONObject().apply {
            put("ok", true)
            put("duration_ms", durationMillis)
            put("stdout", "Slept for ${durationMillis}ms.")
        }.toString()
    }

    private fun injectDefaultWorkingDirectory(
        argumentsJson: String,
        workspaceDirectory: String,
    ): String {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrNull() ?: return argumentsJson

        val snake = arguments.cleanOptionalString("working_directory")
        val camel = arguments.cleanOptionalString("workingDirectory")

        arguments.remove("working_directory")
        arguments.remove("workingDirectory")

        when {
            snake.isNotBlank() -> arguments.put("working_directory", snake)
            camel.isNotBlank() -> arguments.put("working_directory", camel)
            else -> arguments.put("working_directory", workspaceDirectory)
        }

        return arguments.toString()
    }

    private fun guessImageMimeType(path: String): String? {
        val guessedMimeType = workspaceFileBridge.guessMimeType(path)
        if (guessedMimeType.startsWith("image/")) return guessedMimeType

        return when (path.substringAfterLast('.', "").lowercase()) {
            "jpg",
            "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "bmp" -> "image/bmp"
            else -> null
        }
    }

    private fun isLikelyTextResource(fileName: String, bytes: ByteArray): Boolean {
        if (bytes.any { it == 0.toByte() }) return false
        val extension = fileName.substringAfterLast('.', "").lowercase()
        if (extension in TextSkillResourceExtensions) return true
        val sample = bytes.take(512)
        if (sample.isEmpty()) return true
        return sample.count { byte ->
            val value = byte.toInt() and 0xff
            value == 9 || value == 10 || value == 13 || value in 32..126
        } >= sample.size * 9 / 10
    }

    private fun buildAgentInstructions(
        systemPrompt: String,
        activeSkills: List<ActiveSkillContext>,
        agentGoal: AgentGoal?,
    ): String = buildLabModelInstructions(
        systemPrompt = systemPrompt,
        activeSkills = activeSkills,
        agentGoal = agentGoal,
    )

    private fun shouldForceToolUse(latestUserText: String): Boolean {
        return shouldForceLabToolUseForText(latestUserText)
    }

    private fun buildTavilySearchSummary(response: JSONObject): String = buildString {
        val answer = response.optString("answer").trim()
        if (answer.isNotBlank()) {
            append(answer)
        }

        val results = response.optJSONArray("results") ?: JSONArray()
        if (results.length() > 0) {
            if (isNotEmpty()) append("\n\n")
            append("Top results:")
            for (index in 0 until minOf(results.length(), 5)) {
                val result = results.optJSONObject(index) ?: continue
                append("\n")
                append(index + 1)
                append(". ")
                append(result.optString("title").ifBlank { result.optString("url") })
                val url = result.optString("url").trim()
                if (url.isNotBlank()) {
                    append(" - ")
                    append(url)
                }
                val snippet = result.optString("content").trim()
                if (snippet.isNotBlank()) {
                    append("\n")
                    append(snippet.take(280))
                }
            }
        }
    }

    private fun JSONObject.stringValue(
        primaryKey: String,
        aliasKey: String? = null,
    ): String {
        val primary = cleanOptionalString(primaryKey)
        if (primary.isNotBlank()) return primary
        return aliasKey?.let { cleanOptionalString(it) }.orEmpty()
    }

    private fun JSONObject.intValue(
        primaryKey: String,
        aliasKey: String? = null,
    ): Int? = when {
        hasUsableValue(primaryKey) -> optInt(primaryKey)
        aliasKey != null && hasUsableValue(aliasKey) -> optInt(aliasKey)
        else -> null
    }

    private fun JSONObject.booleanValue(
        primaryKey: String,
        aliasKey: String? = null,
    ): Boolean? = when {
        hasUsableValue(primaryKey) -> optBoolean(primaryKey)
        aliasKey != null && hasUsableValue(aliasKey) -> optBoolean(aliasKey)
        else -> null
    }

    private fun JSONObject.stringArrayValue(
        primaryKey: String,
        aliasKey: String? = null,
    ): List<String> {
        val array = when {
            hasUsableValue(primaryKey) -> optJSONArray(primaryKey)
            aliasKey != null && hasUsableValue(aliasKey) -> optJSONArray(aliasKey)
            else -> null
        } ?: return emptyList()

        return buildList {
            for (index in 0 until array.length()) {
                val value = array.optString(index).trim()
                if (value.isNotEmpty()) {
                    add(value)
                }
            }
        }
    }

    private fun JSONObject.stringObjectValue(
        primaryKey: String,
        aliasKey: String? = null,
    ): Map<String, String> {
        val source = when {
            has(primaryKey) && !isNull(primaryKey) -> optJSONObject(primaryKey)
            aliasKey != null && has(aliasKey) && !isNull(aliasKey) -> optJSONObject(aliasKey)
            else -> null
        } ?: return emptyMap()

        return buildMap {
            val keys = source.keys()
            while (keys.hasNext()) {
                val key = keys.next().trim()
                if (key.isBlank()) continue
                val value = source.opt(key)
                put(
                    key,
                    when (value) {
                        null, JSONObject.NULL -> ""
                        is JSONObject, is JSONArray -> value.toString()
                        else -> value.toString()
                    },
                )
            }
        }
    }

    private fun JSONObject.hasUsableValue(key: String): Boolean =
        has(key) && !isNull(key) && !cleanOptionalString(key).equals("null", ignoreCase = true)

    private fun JSONObject.cleanOptionalString(key: String): String {
        if (!has(key) || isNull(key)) return ""
        val value = optString(key).trim()
        return value.takeUnless { it.equals("null", ignoreCase = true) || it.equals("undefined", ignoreCase = true) }
            .orEmpty()
    }

    private fun buildReadToolDefinition(): JSONObject = buildToolDefinition(
        name = "read",
        description = "Read a text file from Termux with optional line-based offset and limit. path accepts ~ or ~/... for the Termux home directory.",
        properties = JSONObject().apply {
            put("path", stringProperty("The file path to read."))
            put("offset", integerProperty("Optional zero-based line offset to start reading from."))
            put("limit", integerProperty("Optional maximum number of lines to return."))
            put(
                "showLineNumbers",
                booleanProperty("Whether stdout should prefix each returned line with its original 1-based line number."),
            )
            put(
                "show_line_numbers",
                booleanProperty("Alias of showLineNumbers."),
            )
            put(
                "workingDirectory",
                stringProperty("Optional working directory used to resolve relative paths."),
            )
            put(
                "working_directory",
                stringProperty("Alias of workingDirectory."),
            )
        },
        required = listOf("path"),
    )

    private fun buildEditToolDefinition(): JSONObject = buildToolDefinition(
        name = "edit",
        description = "Precisely edit a text file using exact oldText/newText replacements. For one edit use only oldText/newText. For multiple edits use only edits[]. path accepts ~ or ~/... for the Termux home directory.",
        properties = JSONObject().apply {
            put("path", stringProperty("The file path to edit."))
            put("oldText", stringProperty("For a single edit only, the exact text to replace. Omit this when using edits[]."))
            put("newText", stringProperty("For a single edit only, the replacement text. Omit this when using edits[]."))
            put(
                "edits",
                JSONObject().apply {
                    put("type", "array")
                    put(
                        "description",
                        "For multiple edits only, a list of non-overlapping precise replacements. Omit top-level oldText/newText when using this.",
                    )
                    put(
                        "items",
                        JSONObject().apply {
                            put("type", "object")
                            put(
                                "properties",
                                JSONObject().apply {
                                    put("oldText", stringProperty("The exact text to replace."))
                                    put("newText", stringProperty("The replacement text."))
                                }
                            )
                            put("required", JSONArray().put("oldText").put("newText"))
                            put("additionalProperties", false)
                        }
                    )
                }
            )
            put(
                "workingDirectory",
                stringProperty("Optional working directory used to resolve relative paths."),
            )
            put(
                "working_directory",
                stringProperty("Alias of workingDirectory."),
            )
        },
        required = listOf("path"),
    )

    private fun buildWriteToolDefinition(): JSONObject = buildToolDefinition(
        name = "write",
        description = "Create a new text file or completely overwrite an existing text file. path accepts ~ or ~/... for the Termux home directory.",
        properties = JSONObject().apply {
            put("path", stringProperty("The file path to create or overwrite."))
            put("content", stringProperty("The full file contents to write."))
            put(
                "workingDirectory",
                stringProperty("Optional working directory used to resolve relative paths."),
            )
            put(
                "working_directory",
                stringProperty("Alias of workingDirectory."),
            )
        },
        required = listOf("path", "content"),
    )

    private fun buildGrepToolDefinition(): JSONObject = buildToolDefinition(
        name = "grep",
        description = "Search for text or a regex pattern inside a file or directory tree. path accepts ~ or ~/... for the Termux home directory.",
        properties = JSONObject().apply {
            put("path", stringProperty("The file or directory path to search."))
            put("pattern", stringProperty("The text or regex pattern to search for."))
            put("isRegex", booleanProperty("Whether pattern should be treated as a regex."))
            put("caseSensitive", booleanProperty("Whether the search should be case-sensitive."))
            put("maxResults", integerProperty("Optional maximum number of matches to return."))
            put(
                "workingDirectory",
                stringProperty("Optional working directory used to resolve relative paths."),
            )
            put(
                "working_directory",
                stringProperty("Alias of workingDirectory."),
            )
        },
        required = listOf("path", "pattern"),
    )

    private fun buildFindToolDefinition(): JSONObject = buildToolDefinition(
        name = "find",
        description = "Find files or directories by glob pattern. path accepts ~ or ~/... for the Termux home directory.",
        properties = JSONObject().apply {
            put("path", stringProperty("The directory path to search in."))
            put("pattern", stringProperty("The glob pattern to match, such as *.kt."))
            put(
                "type",
                stringProperty("Optional match type: any, file, or directory."),
            )
            put("caseSensitive", booleanProperty("Whether the glob match should be case-sensitive."))
            put("maxDepth", integerProperty("Optional maximum search depth."))
            put("maxResults", integerProperty("Optional maximum number of results to return."))
            put(
                "workingDirectory",
                stringProperty("Optional working directory used to resolve relative paths."),
            )
            put(
                "working_directory",
                stringProperty("Alias of workingDirectory."),
            )
        },
        required = listOf("path", "pattern"),
    )

    private fun buildLsToolDefinition(): JSONObject = buildToolDefinition(
        name = "ls",
        description = "List the contents of a directory or inspect a file path. path accepts ~ or ~/... for the Termux home directory.",
        properties = JSONObject().apply {
            put("path", stringProperty("The file or directory path to list."))
            put("recursive", booleanProperty("Whether to list recursively."))
            put("includeHidden", booleanProperty("Whether to include hidden files and directories."))
            put("maxDepth", integerProperty("Optional maximum recursion depth."))
            put("maxEntries", integerProperty("Optional maximum number of entries to return."))
            put(
                "workingDirectory",
                stringProperty("Optional working directory used to resolve relative paths."),
            )
            put(
                "working_directory",
                stringProperty("Alias of workingDirectory."),
            )
        },
        required = listOf("path"),
    )

    private fun buildBashToolDefinition(): JSONObject = JSONObject().apply {
        put("type", "function")
        put(
            "function",
            JSONObject().apply {
                put("name", "bash")
                put(
                    "description",
                    "Execute a bash command inside Termux on the user's Android device. The tool watches the command for up to 45 seconds. If the command is still running after that, it returns status=running, a run_id, and the latest stdout/stderr snapshot without interrupting the command. working_directory accepts ~ or ~/... for the Termux home directory."
                )
                put(
                    "parameters",
                    buildStrictToolParameters(
                        properties = JSONObject().apply {
                            put(
                                "command",
                                JSONObject().apply {
                                    put("type", "string")
                                    put("description", "The bash command or script to execute.")
                                }
                            )
                            put(
                                "working_directory",
                                JSONObject().apply {
                                    put("type", "string")
                                    put(
                                        "description",
                                        "Optional working directory inside Termux, for example ~/.lab/workspaces/<session-id>."
                                    )
                                }
                            )
                            put(
                                "workingDirectory",
                                JSONObject().apply {
                                    put("type", "string")
                                    put(
                                        "description",
                                        "Alias of working_directory."
                                    )
                                }
                            )
                        },
                        required = listOf("command"),
                    )
                )
                put("strict", true)
            }
        )
    }

    private fun buildFetchBashOutputToolDefinition(): JSONObject = buildToolDefinition(
        name = "fetch_bash_output",
        description = "Fetch the latest stdout/stderr snapshot and status for a previously started long-running bash command by run_id.",
        properties = JSONObject().apply {
            put("run_id", stringProperty("The run_id returned by bash when it reported status=running."))
            put("runId", stringProperty("Alias of run_id."))
            put("tail_bytes", integerProperty("Optional maximum number of bytes to return from the end of stdout and stderr."))
            put("tailBytes", integerProperty("Alias of tail_bytes."))
        },
        required = listOf("run_id"),
    )

    private fun buildKillBashToolDefinition(): JSONObject = buildToolDefinition(
        name = "kill_bash",
        description = "Stop a previously started long-running bash command by run_id and return its latest logs.",
        properties = JSONObject().apply {
            put("run_id", stringProperty("The run_id returned by bash when it reported status=running."))
            put("runId", stringProperty("Alias of run_id."))
            put("tail_bytes", integerProperty("Optional maximum number of bytes to return from the end of stdout and stderr."))
            put("tailBytes", integerProperty("Alias of tail_bytes."))
        },
        required = listOf("run_id"),
    )

    private fun buildGetTimeToolDefinition(): JSONObject = buildToolDefinition(
        name = "get_time",
        description = "Get precise current time from the device clock. Use this for exact current time, timezone conversion, timestamps, schedules, deadlines, and time-sensitive tasks instead of hard-coding dynamic time.",
        properties = JSONObject().apply {
            put("timezone", stringProperty("Optional IANA timezone id, such as UTC, Asia/Shanghai, or America/New_York. Omit to use the device timezone."))
        },
        required = emptyList(),
    )

    private fun buildSleepToolDefinition(): JSONObject = buildToolDefinition(
        name = "sleep",
        description = "Pause the agent for a fixed duration so a long-running bash command can continue before you fetch logs again.",
        properties = JSONObject().apply {
            put("duration_ms", integerProperty("How long to sleep in milliseconds. Use this before polling a running bash command again."))
            put("durationMs", integerProperty("Alias of duration_ms."))
        },
        required = listOf("duration_ms"),
    )

    private fun buildAnalyzeImageToolDefinition(): JSONObject = buildToolDefinition(
        name = "analyze_image",
        description = "Analyze an image file from the current workspace with model vision. Use this instead of assuming what an uploaded image contains.",
        properties = JSONObject().apply {
            put("path", stringProperty("The image file path to inspect. Relative paths resolve from the current workspace."))
            put("prompt", stringProperty("Optional question or instruction for what to inspect in the image."))
            put("model", stringProperty("Optional model id or model option key to use. Omit this to use the current main conversation model."))
            put("model_key", stringProperty("Optional exact model option key to use. Alias of model."))
            put("modelKey", stringProperty("Alias of model_key."))
            put(
                "workingDirectory",
                stringProperty("Optional working directory used to resolve relative paths."),
            )
            put(
                "working_directory",
                stringProperty("Alias of workingDirectory."),
            )
        },
        required = listOf("path"),
    )

    private fun buildFetchWebUrlToolDefinition(): JSONObject = buildToolDefinition(
        name = "fetch_web_url",
        description = "Fetch a specific HTTP or HTTPS URL and return the page content converted to Markdown. Use this when the user gives you a URL or you need the contents of one page.",
        properties = JSONObject().apply {
            put("url", stringProperty("The HTTP or HTTPS URL to fetch."))
            put("max_chars", integerProperty("Optional maximum number of Markdown characters to return."))
            put("maxChars", integerProperty("Alias of max_chars."))
        },
        required = listOf("url"),
    )

    private fun buildTavilySearchToolDefinition(): JSONObject = buildToolDefinition(
        name = "tavily_search",
        description = "Search the public web with Tavily. Requires a Tavily API key in Settings > Web Tools. Use this for web discovery or current online information.",
        properties = JSONObject().apply {
            put("query", stringProperty("The search query to execute."))
            put("topic", stringProperty("Optional search topic: general, news, or finance."))
            put("search_depth", stringProperty("Optional search depth: basic, advanced, fast, or ultra-fast."))
            put("max_results", integerProperty("Optional maximum number of results to return, between 1 and 20."))
            put("time_range", stringProperty("Optional recency filter, such as day, week, month, or year. Do not combine this with start_date or end_date."))
            put("include_answer", booleanProperty("Whether Tavily should include a synthesized answer."))
            put("include_raw_content", booleanProperty("Whether each result should include raw page content in Markdown."))
            put("include_domains", stringArrayProperty("Optional list of domains to include."))
            put("exclude_domains", stringArrayProperty("Optional list of domains to exclude."))
            put("country", stringProperty("Optional lowercase Tavily country value for localized general search, such as united states or china. Leave null when unsure."))
            put("start_date", stringProperty("Optional start date in YYYY-MM-DD format. Do not combine this with time_range."))
            put("end_date", stringProperty("Optional end date in YYYY-MM-DD format. Do not combine this with time_range."))
        },
        required = listOf("query"),
    )

    private fun buildRunToolBatchToolDefinition(): JSONObject = buildToolDefinition(
        name = "run_tool_batch",
        description = "Submit multiple Lab tool calls in one top-level tool call. mode=parallel runs only read-only, action-level parallel-safe calls at the same time; mode=sequential starts the next call only after the previous call finishes. Use sequential for edit, write, bash, runtime_action calls that mutate SSH/FTP/WEB/GUI state, configuration changes, goal updates, MCP tool calls, scheduled task changes, or any ordered work. If native parallel top-level tool calls are available, prefer direct multiple tool calls for simultaneous safe reads and use this tool for ordered sequential batches or fallback batching.",
        properties = JSONObject().apply {
            put(
                "mode",
                stringProperty("Execution mode: parallel for simultaneous execution, or sequential for one-after-another runtime execution."),
            )
            put(
                "calls",
                JSONObject().apply {
                    put("type", "array")
                    put("description", "Tool calls to execute.")
                    put(
                        "items",
                        JSONObject().apply {
                            put("type", "object")
                            put(
                                "properties",
                                JSONObject().apply {
                                    put("tool_name", stringProperty("The Lab tool name to call, such as read, bash, grep, edit, or mcp_call_tool."))
                                    put(
                                        "arguments_json",
                                        stringProperty("JSON object string containing the arguments for that tool, for example {\"path\":\"README.md\"}. Use {} when the tool has no arguments."),
                                    )
                                },
                            )
                            put("required", JSONArray().put("tool_name").put("arguments_json"))
                            put("additionalProperties", false)
                        },
                    )
                },
            )
        },
        required = listOf("mode", "calls"),
    )

    private fun buildGetGoalToolDefinition(): JSONObject = buildToolDefinition(
        name = "get_goal",
        description = "Get the current goal for this thread, including status, budgets, token and elapsed-time usage, and remaining token budget.",
        properties = JSONObject(),
        required = emptyList(),
    )

    private fun buildCreateGoalToolDefinition(): JSONObject = buildToolDefinition(
        name = "create_goal",
        description = "Create a goal only when explicitly requested by the user or system/developer instructions; do not infer goals from ordinary tasks. Set token_budget only when an explicit token budget is requested. Fails if a goal exists; use update_goal only for status.",
        properties = JSONObject().apply {
            put("objective", stringProperty("Required. The concrete objective to start pursuing. This starts a new active goal only when no goal is currently defined; if a goal already exists, this tool fails."))
            put("token_budget", integerProperty("Positive token budget for the new goal. Omit unless explicitly requested."))
        },
        required = listOf("objective"),
    )

    private fun buildUpdateGoalToolDefinition(): JSONObject = buildToolDefinition(
        name = "update_goal",
        description = "Update the existing goal. Use this tool only to mark the goal achieved or genuinely blocked. Set status to complete only when the objective has actually been achieved and no required work remains. Set status to blocked only when the same blocking condition has repeated for at least $MinAgentGoalBlockRecoveryAttempts consecutive goal turns and the agent cannot make meaningful progress without user input or an external-state change. Repeated blocked calls in the same turn do not count as recovery turns. You cannot use this tool to pause, resume, budget-limit, or usage-limit a goal; those status changes are controlled by the user or system. When marking a budgeted goal achieved with status complete, report the final token usage from the tool result to the user.",
        properties = JSONObject().apply {
            put("status", enumStringProperty(listOf("complete", "blocked"), "Required. Set to complete only when the objective is achieved and no required work remains. Set to blocked only after the same blocking condition has recurred for at least $MinAgentGoalBlockRecoveryAttempts consecutive goal turns."))
            put("detail", stringProperty("Optional concise completion note or exact blocker. For blocked, this must match the same blocking condition observed across the recovery audit."))
            put("reason", stringProperty("Alias of detail for providers or models that prefer reason wording."))
        },
        required = listOf("status"),
    )

    private fun buildAgentModeToolDefinition(): JSONObject = buildToolDefinition(
        name = "agent_display",
        description = "Operate GUI Control on an isolated Android virtual display with Lab's built-in live frame mirror and internal input layer. Use this only when GUI Control is selected in the chat composer.",
        properties = JSONObject().apply {
            put("action", stringProperty("One of: list_apps, start, status, launch, tap, long_tap, double_tap, swipe, key, text, screenshot, stop."))
            put("query", stringProperty("For list_apps: optional app label, package, or activity filter."))
            put("include_system", booleanProperty("For list_apps: whether to include system apps. Defaults to true."))
            put("includeSystem", booleanProperty("Alias of include_system."))
            put("max_results", integerProperty("For list_apps: maximum number of apps to return. Defaults to 500."))
            put("maxResults", integerProperty("Alias of max_results."))
            put("target", stringProperty("For launch: package name or exact app label."))
            put("x", integerProperty("For tap: normalized X coordinate from 0 to 1000."))
            put("y", integerProperty("For tap: normalized Y coordinate from 0 to 1000."))
            put("x1", integerProperty("For swipe: normalized start X coordinate from 0 to 1000."))
            put("y1", integerProperty("For swipe: normalized start Y coordinate from 0 to 1000."))
            put("x2", integerProperty("For swipe: normalized end X coordinate from 0 to 1000."))
            put("y2", integerProperty("For swipe: normalized end Y coordinate from 0 to 1000."))
            put("duration_ms", integerProperty("For swipe or long_tap: gesture duration in milliseconds."))
            put("durationMs", integerProperty("Alias of duration_ms."))
            put("interval_ms", integerProperty("For double_tap: delay between taps in milliseconds."))
            put("intervalMs", integerProperty("Alias of interval_ms."))
            put("key", stringProperty("For key: Android key code name or number, such as BACK, HOME, ENTER, or 4."))
            put("text", stringProperty("For text: text to type into the focused field."))
        },
        required = listOf("action"),
    )

    private fun buildActivateSkillToolDefinition(): JSONObject = buildToolDefinition(
        name = "activate_skill",
        description = "Load an installed Agent Skill into the current chat session. Use this when an installed skill matches the task or the user explicitly requests one.",
        properties = JSONObject().apply {
            put("name", stringProperty("The installed skill name or id to activate."))
        },
        required = listOf("name"),
    )

    private fun buildReadSkillResourceToolDefinition(): JSONObject = buildToolDefinition(
        name = "read_skill_resource",
        description = "Read a bundled file from an already active Agent Skill by relative path. Use this for progressive disclosure when a skill's SKILL.md tells you to inspect references, scripts, assets, or agents metadata.",
        properties = JSONObject().apply {
            put("skill", stringProperty("The active skill name or id."))
            put("relative_path", stringProperty("The resource path relative to the skill root, such as references/guide.md or scripts/run.py."))
            put("path", stringProperty("Alias of relative_path."))
            put("max_chars", integerProperty("Optional maximum number of UTF-8 text characters to return."))
        },
        required = listOf("skill"),
    )

    private fun buildMcpGenericToolDefinitions(): List<JSONObject> = listOf(
        buildToolDefinition(
            name = "mcp_list_tools",
            description = "List callable MCP tools across all connected servers or for one server.",
            properties = JSONObject().apply {
                put("server_id", stringProperty("Optional MCP server id to filter by."))
                put("serverId", stringProperty("Alias of server_id."))
            },
            required = emptyList(),
        ),
        buildToolDefinition(
            name = "mcp_call_tool",
            description = "Call an MCP tool by server id and tool name.",
            properties = JSONObject().apply {
                put("server_id", stringProperty("The MCP server id to call."))
                put("serverId", stringProperty("Alias of server_id."))
                put("tool_name", stringProperty("The MCP tool name to invoke."))
                put("toolName", stringProperty("Alias of tool_name."))
                put(
                    "arguments",
                    JSONObject().apply {
                        put("type", "object")
                        put("description", "Arguments to pass to the MCP tool.")
                        put("additionalProperties", true)
                    },
                )
            },
            required = listOf("server_id", "tool_name"),
        ),
        buildToolDefinition(
            name = "mcp_list_resources",
            description = "List available MCP resources across all connected servers or for one server.",
            properties = JSONObject().apply {
                put("server_id", stringProperty("Optional MCP server id to filter by."))
                put("serverId", stringProperty("Alias of server_id."))
            },
            required = emptyList(),
        ),
        buildToolDefinition(
            name = "mcp_read_resource",
            description = "Read a specific MCP resource from a connected server.",
            properties = JSONObject().apply {
                put("server_id", stringProperty("The MCP server id to read from."))
                put("serverId", stringProperty("Alias of server_id."))
                put("uri", stringProperty("The MCP resource URI."))
            },
            required = listOf("server_id", "uri"),
        ),
        buildToolDefinition(
            name = "mcp_list_prompts",
            description = "List available MCP prompts across all connected servers or for one server.",
            properties = JSONObject().apply {
                put("server_id", stringProperty("Optional MCP server id to filter by."))
                put("serverId", stringProperty("Alias of server_id."))
            },
            required = emptyList(),
        ),
        buildToolDefinition(
            name = "mcp_get_prompt",
            description = "Fetch a rendered MCP prompt from a connected server.",
            properties = JSONObject().apply {
                put("server_id", stringProperty("The MCP server id to query."))
                put("serverId", stringProperty("Alias of server_id."))
                put("name", stringProperty("The MCP prompt name."))
                put(
                    "arguments",
                    JSONObject().apply {
                        put("type", "object")
                        put("description", "Optional prompt arguments.")
                        put("additionalProperties", true)
                    },
                )
            },
            required = listOf("server_id", "name"),
        ),
    )

    private fun buildMcpToolDefinition(binding: McpToolBinding): JSONObject = JSONObject().apply {
        put("type", "function")
        put(
            "function",
            JSONObject().apply {
                put("name", binding.namespacedToolName)
                put(
                    "description",
                    buildString {
                        append("Call MCP tool ")
                        append(binding.serverName)
                        append("/")
                        append(binding.toolName)
                        if (binding.description.isNotBlank()) {
                            append(": ")
                            append(binding.description)
                        }
                    },
                )
                put(
                    "parameters",
                    JSONObject(binding.inputSchema.toString()).apply {
                        if (!has("type")) put("type", "object")
                    },
                )
                put("strict", false)
            },
        )
    }

    private fun buildToolDefinition(
        name: String,
        description: String,
        properties: JSONObject,
        required: List<String>,
    ): JSONObject = JSONObject().apply {
        put("type", "function")
        put(
            "function",
            JSONObject().apply {
                put("name", name)
                put("description", description)
                put(
                    "parameters",
                    buildStrictToolParameters(
                        properties = properties,
                        required = required,
                    )
                )
                put("strict", true)
            }
        )
    }

    private fun stringProperty(description: String): JSONObject = JSONObject().apply {
        put("type", "string")
        put("description", description)
    }

    private fun integerProperty(description: String): JSONObject = JSONObject().apply {
        put("type", "integer")
        put("description", description)
    }

    private fun enumStringProperty(values: List<String>, description: String): JSONObject = JSONObject().apply {
        put("type", "string")
        put("description", description)
        put("enum", JSONArray().apply { values.forEach(::put) })
    }

    private fun booleanProperty(description: String): JSONObject = JSONObject().apply {
        put("type", "boolean")
        put("description", description)
    }

    private fun stringArrayProperty(description: String): JSONObject = JSONObject().apply {
        put("type", "array")
        put("description", description)
        put(
            "items",
            JSONObject().apply {
                put("type", "string")
            },
        )
    }

    private fun extractMcpServerId(arguments: JSONObject): String =
        arguments.optString("server_id").trim().ifBlank {
            arguments.optString("serverId").trim()
        }

    private fun looksLikeMcpToolCallName(toolName: String): Boolean =
        toolName.startsWith("mcp__") || toolName.contains(':')
}

private fun JSONArray.appendRuntimeArtifacts(items: JSONArray): JSONArray =
    JSONArray().apply {
        for (index in 0 until this@appendRuntimeArtifacts.length()) {
            put(this@appendRuntimeArtifacts.get(index))
        }
        for (index in 0 until items.length()) {
            put(items.get(index))
        }
    }

private fun JSONArray?.containsRuntimeSurface(surface: String): Boolean {
    if (this == null) return false
    val normalizedSurface = surface.trim().lowercase(Locale.US)
    for (index in 0 until length()) {
        if (optString(index).trim().lowercase(Locale.US) == normalizedSurface) return true
    }
    return false
}

private fun JSONObject.withLiveMeta(
    tool: RawAgentRuntimeTool?,
    surface: RawAgentRuntimeSurface,
    observedAtMillis: Long,
): JSONObject {
    if (tool?.surface != surface) return this
    put("driver", tool.driver.storageValue)
    put("live", true)
    put("observed_at_ms", observedAtMillis)
    return this
}

private fun RawAgentRuntimeTool.canRunWhileRuntimeSessionStopped(): Boolean =
    this in setOf(
        RawAgentRuntimeTool.SessionObserve,
        RawAgentRuntimeTool.SessionStop,
        RawAgentRuntimeTool.SessionReset,
        RawAgentRuntimeTool.SessionDestroy,
        RawAgentRuntimeTool.ArtifactList,
        RawAgentRuntimeTool.ArtifactRead,
        RawAgentRuntimeTool.ArtifactExport,
    )
