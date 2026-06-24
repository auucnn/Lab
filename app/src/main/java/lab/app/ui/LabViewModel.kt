package lab.app.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Surface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import lab.app.BuildConfig
import lab.app.labRuntime
import lab.app.data.ActiveSkillContext
import lab.app.data.LabAnalytics
import lab.app.data.AppUpdateManager
import lab.app.data.AutomaticModelPurpose
import lab.app.data.AgentGoal
import lab.app.data.AgentGoalStatus
import lab.app.data.canResumeByUser
import lab.app.data.canPauseByUser
import lab.app.data.AgentModeAuthorizationMethod
import lab.app.data.AgentWorkspaceMode
import lab.app.data.AppLanguage
import lab.app.data.AppSettings
import lab.app.data.AppThemeMode
import lab.app.data.applyModelRouteCapabilityFeedback
import lab.app.data.availableModels
import lab.app.data.CurrentOnboardingVersion
import lab.app.data.DiagnosticRedactor
import lab.app.data.InstalledSkill
import lab.app.data.LabModelRouteCheckSystemPrompt
import lab.app.data.LabModelRouteCheckToken
import lab.app.data.LabSystemInstructions
import lab.app.data.LlmApiClient
import lab.app.data.LlmMessage
import lab.app.data.LlmProvider
import lab.app.data.LlmProviderConfig
import lab.app.data.LlmTextPart
import lab.app.data.inferModelParameterSupport
import lab.app.data.ModelCapability
import lab.app.data.modelRouteReasonLabel
import lab.app.data.ProviderModelOption
import lab.app.data.availableModelOptions
import lab.app.data.effectiveRoutableModelId
import lab.app.data.McpClientManager
import lab.app.data.McpServerConfig
import lab.app.data.McpServerTestOperation
import lab.app.data.normalizeSelectableModelKey
import lab.app.data.normalizeLlmInactivityReconnectTimeoutSeconds
import lab.app.data.normalizeMcpConnectTimeoutSeconds
import lab.app.data.normalizeMcpRequestTimeoutSeconds
import lab.app.data.normalizeAgentGoalObjective
import lab.app.data.normalizeTavilyBaseUrl
import lab.app.data.OnboardingStarterPrompt
import lab.app.data.OpenAiChatInstructionRole
import lab.app.data.OpenAiCompatibleClient
import lab.app.data.RootSetupIssue
import lab.app.data.RootSetupState
import lab.app.data.ScheduledTask
import lab.app.data.ScheduledTaskCreator
import lab.app.data.ScheduledTaskSchedule
import lab.app.data.TermuxEnvironmentVariable
import lab.app.data.normalizeTermuxEnvironmentVariables
import lab.app.data.SessionFollowUpMode
import lab.app.data.SessionTurnEvent
import lab.app.data.SessionTurnOutcome
import lab.app.data.SessionTurnRequest
import lab.app.data.parseChatSessions
import lab.app.data.parseMcpServerConfigs
import lab.app.data.parseProviderConfigs
import lab.app.data.parameterSupportForModel
import lab.app.data.serializeChatSessions
import lab.app.data.serializeMcpServerConfigs
import lab.app.data.serializeProviderConfigs
import lab.app.data.toJson
import lab.app.data.createAgentGoal
import lab.app.data.isProviderSetupValid
import lab.app.data.isAnyRouterClaudeModel
import lab.app.data.isAnyRouterCodexModel
import lab.app.data.isVersionNewer
import lab.app.data.labModelRouteCheckUserPrompt
import lab.app.data.isOnboardingComplete
import lab.app.data.shouldMarkOnboardingCompleted
import lab.app.data.shouldLaunchOnboarding
import lab.app.data.shouldRevealFollowUpTourCard
import lab.app.data.resolveDefaultChatModelKey
import lab.app.data.resolveDefaultCompactingModelKey
import lab.app.data.resolveDefaultTitleModelKey
import lab.app.data.resolveAutomaticModelKey
import lab.app.data.resolveModelSettings
import lab.app.data.resolveStoredOrAutomaticModelKey
import lab.app.data.resolveTurnMcpServerIds
import lab.app.data.findModelOption
import lab.app.data.withModelOption
import lab.app.data.withNormalizedModelRouting
import lab.app.data.withObjective
import lab.app.data.withStatus
import lab.app.runtime.LabAccessibilityService
import lab.app.termux.TermuxSetupIssue
import lab.app.termux.TermuxSetupState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.Base64

private const val FollowUpTourAutoOpenDelayMillis = 2_500L
private const val AppUpdateCheckIntervalMillis = 3L * 24L * 60L * 60L * 1000L
private const val LogcatReadTimeoutSeconds = 4L
private const val SessionTitleSystemPrompt =
    "Generate a concise chat title for this conversation. Return only the title, in the user's language when possible, with no quotes, no emoji, and at most 6 words."
private const val CompactCommand = "/compact"
private const val GoalCommand = "/goal"
private const val CompactingMaxInputChars = 120_000
private const val MaxInlineImageAttachmentBytes = 5 * 1024 * 1024
private const val SessionCompactingSystemPrompt =
    "You are Lab's conversation compactor. Summarize the provided conversation so a future assistant can continue seamlessly. Preserve user goals, constraints, decisions, important facts, open tasks, files/paths mentioned, tool results, errors, and next steps. Do not invent details. Return only the compacted context."

internal enum class AgentGoalCommandAction {
    View,
    Set,
    Edit,
    Pause,
    Resume,
    Clear,
}

internal data class AgentGoalCommand(
    val action: AgentGoalCommandAction,
    val objective: String = "",
)

internal fun shouldConfirmBeforeReplacingAgentGoal(goal: AgentGoal?): Boolean =
    goal?.isSet == true && goal.status != AgentGoalStatus.Complete

internal fun canEditAgentGoalObjective(goal: AgentGoal?): Boolean =
    goal?.status in setOf(
        AgentGoalStatus.Active,
        AgentGoalStatus.Paused,
        AgentGoalStatus.Blocked,
        AgentGoalStatus.UsageLimited,
    )

internal fun createFreshAgentGoalReplacement(
    objective: String,
    nowMillis: Long = System.currentTimeMillis(),
): AgentGoal? = createAgentGoal(objective, nowMillis)

internal fun parseAgentGoalCommand(content: String): AgentGoalCommand? {
    val trimmed = content.trim()
    if (!trimmed.equals(GoalCommand, ignoreCase = true) &&
        !trimmed.startsWith("$GoalCommand ", ignoreCase = true)
    ) {
        return null
    }
    val argument = trimmed.drop(GoalCommand.length).trim()
    if (argument.isBlank()) {
        return AgentGoalCommand(AgentGoalCommandAction.View)
    }
    return when (argument.lowercase()) {
        "pause" -> AgentGoalCommand(AgentGoalCommandAction.Pause)
        "resume" -> AgentGoalCommand(AgentGoalCommandAction.Resume)
        "clear" -> AgentGoalCommand(AgentGoalCommandAction.Clear)
        "edit" -> AgentGoalCommand(AgentGoalCommandAction.Edit)
        "help",
        "status" -> null
        else -> AgentGoalCommand(
            action = AgentGoalCommandAction.Set,
            objective = parseAgentGoalObjectiveArgument(argument),
        )
    }
}

private fun parseAgentGoalObjectiveArgument(argument: String): String {
    val trimmed = argument.trim()
    listOf("set", "replace", "new").forEach { verb ->
        if (trimmed.equals(verb, ignoreCase = true)) return ""
        val match = Regex(
            pattern = "^$verb\\s+(.+)$",
            options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        ).find(trimmed)
        if (match != null) {
            return match.groupValues[1].trim()
        }
    }
    return trimmed
}


internal fun formatModelRouteCheckResult(
    provider: LlmProvider,
    modelId: String,
    ok: Boolean,
    detail: String,
    configuredModelId: String = modelId,
    availableModelIds: List<String> = emptyList(),
    baseUrl: String = provider.defaultBaseUrl,
    openAiChatInstructionRole: OpenAiChatInstructionRole = OpenAiChatInstructionRole.Auto,
): String {
    val routeMetadata = LabSystemInstructions.interfaceRouteFor(
        settings = AppSettings(
            provider = provider,
            baseUrl = baseUrl.trim().ifBlank { provider.defaultBaseUrl },
            modelId = configuredModelId,
            openAiChatInstructionRole = openAiChatInstructionRole,
        ),
        availableModelIds = availableModelIds,
    )
    val requestModelId = routeMetadata.effectiveModelId.ifBlank { modelId }
    val requestModelLabel = routeMetadata
        .takeIf { route ->
            route.configuredModelId.isNotBlank() &&
                (route.configuredModelId != route.effectiveModelId || route.routingReason != "direct")
        }
        ?.let { route ->
            "${route.configuredModelId} → ${route.effectiveModelId} · ${modelRouteReasonLabel(route.routingReason)}"
        }
        ?: requestModelId
    val systemFieldLabel = routeMetadata.systemInstructionField
    val route = when {
        provider == LlmProvider.AnyRouter && isAnyRouterCodexModel(requestModelId) ->
            "AnyRouter Codex /responses · $systemFieldLabel · $requestModelLabel"
        provider == LlmProvider.AnyRouter && isAnyRouterClaudeModel(requestModelId) ->
            "AnyRouter Claude Code /messages?beta=true · $systemFieldLabel · $requestModelLabel"
        provider == LlmProvider.CodexCli ->
            "Local Codex CLI · $systemFieldLabel · $requestModelId"
        provider == LlmProvider.AnthropicMessages ->
            "Anthropic /messages · $systemFieldLabel · $requestModelId"
        provider == LlmProvider.VertexExpress ->
            "Gemini generateContent · $systemFieldLabel · $requestModelId"
        provider == LlmProvider.GrokChat ->
            "Grok /chat/completions · $systemFieldLabel · $requestModelId"
        provider == LlmProvider.DeepSeekChat ->
            "DeepSeek /chat/completions · $systemFieldLabel · $requestModelId"
        provider == LlmProvider.OpenAiResponses ->
            "OpenAI /responses · $systemFieldLabel · $requestModelId"
        else ->
            "OpenAI /chat/completions · $systemFieldLabel · $requestModelId"
    }
    val normalizedDetail = detail
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(180)
        .ifBlank { if (ok) "Route responded." else "No detail returned." }
    return if (ok) {
        "OK · $route · $normalizedDetail"
    } else {
        "Failed · $route · $normalizedDetail"
    }
}

internal fun goalModeHelpMessage(isChinese: Boolean): String = if (isChinese) {
    "目标默认关闭。点目标开启；/goal 查看，/goal pause 暂停，/goal resume 继续，/goal edit 编辑，/goal clear 清除。"
} else {
    "Goal is off by default. Tap Goal to enable it; use /goal to view, /goal pause · /goal resume · /goal edit · /goal clear."
}

internal fun agentGoalSummaryMessage(
    goal: AgentGoal,
    isChinese: Boolean,
): String = buildString {
    append(if (isChinese) "目标" else "Goal ")
    append(agentGoalSummaryStatusLabel(goal.status, isChinese))
    append(if (isChinese) "：" else ": ")
    append(goal.objective)
    if (goal.timeUsedSeconds > 0L || goal.tokensUsed > 0L || goal.tokenBudget != null) {
        append(" · ")
        append(if (isChinese) "用时 " else "time ")
        append(goal.timeUsedSeconds.coerceAtLeast(0L))
        append(if (isChinese) "秒" else "s")
        append(" · ")
        append(if (isChinese) "用量 " else "tokens ")
        append(goal.tokensUsed.coerceAtLeast(0L))
        goal.tokenBudget?.let { budget ->
            append("/")
            append(budget.coerceAtLeast(0L))
            append(if (isChinese) "，剩余 " else ", left ")
            append(goal.remainingTokens ?: 0L)
        }
    }
    if (goal.recoveryAttemptCount > 0) {
        append(" · ")
        append(if (isChinese) "恢复 " else "recovery ")
        append(goal.recoveryAttemptCount)
    }
}

private fun agentGoalSummaryStatusLabel(
    status: AgentGoalStatus,
    isChinese: Boolean,
): String = when (status) {
    AgentGoalStatus.Active -> if (isChinese) "执行中" else "active"
    AgentGoalStatus.Paused -> if (isChinese) "已暂停" else "paused"
    AgentGoalStatus.Blocked -> if (isChinese) "已阻塞" else "blocked"
    AgentGoalStatus.UsageLimited -> if (isChinese) "用量受限" else "usage-limited"
    AgentGoalStatus.BudgetLimited -> if (isChinese) "预算受限" else "budget-limited"
    AgentGoalStatus.Complete -> if (isChinese) "已完成" else "complete"
}

class LabViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val runtime = application.labRuntime
    private val diagnosticLogger = runtime.diagnosticLogger
    private val settingsRepository = runtime.settingsRepository
    private val chatStateStore = runtime.chatStateStore
    private val extensionsRepository = runtime.extensionsRepository
    private val sessionExecutionManager = runtime.sessionExecutionManager
    private val bashTool = runtime.bashTool
    private val client = OpenAiCompatibleClient(
        diagnosticLogger = diagnosticLogger,
        codexCliExecutor = { request ->
            bashTool.executeCommand(
                command = request.command,
                workingDirectory = request.workingDirectory,
                awaitTimeoutMillis = request.timeoutMillis,
            )
        },
    )
    private val rootSetupController = runtime.rootSetupController
    private val workspaceFileBridge = runtime.workspaceFileBridge
    private val agentModeController = runtime.agentModeController
    private val skillManager = runtime.skillManager
    private val scheduledTaskManager = runtime.scheduledTaskManager
    private val mcpClientManager = McpClientManager(
        bashTool = bashTool,
        diagnosticLogger = diagnosticLogger,
    )
    private val appUpdateManager = AppUpdateManager(application.applicationContext)
    private var didEvaluateStartupUpdateCheck = false
    private var lastTrackedTermuxDetectedIssue: TermuxSetupIssue? = null
    private var pendingTermuxSetupSource: String? = null
    private val _uiState = MutableStateFlow(LabUiState())
    private val _transientMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    private var didEvaluateWorkspaceMode = false
    private var pendingGoalReplacementObjective = ""
    private var editingAgentGoalSessionId = ""

    val uiState: StateFlow<LabUiState> = _uiState.asStateFlow()
    val transientMessages = _transientMessages.asSharedFlow()

    private fun isChineseUi(): Boolean =
        _uiState.value.settings.language == AppLanguage.SimplifiedChinese

    private fun uiText(
        english: String,
        chinese: String,
    ): String = if (isChineseUi()) chinese else english

    init {
        refreshTermuxSetup()
        refreshRootSetup()
        refreshAccessibilityState()

        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                if (settings.privacyPolicyAccepted) {
                    runtime.initializePostHog()
                }
                _uiState.update { current ->
                    if (!current.isStartupRouteResolved) {
                        current.copy(
                            settings = settings,
                            currentScreen = if (settings.shouldLaunchOnboarding()) {
                                AppScreen.Onboarding
                            } else {
                                AppScreen.Chat
                            },
                            isStartupRouteResolved = true,
                            isOnboardingReplay = false,
                            onboardingStep = OnboardingStep.Landing,
                            onboardingReturnScreen = AppScreen.Chat,
                        )
                    } else {
                        current.copy(settings = settings)
                    }
                }
                syncTermuxSettings()
                bashTool.setEnvironmentVariables(settings.termuxEnvironmentVariables)
                if (!didEvaluateStartupUpdateCheck && settings.privacyPolicyAccepted) {
                    didEvaluateStartupUpdateCheck = true
                    maybeCheckForUpdates(settings)
                }
                agentModeController.refreshAuthorization(settings)
                maybeInitializeWorkspaceMode(settings)
            }
        }

        viewModelScope.launch {
            chatStateStore.state.collect { persisted ->
                _uiState.update { current ->
                    val currentExecution = current.sessionExecutionStates[persisted.currentSessionId.ifBlank { DraftSessionId }]
                    current.copy(
                        sessions = persisted.sessions,
                        currentSessionId = persisted.currentSessionId.ifBlank { DraftSessionId },
                        isSending = currentExecution?.isRunning == true,
                        pendingResponseSessionId = currentExecution?.sessionId,
                        pendingToolInvocations = currentExecution?.pendingToolInvocations.orEmpty(),
                        pendingResponseBlocks = currentExecution?.pendingResponseBlocks.orEmpty(),
                        pendingAssistantText = currentExecution?.pendingAssistantText.orEmpty(),
                        pendingStatusText = currentExecution?.pendingStatusText.orEmpty(),
                        pendingStatusDetail = currentExecution?.pendingStatusDetail.orEmpty(),
                    )
                }
            }
        }

        viewModelScope.launch {
            sessionExecutionManager.executionStates.collect { executionStates ->
                _uiState.update { current ->
                    val currentExecution = executionStates[current.currentSessionId]
                    current.copy(
                        sessionExecutionStates = executionStates,
                        isSending = currentExecution?.isRunning == true,
                        pendingResponseSessionId = currentExecution?.sessionId,
                        pendingToolInvocations = currentExecution?.pendingToolInvocations.orEmpty(),
                        pendingResponseBlocks = currentExecution?.pendingResponseBlocks.orEmpty(),
                        pendingAssistantText = currentExecution?.pendingAssistantText.orEmpty(),
                        pendingStatusText = currentExecution?.pendingStatusText.orEmpty(),
                        pendingStatusDetail = currentExecution?.pendingStatusDetail.orEmpty(),
                    )
                }
            }
        }

        viewModelScope.launch {
            sessionExecutionManager.turnEvents.collect { event ->
                handleTurnEvent(event)
            }
        }

        viewModelScope.launch {
            extensionsRepository.extensionState.collect { extensionState ->
                var didPruneSelections = false
                val enabledSkillIds = extensionState.installedSkills
                    .filter { it.isEnabled }
                    .map { it.id }
                    .toSet()
                val enabledMcpServerIds = extensionState.mcpServers
                    .filter { it.isEnabled }
                    .map { it.id }
                    .toSet()
                _uiState.update { current ->
                    val updatedSessions = current.sessions.map { session ->
                        val updatedSelectedSkillIds = session.selectedSkillIds.filter(enabledSkillIds::contains)
                        val updatedActiveSkills = session.activeSkills.filter { activeSkill ->
                            updatedSelectedSkillIds.contains(activeSkill.skillId)
                        }
                        val updatedActiveMcpServerIds = session.activeMcpServerIds.filter(enabledMcpServerIds::contains)
                        if (
                            updatedSelectedSkillIds != session.selectedSkillIds ||
                            updatedActiveSkills != session.activeSkills ||
                            updatedActiveMcpServerIds != session.activeMcpServerIds
                        ) {
                            didPruneSelections = true
                            session.copy(
                                selectedSkillIds = updatedSelectedSkillIds,
                                activeSkills = updatedActiveSkills,
                                activeMcpServerIds = updatedActiveMcpServerIds,
                            )
                        } else {
                            session
                        }
                    }
                    val updatedDraftSelectedSkillIds = current.draftSelectedSkillIds.filter(enabledSkillIds::contains)
                    val updatedDraftSelectedMcpServerIds = current.draftSelectedMcpServerIds.filter(enabledMcpServerIds::contains)
                    if (
                        updatedDraftSelectedSkillIds != current.draftSelectedSkillIds ||
                        updatedDraftSelectedMcpServerIds != current.draftSelectedMcpServerIds
                    ) {
                        didPruneSelections = true
                    }
                    current.copy(
                        sessions = updatedSessions,
                        draftSelectedSkillIds = updatedDraftSelectedSkillIds,
                        draftSelectedMcpServerIds = updatedDraftSelectedMcpServerIds,
                        installedSkills = extensionState.installedSkills,
                        mcpServers = extensionState.mcpServers,
                    )
                }
                if (didPruneSelections) {
                    persistPrunedSessionSelections(
                        enabledSkillIds = enabledSkillIds,
                        enabledMcpServerIds = enabledMcpServerIds,
                    )
                }
            }
        }

        viewModelScope.launch {
            settingsRepository.providerConfigs.collect { configs ->
                _uiState.update { current -> current.copy(providerConfigs = configs) }
            }
        }
        viewModelScope.launch {
            scheduledTaskManager.scheduledTasks.collect { tasks ->
                _uiState.update { current -> current.copy(scheduledTasks = tasks) }
            }
        }
        viewModelScope.launch {
            agentModeController.displayState.collect { displayState ->
                _uiState.update { current -> current.copy(agentModeDisplayState = displayState) }
            }
        }
        viewModelScope.launch {
            agentModeController.authorizationState.collect { authorizationState ->
                _uiState.update { current -> current.copy(agentModeAuthorizationState = authorizationState) }
            }
        }
    }

    fun acceptPrivacyPolicy() {
        viewModelScope.launch {
            settingsRepository.updatePrivacyPolicyAccepted(true)
            runtime.initializePostHog()
        }
    }

    fun refreshTermuxSetup() {
        viewModelScope.launch {
            val inspectedSetupState = withContext(Dispatchers.IO) {
                inspectTermuxSetupWithRootRepair()
            }
            val setupState = rememberTermuxSetupCompleted(inspectedSetupState)
            trackTermuxSetupState(setupState, source = "refresh")
            _uiState.update { current -> current.copy(termuxSetupState = setupState) }
        }
    }

    fun refreshRootSetup() {
        viewModelScope.launch {
            val inspectedRootState = rootSetupController.inspect()
            _uiState.update { current ->
                val rootState = if (current.rootSetupState.isReady && inspectedRootState.rootAvailable) {
                    current.rootSetupState.copy(
                        rootAvailable = true,
                        suPath = inspectedRootState.suPath,
                        lastUpdatedMillis = inspectedRootState.lastUpdatedMillis,
                    )
                } else {
                    inspectedRootState
                }
                current.copy(rootSetupState = rootState)
            }
            syncTermuxSettings()
        }
    }

    fun refreshAccessibilityState() {
        _uiState.update { current ->
            current.copy(accessibilityReady = LabAccessibilityService.isReady())
        }
    }

    fun configureLocalAccessWithRoot() {
        val currentRootState = _uiState.value.rootSetupState
        if (currentRootState.isRunning) return
        trackTermuxSetupStarted(source = "root_setup")
        trackPermissionRequested(
            permission = "root_su",
            source = "root_setup",
        )
        _uiState.update { current ->
            current.copy(
                rootSetupState = RootSetupState(
                    issue = RootSetupIssue.Running,
                    detail = "Requesting root access...",
                    rootAvailable = currentRootState.rootAvailable,
                    suPath = currentRootState.suPath,
                    lastUpdatedMillis = System.currentTimeMillis(),
                )
            )
        }
        viewModelScope.launch {
            val rootState = rootSetupController.configureLocalAccess()
            trackPermissionResult(
                permission = "root_su",
                granted = rootState.isReady,
                source = "root_setup",
                result = rootState.issue.name.lowercase(),
            )
            if (rootState.isReady) {
                val settings = _uiState.value.settings
                val updatedSettings = settings.copy(
                    agentModeAuthorizationEnabled = true,
                    agentModeAuthorizationMethod = AgentModeAuthorizationMethod.Root,
                    termuxSetupCompleted = true,
                )
                settingsRepository.updateSettings(
                    updatedSettings
                )
                agentModeController.refreshAuthorization(updatedSettings)
            }
            val inspectedSetupState = withContext(Dispatchers.IO) { bashTool.inspectSetup() }
            val setupState = rememberTermuxSetupCompleted(inspectedSetupState)
            trackTermuxSetupState(setupState, source = "root_setup")
            _uiState.update { current ->
                current.copy(
                    rootSetupState = rootState,
                    termuxSetupState = setupState,
                )
            }
            emitTransientMessage(
                if (rootState.isReady) {
                    uiText("Root setup completed.", "根配置已完成。")
                } else {
                    uiText(
                        "Root setup failed: ${rootState.detail.ifBlank { rootState.issue.name }}",
                        "根配置失败：${rootState.detail.ifBlank { rootState.issue.name }}",
                    )
                }
            )
        }
    }

    fun startRootSetupFromSettings(returnPage: RootSetupProgressReturnPage) {
        _uiState.update { current ->
            current.copy(
                currentScreen = AppScreen.Settings,
                rootSetupProgressReturnPage = returnPage,
            )
        }
        configureLocalAccessWithRoot()
    }

    fun dismissRootSetupProgress() {
        _uiState.update { current ->
            current.copy(rootSetupProgressReturnPage = null)
        }
    }

    private suspend fun inspectTermuxSetupWithRootRepair(): TermuxSetupState {
        syncTermuxSettings()
        val setupState = bashTool.inspectSetup()
        if (setupState.isReady) return rememberTermuxSetupCompleted(setupState)
        return setupState.withRememberedTermuxConfiguration()
    }

    private suspend fun rememberTermuxSetupCompleted(setupState: TermuxSetupState): TermuxSetupState {
        val settings = _uiState.value.settings
        if (setupState.isReady && !settings.termuxSetupCompleted) {
            settingsRepository.updateSettings(settings.copy(termuxSetupCompleted = true))
        }
        return setupState.copy(
            previouslyConfigured = setupState.previouslyConfigured ||
                settings.termuxSetupCompleted ||
                setupState.isReady,
        )
    }

    private fun TermuxSetupState.withRememberedTermuxConfiguration(): TermuxSetupState =
        if (_uiState.value.settings.termuxSetupCompleted &&
            issue == TermuxSetupIssue.ExternalAppsDisabled
        ) {
            copy(
                issue = TermuxSetupIssue.DispatchFailed,
                detail = "",
                previouslyConfigured = true,
            )
        } else {
            copy(previouslyConfigured = previouslyConfigured || _uiState.value.settings.termuxSetupCompleted)
        }

    private fun syncTermuxSettings() {
        val snapshot = _uiState.value
        bashTool.setRootBackgroundLaunchEnabled(
            snapshot.rootSetupState.isReady ||
                (
                    snapshot.settings.agentModeAuthorizationEnabled &&
                        snapshot.settings.agentModeAuthorizationMethod == AgentModeAuthorizationMethod.Root
                    ),
        )
        bashTool.setEnvironmentVariables(snapshot.settings.termuxEnvironmentVariables)
    }

    fun refreshAgentModeAuthorization() {
        val settings = _uiState.value.settings
        refreshAgentModeAuthorization(
            enabled = settings.agentModeAuthorizationEnabled,
            method = settings.agentModeAuthorizationMethod,
        )
    }

    fun refreshAgentModeAuthorization(
        enabled: Boolean,
        method: AgentModeAuthorizationMethod,
    ) {
        viewModelScope.launch {
            agentModeController.refreshAuthorization(
                _uiState.value.settings.copy(
                    agentModeAuthorizationEnabled = enabled,
                    agentModeAuthorizationMethod = method,
                )
            )
        }
    }

    fun requestShizukuPermission() {
        _uiState.update { current ->
            current.copy(agentModeAuthorizationState = agentModeController.requestShizukuPermission())
        }
    }

    fun trackTermuxSetupStarted(source: String) {
        pendingTermuxSetupSource = source
        captureAnalyticsEvent(
            event = "termux setup started",
            properties = mapOf(
                "source" to source,
                "current_issue" to _uiState.value.termuxSetupState.issue.name.lowercase(),
                "is_ready" to _uiState.value.termuxSetupState.isReady,
            ),
        )
    }

    fun trackPermissionRequested(
        permission: String,
        source: String,
    ) {
        captureAnalyticsEvent(
            event = "permission requested",
            properties = mapOf(
                "permission" to permission,
                "source" to source,
            ),
        )
    }

    fun trackPermissionResult(
        permission: String,
        granted: Boolean,
        source: String,
        result: String = if (granted) "granted" else "denied",
    ) {
        captureAnalyticsEvent(
            event = "permission result",
            properties = mapOf(
                "permission" to permission,
                "source" to source,
                "granted" to granted,
                "result" to result,
            ),
        )
    }

    fun checkForUpdates() {
        checkForUpdates(manual = true, forceAvailable = false)
    }

    fun forceUpdateCheckForTesting() {
        checkForUpdates(manual = true, forceAvailable = true)
    }

    fun dismissUpdateAvailableDialog() {
        _uiState.update { current ->
            current.copy(
                appUpdate = current.appUpdate.copy(showAvailableDialog = false)
            )
        }
    }

    fun downloadAndInstallUpdate() {
        val release = _uiState.value.appUpdate.availableRelease ?: return
        if (_uiState.value.appUpdate.isDownloading) return

        _uiState.update { current ->
            current.copy(
                appUpdate = current.appUpdate.copy(
                    isDownloading = true,
                    downloadProgress = null,
                )
            )
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    appUpdateManager.downloadApk(release) { progress ->
                        _uiState.update { current ->
                            current.copy(
                                appUpdate = current.appUpdate.copy(downloadProgress = progress)
                            )
                        }
                    }
                }
            }
            result
                .onSuccess { installUri ->
                    _uiState.update { current ->
                        current.copy(
                            appUpdate = current.appUpdate.copy(
                                isDownloading = false,
                                downloadProgress = null,
                                pendingInstallUri = installUri.toString(),
                                showAvailableDialog = false,
                            )
                        )
                    }
                }
                .onFailure { throwable ->
                    _uiState.update { current ->
                        current.copy(
                            appUpdate = current.appUpdate.copy(
                                isDownloading = false,
                                downloadProgress = null,
                            )
                        )
                    }
                    emitTransientMessage(
                        uiText(
                            "Couldn't download update: ${throwable.userFacingMessage()}",
                            "无法下载更新：${throwable.userFacingMessage()}",
                        )
                    )
                }
        }
    }

    fun consumePendingUpdateInstallUri() {
        _uiState.update { current ->
            current.copy(
                appUpdate = current.appUpdate.copy(pendingInstallUri = "")
            )
        }
    }

    fun stopAgentModeDisplay() {
        agentModeController.stopDisplay()
    }

    fun refreshAgentModeDisplays() {
        refreshAgentModeDisplays(_uiState.value.settings.agentModeAuthorizationMethod)
    }

    fun refreshAgentModeDisplays(method: AgentModeAuthorizationMethod) {
        viewModelScope.launch {
            agentModeController.refreshDisplays(
                _uiState.value.settings.copy(agentModeAuthorizationMethod = method)
            )
        }
    }

    fun attachAgentModePreviewSurface(surface: Surface) {
        viewModelScope.launch {
            agentModeController.attachPreviewSurface(_uiState.value.settings, surface)
        }
    }

    fun detachAgentModePreviewSurface(surface: Surface) {
        viewModelScope.launch {
            agentModeController.detachPreviewSurface(_uiState.value.settings, surface)
        }
    }

    fun updateDraftInput(value: String) {
        _uiState.update { current ->
            current.copy(
                draftInput = value,
                showStarterPromptHint = if (
                    current.showStarterPromptHint && value != current.draftInput
                ) {
                    false
                } else {
                    current.showStarterPromptHint
                },
            )
        }
    }

    fun setDraftGoalEnabled(enabled: Boolean) {
        if (!enabled) {
            clearPendingGoalDraftState()
        }
        _uiState.update { current ->
            current.copy(
                draftGoalEnabled = enabled,
                showStarterPromptHint = false,
            )
        }
    }

    fun skipOnboarding() {
        viewModelScope.launch {
            settingsRepository.updateOnboardingSeenVersion(CurrentOnboardingVersion)
            settingsRepository.updateOnboardingCompletedVersion(CurrentOnboardingVersion)
            _uiState.update { current ->
                current.copy(
                    currentScreen = AppScreen.Chat,
                    isStartupRouteResolved = true,
                    isOnboardingReplay = false,
                    onboardingStep = OnboardingStep.Landing,
                    onboardingReturnScreen = AppScreen.Chat,
                )
            }
        }
    }

    fun openOnboardingFromSettings() {
        _uiState.update { current ->
            current.copy(
                currentScreen = AppScreen.Onboarding,
                isOnboardingReplay = true,
                onboardingStep = OnboardingStep.Landing,
                onboardingReturnScreen = AppScreen.Settings,
            )
        }
    }

    fun openFollowUpOnboardingFromSettings() {
        _uiState.update { current ->
            current.copy(
                currentScreen = AppScreen.Onboarding,
                isOnboardingReplay = true,
                onboardingStep = OnboardingStep.TermuxSetup,
                onboardingReturnScreen = AppScreen.Settings,
                awaitingFollowUpTour = false,
                showFollowUpTourCard = false,
            )
        }
    }

    fun resumeOnboarding() {
        _uiState.update { current ->
            current.copy(
                currentScreen = AppScreen.Onboarding,
                isOnboardingReplay = true,
                onboardingStep = OnboardingStep.ProviderSetup,
                onboardingReturnScreen = AppScreen.Chat,
            )
        }
    }

    fun closeOnboarding() {
        _uiState.update { current ->
            current.copy(
                currentScreen = current.onboardingReturnScreen,
                isOnboardingReplay = false,
                onboardingStep = OnboardingStep.Landing,
                onboardingReturnScreen = AppScreen.Chat,
            )
        }
    }

    fun completeFollowUpOnboarding() {
        captureAnalyticsEvent(
            event = "onboarding follow up completed",
            properties = mapOf(
                "section" to "follow_up",
                "source" to if (_uiState.value.isOnboardingReplay) "replay" else "auto",
                "termux_ready" to _uiState.value.termuxSetupState.isReady,
                "agent_mode_authorized" to _uiState.value.agentModeAuthorizationState.isReady,
                "tavily_configured" to _uiState.value.settings.tavilyApiKey.isNotBlank(),
                "skill_count" to _uiState.value.installedSkills.size,
                "mcp_server_count" to _uiState.value.mcpServers.size,
            ),
        )
        viewModelScope.launch {
            settingsRepository.updateOnboardingCompletedVersion(CurrentOnboardingVersion)
            val wasReplay = _uiState.value.isOnboardingReplay
            _uiState.update { current ->
                if (wasReplay) {
                    current.copy(
                        currentScreen = current.onboardingReturnScreen,
                        isOnboardingReplay = false,
                        onboardingStep = OnboardingStep.Landing,
                        onboardingReturnScreen = AppScreen.Chat,
                        awaitingFollowUpTour = false,
                        showFollowUpTourCard = false,
                    )
                } else {
                    val defaultModelKey = current.settings.defaultChatModelKey
                    current.copy(
                        currentScreen = AppScreen.Chat,
                        isStartupRouteResolved = true,
                        isOnboardingReplay = false,
                        onboardingStep = OnboardingStep.Landing,
                        onboardingReturnScreen = AppScreen.Chat,
                        currentSessionId = DraftSessionId,
                        draftInput = OnboardingStarterPrompt,
                        draftAttachments = emptyList(),
                        draftSelectedModelKey = defaultModelKey,
                        draftSelectedSkillIds = emptyList(),
                        draftSelectedMcpServerIds = emptyList(),
                        draftWorkspaceId = null,
                        editingSessionId = null,
                        editingMessageId = null,
                        showStarterPromptHint = true,
                        awaitingFollowUpTour = false,
                        showFollowUpTourCard = false,
                    )
                }
            }
            if (!wasReplay) {
                persistCurrentSessionId(DraftSessionId)
            }
        }
    }

    fun completeOnboardingProviderSetup(config: LlmProviderConfig) {
        viewModelScope.launch {
            val enabledConfig = config.copy(isEnabled = true)
            settingsRepository.upsertProviderConfig(enabledConfig)
            settingsRepository.setProviderEnabled(enabledConfig.id, true)
            val onboardingModelOptions = listOf(enabledConfig).availableModelOptions()
            val defaultModelKey = onboardingModelOptions.resolveAutomaticModelKey(AutomaticModelPurpose.Chat)
            val currentSettings = _uiState.value.settings
            val compatibilitySettings = onboardingModelOptions.findModelOption(defaultModelKey)
                ?.let { currentSettings.withModelOption(it) }
                ?: currentSettings
            settingsRepository.updateSettings(
                compatibilitySettings.copy(
                    defaultChatModelKey = defaultModelKey,
                )
            )
            settingsRepository.updateOnboardingSeenVersion(CurrentOnboardingVersion)
            _uiState.update { current ->
                current.copy(
                    settings = compatibilitySettings.copy(defaultChatModelKey = defaultModelKey),
                    currentScreen = AppScreen.Onboarding,
                    isStartupRouteResolved = true,
                    isOnboardingReplay = false,
                    onboardingStep = OnboardingStep.TermuxSetup,
                    onboardingReturnScreen = AppScreen.Chat,
                    currentSessionId = DraftSessionId,
                    draftInput = "",
                    draftAttachments = emptyList(),
                    draftSelectedModelKey = defaultModelKey,
                    draftSelectedSkillIds = emptyList(),
                    draftSelectedMcpServerIds = emptyList(),
                    draftWorkspaceId = null,
                    editingSessionId = null,
                    editingMessageId = null,
                    showStarterPromptHint = false,
                    awaitingFollowUpTour = false,
                    showFollowUpTourCard = false,
                )
            }
            persistCurrentSessionId(DraftSessionId)
            captureAnalyticsEvent(
                event = "onboarding completed",
                properties = mapOf(
                    "section" to "initial",
                    "provider" to enabledConfig.providerType.displayName,
                    "provider_id" to enabledConfig.id,
                ),
            )
            captureAnalyticsEvent(
                event = "onboarding initial completed",
                properties = mapOf(
                    "section" to "initial",
                    "provider" to enabledConfig.providerType.displayName,
                    "provider_id" to enabledConfig.id,
                ),
            )
        }
    }

    fun dismissStarterPromptHint() {
        _uiState.update { current -> current.copy(showStarterPromptHint = false) }
    }

    fun dismissTermuxSetupNotice() {
        viewModelScope.launch {
            settingsRepository.updateSettings(
                _uiState.value.settings.copy(termuxSetupNoticeDismissed = true)
            )
        }
    }

    fun openFollowUpTour() {
        _uiState.update { current ->
            current.copy(
                currentScreen = AppScreen.Onboarding,
                isOnboardingReplay = true,
                onboardingStep = OnboardingStep.TermuxSetup,
                onboardingReturnScreen = AppScreen.Chat,
                awaitingFollowUpTour = false,
                showFollowUpTourCard = false,
            )
        }
    }

    fun saveOnboardingTavilyApiKey(value: String) {
        viewModelScope.launch {
            settingsRepository.updateTavilyApiKey(value.trim())
        }
    }

    fun saveOnboardingAgentModeAuthorization(
        enabled: Boolean,
        method: AgentModeAuthorizationMethod,
    ) {
        viewModelScope.launch {
            settingsRepository.updateSettings(
                _uiState.value.settings.copy(
                    agentModeAuthorizationEnabled = enabled,
                    agentModeAuthorizationMethod = method,
                )
            )
        }
    }

    fun exploreSettingsFromOnboardingTour() {
        _uiState.update { current ->
            current.copy(
                currentScreen = AppScreen.Settings,
                isOnboardingReplay = false,
                onboardingStep = OnboardingStep.Landing,
                onboardingReturnScreen = AppScreen.Chat,
                awaitingFollowUpTour = false,
                showFollowUpTourCard = false,
            )
        }
    }

    fun appendDraftAttachments(uris: List<Uri>) {
        if (uris.isEmpty()) return

        val targetSessionId = ensureDraftWorkspaceId()

        viewModelScope.launch {
            val pendingAttachments = withContext(Dispatchers.IO) {
                uris
                    .mapNotNull { uri -> buildPendingDraftAttachment(uri) }
                    .distinctBy { it.uri }
                    .toList()
            }
            if (pendingAttachments.isEmpty()) return@launch

            var attachmentsToImport = emptyList<ChatAttachment>()
            _uiState.update { current ->
                val newAttachments = pendingAttachments.filterNot { candidate ->
                    current.draftAttachments.any { existing -> existing.uri == candidate.uri }
                }
                attachmentsToImport = newAttachments
                if (newAttachments.isEmpty()) {
                    current
                } else {
                    current.copy(
                        draftAttachments = current.draftAttachments + newAttachments
                    )
                }
            }

            attachmentsToImport.forEach { attachment ->
                launch(Dispatchers.IO) {
                    importDraftAttachmentToWorkspace(
                        attachment = attachment,
                        sessionId = targetSessionId,
                    )
                }
            }
        }
    }

    fun removeDraftAttachment(attachmentId: String) {
        _uiState.update { current ->
            current.copy(
                draftAttachments = current.draftAttachments.filterNot { it.id == attachmentId }
            )
        }
    }

    fun pauseGeneration() {
        val snapshot = _uiState.value
        val sessionId = sequenceOf(
            snapshot.currentSessionId,
            snapshot.pendingResponseSessionId,
        )
            .filterNotNull()
            .firstOrNull(sessionExecutionManager::isSessionRunning)
            ?: return
        sessionExecutionManager.pauseSession(sessionId)
    }

    fun openSettings() {
        _uiState.update { it.copy(currentScreen = AppScreen.Settings) }
    }

    fun closeSettings() {
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.Chat,
                rootSetupProgressReturnPage = null,
            )
        }
    }

    fun startNewChat() {
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.Chat,
                currentSessionId = DraftSessionId,
                draftInput = "",
                draftGoalEnabled = false,
                draftAttachments = emptyList(),
                draftSelectedModelKey = resolveDefaultChatModelKey(it.settings, it.providerConfigs),
                draftSelectedSkillIds = emptyList(),
                draftSelectedMcpServerIds = emptyList(),
                draftWorkspaceId = null,
                editingSessionId = null,
                editingMessageId = null,
                unviewedCompletedSessionIds = it.unviewedCompletedSessionIds - DraftSessionId,
                showStarterPromptHint = false,
            )
        }
        persistCurrentSessionId(DraftSessionId)
        captureAnalyticsEvent(event = "conversation started")
    }

    fun selectSession(sessionId: String) {
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.Chat,
                currentSessionId = sessionId,
                draftInput = "",
                draftGoalEnabled = false,
                draftAttachments = emptyList(),
                draftSelectedModelKey = "",
                draftSelectedSkillIds = emptyList(),
                draftSelectedMcpServerIds = emptyList(),
                draftWorkspaceId = null,
                editingSessionId = null,
                editingMessageId = null,
                unviewedCompletedSessionIds = it.unviewedCompletedSessionIds - sessionId,
                showStarterPromptHint = false,
            )
        }
        persistCurrentSessionId(sessionId)
    }

    fun renameSession(
        sessionId: String,
        title: String,
    ) {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isBlank()) return
        updateSession(sessionId) { session ->
            if (session.title == trimmedTitle && session.hasCustomTitle) {
                null
            } else {
                session.copy(
                    title = trimmedTitle.take(80),
                    hasCustomTitle = true,
                )
            }
        }
    }

    fun deleteSession(sessionId: String) {
        if (sessionExecutionManager.isSessionRunning(sessionId)) {
            emitTransientMessage(uiText("Pause this chat before deleting it.", "请先暂停聊天再删除。"))
            return
        }

        var didUpdate = false
        _uiState.update { current ->
            val updatedSessions = current.sessions.filterNot { it.id == sessionId }
            if (updatedSessions.size == current.sessions.size) return@update current
            didUpdate = true
            current.copy(
                sessions = updatedSessions,
                currentSessionId = if (current.currentSessionId == sessionId) DraftSessionId else current.currentSessionId,
                draftInput = if (current.editingSessionId == sessionId) "" else current.draftInput,
                draftAttachments = if (current.editingSessionId == sessionId) emptyList() else current.draftAttachments,
                draftWorkspaceId = if (current.editingSessionId == sessionId) null else current.draftWorkspaceId,
                editingSessionId = if (current.editingSessionId == sessionId) null else current.editingSessionId,
                editingMessageId = if (current.editingSessionId == sessionId) null else current.editingMessageId,
                unviewedCompletedSessionIds = current.unviewedCompletedSessionIds - sessionId,
                showStarterPromptHint = false,
            )
        }
        if (didUpdate) {
            persistDeleteSession(sessionId)
            captureAnalyticsEvent(event = "conversation deleted")
        }
    }

    fun exportSessionToUri(
        sessionId: String,
        destinationUri: Uri,
    ) {
        val session = _uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return
        viewModelScope.launch {
            val didExport = withContext(Dispatchers.IO) {
                writeTextToUri(
                    uri = destinationUri,
                    text = JSONObject().apply {
                        put("schemaVersion", 1)
                        put("exportType", "session")
                        put("exportedAtMillis", System.currentTimeMillis())
                        put("session", session.copy(messages = syncActiveBranches(session.messages)).toJson())
                    }.toString(2),
                )
            }
            emitTransientMessage(
                if (didExport) {
                    uiText("Chat exported.", "聊天已导出。")
                } else {
                    uiText("Couldn't export chat.", "无法导出聊天。")
                }
            )
        }
    }

    fun exportAllDataToUri(destinationUri: Uri) {
        val snapshot = _uiState.value
        viewModelScope.launch {
            val didExport = withContext(Dispatchers.IO) {
                writeTextToUri(
                    uri = destinationUri,
                    text = buildFullAppExportJson(snapshot).toString(2),
                )
            }
            emitTransientMessage(
                if (didExport) {
                    uiText("Data exported.", "数据已导出。")
                } else {
                    uiText("Couldn't export data.", "无法导出数据。")
                }
            )
        }
    }

    fun exportLogsToUri(destinationUri: Uri) {
        val snapshot = _uiState.value
        viewModelScope.launch {
            diagnosticLogger.event(
                category = "export",
                event = "diagnostic_export_start",
                details = mapOf(
                    "screen" to snapshot.currentScreen.name,
                    "session_count" to snapshot.sessions.size,
                ),
            )
            val didExport = withContext(Dispatchers.IO) {
                writeTextToUri(
                    uri = destinationUri,
                    text = buildDiagnosticLogText(snapshot),
                )
            }
            diagnosticLogger.event(
                category = "export",
                event = if (didExport) "diagnostic_export_end" else "diagnostic_export_failed",
                level = if (didExport) "info" else "warn",
            )
            emitTransientMessage(
                if (didExport) {
                    uiText("Logs exported.", "日志已导出。")
                } else {
                    uiText("Couldn't export logs.", "无法导出日志。")
                }
            )
        }
    }

    fun clearDiagnosticHistory() {
        viewModelScope.launch {
            val cleared = withContext(Dispatchers.IO) {
                diagnosticLogger.clearEvents() or diagnosticLogger.clearLastCrash()
            }
            emitTransientMessage(
                if (cleared) {
                    uiText("Diagnostics cleared.", "诊断已清理。")
                } else {
                    uiText("No diagnostics to clear.", "没有可清理的诊断。")
                }
            )
        }
    }

    fun importAllDataFromUri(sourceUri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val rawValue = readTextFromUri(sourceUri)
                    val json = JSONObject(rawValue)
                    val importedSkills = skillManager.importSkillBundles(json.optJSONArray("skillBundles"))
                    parseFullAppImport(json, importedSkills)
                }
            }
            result
                .onSuccess { imported ->
                    settingsRepository.replaceImportedSettings(
                        settings = imported.settings,
                        providerConfigs = imported.providerConfigs,
                    )
                    extensionsRepository.updateInstalledSkills(imported.installedSkills)
                    extensionsRepository.updateMcpServers(imported.mcpServers)
                    chatStateStore.updateAndFlush {
                        it.copy(
                            sessions = imported.sessions,
                            currentSessionId = imported.currentSessionId,
                        )
                    }
                    _uiState.update { current ->
                        current.copy(
                            sessions = imported.sessions,
                            currentSessionId = imported.currentSessionId,
                            draftInput = "",
                draftGoalEnabled = false,
                            draftAttachments = emptyList(),
                            draftSelectedModelKey = "",
                            draftSelectedSkillIds = emptyList(),
                            draftSelectedMcpServerIds = emptyList(),
                                    draftWorkspaceId = null,
                            editingSessionId = null,
                            editingMessageId = null,
                            unviewedCompletedSessionIds = emptySet(),
                        )
                    }
                    emitTransientMessage(uiText("Data imported.", "数据已导入。"))
                }
                .onFailure { throwable ->
                    emitTransientMessage(
                        uiText(
                            "Couldn't import data: ${throwable.userFacingMessage()}",
                            "无法导入数据：${throwable.userFacingMessage()}",
                        )
                    )
                }
        }
    }

    fun startEditingUserMessage(
        sessionId: String,
        messageId: String,
    ) {
        if (sessionExecutionManager.isSessionRunning(sessionId)) return

        val session = _uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return
        val message = session.messages.firstOrNull {
            it.id == messageId && it.author == MessageAuthor.User
        } ?: return

        _uiState.update {
            it.copy(
                currentScreen = AppScreen.Chat,
                currentSessionId = sessionId,
                draftInput = message.text,
                draftGoalEnabled = false,
                draftAttachments = message.attachments.map(::normalizeDraftAttachmentForEditing),
                draftSelectedModelKey = if (sessionId == DraftSessionId) {
                    it.draftSelectedModelKey.ifBlank {
                        resolveDefaultChatModelKey(it.settings, it.providerConfigs)
                    }
                } else {
                    it.draftSelectedModelKey
                },
                draftWorkspaceId = sessionId,
                editingSessionId = sessionId,
                editingMessageId = messageId,
                showStarterPromptHint = false,
            )
        }
        persistCurrentSessionId(sessionId)
    }

    fun cancelMessageEdit() {
        _uiState.update {
            it.copy(
                draftInput = "",
                draftGoalEnabled = false,
                draftAttachments = emptyList(),
                draftSelectedModelKey = if (it.currentSessionId == DraftSessionId) {
                    it.draftSelectedModelKey.ifBlank {
                        resolveDefaultChatModelKey(it.settings, it.providerConfigs)
                    }
                } else {
                    it.draftSelectedModelKey
                },
                draftSelectedSkillIds = emptyList(),
                draftSelectedMcpServerIds = emptyList(),
                draftWorkspaceId = null,
                editingSessionId = null,
                editingMessageId = null,
                showStarterPromptHint = false,
            )
        }
    }

    fun deleteMessage(
        sessionId: String,
        messageId: String,
    ) {
        if (sessionExecutionManager.isSessionRunning(sessionId)) return

        var didUpdate = false
        var updatedSessionForPersistence: ChatSession? = null
        var removedSessionForPersistence = false

        _uiState.update { current ->
            val sessionIndex = current.sessions.indexOfFirst { it.id == sessionId }
            if (sessionIndex < 0) return@update current

            val session = current.sessions[sessionIndex]
            val messageIndex = session.messages.indexOfFirst { it.id == messageId }
            if (messageIndex < 0) return@update current

            val trimFromIndex = session.messages.resolveConversationTrimIndex(messageIndex)
            val trimmedMessages = session.messages.take(trimFromIndex)
            val updatedSessions = current.sessions.toMutableList().apply {
                removeAt(sessionIndex)
                if (trimmedMessages.isNotEmpty()) {
                    val updatedSession = session.withMessages(trimmedMessages)
                    updatedSessionForPersistence = updatedSession
                    add(sessionIndex.coerceAtMost(size), updatedSession)
                } else {
                    removedSessionForPersistence = true
                }
            }

            didUpdate = true
                current.copy(
                    sessions = updatedSessions,
                    currentSessionId = when {
                        trimmedMessages.isEmpty() && current.currentSessionId == sessionId -> DraftSessionId
                        else -> current.currentSessionId
                    },
                    draftSelectedSkillIds = if (
                        trimmedMessages.isEmpty() && current.currentSessionId == sessionId
                    ) {
                        emptyList()
                    } else {
                        current.draftSelectedSkillIds
                    },
                    draftSelectedMcpServerIds = if (
                        trimmedMessages.isEmpty() && current.currentSessionId == sessionId
                    ) {
                        emptyList()
                    } else {
                        current.draftSelectedMcpServerIds
                    },
                    draftInput = if (current.editingSessionId == sessionId) "" else current.draftInput,
                    draftAttachments = if (current.editingSessionId == sessionId) {
                        emptyList()
                } else {
                    current.draftAttachments
                },
                draftWorkspaceId = if (current.editingSessionId == sessionId) null else current.draftWorkspaceId,
                editingSessionId = if (current.editingSessionId == sessionId) null else current.editingSessionId,
                editingMessageId = if (current.editingSessionId == sessionId) null else current.editingMessageId,
                pendingResponseSessionId = if (current.pendingResponseSessionId == sessionId) null else current.pendingResponseSessionId,
                pendingToolInvocations = if (current.pendingResponseSessionId == sessionId) {
                    emptyList()
                } else {
                    current.pendingToolInvocations
                },
            )
        }

        if (didUpdate) {
            if (removedSessionForPersistence) {
                persistDeleteSession(sessionId)
            } else {
                updatedSessionForPersistence?.let(::persistSessionSnapshot)
            }
        }
    }

    fun redoAgentMessage(
        sessionId: String,
        messageId: String,
    ) {
        if (sessionExecutionManager.isSessionRunning(sessionId)) return

        val snapshot = _uiState.value
        var request: SessionTurnRequest? = null
        var updatedSessionForPersistence: ChatSession? = null

        _uiState.update { current ->
            val sessionIndex = current.sessions.indexOfFirst { it.id == sessionId }
            if (sessionIndex < 0) return@update current

            val session = current.sessions[sessionIndex]
            val messageIndex = session.messages.indexOfFirst {
                it.id == messageId && it.author == MessageAuthor.Agent
            }
            if (messageIndex < 0) return@update current

            val trimFromIndex = session.messages.resolveConversationTrimIndex(messageIndex)
            val trimmedMessages = session.messages.take(trimFromIndex)
            if (trimmedMessages.lastOrNull()?.author != MessageAuthor.User) {
                return@update current
            }

            request = SessionTurnRequest(
                sessionId = sessionId,
                settings = resolveModelSettings(
                    baseSettings = snapshot.settings,
                    providerConfigs = snapshot.providerConfigs,
                    preferredModelKey = session.selectedModelKey,
                    fallbackModelKey = resolveDefaultChatModelKey(snapshot.settings, snapshot.providerConfigs),
                ),
                requestMessages = trimmedMessages,
                selectedSkillIds = session.selectedSkillIds,
                activeSkills = session.activeSkills,
                activeMcpServerIds = session.activeMcpServerIds,
                agentModeEnabled = snapshot.isAgentModeReady(),
                agentGoal = session.agentGoal,
                providerConfigs = snapshot.providerConfigs,
            )
            val updatedSessions = current.sessions.toMutableList().apply {
                removeAt(sessionIndex)
                val updatedSession = session.withMessages(trimmedMessages)
                updatedSessionForPersistence = updatedSession
                add(0, updatedSession)
            }

            current.copy(
                sessions = updatedSessions,
                currentSessionId = sessionId,
                currentScreen = AppScreen.Chat,
                draftInput = "",
                draftGoalEnabled = false,
                draftAttachments = emptyList(),
                draftWorkspaceId = null,
                editingSessionId = null,
                editingMessageId = null,
            )
        }

        val turnRequest = request ?: return
        updatedSessionForPersistence?.let { session ->
            persistSessionSnapshot(
                session = session,
                currentSessionId = sessionId,
                moveToFront = true,
            )
        }
        sessionExecutionManager.startTurn(turnRequest)
    }

    fun retryUserMessage(
        sessionId: String,
        messageId: String,
    ) {
        if (sessionExecutionManager.isSessionRunning(sessionId)) return

        val snapshot = _uiState.value
        var request: SessionTurnRequest? = null
        var updatedSessionForPersistence: ChatSession? = null

        _uiState.update { current ->
            val sessionIndex = current.sessions.indexOfFirst { it.id == sessionId }
            if (sessionIndex < 0) return@update current

            val session = current.sessions[sessionIndex]
            val userMessage = session.messages.firstOrNull {
                it.id == messageId && it.author == MessageAuthor.User
            } ?: return@update current

            val retryMessage = userMessage.copy(
                id = "user-${System.currentTimeMillis()}",
                createdAtMillis = System.currentTimeMillis(),
                branchGroup = null,
            )
            val branchedMessages = createEditedMessageBranch(
                messages = session.messages,
                messageId = messageId,
                replacement = retryMessage,
            ) ?: return@update current
            val updatedSession = session.withMessages(branchedMessages)
            updatedSessionForPersistence = updatedSession
            val updatedSessions = current.sessions.toMutableList().apply {
                removeAt(sessionIndex)
                add(0, updatedSession)
            }

            request = SessionTurnRequest(
                sessionId = sessionId,
                settings = resolveModelSettings(
                    baseSettings = snapshot.settings,
                    providerConfigs = snapshot.providerConfigs,
                    preferredModelKey = updatedSession.selectedModelKey,
                    fallbackModelKey = resolveDefaultChatModelKey(snapshot.settings, snapshot.providerConfigs),
                ),
                requestMessages = updatedSession.messages,
                selectedSkillIds = updatedSession.selectedSkillIds,
                activeSkills = updatedSession.activeSkills,
                activeMcpServerIds = updatedSession.activeMcpServerIds,
                agentModeEnabled = updatedSession.agentModeEnabled && snapshot.isAgentModeReady(),
                agentGoal = updatedSession.agentGoal,
                providerConfigs = snapshot.providerConfigs,
            )

            current.copy(
                sessions = updatedSessions,
                currentSessionId = sessionId,
                currentScreen = AppScreen.Chat,
                draftInput = "",
                draftGoalEnabled = false,
                draftAttachments = emptyList(),
                draftWorkspaceId = null,
                editingSessionId = null,
                editingMessageId = null,
            )
        }

        val turnRequest = request ?: return
        updatedSessionForPersistence?.let { session ->
            persistSessionSnapshot(
                session = session,
                currentSessionId = sessionId,
                moveToFront = true,
            )
        }
        sessionExecutionManager.startTurn(turnRequest)
    }

    fun switchUserMessageBranch(
        sessionId: String,
        messageId: String,
        delta: Int,
    ) {
        if (sessionExecutionManager.isSessionRunning(sessionId)) return
        var didUpdate = false
        var updatedSessionForPersistence: ChatSession? = null

        _uiState.update { current ->
            val sessionIndex = current.sessions.indexOfFirst { it.id == sessionId }
            if (sessionIndex < 0) return@update current
            val session = current.sessions[sessionIndex]
            val updatedMessages = switchMessageBranch(
                messages = session.messages,
                messageId = messageId,
                delta = delta,
            ) ?: return@update current
            didUpdate = true
            val updatedSession = session.withMessages(updatedMessages)
            updatedSessionForPersistence = updatedSession
            val updatedSessions = current.sessions.toMutableList().apply {
                set(sessionIndex, updatedSession)
            }
            current.copy(sessions = updatedSessions)
        }

        if (didUpdate) {
            updatedSessionForPersistence?.let(::persistSessionSnapshot)
        }
    }

    fun saveSettings(
        provider: LlmProvider,
        apiKey: String,
        baseUrl: String,
        modelId: String,
        systemPrompt: String,
        tavilyApiKey: String,
        tavilyBaseUrl: String,
        llmInactivityReconnectTimeoutSeconds: Int,
        keepTasksRunningInBackground: Boolean,
        notifyOnTaskCompletion: Boolean,
        agentWorkspaceMode: AgentWorkspaceMode,
        termuxEnvironmentVariables: List<TermuxEnvironmentVariable>,
        agentModeAuthorizationEnabled: Boolean,
        agentModeAuthorizationMethod: AgentModeAuthorizationMethod,
        language: AppLanguage,
        themeMode: AppThemeMode,
        defaultChatModelKey: String,
        defaultTitleModelKey: String,
        defaultNamingModelKey: String,
        defaultCompactingModelKey: String,
    ) {
        viewModelScope.launch {
            val currentState = _uiState.value
            val modelOptions = currentState.providerConfigs.availableModelOptions()
            val resolvedDefaultChatModelKey = resolveStoredOrAutomaticModelKey(
                modelKey = defaultChatModelKey,
                options = modelOptions,
                purpose = AutomaticModelPurpose.Chat,
            )
            val compatibilitySettings = resolveModelSettings(
                baseSettings = currentState.settings.copy(
                    provider = provider,
                    apiKey = apiKey.trim(),
                    baseUrl = baseUrl.trim(),
                    modelId = modelId.trim(),
                ),
                providerConfigs = currentState.providerConfigs,
                preferredModelKey = resolvedDefaultChatModelKey,
                fallbackModelKey = resolvedDefaultChatModelKey,
            )
            settingsRepository.updateSettings(
                currentState.settings.copy(
                    provider = compatibilitySettings.provider,
                    apiKey = compatibilitySettings.apiKey,
                    baseUrl = compatibilitySettings.baseUrl,
                    modelId = compatibilitySettings.modelId,
                    basicFunctionCallingCompatibilityMode =
                        compatibilitySettings.basicFunctionCallingCompatibilityMode,
                    openAiChatInstructionRole = compatibilitySettings.openAiChatInstructionRole,
                    systemPrompt = systemPrompt,
                    tavilyApiKey = tavilyApiKey.trim(),
                    tavilyBaseUrl = normalizeTavilyBaseUrl(tavilyBaseUrl),
                    llmInactivityReconnectTimeoutSeconds =
                        normalizeLlmInactivityReconnectTimeoutSeconds(
                            llmInactivityReconnectTimeoutSeconds
                    ),
                    keepTasksRunningInBackground = keepTasksRunningInBackground,
                    notifyOnTaskCompletion = notifyOnTaskCompletion,
                    agentWorkspaceMode = agentWorkspaceMode,
                    termuxEnvironmentVariables = normalizeTermuxEnvironmentVariables(termuxEnvironmentVariables),
                    agentModeAuthorizationEnabled = agentModeAuthorizationEnabled,
                    agentModeAuthorizationMethod = agentModeAuthorizationMethod,
                    language = language,
                    themeMode = themeMode,
                    defaultChatModelKey = normalizeSelectableModelKey(defaultChatModelKey, modelOptions),
                    defaultTitleModelKey = normalizeSelectableModelKey(defaultTitleModelKey, modelOptions),
                    defaultNamingModelKey = normalizeSelectableModelKey(defaultNamingModelKey, modelOptions),
                    defaultCompactingModelKey = normalizeSelectableModelKey(defaultCompactingModelKey, modelOptions),
                )
            )
        }
    }

    // ── Multi-Provider methods ────────────────────────────────────────────────

    fun updateAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            settingsRepository.updateLanguage(language)
        }
    }

    fun updateAppThemeMode(themeMode: AppThemeMode) {
        viewModelScope.launch {
            settingsRepository.updateThemeMode(themeMode)
        }
    }

    fun upsertProviderConfig(config: LlmProviderConfig) {
        viewModelScope.launch {
            settingsRepository.upsertProviderConfig(normalizeProviderConfig(config))
            captureAnalyticsEvent(
                event = "provider added",
                properties = mapOf(
                    "provider" to config.providerType.displayName,
                    "provider_id" to config.id,
                ),
            )
        }
    }

    fun removeProviderConfig(id: String) {
        viewModelScope.launch {
            settingsRepository.removeProviderConfig(id)
            captureAnalyticsEvent(event = "provider removed")
        }
    }

    fun setProviderEnabled(
        id: String,
        enabled: Boolean,
    ) {
        viewModelScope.launch {
            settingsRepository.setProviderEnabled(id, enabled)
        }
    }

    fun setCurrentChatModelSelection(modelKey: String) {
        var didUpdate = false
        var sessionIdForPersistence: String? = null
        _uiState.update { current ->
            if (current.currentSessionId == DraftSessionId) {
                if (current.draftSelectedModelKey == modelKey) return@update current
                didUpdate = true
                current.copy(draftSelectedModelKey = modelKey)
            } else {
                val sessionIndex = current.sessions.indexOfFirst { it.id == current.currentSessionId }
                if (sessionIndex < 0) return@update current
                val session = current.sessions[sessionIndex]
                if (session.selectedModelKey == modelKey) return@update current
                val updatedSession = session.copy(selectedModelKey = modelKey)
                val updatedSessions = current.sessions.toMutableList().apply {
                    set(sessionIndex, updatedSession)
                }
                sessionIdForPersistence = current.currentSessionId
                didUpdate = true
                current.copy(sessions = updatedSessions)
            }
        }
        val persistedSessionId = sessionIdForPersistence
        if (didUpdate && persistedSessionId != null) {
            persistSessionMutation(persistedSessionId) { session ->
                if (session.selectedModelKey == modelKey) {
                    null
                } else {
                    session.copy(selectedModelKey = modelKey)
                }
            }
        }
    }

    fun fetchModels(
        config: LlmProviderConfig,
        onComplete: (List<String>, List<ModelCapability>) -> Unit,
    ) {
        _uiState.update { it.copy(isFetchingModels = true) }
        viewModelScope.launch {
            val result = LlmApiClient.fetchModels(config)
            _uiState.update { it.copy(isFetchingModels = false) }
            onComplete(result.models, result.capabilities)
            if (result.error != null) {
                _transientMessages.emit("Failed to fetch models: ${result.error}")
            }
        }
    }

    fun testModelRoute(
        config: LlmProviderConfig,
        onComplete: (String) -> Unit,
    ) {
        viewModelScope.launch {
            var capabilityCacheUpdated = false
            val firstAttempt = runModelRouteCheck(config)
            val message = if (firstAttempt.ok) {
                val feedback = applyModelRouteCapabilityFeedback(
                    config = config,
                    routeSucceeded = true,
                )
                if (feedback.changed) {
                    settingsRepository.upsertProviderConfig(normalizeProviderConfig(feedback.config))
                    capabilityCacheUpdated = true
                }
                firstAttempt.message
            } else {
                val feedback = applyModelRouteCapabilityFeedback(
                    config = config,
                    routeSucceeded = false,
                    failureMessage = firstAttempt.detail,
                )
                if (feedback.changed) {
                    val fixedConfig = normalizeProviderConfig(feedback.config)
                    settingsRepository.upsertProviderConfig(fixedConfig)
                    capabilityCacheUpdated = true
                    val retryAttempt = runModelRouteCheck(fixedConfig)
                    if (!retryAttempt.ok) {
                        val retryFeedback = applyModelRouteCapabilityFeedback(
                            config = fixedConfig,
                            routeSucceeded = false,
                            failureMessage = retryAttempt.detail,
                        )
                        if (retryFeedback.changed) {
                            settingsRepository.upsertProviderConfig(normalizeProviderConfig(retryFeedback.config))
                        }
                    }
                    retryAttempt.message + " Retried without unsupported parameters: ${feedback.disabledParameters.joinToString(", ")}."
                } else {
                    firstAttempt.message
                }
            }
            onComplete(
                if (capabilityCacheUpdated) {
                    "$message Capability cache updated."
                } else {
                    message
                }
            )
        }
    }

    private data class ModelRouteCheckAttempt(
        val ok: Boolean,
        val message: String,
        val detail: String,
    )

    private suspend fun runModelRouteCheck(
        config: LlmProviderConfig,
    ): ModelRouteCheckAttempt {
        val settings = config.toRouteCheckSettings()
        val availableModelIds = config.availableModels()
        val result = client.createChatCompletion(
            settings = settings,
            systemPrompt = LabModelRouteCheckSystemPrompt,
            conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart(labModelRouteCheckUserPrompt())))),
            ),
        )
        return result.fold(
            onSuccess = { completion ->
                val reply = completion.assistantText
                    .replace(Regex("\\s+"), " ")
                    .trim()
                val ok = reply == LabModelRouteCheckToken
                val detail = if (ok) {
                    LabModelRouteCheckToken
                } else {
                    "Expected $LabModelRouteCheckToken, got ${reply.ifBlank { "No text returned." }}"
                }
                ModelRouteCheckAttempt(
                    ok = ok,
                    message = formatModelRouteCheckResult(
                        provider = settings.provider,
                        modelId = settings.modelId,
                        ok = ok,
                        detail = detail,
                        configuredModelId = config.modelId,
                        availableModelIds = availableModelIds,
                        baseUrl = config.baseUrl,
                        openAiChatInstructionRole = config.openAiChatInstructionRole,
                    ),
                    detail = detail,
                )
            },
            onFailure = { throwable ->
                val detail = throwable.message ?: "Unknown route error."
                ModelRouteCheckAttempt(
                    ok = false,
                    message = formatModelRouteCheckResult(
                        provider = settings.provider,
                        modelId = settings.modelId,
                        ok = false,
                        detail = detail,
                        configuredModelId = config.modelId,
                        availableModelIds = availableModelIds,
                        baseUrl = config.baseUrl,
                        openAiChatInstructionRole = config.openAiChatInstructionRole,
                    ),
                    detail = detail,
                )
            },
        )
    }

    private fun LlmProviderConfig.toRouteCheckSettings(): AppSettings {
        val routeModelId = effectiveRoutableModelId().ifBlank { modelId.trim() }
        val support = parameterSupportForModel(routeModelId)
        return AppSettings(
            provider = providerType,
            apiKey = apiKey,
            baseUrl = baseUrl,
            modelId = routeModelId,
            customHeaders = customHeaders,
            llmInactivityReconnectTimeoutSeconds = 60,
            basicFunctionCallingCompatibilityMode = basicFunctionCallingCompatibilityMode,
            openAiChatInstructionRole = openAiChatInstructionRole,
            temperature = temperature.takeIf { support.temperature },
            topP = topP.takeIf { support.topP },
            maxTokens = (maxTokens?.coerceIn(1, 64) ?: 32).takeIf { support.maxTokens },
            reasoningEffort = reasoningEffort.takeIf { support.reasoningEffort }.orEmpty(),
            verbosity = verbosity.takeIf { support.verbosity }.orEmpty(),
            topK = topK.takeIf { support.topK },
            presencePenalty = presencePenalty.takeIf { support.presencePenalty },
            frequencyPenalty = frequencyPenalty.takeIf { support.frequencyPenalty },
            seed = seed.takeIf { support.seed },
            stopSequences = stopSequences.takeIf { support.stopSequences }.orEmpty(),
            extraBodyJson = extraBodyJson,
            modelParameterSupport = support,
            modelParameterSupportModelId = routeModelId,
        )
    }

    private fun mergeFetchedModels(
        current: LlmProviderConfig,
        fetchedModels: List<String>,
        fetchedCapabilities: List<ModelCapability> = emptyList(),
    ): LlmProviderConfig {
        val normalizedCurrent = normalizeProviderConfig(current)
        val previousModels = normalizedCurrent.cachedModels.toSet()
        val normalizedFetched = fetchedModels
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinct()
        val enabledModels = normalizedFetched.filter { modelId ->
            normalizedCurrent.enabledModelIds.contains(modelId) || !previousModels.contains(modelId)
        }
        return normalizeProviderConfig(
            normalizedCurrent.copy(
                modelId = when {
                    normalizedCurrent.modelId in normalizedFetched -> normalizedCurrent.modelId
                    normalizedFetched.isNotEmpty() -> normalizedFetched.first()
                    else -> normalizedCurrent.modelId
                },
                cachedModels = normalizedFetched,
                modelCapabilities = mergeModelCapabilities(normalizedCurrent, normalizedFetched, fetchedCapabilities),
                enabledModelIds = enabledModels,
            )
        )
    }

    private fun mergeModelCapabilities(
        current: LlmProviderConfig,
        fetchedModels: List<String>,
        fetchedCapabilities: List<ModelCapability>,
    ): List<ModelCapability> {
        val byModel = (current.modelCapabilities + fetchedCapabilities)
            .associateBy { it.modelId }
        return fetchedModels.map { modelId ->
            byModel[modelId] ?: ModelCapability(
                modelId = modelId,
                parameters = inferModelParameterSupport(current.providerType, modelId),
            )
        }
    }

    fun installSkillFromDirectory(treeUri: Uri) {
        performSkillInstall {
            skillManager.installSkillFromDirectory(treeUri)
        }
    }

    fun installSkillFromZip(
        zipUri: Uri,
        onComplete: (Boolean) -> Unit = {},
    ) {
        performSkillInstall(onComplete = onComplete) {
            skillManager.installSkillFromZipUri(zipUri)
        }
    }

    fun installSkillFromRemote(
        url: String,
        onComplete: (Boolean) -> Unit = {},
    ) {
        val trimmedUrl = url.trim()
        if (trimmedUrl.isBlank()) {
            onComplete(false)
            return
        }
        performSkillInstall(onComplete = onComplete) {
            skillManager.installSkillFromRemote(trimmedUrl)
        }
    }

    fun removeSkill(skillId: String) {
        viewModelScope.launch {
            skillManager.uninstallSkill(skillId)
            captureAnalyticsEvent(
                event = "skill removed",
                properties = mapOf("skill_id" to skillId),
            )
        }
    }

    fun setSkillEnabled(
        skillId: String,
        enabled: Boolean,
    ) {
        viewModelScope.launch {
            extensionsRepository.setSkillEnabled(skillId, enabled)
        }
    }

    fun setComposerSkillSelected(
        skillId: String,
        selected: Boolean,
    ) {
        var didUpdate = false
        var sessionIdForPersistence: String? = null
        _uiState.update { current ->
            if (current.currentSessionId == DraftSessionId) {
                val updatedDraftSelection = updateOrderedSelection(
                    current.draftSelectedSkillIds,
                    skillId,
                    selected,
                )
                if (updatedDraftSelection == current.draftSelectedSkillIds) {
                    current
                } else {
                    didUpdate = true
                    current.copy(draftSelectedSkillIds = updatedDraftSelection)
                }
            } else {
                val sessionIndex = current.sessions.indexOfFirst { it.id == current.currentSessionId }
                if (sessionIndex < 0) return@update current
                val updatedSessions = current.sessions.toMutableList()
                val session = updatedSessions.removeAt(sessionIndex)
                val updatedSelectedSkillIds = updateOrderedSelection(
                    session.selectedSkillIds,
                    skillId,
                    selected,
                )
                val updatedActiveSkills = session.activeSkills.filter { activeSkill ->
                    updatedSelectedSkillIds.contains(activeSkill.skillId)
                }
                if (
                    updatedSelectedSkillIds == session.selectedSkillIds &&
                    updatedActiveSkills == session.activeSkills
                ) {
                    updatedSessions.add(sessionIndex, session)
                    current
                } else {
                    didUpdate = true
                    val updatedSession = session.copy(
                        selectedSkillIds = updatedSelectedSkillIds,
                        activeSkills = updatedActiveSkills,
                    )
                    sessionIdForPersistence = current.currentSessionId
                    updatedSessions.add(
                        sessionIndex.coerceAtMost(updatedSessions.size),
                        updatedSession,
                    )
                    current.copy(sessions = updatedSessions)
                }
            }
        }
        val persistedSessionId = sessionIdForPersistence
        if (didUpdate && persistedSessionId != null) {
            persistSessionMutation(persistedSessionId) { session ->
                val selectedSkillIds = updateOrderedSelection(
                    session.selectedSkillIds,
                    skillId,
                    selected,
                )
                val activeSkills = session.activeSkills.filter { activeSkill ->
                    selectedSkillIds.contains(activeSkill.skillId)
                }
                if (
                    selectedSkillIds == session.selectedSkillIds &&
                    activeSkills == session.activeSkills
                ) {
                    null
                } else {
                    session.copy(
                        selectedSkillIds = selectedSkillIds,
                        activeSkills = activeSkills,
                    )
                }
            }
        }
    }

    fun saveStreamableHttpMcpServer(
        serverId: String?,
        displayName: String,
        url: String,
        headersRaw: String,
        connectTimeoutSecondsRaw: String,
        requestTimeoutSecondsRaw: String,
    ) {
        val trimmedName = displayName.trim()
        val trimmedUrl = url.trim()
        if (trimmedName.isBlank() || trimmedUrl.isBlank()) return
        viewModelScope.launch {
            val existingServer = serverId?.let(::findMcpServerById)
            val now = System.currentTimeMillis()
            val connectTimeoutMillis = normalizeMcpConnectTimeoutSeconds(
                connectTimeoutSecondsRaw.trim().toLongOrNull()
                    ?: existingServer?.connectTimeoutMillis?.div(1_000L),
            )
            val requestTimeoutMillis = normalizeMcpRequestTimeoutSeconds(
                requestTimeoutSecondsRaw.trim().toLongOrNull()
                    ?: existingServer?.requestTimeoutMillis?.div(1_000L),
            )
            extensionsRepository.upsertMcpServer(
                McpServerConfig(
                    id = existingServer?.id ?: "mcp-$now",
                    displayName = trimmedName,
                    actionLabel = lab.app.data.generateQuickActionLabel(
                        trimmedName,
                        trimmedUrl,
                    ),
                    transport = lab.app.data.McpTransportConfig.StreamableHttp(
                        url = trimmedUrl,
                        headers = parseKeyValueLines(headersRaw),
                    ),
                    isEnabled = existingServer?.isEnabled ?: true,
                    connectTimeoutMillis = connectTimeoutMillis,
                    requestTimeoutMillis = requestTimeoutMillis,
                    createdAtMillis = existingServer?.createdAtMillis ?: now,
                    updatedAtMillis = now,
                ),
            )
            if (existingServer != null) {
                mcpClientManager.disconnect(existingServer.id)
            }
            captureAnalyticsEvent(
                event = "mcp server added",
                properties = mapOf("transport" to "streamable_http"),
            )
        }
    }

    fun saveStdIoMcpServer(
        serverId: String?,
        displayName: String,
        command: String,
        argumentsRaw: String,
        workingDirectory: String,
        environmentRaw: String,
        connectTimeoutSecondsRaw: String,
        requestTimeoutSecondsRaw: String,
    ) {
        val trimmedName = displayName.trim()
        val trimmedCommand = command.trim()
        if (trimmedName.isBlank() || trimmedCommand.isBlank()) return
        viewModelScope.launch {
            val existingServer = serverId?.let(::findMcpServerById)
            val now = System.currentTimeMillis()
            val connectTimeoutMillis = normalizeMcpConnectTimeoutSeconds(
                connectTimeoutSecondsRaw.trim().toLongOrNull()
                    ?: existingServer?.connectTimeoutMillis?.div(1_000L),
            )
            val requestTimeoutMillis = normalizeMcpRequestTimeoutSeconds(
                requestTimeoutSecondsRaw.trim().toLongOrNull()
                    ?: existingServer?.requestTimeoutMillis?.div(1_000L),
            )
            extensionsRepository.upsertMcpServer(
                McpServerConfig(
                    id = existingServer?.id ?: "mcp-$now",
                    displayName = trimmedName,
                    actionLabel = lab.app.data.generateQuickActionLabel(
                        trimmedName,
                        trimmedCommand,
                    ),
                    transport = lab.app.data.McpTransportConfig.StdIo(
                        command = trimmedCommand,
                        arguments = parseNonBlankLines(argumentsRaw),
                        workingDirectory = workingDirectory.trim(),
                        environment = parseKeyValueLines(environmentRaw),
                    ),
                    isEnabled = existingServer?.isEnabled ?: true,
                    connectTimeoutMillis = connectTimeoutMillis,
                    requestTimeoutMillis = requestTimeoutMillis,
                    createdAtMillis = existingServer?.createdAtMillis ?: now,
                    updatedAtMillis = now,
                ),
            )
            if (existingServer != null) {
                mcpClientManager.disconnect(existingServer.id)
            }
            captureAnalyticsEvent(
                event = "mcp server added",
                properties = mapOf("transport" to "stdio"),
            )
        }
    }

    fun saveScheduledTask(
        existingTaskId: String?,
        name: String,
        prompt: String,
        schedule: ScheduledTaskSchedule,
        enabled: Boolean,
    ) {
        viewModelScope.launch {
            val existing = existingTaskId
                ?.takeIf(String::isNotBlank)
                ?.let { scheduledTaskManager.findTask(it) }
            val task = (existing ?: ScheduledTask(
                name = name.trim().ifBlank { "Scheduled task" },
                prompt = prompt.trim(),
                schedule = schedule,
                createdBy = ScheduledTaskCreator.User,
            )).copy(
                name = name.trim().ifBlank { "Scheduled task" },
                prompt = prompt.trim(),
                schedule = schedule,
                isEnabled = enabled,
            )
            if (task.prompt.isBlank()) {
                emitTransientMessage(uiText("Task prompt is required.", "任务提示词不能为空。"))
                return@launch
            }
            scheduledTaskManager.upsertTask(task)
        }
    }

    fun setScheduledTaskEnabled(
        taskId: String,
        enabled: Boolean,
    ) {
        viewModelScope.launch {
            scheduledTaskManager.setTaskEnabled(taskId, enabled)
        }
    }

    fun removeScheduledTask(taskId: String) {
        viewModelScope.launch {
            scheduledTaskManager.removeTask(taskId)
        }
    }

    private fun maybeInitializeWorkspaceMode(settings: AppSettings) {
        if (didEvaluateWorkspaceMode) return
        didEvaluateWorkspaceMode = true
        viewModelScope.launch {
            if (settingsRepository.isWorkspaceModeInitialized()) return@launch
            val mode = if (withContext(Dispatchers.IO) { workspaceFileBridge.hasLegacySessionWorkspaces() }) {
                AgentWorkspaceMode.PerSession
            } else {
                AgentWorkspaceMode.Shared
            }
            settingsRepository.updateSettings(settings.copy(agentWorkspaceMode = mode))
        }
    }

    fun testMcpServer(
        serverId: String,
        operation: McpServerTestOperation,
        onComplete: (String) -> Unit,
    ) {
        val server = findMcpServerById(serverId)
        if (server == null) {
            onComplete("MCP server '$serverId' was not found.")
            return
        }
        viewModelScope.launch {
            val workspaceDirectory = workspaceFileBridge.workspaceDirectory(
                sessionId = "mcp-test",
                mode = _uiState.value.settings.agentWorkspaceMode,
            )
            val result = mcpClientManager.testServer(
                server = server,
                workspaceDirectory = workspaceDirectory,
                operation = operation,
            )
            onComplete(
                result.fold(
                    onSuccess = { output -> formatMcpTestOutput(operation, output) },
                    onFailure = { throwable -> "Test failed: ${throwable.message ?: "Unknown MCP error."}" },
                )
            )
        }
    }

    fun removeMcpServer(serverId: String) {
        viewModelScope.launch {
            extensionsRepository.removeMcpServer(serverId)
            mcpClientManager.disconnect(serverId)
        }
    }

    fun setMcpServerEnabled(
        serverId: String,
        enabled: Boolean,
    ) {
        viewModelScope.launch {
            extensionsRepository.setMcpServerEnabled(serverId, enabled)
            if (!enabled) {
                mcpClientManager.disconnect(serverId)
            }
        }
    }

    fun setComposerMcpServerSelected(
        serverId: String,
        selected: Boolean,
    ) {
        var didUpdate = false
        var sessionIdForPersistence: String? = null
        _uiState.update { current ->
            if (current.currentSessionId == DraftSessionId) {
                val updatedDraftSelection = updateOrderedSelection(
                    current.draftSelectedMcpServerIds,
                    serverId,
                    selected,
                )
                if (updatedDraftSelection == current.draftSelectedMcpServerIds) {
                    current
                } else {
                    didUpdate = true
                    current.copy(draftSelectedMcpServerIds = updatedDraftSelection)
                }
            } else {
                val sessionIndex = current.sessions.indexOfFirst { it.id == current.currentSessionId }
                if (sessionIndex < 0) return@update current
                val updatedSessions = current.sessions.toMutableList()
                val session = updatedSessions.removeAt(sessionIndex)
                val updatedActiveIds = updateOrderedSelection(
                    session.activeMcpServerIds,
                    serverId,
                    selected,
                )
                if (updatedActiveIds == session.activeMcpServerIds) {
                    updatedSessions.add(sessionIndex, session)
                    current
                } else {
                    didUpdate = true
                    val updatedSession = session.copy(activeMcpServerIds = updatedActiveIds)
                    sessionIdForPersistence = current.currentSessionId
                    updatedSessions.add(
                        sessionIndex.coerceAtMost(updatedSessions.size),
                        updatedSession,
                    )
                    current.copy(sessions = updatedSessions)
                }
            }
        }
        val persistedSessionId = sessionIdForPersistence
        if (didUpdate && persistedSessionId != null) {
            persistSessionMutation(persistedSessionId) { session ->
                val activeMcpServerIds = updateOrderedSelection(
                    session.activeMcpServerIds,
                    serverId,
                    selected,
                )
                if (activeMcpServerIds == session.activeMcpServerIds) {
                    null
                } else {
                    session.copy(activeMcpServerIds = activeMcpServerIds)
                }
            }
        }
    }

    fun pauseCurrentAgentGoal() {
        updateCurrentAgentGoalStatus(
            status = AgentGoalStatus.Paused,
            message = uiText("Goal paused.", "目标已暂停。"),
            unavailableMessage = uiText(
                "Goal can only be paused while active.",
                "只有执行中的目标可以暂停。",
            ),
            canApply = AgentGoal::canPauseByUser,
        )
    }

    fun resumeCurrentAgentGoal() {
        val sessionId = _uiState.value.currentSessionId
        val didResume = updateCurrentAgentGoalStatus(
            status = AgentGoalStatus.Active,
            message = uiText("Goal resumed.", "目标已继续。"),
            unavailableMessage = uiText(
                "Goal can only be resumed from paused, blocked, or usage-limited.",
                "只有暂停、阻塞或用量受限的目标可以继续。",
            ),
            canApply = AgentGoal::canResumeByUser,
        )
        if (didResume && sessionId != DraftSessionId) {
            sessionExecutionManager.continueActiveGoal(
                sessionId = sessionId,
                detail = "The user resumed the Goal. Continue from the latest session state and keep working until the objective is verified complete.",
            )
        }
    }

    fun clearCurrentAgentGoal() {
        val sessionId = _uiState.value.currentSessionId
        if (sessionId == DraftSessionId) {
            emitTransientMessage(uiText("There is no active goal yet.", "当前还没有活动目标。"))
            return
        }
        var didUpdate = false
        updateSession(sessionId) { session ->
            if (session.agentGoal == null) {
                null
            } else {
                didUpdate = true
                session.copy(
                    agentGoal = null,
                    agentGoalAutoResumeEnabled = false,
                )
            }
        }
        emitTransientMessage(
            if (didUpdate) {
                uiText("Goal cleared.", "目标已清除。")
            } else {
                uiText("There is no active goal yet.", "当前还没有活动目标。")
            }
        )
    }

    fun editCurrentAgentGoal() {
        val goal = _uiState.value.currentAgentGoal()
        if (goal == null) {
            emitTransientMessage(uiText("There is no active goal yet.", "当前还没有活动目标。"))
            return
        }
        pendingGoalReplacementObjective = ""
        editingAgentGoalSessionId = _uiState.value.currentSessionId
        _uiState.update { current ->
            current.copy(
                draftInput = goal.objective,
                draftGoalEnabled = true,
                draftAttachments = emptyList(),
                draftWorkspaceId = null,
                editingSessionId = null,
                editingMessageId = null,
                showStarterPromptHint = false,
            )
        }
        emitTransientMessage(uiText("Edit the goal, then send.", "请编辑目标后发送。"))
    }

    private fun updateCurrentAgentGoalObjective(objective: String) {
        if (objective.isBlank()) {
            emitTransientMessage(uiText("Goal objective must not be empty.", "目标不能为空。"))
            return
        }
        val sessionId = _uiState.value.currentSessionId
        if (sessionId == DraftSessionId) {
            emitTransientMessage(uiText("There is no active goal yet.", "当前还没有活动目标。"))
            return
        }
        var didUpdate = false
        updateSession(sessionId) { session ->
            val goal = session.agentGoal ?: return@updateSession null
            val nextGoal = goal.withObjective(objective) ?: return@updateSession null
            if (nextGoal == goal) {
                null
            } else {
                didUpdate = true
                session.copy(
                    agentGoal = nextGoal,
                    agentGoalAutoResumeEnabled = nextGoal.isActive && session.agentGoalAutoResumeEnabled,
                )
            }
        }
        emitTransientMessage(
            if (didUpdate) {
                uiText("Goal updated.", "目标已更新。")
            } else {
                uiText("Goal was not changed.", "目标没有变化。")
            }
        )
    }

    private fun updateCurrentAgentGoalStatus(
        status: AgentGoalStatus,
        message: String,
        unavailableMessage: String = "Goal cannot use that status change now.",
        canApply: (AgentGoal) -> Boolean = { true },
    ): Boolean {
        val sessionId = _uiState.value.currentSessionId
        if (sessionId == DraftSessionId) {
            emitTransientMessage(uiText("There is no active goal yet.", "当前还没有活动目标。"))
            return false
        }
        var didUpdate = false
        var sawGoal = false
        var alreadyStatus = false
        var unavailableStatusChange = false
        updateSession(sessionId) { session ->
            val goal = session.agentGoal ?: return@updateSession null
            sawGoal = true
            when {
                goal.status == status -> {
                    alreadyStatus = true
                    null
                }
                !canApply(goal) -> {
                    unavailableStatusChange = true
                    null
                }
                else -> {
                    didUpdate = true
                    session.copy(
                        agentGoal = goal.withStatus(status),
                        agentGoalAutoResumeEnabled = status == AgentGoalStatus.Active,
                    )
                }
            }
        }
        emitTransientMessage(
            when {
                didUpdate -> message
                !sawGoal -> uiText("There is no active goal yet.", "当前还没有活动目标。")
                alreadyStatus -> if (isChineseUi()) {
                    "目标已经是 ${agentGoalSummaryStatusLabel(status, isChinese = true)}。"
                } else {
                    "Goal is already ${status.storageValue}."
                }
                unavailableStatusChange -> unavailableMessage
                else -> uiText("Goal was not changed.", "目标没有变化。")
            }
        )
        return didUpdate
    }

    fun sendCurrentMessage() {
        submitCurrentMessage(SessionFollowUpMode.Queue)
    }

    fun queueCurrentMessage() {
        submitCurrentMessage(SessionFollowUpMode.Queue)
    }

    fun steerCurrentMessage() {
        submitCurrentMessage(SessionFollowUpMode.Steer)
    }

    private fun submitCurrentMessage(
        runningFollowUpMode: SessionFollowUpMode,
    ) {
        val snapshot = _uiState.value
        var content = snapshot.draftInput.trim()
        val attachments = snapshot.draftAttachments
        val draftGoalEnabled = snapshot.draftGoalEnabled
        val currentGoal = snapshot.currentAgentGoal()

        if (content.isEmpty() && attachments.isEmpty()) {
            if (draftGoalEnabled) {
                emitTransientMessage(uiText("Goal objective must not be empty.", "目标不能为空。"))
            }
            return
        }
        if (attachments.any { it.workspaceState != AttachmentWorkspaceState.Ready }) return
        val goalCommand = if (draftGoalEnabled) null else parseGoalCommand(content)
        if (!draftGoalEnabled && goalCommand == null) {
            clearPendingGoalDraftState()
        }
        if (goalCommand != null) {
            if (attachments.isNotEmpty()) {
                emitTransientMessage(uiText("Goal commands cannot include attachments.", "目标命令不能携带附件。"))
                return
            }
            handleGoalCommand(snapshot, goalCommand)
            return
        }
        if (draftGoalEnabled && content.isBlank()) {
            emitTransientMessage(uiText("Goal objective must not be empty.", "目标不能为空。"))
            return
        }
        if (
            draftGoalEnabled &&
            currentGoal?.isSet == true &&
            snapshot.currentSessionId != DraftSessionId &&
            snapshot.editingSessionId == null
        ) {
            if (isEditingCurrentAgentGoal(snapshot)) {
                if (attachments.isNotEmpty()) {
                    emitTransientMessage(uiText("Goal edit cannot include attachments.", "目标编辑不能携带附件。"))
                    return
                }
                if (sessionExecutionManager.isSessionRunning(snapshot.currentSessionId)) {
                    emitTransientMessage(uiText("Pause this session before editing the Goal.", "请先暂停本会话，再编辑目标。"))
                    return
                }
                if (!canEditAgentGoalObjective(currentGoal)) {
                    emitTransientMessage(uiText(
                        "This Goal cannot be edited. Start a new Goal instead.",
                        "当前目标不能编辑，请新建目标。",
                    ))
                    clearPendingGoalDraftState()
                    return
                }
                updateCurrentAgentGoalObjective(content)
                clearDraftAfterCommand()
                return
            }
            if (!confirmGoalReplacementIfNeeded(currentGoal, content)) {
                return
            }
        }
        if (isCompactCommand(content)) {
            compactCurrentSession(snapshot)
            return
        }

        val targetSessionId = snapshot.editingSessionId ?: when {
            snapshot.currentSessionId != DraftSessionId -> snapshot.currentSessionId
            !snapshot.draftWorkspaceId.isNullOrBlank() -> snapshot.draftWorkspaceId.orEmpty()
            else -> "session-${System.currentTimeMillis()}"
        }

        val now = System.currentTimeMillis()
        val explicitGoal = if (draftGoalEnabled) {
            createFreshAgentGoalReplacement(content, now)
        } else {
            null
        }
        if (explicitGoal != null) {
            pendingGoalReplacementObjective = ""
            editingAgentGoalSessionId = ""
        }
        val agentModeRuntimeReady = snapshot.isAgentModeReady()
        val userMessage = ChatMessage(
            id = "user-$now",
            author = MessageAuthor.User,
            text = content,
            createdAtMillis = now,
            attachments = attachments,
        )

        if (snapshot.editingSessionId != null && sessionExecutionManager.isSessionRunning(targetSessionId)) {
            emitTransientMessage(uiText(
                "Pause this session before editing an earlier message.",
                "请先暂停本会话，再编辑较早消息。",
            ))
            return
        }

        if (sessionExecutionManager.isSessionRunning(targetSessionId)) {
            updateSession(targetSessionId) { session ->
                val nextGoal = nextAgentGoalForTurn(
                    existingGoal = session.agentGoal,
                    explicitGoal = explicitGoal,
                )
                val nextAutoResumeEnabled = nextAgentGoalAutoResumeEnabled(
                    existingAutoResumeEnabled = session.agentGoalAutoResumeEnabled,
                    explicitGoal = explicitGoal,
                    nextGoal = nextGoal,
                )
                val nextAgentModeEnabled = agentModeRuntimeReady
                if (nextGoal == session.agentGoal &&
                    nextAutoResumeEnabled == session.agentGoalAutoResumeEnabled &&
                    nextAgentModeEnabled == session.agentModeEnabled
                ) {
                    null
                } else {
                    session.copy(
                        agentModeEnabled = nextAgentModeEnabled,
                        agentGoal = nextGoal,
                        agentGoalAutoResumeEnabled = nextAutoResumeEnabled,
                    )
                }
            }
            if (!sessionExecutionManager.submitFollowUp(targetSessionId, userMessage, runningFollowUpMode)) {
                emitTransientMessage(uiText(
                    "This session is no longer running. Try sending again.",
                    "本会话已停止运行，请重新发送。",
                ))
                return
            }
            buildAnalyticsTurnRequest(
                snapshot = snapshot,
                sessionId = targetSessionId,
                userMessage = userMessage,
            )?.let { turnRequest ->
                captureMessageSent(
                    request = turnRequest,
                    attachments = attachments,
                    isEdit = false,
                    submissionType = runningFollowUpMode.name.lowercase(),
                )
            }
            clearPendingGoalDraftState()
            _uiState.update { current ->
                current.copy(
                    currentScreen = AppScreen.Chat,
                    draftInput = "",
                    draftGoalEnabled = false,
                    draftAttachments = emptyList(),
                    draftWorkspaceId = null,
                    editingSessionId = null,
                    editingMessageId = null,
                    showStarterPromptHint = false,
                )
            }
            return
        }

        var request: SessionTurnRequest? = null
        var requestMessages: List<ChatMessage> = emptyList()
        var requestSelectedSkillIds: List<String> = emptyList()
        var requestActiveSkills: List<ActiveSkillContext> = emptyList()
        var requestActiveMcpServerIds: List<String> = emptyList()
        var requestAgentModeEnabled = false
        var requestAgentGoal: AgentGoal? = null
        var requestModelKey = ""
        var shouldGenerateSessionTitle = false
        var sessionForPersistence: ChatSession? = null

        clearPendingGoalDraftState()
        _uiState.update { current ->
            val updatedSessions = current.sessions.toMutableList()
            val agentModeRuntimeReady = current.isAgentModeReady()

            if (
                current.editingSessionId != null &&
                current.editingMessageId != null
            ) {
                val editingSessionIndex = updatedSessions.indexOfFirst {
                    it.id == current.editingSessionId
                }
                if (editingSessionIndex >= 0) {
                    val editingSession = updatedSessions.removeAt(editingSessionIndex)
                    val editingMessageIndex = editingSession.messages.indexOfFirst {
                        it.id == current.editingMessageId && it.author == MessageAuthor.User
                    }
                    if (editingMessageIndex >= 0) {
                        val branchedMessages = createEditedMessageBranch(
                            messages = editingSession.messages,
                            messageId = current.editingMessageId,
                            replacement = userMessage,
                        ) ?: (editingSession.messages.take(editingMessageIndex) + userMessage)
                        val nextGoal = nextAgentGoalForTurn(
                            existingGoal = editingSession.agentGoal,
                            explicitGoal = explicitGoal,
                        )
                        val updated = editingSession.withMessages(branchedMessages).copy(
                            agentModeEnabled = agentModeRuntimeReady,
                            agentGoal = nextGoal,
                            agentGoalAutoResumeEnabled = nextAgentGoalAutoResumeEnabled(
                                existingAutoResumeEnabled = editingSession.agentGoalAutoResumeEnabled,
                                explicitGoal = explicitGoal,
                                nextGoal = nextGoal,
                            ),
                        )
                        sessionForPersistence = updated
                        updatedSessions.add(0, updated)
                        requestMessages = updated.messages
                        requestSelectedSkillIds = updated.selectedSkillIds
                        requestActiveSkills = updated.activeSkills
                        requestActiveMcpServerIds = updated.activeMcpServerIds
                        requestAgentModeEnabled = agentModeRuntimeReady
                        requestAgentGoal = updated.agentGoal
                        requestModelKey = updated.selectedModelKey
                    } else {
                        updatedSessions.add(editingSessionIndex, editingSession)
                    }
                }
            }

            if (requestMessages.isEmpty()) {
                val existingIndex = updatedSessions.indexOfFirst { it.id == targetSessionId }
                if (existingIndex >= 0) {
                    val existing = updatedSessions.removeAt(existingIndex)
                    val nextGoal = nextAgentGoalForTurn(
                        existingGoal = existing.agentGoal,
                        explicitGoal = explicitGoal,
                    )
                    val updated = existing.withMessages(existing.messages + userMessage).copy(
                        agentModeEnabled = agentModeRuntimeReady,
                        agentGoal = nextGoal,
                        agentGoalAutoResumeEnabled = nextAgentGoalAutoResumeEnabled(
                            existingAutoResumeEnabled = existing.agentGoalAutoResumeEnabled,
                            explicitGoal = explicitGoal,
                            nextGoal = nextGoal,
                        ),
                    )
                    sessionForPersistence = updated
                    updatedSessions.add(0, updated)
                    requestMessages = updated.messages
                    requestSelectedSkillIds = updated.selectedSkillIds
                    requestActiveSkills = updated.activeSkills
                    requestActiveMcpServerIds = updated.activeMcpServerIds
                    requestAgentModeEnabled = agentModeRuntimeReady
                    requestAgentGoal = updated.agentGoal
                    requestModelKey = updated.selectedModelKey
                } else {
                    val newSession = createSession(
                        id = targetSessionId,
                        messages = listOf(userMessage),
                        title = "New chat",
                        hasCustomTitle = true,
                        selectedModelKey = current.draftSelectedModelKey.ifBlank {
                            resolveDefaultChatModelKey(current.settings, current.providerConfigs)
                        },
                        selectedSkillIds = current.draftSelectedSkillIds,
                        activeMcpServerIds = current.draftSelectedMcpServerIds,
                        agentModeEnabled = agentModeRuntimeReady,
                        agentGoal = explicitGoal,
                    )
                    shouldGenerateSessionTitle = true
                    sessionForPersistence = newSession
                    updatedSessions.add(0, newSession)
                    requestMessages = newSession.messages
                    requestSelectedSkillIds = newSession.selectedSkillIds
                    requestActiveSkills = newSession.activeSkills
                    requestActiveMcpServerIds = newSession.activeMcpServerIds
                    requestAgentModeEnabled = agentModeRuntimeReady
                    requestAgentGoal = newSession.agentGoal
                    requestModelKey = newSession.selectedModelKey
                }
            }

            request = SessionTurnRequest(
                sessionId = targetSessionId,
                settings = resolveModelSettings(
                    baseSettings = current.settings,
                    providerConfigs = current.providerConfigs,
                    preferredModelKey = requestModelKey,
                    fallbackModelKey = resolveDefaultChatModelKey(current.settings, current.providerConfigs),
                ),
                requestMessages = requestMessages,
                selectedSkillIds = requestSelectedSkillIds,
                activeSkills = requestActiveSkills,
                activeMcpServerIds = requestActiveMcpServerIds,
                agentModeEnabled = requestAgentModeEnabled,
                agentGoal = requestAgentGoal,
                providerConfigs = current.providerConfigs,
            )

            current.copy(
                sessions = updatedSessions,
                currentSessionId = targetSessionId,
                draftInput = "",
                draftGoalEnabled = false,
                draftAttachments = emptyList(),
                draftSelectedModelKey = "",
                draftSelectedSkillIds = emptyList(),
                draftSelectedMcpServerIds = emptyList(),
                draftWorkspaceId = null,
                editingSessionId = null,
                editingMessageId = null,
                currentScreen = AppScreen.Chat,
                showStarterPromptHint = false,
            )
        }

        val turnRequest = request ?: return
        sessionForPersistence?.let { session ->
            persistSessionSnapshot(
                session = session,
                currentSessionId = targetSessionId,
                moveToFront = true,
            )
        }
        captureMessageSent(
            request = turnRequest,
            attachments = attachments,
            isEdit = snapshot.editingSessionId != null,
            submissionType = "new_turn",
        )
        if (shouldGenerateSessionTitle) {
            generateSessionTitle(
                sessionId = targetSessionId,
                seedMessage = userMessage,
                settings = turnRequest.settings,
            )
        }
        sessionExecutionManager.startTurn(turnRequest)
    }

    private fun handleTurnEvent(
        event: SessionTurnEvent,
    ) {
        captureTurnCompleted(event)
        val isSuccessfulAssistantReply = event.outcome == SessionTurnOutcome.Success
        if (
            shouldMarkOnboardingCompleted(
                settings = _uiState.value.settings,
                isSuccessfulAssistantReply = isSuccessfulAssistantReply,
            )
        ) {
            viewModelScope.launch {
                settingsRepository.updateOnboardingCompletedVersion(CurrentOnboardingVersion)
            }
        }
        if (
            shouldRevealFollowUpTourCard(
                isAwaitingFollowUpTour = _uiState.value.awaitingFollowUpTour,
                isSuccessfulAssistantReply = isSuccessfulAssistantReply,
            )
        ) {
            scheduleFollowUpTourAfterFirstReply()
        }
        _uiState.update { current ->
            val unviewedCompletedSessionIds = when {
                event.sessionId == current.currentSessionId -> current.unviewedCompletedSessionIds - event.sessionId
                event.outcome != SessionTurnOutcome.Neutral -> current.unviewedCompletedSessionIds + event.sessionId
                else -> current.unviewedCompletedSessionIds
            }
            current.copy(unviewedCompletedSessionIds = unviewedCompletedSessionIds)
        }
    }

    private suspend fun buildPendingDraftAttachment(
        uri: Uri,
    ): ChatAttachment? {
        val metadata = readAttachmentMetadata(uri) ?: return null
        return ChatAttachment(
            id = "attachment-${System.currentTimeMillis()}-${uri.hashCode()}",
            uri = uri.toString(),
            name = metadata.displayName,
            mimeType = metadata.mimeType,
            sizeBytes = metadata.sizeBytes,
            kind = metadata.kind,
            workspaceState = AttachmentWorkspaceState.Pending,
        )
    }

    private suspend fun importDraftAttachmentToWorkspace(
        attachment: ChatAttachment,
        sessionId: String,
    ) {
        val importResult = workspaceFileBridge.importAttachmentToWorkspace(
            sourceUri = Uri.parse(attachment.uri),
            sessionId = sessionId,
            attachmentId = attachment.id,
            displayName = attachment.name,
            mode = _uiState.value.settings.agentWorkspaceMode,
            onProgress = { progress ->
                _uiState.update { current ->
                    val attachmentIndex = current.draftAttachments.indexOfFirst { it.id == attachment.id }
                    if (attachmentIndex < 0) return@update current
                    val existingAttachment = current.draftAttachments[attachmentIndex]
                    current.copy(
                        draftAttachments = current.draftAttachments.toMutableList().apply {
                            set(
                                attachmentIndex,
                                existingAttachment.copy(
                                    workspaceBytesCopied = progress.bytesCopied,
                                    workspaceBytesPerSecond = progress.bytesPerSecond,
                                )
                            )
                        }
                    )
                }
            },
        )

        _uiState.update { current ->
            val attachmentIndex = current.draftAttachments.indexOfFirst { it.id == attachment.id }
            if (attachmentIndex < 0) return@update current

            val existingAttachment = current.draftAttachments[attachmentIndex]
            val updatedAttachment = importResult.fold(
                onSuccess = { importedFile ->
                    val resolvedMimeType = existingAttachment.mimeType.ifBlank {
                        workspaceFileBridge.guessMimeType(importedFile.absolutePath)
                    }
                    existingAttachment.copy(
                        mimeType = resolvedMimeType,
                        sizeBytes = existingAttachment.sizeBytes ?: importedFile.bytesCopied,
                        kind = if (resolvedMimeType.startsWith("image/")) {
                            AttachmentKind.Image
                        } else {
                            AttachmentKind.File
                        },
                        workspacePath = importedFile.absolutePath,
                        workspaceState = AttachmentWorkspaceState.Ready,
                        workspaceError = "",
                        workspaceBytesCopied = importedFile.bytesCopied,
                        workspaceBytesPerSecond = 0L,
                        inlineBase64 = if (
                            resolvedMimeType.startsWith("image/") &&
                            importedFile.inlineBytes.isNotEmpty() &&
                            importedFile.inlineBytes.size <= MaxInlineImageAttachmentBytes
                        ) {
                            Base64.getEncoder().encodeToString(importedFile.inlineBytes)
                        } else {
                            existingAttachment.inlineBase64
                        },
                    )
                },
                onFailure = { throwable ->
                    existingAttachment.copy(
                        workspaceState = AttachmentWorkspaceState.Failed,
                        workspaceError = throwable.message
                            .orEmpty()
                            .ifBlank { "Couldn't copy this attachment into the workspace." },
                        workspaceBytesPerSecond = 0L,
                    )
                },
            )

            current.copy(
                draftAttachments = current.draftAttachments.toMutableList().apply {
                    set(attachmentIndex, updatedAttachment)
                }
            )
        }
    }

    private fun normalizeDraftAttachmentForEditing(
        attachment: ChatAttachment,
    ): ChatAttachment = if (attachment.workspacePath.isNotBlank()) {
        attachment.copy(
            workspaceState = AttachmentWorkspaceState.Ready,
            workspaceError = "",
            workspaceBytesPerSecond = 0L,
        )
    } else {
        attachment.copy(
            workspaceState = AttachmentWorkspaceState.Failed,
            workspaceError = "This attachment is missing its workspace copy. Re-upload it before sending.",
        )
    }

    private fun readAttachmentMetadata(
        uri: Uri,
    ): AttachmentMetadata? {
        val resolver = getApplication<Application>().contentResolver
        var mimeType = resolver.getType(uri).orEmpty()
        var displayName = uri.lastPathSegment ?: "Attachment"
        var sizeBytes: Long? = null

        resolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0) {
                    displayName = cursor.getString(nameIndex) ?: displayName
                }

                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    sizeBytes = cursor.getLong(sizeIndex)
                }
            }
        }

        if (mimeType.isBlank()) {
            mimeType = workspaceFileBridge.guessMimeType(displayName)
        }

        return AttachmentMetadata(
            displayName = displayName,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            kind = if (mimeType.startsWith("image/")) AttachmentKind.Image else AttachmentKind.File,
        )
    }

    private fun scheduleFollowUpTourAfterFirstReply() {
        _uiState.update { current ->
            current.copy(
                awaitingFollowUpTour = false,
                showFollowUpTourCard = true,
            )
        }
        viewModelScope.launch {
            delay(FollowUpTourAutoOpenDelayMillis)
            _uiState.update { current ->
                if (current.currentScreen != AppScreen.Chat) {
                    current
                } else {
                    current.copy(
                        currentScreen = AppScreen.Onboarding,
                        isOnboardingReplay = true,
                        onboardingStep = OnboardingStep.TermuxSetup,
                        onboardingReturnScreen = AppScreen.Chat,
                        awaitingFollowUpTour = false,
                        showFollowUpTourCard = false,
                    )
                }
            }
        }
    }

    private fun persistCurrentSessionId(sessionId: String) {
        chatStateStore.update { persisted ->
            persisted.copy(currentSessionId = sessionId)
        }
    }

    private fun replacePersistedChats(
        sessions: List<ChatSession>,
        currentSessionId: String,
    ) {
        chatStateStore.update { persisted ->
            persisted.copy(
                sessions = sessions,
                currentSessionId = currentSessionId,
            )
        }
    }

    private fun persistSessionSnapshot(
        session: ChatSession,
        currentSessionId: String? = null,
        moveToFront: Boolean = false,
    ) {
        chatStateStore.update { persisted ->
            val currentIndex = persisted.sessions.indexOfFirst { it.id == session.id }
            val updatedSessions = persisted.sessions.toMutableList().apply {
                if (currentIndex >= 0) {
                    removeAt(currentIndex)
                }
                val insertIndex = when {
                    moveToFront -> 0
                    currentIndex >= 0 -> currentIndex.coerceAtMost(size)
                    else -> 0
                }
                add(insertIndex, session)
            }
            persisted.copy(
                sessions = updatedSessions,
                currentSessionId = currentSessionId ?: persisted.currentSessionId,
            )
        }
    }

    private fun persistSessionMutation(
        sessionId: String,
        transform: (ChatSession) -> ChatSession?,
    ) {
        chatStateStore.update { persisted ->
            val sessionIndex = persisted.sessions.indexOfFirst { it.id == sessionId }
            if (sessionIndex < 0) return@update persisted
            val updatedSession = transform(persisted.sessions[sessionIndex]) ?: return@update persisted
            val updatedSessions = persisted.sessions.toMutableList().apply {
                set(sessionIndex, updatedSession)
            }
            persisted.copy(sessions = updatedSessions)
        }
    }

    private fun persistDeleteSession(sessionId: String) {
        chatStateStore.update { persisted ->
            val updatedSessions = persisted.sessions.filterNot { it.id == sessionId }
            persisted.copy(
                sessions = updatedSessions,
                currentSessionId = if (persisted.currentSessionId == sessionId) {
                    DraftSessionId
                } else {
                    persisted.currentSessionId
                },
            )
        }
    }

    private fun persistPrunedSessionSelections(
        enabledSkillIds: Set<String>,
        enabledMcpServerIds: Set<String>,
    ) {
        chatStateStore.update { persisted ->
            persisted.copy(
                sessions = persisted.sessions.map { session ->
                    val selectedSkillIds = session.selectedSkillIds.filter(enabledSkillIds::contains)
                    val activeSkills = session.activeSkills.filter { activeSkill ->
                        selectedSkillIds.contains(activeSkill.skillId)
                    }
                    val activeMcpServerIds = session.activeMcpServerIds.filter(enabledMcpServerIds::contains)
                    if (
                        selectedSkillIds == session.selectedSkillIds &&
                        activeSkills == session.activeSkills &&
                        activeMcpServerIds == session.activeMcpServerIds
                    ) {
                        session
                    } else {
                        session.copy(
                            selectedSkillIds = selectedSkillIds,
                            activeSkills = activeSkills,
                            activeMcpServerIds = activeMcpServerIds,
                        )
                    }
                }
            )
        }
    }

    private fun buildAnalyticsTurnRequest(
        snapshot: LabUiState,
        sessionId: String,
        userMessage: ChatMessage,
    ): SessionTurnRequest? {
        val session = snapshot.sessions.firstOrNull { it.id == sessionId } ?: return null
        return SessionTurnRequest(
            sessionId = sessionId,
            settings = resolveModelSettings(
                baseSettings = snapshot.settings,
                providerConfigs = snapshot.providerConfigs,
                preferredModelKey = session.selectedModelKey,
                fallbackModelKey = resolveDefaultChatModelKey(snapshot.settings, snapshot.providerConfigs),
            ),
            requestMessages = session.messages + userMessage,
            selectedSkillIds = session.selectedSkillIds,
            activeSkills = session.activeSkills,
            activeMcpServerIds = session.activeMcpServerIds,
            agentModeEnabled = snapshot.isAgentModeReady(),
            agentGoal = session.agentGoal,
            providerConfigs = snapshot.providerConfigs,
        )
    }

    private fun captureMessageSent(
        request: SessionTurnRequest,
        attachments: List<ChatAttachment>,
        isEdit: Boolean,
        submissionType: String,
    ) {
        val modelProperties = modelUsageProperties(request, source = "message")
        captureAnalyticsEvent(
            event = "message sent",
            properties = mapOf(
                "has_attachments" to attachments.isNotEmpty(),
                "attachment_count" to attachments.size,
                "agent_mode_enabled" to request.agentModeEnabled,
                "goal_status" to (request.agentGoal?.status?.storageValue ?: "none"),
                "skill_count" to request.selectedSkillIds.size,
                "mcp_server_count" to request.activeMcpServerIds.size,
                "is_edit" to isEdit,
                "submission_type" to submissionType,
            ) + modelProperties,
        )
        captureAnalyticsEvent(
            event = "model used",
            properties = modelProperties + mapOf(
                "has_attachments" to attachments.isNotEmpty(),
                "attachment_count" to attachments.size,
                "is_edit" to isEdit,
                "submission_type" to submissionType,
            ),
        )
        captureAgentModeStarted(
            request = request,
            isEdit = isEdit,
            submissionType = submissionType,
        )
    }

    private fun captureTurnCompleted(event: SessionTurnEvent) {
        val tokenProperties = tokenUsageAnalyticsProperties(event)
        captureAnalyticsEvent(
            event = "conversation turn completed",
            properties = mapOf(
                "outcome" to event.outcome.name.lowercase(),
                "tool_call_count" to event.toolCallCount,
                "distinct_tool_count" to event.distinctToolCount,
                "tool_names" to event.toolNames,
                "has_tool_calls" to (event.toolCallCount > 0),
                "duration_millis" to (event.durationMillis ?: 0L),
            ) + tokenProperties,
        )
        if (event.tokenUsage != null) {
            captureAnalyticsEvent(
                event = "tokens used",
                properties = tokenProperties + mapOf(
                    "outcome" to event.outcome.name.lowercase(),
                    "tool_call_count" to event.toolCallCount,
                    "has_tool_calls" to (event.toolCallCount > 0),
                    "duration_millis" to (event.durationMillis ?: 0L),
                ),
            )
        }
    }

    private fun trackTermuxSetupState(
        setupState: TermuxSetupState,
        source: String,
    ) {
        if (!_uiState.value.settings.privacyPolicyAccepted) return
        if (setupState.issue != TermuxSetupIssue.NotInstalled &&
            lastTrackedTermuxDetectedIssue != setupState.issue
        ) {
            lastTrackedTermuxDetectedIssue = setupState.issue
            captureAnalyticsEvent(
                event = "termux detected",
                properties = mapOf(
                    "source" to source,
                    "issue" to setupState.issue.name.lowercase(),
                    "is_ready" to setupState.isReady,
                ),
            )
        }

        val setupSource = pendingTermuxSetupSource ?: return
        if (!setupState.isReady) return
        pendingTermuxSetupSource = null
        captureAnalyticsEvent(
            event = "termux setup completed",
            properties = mapOf(
                "source" to setupSource,
                "detected_source" to source,
                "issue" to setupState.issue.name.lowercase(),
            ),
        )
    }

    private fun captureAgentModeStarted(
        request: SessionTurnRequest,
        isEdit: Boolean,
        submissionType: String,
    ) {
        if (!request.agentModeEnabled) return
        val properties = modelUsageProperties(request, source = "agent_mode") + mapOf(
            "authorization_enabled" to request.settings.agentModeAuthorizationEnabled,
            "authorization_method" to request.settings.agentModeAuthorizationMethod.storageValue,
            "is_edit" to isEdit,
            "submission_type" to submissionType,
        )
        if (request.settings.agentModeAuthorizationEnabled) {
            captureAnalyticsEvent(
                event = "gui control started",
                properties = properties,
            )
        } else {
            captureAnalyticsEvent(
                event = "gui control failed",
                properties = properties + mapOf("reason" to "authorization_disabled"),
            )
        }
    }

    private fun modelUsageProperties(
        request: SessionTurnRequest,
        source: String,
    ): Map<String, Any> = mapOf(
        "model" to request.settings.modelId.trim(),
        "provider" to request.settings.provider.displayName,
        "provider_type" to request.settings.provider.storageValue,
        "source" to source,
        "agent_mode_enabled" to request.agentModeEnabled,
        "skill_count" to request.selectedSkillIds.size,
        "mcp_server_count" to request.activeMcpServerIds.size,
    )

    private fun tokenUsageAnalyticsProperties(event: SessionTurnEvent): Map<String, Any> {
        val usage = event.tokenUsage
        val totalTokens = usage?.totalTokens ?: 0L
        val inputTokens = usage?.inputTokens ?: 0L
        val outputTokens = usage?.outputTokens ?: 0L
        val inputMessageCount = event.inputMessageCount.coerceAtLeast(0)
        val userMessageCount = event.userMessageCount.coerceAtLeast(0)
        return buildMap {
            put("token_usage_source", event.tokenUsageSource)
            put("has_token_usage", usage != null)
            put("input_message_count", inputMessageCount)
            put("user_message_count", userMessageCount)
            put("llm_request_count", usage?.requestCount ?: 0)
            put("input_tokens", inputTokens)
            put("output_tokens", outputTokens)
            put("total_tokens", totalTokens)
            usage?.reasoningTokens?.let { put("reasoning_tokens", it) }
            usage?.cachedInputTokens?.let { put("cached_input_tokens", it) }
            put(
                "average_tokens_per_input_message",
                if (inputMessageCount > 0) totalTokens.toDouble() / inputMessageCount else 0.0,
            )
            put(
                "average_input_tokens_per_input_message",
                if (inputMessageCount > 0) inputTokens.toDouble() / inputMessageCount else 0.0,
            )
            put(
                "average_tokens_per_user_message",
                if (userMessageCount > 0) totalTokens.toDouble() / userMessageCount else 0.0,
            )
        }
    }

    private fun captureAnalyticsEvent(
        event: String,
        properties: Map<String, Any> = emptyMap(),
    ) {
        LabAnalytics.capture(event = event, properties = properties)
    }

    private fun normalizeProviderConfig(
        config: LlmProviderConfig,
    ): LlmProviderConfig {
        val routedConfig = config.withNormalizedModelRouting()
        return routedConfig.copy(
            providerId = routedConfig.providerId.trim(),
            baseUrl = routedConfig.baseUrl.trim(),
            customHeaders = config.customHeaders
                .map { header -> header.copy(name = header.name.trim()) }
                .filter { header -> header.name.isNotBlank() }
                .distinctBy { header -> header.name.lowercase() },
        )
    }

    private fun createSession(
        id: String,
        messages: List<ChatMessage>,
        title: String? = null,
        hasCustomTitle: Boolean = false,
        selectedModelKey: String = "",
        selectedSkillIds: List<String> = emptyList(),
        activeSkills: List<ActiveSkillContext> = emptyList(),
        activeMcpServerIds: List<String> = emptyList(),
        agentModeEnabled: Boolean = false,
        agentGoal: AgentGoal? = null,
        agentGoalAutoResumeEnabled: Boolean = agentGoal?.isActive == true,
    ): ChatSession {
        val metadata = deriveSessionMetadata(messages)
        return ChatSession(
            id = id,
            title = title ?: metadata.title,
            preview = metadata.preview,
            hasCustomTitle = hasCustomTitle,
            messages = messages,
            selectedModelKey = selectedModelKey,
            selectedSkillIds = selectedSkillIds,
            activeSkills = activeSkills,
            activeMcpServerIds = activeMcpServerIds,
            agentModeEnabled = agentModeEnabled,
            agentGoal = agentGoal,
            agentGoalAutoResumeEnabled = agentGoalAutoResumeEnabled,
        )
    }

    private fun ChatSession.withMessages(messages: List<ChatMessage>): ChatSession {
        val syncedMessages = syncActiveBranches(messages)
        val metadata = deriveSessionMetadata(syncedMessages)
        return copy(
            title = if (hasCustomTitle) title else metadata.title,
            preview = metadata.preview,
            messages = syncedMessages,
        )
    }

    private suspend fun resolveSelectedActiveSkills(
        selectedSkillIds: List<String>,
        existingActiveSkills: List<ActiveSkillContext>,
    ): List<ActiveSkillContext> {
        if (selectedSkillIds.isEmpty()) return emptyList()
        val installedSkillsById = _uiState.value.installedSkills
            .filter { it.isEnabled }
            .associateBy { it.id }
        return buildList {
            selectedSkillIds.distinct().forEach { skillId ->
                val installedSkill = installedSkillsById[skillId] ?: return@forEach
                val refreshedSkill = skillManager.buildActiveSkillContext(installedSkill)
                    .getOrElse { return@forEach }
                add(refreshedSkill)
            }
        }
    }

    private fun upsertActiveSkillContext(
        activeSkills: List<ActiveSkillContext>,
        activeSkill: ActiveSkillContext,
    ): List<ActiveSkillContext> {
        val existingIndex = activeSkills.indexOfFirst { it.skillId == activeSkill.skillId }
        if (existingIndex < 0) return activeSkills + activeSkill
        return activeSkills.toMutableList().apply {
            set(existingIndex, activeSkill)
        }
    }

    private fun resolveSelectedMcpServers(
        selectedServerIds: List<String>,
    ): List<McpServerConfig> {
        val enabledServers = _uiState.value.mcpServers
            .filter { it.isEnabled }
        if (enabledServers.isEmpty()) return emptyList()
        val enabledServersById = enabledServers
            .associateBy { it.id }
        return resolveTurnMcpServerIds(selectedServerIds, enabledServers)
            .mapNotNull(enabledServersById::get)
    }

    private fun setSessionSelectedSkillIds(
        sessionId: String,
        selectedSkillIds: List<String>,
    ) {
        updateSession(sessionId) { session ->
            if (session.selectedSkillIds == selectedSkillIds) {
                null
            } else {
                session.copy(selectedSkillIds = selectedSkillIds)
            }
        }
    }

    private fun setSessionActiveSkills(
        sessionId: String,
        activeSkills: List<ActiveSkillContext>,
    ) {
        updateSession(sessionId) { session ->
            if (session.activeSkills == activeSkills) {
                null
            } else {
                session.copy(activeSkills = activeSkills)
            }
        }
    }

    private fun setSessionActiveMcpServerIds(
        sessionId: String,
        activeMcpServerIds: List<String>,
    ) {
        updateSession(sessionId) { session ->
            if (session.activeMcpServerIds == activeMcpServerIds) {
                null
            } else {
                session.copy(activeMcpServerIds = activeMcpServerIds)
            }
        }
    }

    private fun updateSession(
        sessionId: String,
        transform: (ChatSession) -> ChatSession?,
    ) {
        var didUpdate = false
        _uiState.update { current ->
            val sessionIndex = current.sessions.indexOfFirst { it.id == sessionId }
            if (sessionIndex < 0) return@update current
            val updatedSessions = current.sessions.toMutableList()
            val session = updatedSessions.removeAt(sessionIndex)
            val updatedSession = transform(session)
            if (updatedSession == null) {
                updatedSessions.add(sessionIndex, session)
                current
            } else {
                didUpdate = true
                updatedSessions.add(
                    sessionIndex.coerceAtMost(updatedSessions.size),
                    updatedSession,
                )
                current.copy(sessions = updatedSessions)
            }
        }
        if (didUpdate) {
            persistSessionMutation(sessionId, transform)
        }
    }

    private fun findMcpServerById(serverId: String): McpServerConfig? =
        _uiState.value.mcpServers.firstOrNull { it.id == serverId }

    private fun updateOrderedSelection(
        currentSelection: List<String>,
        id: String,
        selected: Boolean,
    ): List<String> = when {
        selected && currentSelection.contains(id) -> currentSelection
        selected -> currentSelection + id
        else -> currentSelection.filterNot { it == id }
    }

    private fun deriveSessionMetadata(messages: List<ChatMessage>): SessionMetadata {
        val visibleMessages = messages.filter {
            it.displayKind != MessageDisplayKind.HiddenContext &&
                it.displayKind != MessageDisplayKind.HiddenInstruction
        }
        val title = messages
            .firstOrNull { it.author == MessageAuthor.User && it.displayKind == MessageDisplayKind.Standard }
            ?.summaryText()
            .orEmpty()
            .ifBlank { "New chat" }
            .take(36)

        val preview = visibleMessages
            .lastOrNull()
            ?.summaryText()
            .orEmpty()
            .ifBlank { "No messages yet." }
            .take(96)

        return SessionMetadata(title = title, preview = preview)
    }

    private fun generateSessionTitle(
        sessionId: String,
        seedMessage: ChatMessage,
        settings: AppSettings,
    ) {
        if (!isProviderSetupValid(settings.provider, settings.apiKey, settings.baseUrl, settings.modelId)) {
            return
        }

        val titleInput = buildTitleGenerationInput(seedMessage)
        if (titleInput.isBlank()) return

        viewModelScope.launch {
            val providerConfigs = _uiState.value.providerConfigs
            val titleSettings = resolveModelSettings(
                baseSettings = settings,
                providerConfigs = providerConfigs,
                preferredModelKey = resolveDefaultTitleModelKey(settings, providerConfigs),
                fallbackModelKey = resolveDefaultChatModelKey(settings, providerConfigs),
            )
            val titleResult = client.createChatCompletion(
                settings = titleSettings,
                systemPrompt = SessionTitleSystemPrompt,
                conversation = listOf(buildProviderUserMessage(titleSettings, titleInput)),
            )
            val title = titleResult.getOrNull()
                ?.assistantText
                ?.sanitizeGeneratedSessionTitle()
                .orEmpty()

            if (title.isBlank()) return@launch

            updateSession(sessionId) { session ->
                val firstUserMessage = session.messages.firstOrNull { it.author == MessageAuthor.User }
                if (firstUserMessage?.id != seedMessage.id) {
                    null
                } else {
                    session.copy(
                        title = title,
                        hasCustomTitle = true,
                    )
                }
            }
        }
    }

    private fun buildTitleGenerationInput(
        message: ChatMessage,
    ): String = buildString {
        val text = message.text.trim()
        if (text.isNotBlank()) {
            appendLine("First user message:")
            appendLine(text)
        }
        if (message.attachments.isNotEmpty()) {
            if (isNotEmpty()) appendLine()
            appendLine("Attachments:")
            message.attachments.forEach { attachment ->
                appendLine("- ${attachment.name}")
            }
        }
    }.trim()

    private fun LabUiState.currentAgentGoal(): AgentGoal? =
        sessions.firstOrNull { it.id == currentSessionId }?.agentGoal

    private fun clearPendingGoalDraftState() {
        pendingGoalReplacementObjective = ""
        editingAgentGoalSessionId = ""
    }

    private fun isEditingCurrentAgentGoal(snapshot: LabUiState): Boolean =
        editingAgentGoalSessionId.isNotBlank() && editingAgentGoalSessionId == snapshot.currentSessionId

    private fun confirmGoalReplacementIfNeeded(
        goal: AgentGoal,
        objective: String,
    ): Boolean {
        if (!shouldConfirmBeforeReplacingAgentGoal(goal)) return true
        val normalizedObjective = normalizeAgentGoalObjective(objective)
        if (normalizedObjective.isBlank()) return true
        if (pendingGoalReplacementObjective == normalizedObjective) return true
        pendingGoalReplacementObjective = normalizedObjective
        emitTransientMessage(uiText(
            "A Goal already exists. Send again to replace it, or use /goal edit to modify it.",
            "当前已有目标。再次发送将替换，或使用 /goal edit 修改。",
        ))
        return false
    }

    private fun isCompactCommand(content: String): Boolean =
        content.trim().equals(CompactCommand, ignoreCase = true)

    private fun parseGoalCommand(content: String): AgentGoalCommand? =
        parseAgentGoalCommand(content)

    private fun handleGoalCommand(
        snapshot: LabUiState,
        command: AgentGoalCommand,
    ) {
        when (command.action) {
            AgentGoalCommandAction.Set -> {
                val objective = command.objective.trim()
                if (objective.isBlank()) {
                    emitTransientMessage(uiText("Goal objective must not be empty.", "目标不能为空。"))
                    return
                }
                _uiState.update { current ->
                    current.copy(
                        draftInput = objective,
                        draftGoalEnabled = true,
                        draftAttachments = emptyList(),
                        draftWorkspaceId = null,
                        editingSessionId = null,
                        editingMessageId = null,
                        showStarterPromptHint = false,
                    )
                }
                submitCurrentMessage(SessionFollowUpMode.Queue)
            }
            AgentGoalCommandAction.Edit -> {
                editCurrentAgentGoal()
            }
            AgentGoalCommandAction.View -> {
                val goal = snapshot.currentAgentGoal()
                val isChinese = snapshot.settings.language == AppLanguage.SimplifiedChinese
                emitTransientMessage(
                    if (goal == null) {
                        goalModeHelpMessage(isChinese)
                    } else {
                        agentGoalSummaryMessage(goal, isChinese)
                    }
                )
                clearDraftAfterCommand()
            }
            AgentGoalCommandAction.Pause -> {
                pauseCurrentAgentGoal()
                clearDraftAfterCommand()
            }
            AgentGoalCommandAction.Resume -> {
                resumeCurrentAgentGoal()
                clearDraftAfterCommand()
            }
            AgentGoalCommandAction.Clear -> {
                clearCurrentAgentGoal()
                clearDraftAfterCommand()
            }
        }
    }

    private fun clearDraftAfterCommand() {
        clearPendingGoalDraftState()
        _uiState.update { current ->
            current.copy(
                draftInput = "",
                draftGoalEnabled = false,
                draftAttachments = emptyList(),
                draftWorkspaceId = null,
                editingSessionId = null,
                editingMessageId = null,
            )
        }
    }

    private fun nextAgentGoalForTurn(
        existingGoal: AgentGoal?,
        explicitGoal: AgentGoal?,
    ): AgentGoal? = when {
        explicitGoal != null -> explicitGoal
        existingGoal?.isOpen == true -> existingGoal
        else -> null
    }

    private fun nextAgentGoalAutoResumeEnabled(
        existingAutoResumeEnabled: Boolean,
        explicitGoal: AgentGoal?,
        nextGoal: AgentGoal?,
    ): Boolean = nextGoal?.isActive == true && (explicitGoal != null || existingAutoResumeEnabled)

    private fun compactCurrentSession(snapshot: LabUiState) {
        if (snapshot.editingSessionId != null) {
            emitTransientMessage(uiText("Finish editing before compacting.", "请先完成编辑再压缩。"))
            return
        }
        val sessionId = snapshot.currentSessionId
        if (sessionId == DraftSessionId) {
            emitTransientMessage(uiText("No chat to compact yet.", "还没有可压缩的聊天。"))
            return
        }
        if (sessionExecutionManager.isSessionRunning(sessionId)) {
            emitTransientMessage(uiText("Pause this chat before compacting.", "请先暂停聊天再压缩。"))
            return
        }
        val session = snapshot.sessions.firstOrNull { it.id == sessionId }
        if (session == null || session.messages.size < 2) {
            emitTransientMessage(uiText("Not enough chat to compact.", "聊天内容不足，无法压缩。"))
            return
        }
        val compactInput = buildCompactConversationInput(session)
        if (compactInput.isBlank()) {
            emitTransientMessage(uiText("No text to compact.", "没有可压缩文本。"))
            return
        }

        _uiState.update { current ->
            current.copy(
                draftInput = "",
                draftGoalEnabled = false,
                draftAttachments = emptyList(),
                draftWorkspaceId = null,
                editingSessionId = null,
                editingMessageId = null,
                showStarterPromptHint = false,
                compactingSessionId = sessionId,
            )
        }

        viewModelScope.launch {
            try {
                val providerConfigs = _uiState.value.providerConfigs
                val compactSettings = resolveModelSettings(
                    baseSettings = snapshot.settings,
                    providerConfigs = providerConfigs,
                    preferredModelKey = resolveDefaultCompactingModelKey(snapshot.settings, providerConfigs),
                    fallbackModelKey = resolveDefaultChatModelKey(snapshot.settings, providerConfigs),
                )
                if (!isProviderSetupValid(
                        compactSettings.provider,
                        compactSettings.apiKey,
                        compactSettings.baseUrl,
                        compactSettings.modelId,
                    )
                ) {
                    emitTransientMessage(uiText("Configure a provider first.", "请先配置模型提供方。"))
                    return@launch
                }

                val compaction = compactConversation(
                    settings = compactSettings,
                    session = session,
                    compactInput = compactInput,
                ).getOrElse { throwable ->
                    emitTransientMessage(
                        uiText(
                            "Compaction failed: ${throwable.userFacingMessage()}",
                            "压缩失败：${throwable.userFacingMessage()}",
                        )
                    )
                    return@launch
                }

                val now = System.currentTimeMillis()
                val compactedMessages = session.messages + listOf(
                    ChatMessage(
                        id = "compact-context-$now",
                        author = MessageAuthor.User,
                        text = buildCompactedContextMessage(compaction.summary),
                        createdAtMillis = now,
                        providerPayloadJson = compaction.providerPayloadJson,
                        displayKind = MessageDisplayKind.HiddenContext,
                    ),
                    ChatMessage(
                        id = "compact-status-$now",
                        author = MessageAuthor.Agent,
                        text = "Context compacted",
                        createdAtMillis = now + 1,
                        assistantActionsHidden = true,
                        displayKind = MessageDisplayKind.CompactStatus,
                    ),
                )
                val updatedSession = session.withMessages(compactedMessages)
                _uiState.update { current ->
                    val sessionIndex = current.sessions.indexOfFirst { it.id == sessionId }
                    if (sessionIndex < 0) return@update current
                    val updatedSessions = current.sessions.toMutableList().apply {
                        set(sessionIndex, updatedSession)
                    }
                    current.copy(sessions = updatedSessions)
                }
                persistSessionSnapshot(updatedSession, currentSessionId = sessionId)
            } finally {
                _uiState.update { current ->
                    if (current.compactingSessionId == sessionId) {
                        current.copy(compactingSessionId = null)
                    } else {
                        current
                    }
                }
            }
        }
    }

    private suspend fun compactConversation(
        settings: AppSettings,
        session: ChatSession,
        compactInput: String,
    ): Result<CompactedConversation> {
        if (settings.provider == LlmProvider.OpenAiResponses) {
            val input = client.buildConversation(
                settings = settings,
                messages = session.messages
                    .filter { it.displayKind != MessageDisplayKind.CompactStatus }
                    .map(::buildCompactRequestMessage),
            )
            val remoteResult = client.createOpenAiResponsesCompaction(
                settings = settings,
                input = input,
            )
            remoteResult.getOrNull()?.let { compaction ->
                return Result.success(
                    CompactedConversation(
                        summary = compaction.assistantText.trim()
                            .ifBlank { "OpenAI compacted this conversation into provider-native context." },
                        providerPayloadJson = compaction.providerPayload.toString(),
                    )
                )
            }
        }

        val result = client.createChatCompletion(
            settings = settings,
            systemPrompt = SessionCompactingSystemPrompt,
            conversation = listOf(buildProviderUserMessage(settings, compactInput)),
            disableReasoning = true,
        )
        val summary = result.getOrNull()?.assistantText?.trim().orEmpty()
        if (summary.isBlank()) {
            return Result.failure(
                result.exceptionOrNull() ?: IllegalStateException("empty model response")
            )
        }
        return Result.success(CompactedConversation(summary = summary))
    }

    private fun buildCompactRequestMessage(message: ChatMessage): lab.app.data.LlmMessage =
        lab.app.data.LlmMessage(
            role = if (message.author == MessageAuthor.User) "user" else "assistant",
            contentParts = listOf(lab.app.data.LlmTextPart(formatMessageForCompaction(message))),
            providerPayload = runCatching {
                message.providerPayloadJson.takeIf(String::isNotBlank)?.let(::JSONObject)
            }.getOrNull(),
        )

    private fun buildCompactConversationInput(session: ChatSession): String {
        val raw = buildString {
            appendLine("Conversation to compact:")
            session.messages
                .filter { it.displayKind != MessageDisplayKind.CompactStatus }
                .forEachIndexed { index, message ->
                    appendLine()
                    appendLine("## ${index + 1}. ${message.author.name}")
                    appendLine(formatMessageForCompaction(message))
                }
        }.trim()
        return raw.takeLast(CompactingMaxInputChars)
    }

    private fun formatMessageForCompaction(message: ChatMessage): String = buildString {
        if (message.text.isNotBlank()) {
            appendLine(message.text.trim())
        }
        message.reasoningTrace?.let { trace ->
            val summary = trace.chunks
                .mapNotNull { chunk -> chunk.detail.ifBlank { chunk.title }.takeIf(String::isNotBlank) }
                .joinToString("\n")
            if (summary.isNotBlank()) {
                if (isNotEmpty()) appendLine()
                appendLine("Reasoning summary:")
                appendLine(summary)
            }
        }
        if (message.attachments.isNotEmpty()) {
            if (isNotEmpty()) appendLine()
            appendLine("Attachments:")
            message.attachments.forEach { attachment ->
                appendLine("- ${attachment.name} (${attachment.mimeType}) ${attachment.workspacePath}".trimEnd())
            }
        }
        if (message.toolInvocations.isNotEmpty()) {
            if (isNotEmpty()) appendLine()
            appendLine("Tool activity:")
            message.toolInvocations.forEach { invocation ->
                appendLine("- ${invocation.toolName}: ${invocation.argumentsJson.take(600)}")
                if (invocation.outputJson.isNotBlank()) {
                    appendLine("  output: ${invocation.outputJson.take(1200)}")
                }
            }
        }
    }.trim().ifBlank { "[Empty message]" }

    private fun buildCompactedContextMessage(summary: String): String =
        "This conversation was compacted. Continue from this retained context:\n\n$summary"

    private fun buildProviderUserMessage(
        settings: AppSettings,
        text: String,
    ): JSONObject = when (settings.provider) {
        LlmProvider.OpenAiResponses -> JSONObject().apply {
            put("role", "user")
            put(
                "content",
                JSONArray().put(
                    JSONObject().apply {
                        put("type", "input_text")
                        put("text", text)
                    }
                ),
            )
        }

        LlmProvider.OpenAiCompatible,
        LlmProvider.GrokChat,
        LlmProvider.DeepSeekChat,
        LlmProvider.CodexCli -> JSONObject().apply {
            put("role", "user")
            put("content", text)
        }

        LlmProvider.AnyRouter -> when {
            isAnyRouterCodexModel(settings.modelId) -> JSONObject().apply {
                put("role", "user")
                put(
                    "content",
                    JSONArray().put(
                        JSONObject().apply {
                            put("type", "input_text")
                            put("text", text)
                        }
                    ),
                )
            }

            isAnyRouterClaudeModel(settings.modelId) -> JSONObject().apply {
                put("role", "user")
                put(
                    "content",
                    JSONArray().put(
                        JSONObject().apply {
                            put("type", "text")
                            put("text", text)
                        }
                    ),
                )
            }

            else -> JSONObject().apply {
                put("role", "user")
                put("content", text)
            }
        }

        LlmProvider.VertexExpress -> JSONObject().apply {
            put("role", "user")
            put(
                "parts",
                JSONArray().put(
                    JSONObject().apply {
                        put("text", text)
                    }
                ),
            )
        }

        LlmProvider.AnthropicMessages -> JSONObject().apply {
            put("role", "user")
            put(
                "content",
                JSONArray().put(
                    JSONObject().apply {
                        put("type", "text")
                        put("text", text)
                    }
                ),
            )
        }
    }

    private fun String.sanitizeGeneratedSessionTitle(): String =
        lineSequence()
            .map { line ->
                line.trim()
                    .removePrefix("Title:")
                    .removePrefix("title:")
                    .trim()
                    .trim('"', '\'', '`')
            }
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
            .trimEnd('.', '!', '?')
            .take(36)

    private fun ensureDraftWorkspaceId(): String {
        val snapshot = _uiState.value
        return snapshot.editingSessionId ?: when {
            snapshot.currentSessionId != DraftSessionId -> snapshot.currentSessionId
            !snapshot.draftWorkspaceId.isNullOrBlank() -> snapshot.draftWorkspaceId.orEmpty()
            else -> {
                val generatedId = "session-${System.currentTimeMillis()}"
                _uiState.update { current ->
                    if (current.currentSessionId == DraftSessionId && current.draftWorkspaceId.isNullOrBlank()) {
                        current.copy(draftWorkspaceId = generatedId)
                    } else {
                        current
                    }
                }
                _uiState.value.draftWorkspaceId ?: generatedId
            }
        }
    }

    private fun ChatMessage.summaryText(): String {
        if (displayKind == MessageDisplayKind.CompactStatus) return text.ifBlank { "Context compacted" }
        val textSummary = text.trim()
        if (textSummary.isNotBlank()) return textSummary
        reasoningTrace?.let { trace ->
            trace.chunks.lastOrNull { it.detail.isNotBlank() || it.title.isNotBlank() }?.let { chunk ->
                return chunk.detail.ifBlank { chunk.title }
            }
            return if (trace.toolInvocations.isNotEmpty()) {
                "Thought and used ${trace.toolInvocations.size} tools"
            } else {
                "Thought"
            }
        }
        if (toolInvocations.isNotEmpty()) {
            return if (toolInvocations.size == 1) {
                when (toolInvocations.first().toolName.lowercase()) {
                    "bash" -> "Ran bash command"
                    "fetch_bash_output" -> "Fetched bash output"
                    "kill_bash" -> "Stopped bash command"
                    "ssh" -> "Used SSH"
                    "sleep" -> "Waited"
                    else -> "Used ${toolInvocations.first().toolName}"
                }
            } else {
                "Used ${toolInvocations.size} tools"
            }
        }
        if (attachments.isEmpty()) return "Empty message"
        if (attachments.size == 1) return attachments.first().name
        return "${attachments.size} attachments"
    }

    private fun List<ChatMessage>.resolveConversationTrimIndex(
        targetIndex: Int,
    ): Int {
        val targetMessage = getOrNull(targetIndex) ?: return targetIndex
        val responseGroupId = targetMessage.responseGroupId
        if (
            targetMessage.author != MessageAuthor.Agent ||
            responseGroupId.isNullOrBlank()
        ) {
            return targetIndex
        }
        if (responseGroupId.isNullOrBlank()) {
            return resolveLegacyAssistantGroupStartIndex(targetIndex)
        }
        val groupStartIndex = indexOfFirst { message ->
            message.author == MessageAuthor.Agent && message.responseGroupId == responseGroupId
        }
        return if (groupStartIndex >= 0) groupStartIndex else targetIndex
    }

    private fun List<ChatMessage>.resolveLegacyAssistantGroupStartIndex(
        targetIndex: Int,
    ): Int {
        val targetMessage = getOrNull(targetIndex) ?: return targetIndex
        if (targetMessage.author != MessageAuthor.Agent) return targetIndex
        var groupStartIndex = targetIndex
        var expectedCreatedAtMillis = targetMessage.createdAtMillis
        while (groupStartIndex > 0) {
            val previous = this[groupStartIndex - 1]
            if (
                previous.author != MessageAuthor.Agent ||
                !previous.responseGroupId.isNullOrBlank() ||
                previous.createdAtMillis != expectedCreatedAtMillis - 1
            ) {
                break
            }
            groupStartIndex -= 1
            expectedCreatedAtMillis = previous.createdAtMillis
        }
        return groupStartIndex
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
        bytes >= 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
        else -> "$bytes B"
    }

    private fun parseKeyValueLines(rawValue: String): List<lab.app.data.McpKeyValue> {
        return rawValue.lineSequence()
            .mapNotNull { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                val separatorIndex = trimmed.indexOf('=')
                if (separatorIndex <= 0) return@mapNotNull null
                lab.app.data.McpKeyValue(
                    key = trimmed.substring(0, separatorIndex).trim(),
                    value = trimmed.substring(separatorIndex + 1).trim(),
                )
            }
            .toList()
    }

    private fun parseNonBlankLines(rawValue: String): List<String> =
        rawValue.lineSequence()
            .map(String::trim)
            .filter(String::isNotBlank)
            .toList()

    private fun formatMcpTestOutput(
        operation: McpServerTestOperation,
        outputJson: String,
    ): String {
        val json = runCatching { JSONObject(outputJson) }.getOrNull()
            ?: return outputJson.take(4_000)
        val serverInfo = json.optString("server_info").ifBlank { json.optString("server_name") }
        return when (operation) {
            McpServerTestOperation.ListTools -> formatMcpNamedItems(
                title = "Tools",
                serverInfo = serverInfo,
                items = json.optJSONArray("tools"),
                nameKey = "name",
            )

            McpServerTestOperation.ListResources -> formatMcpNamedItems(
                title = "Resources",
                serverInfo = serverInfo,
                items = json.optJSONArray("resources"),
                nameKey = "uri",
            )

            McpServerTestOperation.ListPrompts -> formatMcpNamedItems(
                title = "Prompts",
                serverInfo = serverInfo,
                items = json.optJSONArray("prompts"),
                nameKey = "name",
            )
        }
    }

    private fun formatMcpNamedItems(
        title: String,
        serverInfo: String,
        items: JSONArray?,
        nameKey: String,
    ): String {
        val count = items?.length() ?: 0
        return buildString {
            append(title)
            append(": ")
            append(count)
            if (serverInfo.isNotBlank()) {
                append(" on ")
                append(serverInfo)
            }
            if (count > 0 && items != null) {
                appendLine()
                val visibleCount = minOf(count, 8)
                for (index in 0 until visibleCount) {
                    val item = items.optJSONObject(index) ?: continue
                    val name = item.optString(nameKey)
                        .ifBlank { item.optString("name") }
                    val description = item.optString("description")
                    append("- ")
                    append(name)
                    if (description.isNotBlank()) {
                        append(": ")
                        append(description.take(160))
                    }
                    appendLine()
                }
                if (count > visibleCount) {
                    append("... and ")
                    append(count - visibleCount)
                    append(" more")
                }
            }
        }.trim()
    }

    private fun performSkillInstall(
        onComplete: (Boolean) -> Unit = {},
        installBlock: suspend () -> Result<InstalledSkill>,
    ) {
        viewModelScope.launch {
            val result = installBlock()
            result
                .onSuccess { installedSkill ->
                    emitTransientMessage(uiText("Skill installed: ${installedSkill.name}", "技能已安装：${installedSkill.name}"))
                    captureAnalyticsEvent(
                        event = "skill installed",
                        properties = mapOf(
                            "skill_id" to installedSkill.id,
                            "skill_name" to installedSkill.name,
                        ),
                    )
                }
                .onFailure { throwable ->
                    emitTransientMessage(
                        uiText(
                            "Couldn't install skill: ${throwable.userFacingMessage()}",
                            "无法安装技能：${throwable.userFacingMessage()}",
                        )
                    )
                }
            onComplete(result.isSuccess)
        }
    }

    private fun maybeCheckForUpdates(settings: AppSettings) {
        val now = System.currentTimeMillis()
        if (now - settings.lastUpdateCheckAtMillis < AppUpdateCheckIntervalMillis) {
            return
        }
        checkForUpdates(manual = false, forceAvailable = false)
    }

    private fun checkForUpdates(manual: Boolean, forceAvailable: Boolean) {
        if (_uiState.value.appUpdate.isChecking) return

        _uiState.update { current ->
            current.copy(
                appUpdate = current.appUpdate.copy(
                    isChecking = true,
                    showAvailableDialog = if (manual) false else current.appUpdate.showAvailableDialog,
                )
            )
        }
        viewModelScope.launch {
            val checkedAtMillis = System.currentTimeMillis()
            val result = withContext(Dispatchers.IO) {
                runCatching { appUpdateManager.fetchLatestRelease() }
            }
            settingsRepository.updateLastUpdateCheckAtMillis(checkedAtMillis)

            result
                .onSuccess { release ->
                    val hasUpdate = forceAvailable || isVersionNewer(
                        remoteVersion = release.versionName,
                        currentVersion = BuildConfig.VERSION_NAME,
                    )
                    _uiState.update { current ->
                        current.copy(
                            appUpdate = current.appUpdate.copy(
                                isChecking = false,
                                availableRelease = if (hasUpdate) release else current.appUpdate.availableRelease,
                                showAvailableDialog = hasUpdate,
                            )
                        )
                    }
                    if (!hasUpdate && manual) {
                        emitTransientMessage(uiText("Lab is up to date.", "Lab 已是最新版本。"))
                    }
                }
                .onFailure { throwable ->
                    _uiState.update { current ->
                        current.copy(
                            appUpdate = current.appUpdate.copy(isChecking = false)
                        )
                    }
                    if (manual) {
                        emitTransientMessage(
                            uiText(
                                "Couldn't check updates: ${throwable.userFacingMessage()}",
                                "无法检查更新：${throwable.userFacingMessage()}",
                            )
                        )
                    }
                }
        }
    }

    private fun writeTextToUri(
        uri: Uri,
        text: String,
    ): Boolean = runCatching {
        getApplication<Application>().contentResolver.openOutputStream(uri)?.use { output ->
            output.write(text.toByteArray(Charsets.UTF_8))
            output.flush()
        } ?: return false
        true
    }.getOrDefault(false)

    private fun readTextFromUri(uri: Uri): String =
        getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
            input.readBytes().toString(Charsets.UTF_8)
        } ?: error("Unable to read the selected file.")

    private fun buildDiagnosticLogText(snapshot: LabUiState): String = buildString {
        val logcat = readLogcatDump()
        val diagnosticEvents = diagnosticLogger.readEventsText()
        val lastCrash = diagnosticLogger.readLastCrashText()
        appendLine("Lab diagnostic log")
        appendLine("generatedAtMillis=${System.currentTimeMillis()}")
        appendLine("versionName=${BuildConfig.VERSION_NAME}")
        appendLine("versionCode=${BuildConfig.VERSION_CODE}")
        appendLine("debug=${BuildConfig.DEBUG}")
        appendLine("screen=${snapshot.currentScreen}")
        appendLine("currentSessionId=${snapshot.currentSessionId}")
        appendLine("sessionCount=${snapshot.sessions.size}")
        appendLine("runningSessionCount=${snapshot.sessionExecutionStates.values.count { it.isRunning }}")
        appendLine("provider=${snapshot.settings.provider.storageValue}")
        appendLine("providerConfigCount=${snapshot.providerConfigs.size}")
        appendLine("skillCount=${snapshot.installedSkills.size}")
        appendLine("mcpServerCount=${snapshot.mcpServers.size}")
        appendLine("termuxReady=${snapshot.termuxSetupState.isReady}")
        appendLine("rootReady=${snapshot.rootSetupState.isReady}")
        appendLine("agentModeAuthorized=${snapshot.agentModeAuthorizationState.isReady}")
        appendLine()
        appendLine("settingsSummary:")
        appendLine(buildSettingsDiagnosticSummary(snapshot).toString(2))
        appendLine()
        appendLine("providerConfigsSummary:")
        appendLine(buildProviderConfigsDiagnosticSummary(snapshot).toString(2))
        appendLine()
        appendLine("mcpServersSummary:")
        appendLine(buildMcpServersDiagnosticSummary(snapshot).toString(2))
        appendLine()
        appendLine("sessionsSummary:")
        appendLine(buildSessionsDiagnosticSummary(snapshot).toString(2))
        appendLine()
        appendLine("lastCrash:")
        appendLine(lastCrash.ifBlank { "No crash breadcrumb recorded." })
        appendLine()
        appendLine("diagnosticEventsJsonl:")
        appendLine(diagnosticEvents.ifBlank { "No diagnostic events recorded." })
        appendLine()
        appendLine("logcatReadStatus:")
        appendLine(logcat.toJson().toString(2))
        appendLine()
        appendLine("logcat:")
        append(logcat.output.ifBlank { logcat.message.ifBlank { "No logcat output." } })
    }

    private fun buildSettingsDiagnosticSummary(snapshot: LabUiState): JSONObject =
        JSONObject().apply {
            put("provider", snapshot.settings.provider.storageValue)
            put("modelId", snapshot.settings.modelId)
            put("baseUrl", DiagnosticRedactor.sanitizedBaseUrl(snapshot.settings.baseUrl))
            put("defaultChatModelKey", snapshot.settings.defaultChatModelKey)
            put("defaultTitleModelKey", snapshot.settings.defaultTitleModelKey)
            put("defaultNamingModelKey", snapshot.settings.defaultNamingModelKey)
            put("llmInactivityReconnectTimeoutSeconds", snapshot.settings.llmInactivityReconnectTimeoutSeconds)
            put("keepTasksRunningInBackground", snapshot.settings.keepTasksRunningInBackground)
            put("notifyOnTaskCompletion", snapshot.settings.notifyOnTaskCompletion)
            put("termuxSetupCompleted", snapshot.settings.termuxSetupCompleted)
            put("termuxSetupNoticeDismissed", snapshot.settings.termuxSetupNoticeDismissed)
            put("basicFunctionCallingCompatibilityMode", snapshot.settings.basicFunctionCallingCompatibilityMode)
            put("temperature", snapshot.settings.temperature ?: JSONObject.NULL)
            put("topP", snapshot.settings.topP ?: JSONObject.NULL)
            put("maxTokens", snapshot.settings.maxTokens ?: JSONObject.NULL)
            put("reasoningEffort", snapshot.settings.reasoningEffort)
            put("verbosity", snapshot.settings.verbosity)
            put("topK", snapshot.settings.topK ?: JSONObject.NULL)
            put("presencePenalty", snapshot.settings.presencePenalty ?: JSONObject.NULL)
            put("frequencyPenalty", snapshot.settings.frequencyPenalty ?: JSONObject.NULL)
            put("seed", snapshot.settings.seed ?: JSONObject.NULL)
            put("stopSequences", JSONArray().apply { snapshot.settings.stopSequences.forEach(::put) })
            put("extraBodyJsonChars", snapshot.settings.extraBodyJson.length)
            put("privacyPolicyAccepted", snapshot.settings.privacyPolicyAccepted)
            put("termux", JSONObject().apply {
                put("issue", snapshot.termuxSetupState.issue.name)
                put("isReady", snapshot.termuxSetupState.isReady)
                put("detail", snapshot.termuxSetupState.detail)
                put("previouslyConfigured", snapshot.termuxSetupState.previouslyConfigured)
            })
            put("root", JSONObject().apply {
                put("issue", snapshot.rootSetupState.issue.name)
                put("isReady", snapshot.rootSetupState.isReady)
                put("detail", snapshot.rootSetupState.detail)
                put("rootAvailable", snapshot.rootSetupState.rootAvailable)
                put("lastUpdatedMillis", snapshot.rootSetupState.lastUpdatedMillis)
            })
            put("agentMode", JSONObject().apply {
                put("authorizationEnabled", snapshot.settings.agentModeAuthorizationEnabled)
                put("authorizationMethod", snapshot.settings.agentModeAuthorizationMethod.storageValue)
                put("authorizationIssue", snapshot.agentModeAuthorizationState.issue.name)
                put("authorizationReady", snapshot.agentModeAuthorizationState.isReady)
                put("authorizationDetail", snapshot.agentModeAuthorizationState.detail)
                put("displayActive", snapshot.agentModeDisplayState.isActive)
                put("displayId", snapshot.agentModeDisplayState.displayId ?: JSONObject.NULL)
                put("displayStatus", snapshot.agentModeDisplayState.status)
                put("livePreviewActive", snapshot.agentModeDisplayState.isLivePreviewActive)
                put("lastUpdatedMillis", snapshot.agentModeDisplayState.lastUpdatedMillis)
            })
        }

    private fun buildProviderConfigsDiagnosticSummary(snapshot: LabUiState): JSONArray =
        JSONArray().apply {
            snapshot.providerConfigs.forEach { config ->
                put(
                    JSONObject().apply {
                        put("id", config.id)
                        put("name", config.name)
                        put("providerType", config.providerType.storageValue)
                        put("baseUrl", DiagnosticRedactor.sanitizedBaseUrl(config.baseUrl))
                        put("modelId", config.modelId)
                        put("cachedModelCount", config.cachedModels.size)
                        put("enabledModelCount", config.enabledModelIds.size)
                        put("isEnabled", config.isEnabled)
                    }
                )
            }
        }

    private fun buildMcpServersDiagnosticSummary(snapshot: LabUiState): JSONArray =
        JSONArray().apply {
            snapshot.mcpServers.forEach { server ->
                put(
                    JSONObject().apply {
                        put("id", server.id)
                        put("displayName", server.displayName)
                        put("isEnabled", server.isEnabled)
                        put("transportType", server.transport.transportType.storageValue)
                        put("connectTimeoutMillis", server.connectTimeoutMillis)
                        put("requestTimeoutMillis", server.requestTimeoutMillis)
                        when (val transport = server.transport) {
                            is lab.app.data.McpTransportConfig.StdIo -> {
                                put("commandSummary", transport.command.lineSequence().firstOrNull().orEmpty().take(160))
                                put("argumentCount", transport.arguments.size)
                                put("workingDirectory", transport.workingDirectory)
                                put("environmentKeyCount", transport.environment.size)
                            }

                            is lab.app.data.McpTransportConfig.StreamableHttp -> {
                                put("url", DiagnosticRedactor.sanitizedBaseUrl(transport.url))
                                put("headerKeyCount", transport.headers.size)
                            }
                        }
                    }
                )
            }
        }

    private fun buildSessionsDiagnosticSummary(snapshot: LabUiState): JSONObject =
        JSONObject().apply {
            put("currentSessionId", snapshot.currentSessionId)
            put("sessionCount", snapshot.sessions.size)
            put(
                "runningSessions",
                JSONArray().apply {
                    snapshot.sessionExecutionStates.values
                        .filter { it.isRunning }
                        .forEach { state ->
                            put(
                                JSONObject().apply {
                                    put("sessionId", state.sessionId)
                                    put("pendingToolCount", state.pendingToolInvocations.size)
                                    put("pendingInputCount", state.pendingInputs.size)
                                    put("activeTurnStartedAtMillis", state.activeTurnStartedAtMillis ?: JSONObject.NULL)
                                    put("pendingStatusText", state.pendingStatusText)
                                    put("pendingStatusDetail", state.pendingStatusDetail)
                                }
                            )
                        }
                },
            )
            put(
                "recentSessions",
                JSONArray().apply {
                    snapshot.sessions
                        .sortedByDescending { session -> session.messages.maxOfOrNull { it.createdAtMillis } ?: 0L }
                        .take(12)
                        .forEach { session ->
                            put(
                                JSONObject().apply {
                                    put("id", session.id)
                                    put("title", session.title)
                                    put("messageCount", session.messages.size)
                                    put("lastMessageAtMillis", session.messages.maxOfOrNull { it.createdAtMillis } ?: 0L)
                                    put("selectedModelKey", session.selectedModelKey)
                                    put("selectedSkillCount", session.selectedSkillIds.size)
                                    put("activeMcpServerCount", session.activeMcpServerIds.size)
                                    put("agentModeEnabled", session.agentModeEnabled)
                                }
                            )
                        }
                },
            )
        }

    private fun readLogcatDump(): LogcatDump {
        val pid = android.os.Process.myPid().toString()
        val commands = listOf(
            listOf("logcat", "-d", "-v", "threadtime", "-t", "4000", "--pid", pid),
            listOf("logcat", "-d", "-v", "threadtime", "-t", "8000"),
        )

        commands.forEach { command ->
            val dump = runCatching { runLogcatCommand(command) }.getOrElse { throwable ->
                LogcatDump(
                    command = command,
                    success = false,
                    exitCode = null,
                    output = "",
                    message = throwable.message ?: "Unable to run logcat command.",
                )
            }
            if (dump.success && dump.output.isNotBlank()) {
                return dump
            }
        }

        return LogcatDump(
            command = emptyList(),
            success = false,
            exitCode = null,
            output = "",
            message = "Unable to read logcat output.",
        )
    }

    private fun runLogcatCommand(command: List<String>): LogcatDump {
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .start()
        val executor = Executors.newSingleThreadExecutor()
        val outputFuture = executor.submit<String> {
            process.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                reader.readText()
            }
        }
        return try {
            if (!process.waitFor(LogcatReadTimeoutSeconds, TimeUnit.SECONDS)) {
                process.destroy()
                LogcatDump(
                    command = command,
                    success = false,
                    exitCode = null,
                    output = runCatching { outputFuture.get(500, TimeUnit.MILLISECONDS) }.getOrDefault(""),
                    message = "Logcat command timed out.",
                )
            } else {
                val output = outputFuture.get(1, TimeUnit.SECONDS)
                val exitCode = process.exitValue()
                LogcatDump(
                    command = command,
                    success = exitCode == 0 && output.isNotBlank(),
                    exitCode = exitCode,
                    output = output,
                    message = when {
                        exitCode != 0 -> "Logcat command exited with code $exitCode."
                        output.isBlank() -> "Logcat command returned no output."
                        else -> ""
                    },
                )
            }
        } finally {
            executor.shutdownNow()
        }
    }

    private fun buildFullAppExportJson(snapshot: LabUiState): JSONObject =
        JSONObject().apply {
            put("schemaVersion", 2)
            put("exportType", "app")
            put("exportedAtMillis", System.currentTimeMillis())
            put("settings", snapshot.settings.toJson())
            put("providerConfigs", JSONArray(serializeProviderConfigs(snapshot.providerConfigs)))
            put("sessions", JSONArray(serializeChatSessions(snapshot.sessions.map { it.copy(activeSkills = emptyList()) })))
            put("currentSessionId", snapshot.currentSessionId)
            put("skillBundles", skillManager.exportSkillBundles(snapshot.installedSkills))
            put("mcpServers", JSONArray(serializeMcpServerConfigs(snapshot.mcpServers)))
        }

    private fun parseFullAppImport(
        json: JSONObject,
        installedSkills: List<InstalledSkill>,
    ): ImportedAppData {
        val mcpServers = parseMcpServerConfigs(json.optJSONArray("mcpServers")?.toString().orEmpty())
        val sessions = sanitizeImportedSessions(
            sessions = parseChatSessions(json.optJSONArray("sessions")?.toString().orEmpty()),
            installedSkillIds = installedSkills.map { it.id }.toSet(),
            mcpServerIds = mcpServers.map { it.id }.toSet(),
        )
        return ImportedAppData(
            settings = parseImportedSettings(json.optJSONObject("settings")),
            providerConfigs = parseProviderConfigs(json.optJSONArray("providerConfigs")?.toString().orEmpty()),
            sessions = sessions,
            currentSessionId = json.optString("currentSessionId")
                .takeIf { id -> id == DraftSessionId || sessions.any { it.id == id } }
                ?: DraftSessionId,
            installedSkills = installedSkills,
            mcpServers = mcpServers,
        )
    }

    private fun sanitizeImportedSessions(
        sessions: List<ChatSession>,
        installedSkillIds: Set<String>,
        mcpServerIds: Set<String>,
    ): List<ChatSession> =
        sessions.map { session ->
            session.copy(
                selectedSkillIds = session.selectedSkillIds.filter(installedSkillIds::contains),
                activeSkills = emptyList(),
                activeMcpServerIds = session.activeMcpServerIds.filter(mcpServerIds::contains),
            )
        }

    private fun AppSettings.toJson(): JSONObject = JSONObject().apply {
        put("provider", provider.storageValue)
        put("apiKey", apiKey)
        put("baseUrl", baseUrl)
        put("modelId", modelId)
        put("systemPrompt", systemPrompt)
        put("tavilyApiKey", tavilyApiKey)
        put("tavilyBaseUrl", tavilyBaseUrl)
        put("llmInactivityReconnectTimeoutSeconds", llmInactivityReconnectTimeoutSeconds)
        put("keepTasksRunningInBackground", keepTasksRunningInBackground)
        put("notifyOnTaskCompletion", notifyOnTaskCompletion)
        put("agentWorkspaceMode", agentWorkspaceMode.storageValue)
        put("termuxSetupCompleted", termuxSetupCompleted)
        put("termuxSetupNoticeDismissed", termuxSetupNoticeDismissed)
        put(
            "termuxEnvironmentVariables",
            JSONArray().apply {
                termuxEnvironmentVariables.forEach { variable ->
                    put(
                        JSONObject().apply {
                            put("name", variable.name)
                            put("value", variable.value)
                        }
                    )
                }
            },
        )
        put("agentModeAuthorizationEnabled", agentModeAuthorizationEnabled)
        put("agentModeAuthorizationMethod", agentModeAuthorizationMethod.storageValue)
        put("language", language.storageValue)
        put("themeMode", themeMode.storageValue)
        put("defaultChatModelKey", defaultChatModelKey)
        put("defaultTitleModelKey", defaultTitleModelKey)
        put("defaultNamingModelKey", defaultNamingModelKey)
        put("defaultCompactingModelKey", defaultCompactingModelKey)
        put(
            "unsupportedParallelToolCallProviderKeys",
            JSONArray().apply { unsupportedParallelToolCallProviderKeys.forEach(::put) },
        )
        put("basicFunctionCallingCompatibilityMode", basicFunctionCallingCompatibilityMode)
        put("openAiChatInstructionRole", openAiChatInstructionRole.storageValue)
        put("temperature", temperature ?: JSONObject.NULL)
        put("topP", topP ?: JSONObject.NULL)
        put("maxTokens", maxTokens ?: JSONObject.NULL)
        put("reasoningEffort", reasoningEffort)
        put("verbosity", verbosity)
        put("topK", topK ?: JSONObject.NULL)
        put("presencePenalty", presencePenalty ?: JSONObject.NULL)
        put("frequencyPenalty", frequencyPenalty ?: JSONObject.NULL)
        put("seed", seed ?: JSONObject.NULL)
        put("stopSequences", JSONArray().apply { stopSequences.forEach(::put) })
        put("extraBodyJson", extraBodyJson)
        put("onboardingSeenVersion", onboardingSeenVersion)
        put("onboardingCompletedVersion", onboardingCompletedVersion)
        put("privacyPolicyAccepted", privacyPolicyAccepted)
        put("lastUpdateCheckAtMillis", lastUpdateCheckAtMillis)
    }

    private fun parseImportedSettings(json: JSONObject?): AppSettings {
        if (json == null) return AppSettings()
        val defaults = AppSettings()
        return AppSettings(
            provider = LlmProvider.fromStorage(json.optString("provider")),
            apiKey = json.optString("apiKey", defaults.apiKey),
            baseUrl = json.optString("baseUrl", defaults.baseUrl),
            modelId = json.optString("modelId", defaults.modelId),
            systemPrompt = json.optString("systemPrompt", defaults.systemPrompt),
            tavilyApiKey = json.optString("tavilyApiKey", defaults.tavilyApiKey),
            tavilyBaseUrl = normalizeTavilyBaseUrl(
                json.optString("tavilyBaseUrl", defaults.tavilyBaseUrl)
            ),
            llmInactivityReconnectTimeoutSeconds = normalizeLlmInactivityReconnectTimeoutSeconds(
                json.optInt(
                    "llmInactivityReconnectTimeoutSeconds",
                    defaults.llmInactivityReconnectTimeoutSeconds,
                )
            ),
            keepTasksRunningInBackground = json.optBoolean(
                "keepTasksRunningInBackground",
                defaults.keepTasksRunningInBackground,
            ),
            notifyOnTaskCompletion = json.optBoolean(
                "notifyOnTaskCompletion",
                defaults.notifyOnTaskCompletion,
            ),
            agentWorkspaceMode = AgentWorkspaceMode.fromStorage(
                json.optString("agentWorkspaceMode", defaults.agentWorkspaceMode.storageValue),
            ),
            termuxSetupCompleted = json.optBoolean(
                "termuxSetupCompleted",
                defaults.termuxSetupCompleted,
            ),
            termuxSetupNoticeDismissed = json.optBoolean(
                "termuxSetupNoticeDismissed",
                defaults.termuxSetupNoticeDismissed,
            ),
            termuxEnvironmentVariables = parseImportedTermuxEnvironmentVariables(
                json.optJSONArray("termuxEnvironmentVariables")
            ),
            agentModeAuthorizationEnabled = json.optBoolean(
                "agentModeAuthorizationEnabled",
                defaults.agentModeAuthorizationEnabled,
            ),
            agentModeAuthorizationMethod = AgentModeAuthorizationMethod.fromStorage(
                json.optString("agentModeAuthorizationMethod"),
                defaults.agentModeAuthorizationMethod,
            ),
            language = AppLanguage.fromStorage(
                json.optString("language"),
                defaults.language,
            ),
            themeMode = AppThemeMode.fromStorage(json.optString("themeMode")),
            defaultChatModelKey = json.optString("defaultChatModelKey", defaults.defaultChatModelKey),
            defaultTitleModelKey = json.optString("defaultTitleModelKey", defaults.defaultTitleModelKey),
            defaultNamingModelKey = json.optString("defaultNamingModelKey", defaults.defaultNamingModelKey),
            defaultCompactingModelKey = json.optString(
                "defaultCompactingModelKey",
                defaults.defaultCompactingModelKey,
            ),
            unsupportedParallelToolCallProviderKeys = parseImportedStringArray(
                json.optJSONArray("unsupportedParallelToolCallProviderKeys")
            ),
            basicFunctionCallingCompatibilityMode = json.optBoolean(
                "basicFunctionCallingCompatibilityMode",
                defaults.basicFunctionCallingCompatibilityMode,
            ),
            openAiChatInstructionRole = OpenAiChatInstructionRole.fromStorage(
                json.optString("openAiChatInstructionRole", defaults.openAiChatInstructionRole.storageValue)
            ),
            temperature = if (json.has("temperature") && !json.isNull("temperature")) {
                json.optDouble("temperature")
            } else {
                defaults.temperature
            },
            topP = if (json.has("topP") && !json.isNull("topP")) {
                json.optDouble("topP")
            } else {
                defaults.topP
            },
            maxTokens = if (json.has("maxTokens") && !json.isNull("maxTokens")) {
                json.optInt("maxTokens")
            } else {
                defaults.maxTokens
            },
            reasoningEffort = json.optString("reasoningEffort", defaults.reasoningEffort),
            verbosity = json.optString("verbosity", defaults.verbosity),
            topK = if (json.has("topK") && !json.isNull("topK")) {
                json.optInt("topK")
            } else {
                defaults.topK
            },
            presencePenalty = if (json.has("presencePenalty") && !json.isNull("presencePenalty")) {
                json.optDouble("presencePenalty")
            } else {
                defaults.presencePenalty
            },
            frequencyPenalty = if (json.has("frequencyPenalty") && !json.isNull("frequencyPenalty")) {
                json.optDouble("frequencyPenalty")
            } else {
                defaults.frequencyPenalty
            },
            seed = if (json.has("seed") && !json.isNull("seed")) {
                json.optInt("seed")
            } else {
                defaults.seed
            },
            stopSequences = parseImportedStringArray(json.optJSONArray("stopSequences")),
            extraBodyJson = json.optString("extraBodyJson", defaults.extraBodyJson),
            onboardingSeenVersion = json.optInt("onboardingSeenVersion", defaults.onboardingSeenVersion),
            onboardingCompletedVersion = json.optInt(
                "onboardingCompletedVersion",
                defaults.onboardingCompletedVersion,
            ),
            privacyPolicyAccepted = json.optBoolean(
                "privacyPolicyAccepted",
                defaults.privacyPolicyAccepted,
            ),
            lastUpdateCheckAtMillis = json.optLong(
                "lastUpdateCheckAtMillis",
                defaults.lastUpdateCheckAtMillis,
            ),
        )
    }

    private fun parseImportedStringArray(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val value = array.optString(index).trim()
                if (value.isNotEmpty()) {
                    add(value)
                }
            }
        }.distinct()
    }

    private fun parseImportedTermuxEnvironmentVariables(
        array: JSONArray?,
    ): List<TermuxEnvironmentVariable> {
        if (array == null) return emptyList()
        return normalizeTermuxEnvironmentVariables(
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    add(
                        TermuxEnvironmentVariable(
                            name = item.optString("name"),
                            value = item.optString("value"),
                        )
                    )
                }
            }
        )
    }

    private fun emitTransientMessage(message: String) {
        _transientMessages.tryEmit(message)
    }

    private fun Throwable.userFacingMessage(): String =
        message?.trim().takeUnless { it.isNullOrBlank() } ?: javaClass.simpleName

    private data class SessionMetadata(
        val title: String,
        val preview: String,
    )

    private data class CompactedConversation(
        val summary: String,
        val providerPayloadJson: String = "",
    )

    private data class AttachmentMetadata(
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long?,
        val kind: AttachmentKind,
    )

    private data class LogcatDump(
        val command: List<String>,
        val success: Boolean,
        val exitCode: Int?,
        val output: String,
        val message: String,
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("command", command.joinToString(" "))
            put("success", success)
            put("exitCode", exitCode ?: JSONObject.NULL)
            put("lineCount", output.lineSequence().count())
            put("message", message)
        }
    }

    private data class ImportedAppData(
        val settings: AppSettings,
        val providerConfigs: List<LlmProviderConfig>,
        val sessions: List<ChatSession>,
        val currentSessionId: String,
        val installedSkills: List<InstalledSkill>,
        val mcpServers: List<McpServerConfig>,
    )
}

private fun LabUiState.isTermuxReadyForAgentMode(): Boolean =
    termuxSetupState.isReady ||
        rootSetupState.isReady ||
        (
            settings.agentModeAuthorizationEnabled &&
                settings.agentModeAuthorizationMethod == AgentModeAuthorizationMethod.Root &&
                agentModeAuthorizationState.isReady
            )

private fun LabUiState.isAgentModeReady(): Boolean =
    settings.agentModeAuthorizationEnabled &&
        agentModeAuthorizationState.isReady &&
        isTermuxReadyForAgentMode()
