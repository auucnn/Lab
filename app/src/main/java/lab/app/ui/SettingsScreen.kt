package lab.app.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import lab.app.BuildConfig
import lab.app.R
import java.time.ZonedDateTime
import java.util.Locale
import lab.app.data.LabPrivacyPolicyUrl
import lab.app.data.LabWebsiteUrl
import lab.app.data.AgentModeAuthorizationIssue
import lab.app.data.AgentModeAuthorizationMethod
import lab.app.data.AgentModeAuthorizationState
import lab.app.data.AgentModeDisplayState
import lab.app.data.AgentWorkspaceMode
import lab.app.data.AutomaticModelPurpose
import lab.app.data.AppSettings
import lab.app.data.AppLanguage
import lab.app.data.AppThemeMode
import lab.app.data.DefaultMcpConnectTimeoutMillis
import lab.app.data.DefaultMcpRequestTimeoutMillis
import lab.app.data.LabModelInterfaceRoute
import lab.app.data.LabSystemInstructions
import lab.app.data.LlmProvider
import lab.app.data.LlmProviderConfig
import lab.app.data.McpTimeoutSecondsRangeLabel
import lab.app.data.ModelCapability
import lab.app.data.McpServerTestOperation
import lab.app.data.OpenAiChatInstructionRole
import lab.app.data.modelRouteReasonLabel
import lab.app.data.ProviderModelOption
import lab.app.data.RawAgentRuntimeDriver
import lab.app.data.RawAgentRuntimePhase
import lab.app.data.RawAgentRuntimeStandard
import lab.app.data.RawAgentRuntimeSurface
import lab.app.data.RawAgentRuntimeTool
import lab.app.data.driver
import lab.app.data.RootSetupIssue
import lab.app.data.RootSetupState
import lab.app.data.ScheduledTask
import lab.app.data.ScheduledTaskCreator
import lab.app.data.ScheduledTaskSchedule
import lab.app.data.TermuxEnvironmentVariable
import lab.app.data.formatScheduledTaskTime
import lab.app.data.summary
import lab.app.data.availableModelOptions
import lab.app.data.availableModels
import lab.app.data.enabledModels
import lab.app.data.findModelOption
import lab.app.data.normalizeLlmInactivityReconnectTimeoutSeconds
import lab.app.data.normalizeTavilyBaseUrl
import lab.app.data.quickActionLabel
import lab.app.data.resolveAutomaticModelKey
import lab.app.termux.TermuxSetupState
import lab.app.ui.theme.LabBackground
import lab.app.ui.theme.LabBackgroundGradientTop
import lab.app.ui.theme.labBrandGradientColors
import lab.app.ui.theme.LabErrorContainer
import lab.app.ui.theme.LabError
import lab.app.ui.theme.LabInfo
import lab.app.ui.theme.LabInfoContainer
import lab.app.ui.theme.LabOnSurface
import lab.app.ui.theme.LabOnPrimary
import lab.app.ui.theme.LabOnSurfaceVariant
import lab.app.ui.theme.LabPrimary
import lab.app.ui.theme.LabPrimaryContainer
import lab.app.ui.theme.LabScrim
import lab.app.ui.theme.LabSecondary
import lab.app.ui.theme.LabSecondaryContainer
import lab.app.ui.theme.LabSuccess
import lab.app.ui.theme.LabSuccessContainer
import lab.app.ui.theme.LabSurface
import lab.app.ui.theme.LabSurfaceHigh
import lab.app.ui.theme.LabTertiary
import lab.app.ui.theme.LabWarning
import lab.app.ui.theme.LabWarningContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

// -----------------------------------------------------------------------------
// Page enum - drives the local in-composable navigation
// -----------------------------------------------------------------------------

private enum class SettingsPage {
    Hub,
    General,
    Providers,
    DefaultModels,
    DefaultChatModel,
    DefaultTitleModel,
    DefaultNamingModel,
    DefaultCompactingModel,
    AddProvider,
    EditProvider,
    Personalization,
    WebTools,
    Reliability,
    Runtime,
    Skills,
    AddSkill,
    McpServers,
    AddMcpServer,
    EditMcpServer,
    ScheduledTasks,
    AddScheduledTask,
    EditScheduledTask,
    Termux,
    AgentMode,
    RootSetupProgress,
    Developer,
    About,
}

private const val SettingsAutoRefreshIntervalMillis = 5_000L

private fun SettingsPage.depth(): Int = when (this) {
    SettingsPage.Hub -> 0
    SettingsPage.General,
    SettingsPage.Providers,
    SettingsPage.Personalization,
    SettingsPage.WebTools,
    SettingsPage.Reliability,
    SettingsPage.Runtime,
    SettingsPage.Skills,
    SettingsPage.McpServers,
    SettingsPage.ScheduledTasks,
    SettingsPage.Termux,
    SettingsPage.AgentMode,
    SettingsPage.Developer,
    SettingsPage.About -> 1
    SettingsPage.DefaultModels,
    SettingsPage.AddProvider,
    SettingsPage.EditProvider,
    SettingsPage.AddSkill,
    SettingsPage.AddMcpServer,
    SettingsPage.EditMcpServer,
    SettingsPage.AddScheduledTask,
    SettingsPage.EditScheduledTask,
    SettingsPage.RootSetupProgress -> 2
    SettingsPage.DefaultChatModel,
    SettingsPage.DefaultTitleModel,
    SettingsPage.DefaultNamingModel,
    SettingsPage.DefaultCompactingModel -> 3
}

private fun SettingsPage.toRootSetupProgressReturnPage(): RootSetupProgressReturnPage =
    when (this) {
        SettingsPage.AgentMode -> RootSetupProgressReturnPage.AgentMode
        else -> RootSetupProgressReturnPage.Termux
    }

private fun RootSetupProgressReturnPage.toSettingsPage(): SettingsPage =
    when (this) {
        RootSetupProgressReturnPage.Termux -> SettingsPage.Termux
        RootSetupProgressReturnPage.AgentMode -> SettingsPage.AgentMode
    }

private fun formatTaskMinute(minuteOfDay: Int): String {
    val normalized = minuteOfDay.coerceIn(0, 1_439)
    return "%02d:%02d".format(Locale.US, normalized / 60, normalized % 60)
}

private fun parseTaskMinute(value: String): Int? {
    val parts = value.trim().split(':')
    if (parts.size != 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return hour * 60 + minute
}

private fun parseTaskTimes(value: String): List<Int> =
    value.split(',', ';', '\n')
        .mapNotNull(::parseTaskMinute)
        .distinct()
        .sorted()

private fun parseTaskDays(value: String): List<Int> =
    value.split(',', ';', ' ')
        .mapNotNull { raw ->
            val normalized = raw.trim().lowercase(Locale.US)
            when (normalized.take(3)) {
                "mon" -> 1
                "tue" -> 2
                "wed" -> 3
                "thu" -> 4
                "fri" -> 5
                "sat" -> 6
                "sun" -> 7
                else -> normalized.toIntOrNull()
            }?.takeIf { it in 1..7 }
        }
        .distinct()
        .sorted()

// -----------------------------------------------------------------------------
// Animation constants
// -----------------------------------------------------------------------------

private const val PageTransitionDuration = 320
private val PageTransitionEasing = CubicBezierEasing(0.22f, 0.84f, 0.18f, 1f)
private val SettingsTopFadeHeight = 56.dp
private val SettingsTopContentGap = 8.dp

private fun tr(strings: LabStrings, english: String, chinese: String): String =
    if (strings.appLanguage == AppLanguage.SimplifiedChinese) chinese else english

private fun settingsTopOverlayBodyGradient(): Brush = Brush.verticalGradient(
    colorStops = arrayOf(
        0.0f to LabBackground,
        0.44f to LabBackground,
        0.72f to LabBackground.copy(alpha = 0.96f),
        1.0f to LabBackground.copy(alpha = 0.88f),
    )
)

private fun settingsTopOverlayTailGradient(): Brush = Brush.verticalGradient(
    colorStops = arrayOf(
        0.0f to LabBackground,
        0.52f to LabBackground.copy(alpha = 0.92f),
        0.82f to LabBackground.copy(alpha = 0.28f),
        1.0f to Color.Transparent,
    )
)

private fun settingsContentTopPadding(topBarBodyHeight: Dp): Dp =
    topBarBodyHeight + SettingsTopFadeHeight + SettingsTopContentGap

// -----------------------------------------------------------------------------
// Root composable - drop-in replacement for the old SettingsScreen in LabApp
// -----------------------------------------------------------------------------

@Composable
fun SettingsScreen(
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
    agentModeAuthorizationState: AgentModeAuthorizationState,
    rootSetupState: RootSetupState,
    rootSetupProgressReturnPage: RootSetupProgressReturnPage?,
    language: AppLanguage,
    themeMode: AppThemeMode,
    defaultChatModelKey: String,
    defaultTitleModelKey: String,
    defaultNamingModelKey: String,
    defaultCompactingModelKey: String,
    openAiChatInstructionRole: OpenAiChatInstructionRole,
    agentModeDisplayState: AgentModeDisplayState,
    providerConfigs: List<LlmProviderConfig>,
    scheduledTasks: List<ScheduledTask>,
    termuxSetupState: TermuxSetupState,
    installedSkills: List<lab.app.data.InstalledSkill>,
    mcpServers: List<lab.app.data.McpServerConfig>,
    isFetchingModels: Boolean,
    appUpdate: AppUpdateUiState,
    onSave: (
        LlmProvider,
        String,
        String,
        String,
        String,
        String,
        String,
        Int,
        Boolean,
        Boolean,
        AgentWorkspaceMode,
        List<TermuxEnvironmentVariable>,
        Boolean,
        AgentModeAuthorizationMethod,
        AppLanguage,
        AppThemeMode,
        String,
        String,
        String,
        String,
    ) -> Unit,
    onUpdateLanguage: (AppLanguage) -> Unit,
    onUpdateThemeMode: (AppThemeMode) -> Unit,
    onUpsertProviderConfig: (LlmProviderConfig) -> Unit,
    onRemoveProviderConfig: (String) -> Unit,
    onSetProviderEnabled: (String, Boolean) -> Unit,
    onFetchModels: (LlmProviderConfig, (List<String>, List<ModelCapability>) -> Unit) -> Unit,
    onTestModelRoute: (LlmProviderConfig, (String) -> Unit) -> Unit,
    onImportSkillFolder: () -> Unit,
    onImportSkillZip: ((Boolean) -> Unit) -> Unit,
    onInstallSkillUrl: (String, (Boolean) -> Unit) -> Unit,
    onToggleSkillEnabled: (String, Boolean) -> Unit,
    onRemoveSkill: (String) -> Unit,
    onSaveHttpMcpServer: (String?, String, String, String, String, String) -> Unit,
    onSaveStdIoMcpServer: (String?, String, String, String, String, String, String, String) -> Unit,
    onToggleMcpServerEnabled: (String, Boolean) -> Unit,
    onRemoveMcpServer: (String) -> Unit,
    onTestMcpServer: (String, McpServerTestOperation, (String) -> Unit) -> Unit,
    onSaveScheduledTask: (String?, String, String, ScheduledTaskSchedule, Boolean) -> Unit,
    onToggleScheduledTaskEnabled: (String, Boolean) -> Unit,
    onRemoveScheduledTask: (String) -> Unit,
    onRequestTermuxPermission: () -> Unit,
    onImportAppData: () -> Unit,
    onExportAppData: () -> Unit,
    onExportLogs: () -> Unit,
    onClearDiagnostics: () -> Unit,
    onOpenAppPermissions: () -> Unit,
    onOpenTermuxSettings: () -> Unit,
    onOpenTermux: () -> Unit,
    onInstallTermux: () -> Unit,
    onRefreshTermuxSetup: () -> Unit,
    onRefreshRootSetup: () -> Unit,
    onStartRootSetupFromSettings: (RootSetupProgressReturnPage) -> Unit,
    onDismissRootSetupProgress: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onRefreshAgentModeAuthorization: (Boolean, AgentModeAuthorizationMethod) -> Unit,
    onOpenShizuku: () -> Unit,
    onInstallShizuku: () -> Unit,
    onReplayOnboarding: () -> Unit,
    onReplayFollowUpOnboarding: () -> Unit,
    onStopAgentModeDisplay: () -> Unit,
    onRefreshAgentModeDisplays: (AgentModeAuthorizationMethod) -> Unit,
    onOpenWebsite: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onForceUpdateCheckForTesting: () -> Unit,
    onDownloadAndInstallUpdate: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    // Mutable field values - survive recomposition & config changes
    var systemPromptValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(systemPrompt))
    }
    var tavilyApiKeyValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(tavilyApiKey))
    }
    var tavilyBaseUrlValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(tavilyBaseUrl))
    }
    var llmInactivityReconnectTimeoutValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(llmInactivityReconnectTimeoutSeconds.toString()))
    }
    var keepTasksRunningInBackgroundValue by rememberSaveable {
        mutableStateOf(keepTasksRunningInBackground)
    }
    var notifyOnTaskCompletionValue by rememberSaveable {
        mutableStateOf(notifyOnTaskCompletion)
    }
    var agentWorkspaceModeValue by rememberSaveable {
        mutableStateOf(agentWorkspaceMode)
    }
    var termuxEnvironmentVariablesValue by rememberSaveable {
        mutableStateOf(termuxEnvironmentVariables)
    }
    var agentModeAuthorizationEnabledValue by rememberSaveable {
        mutableStateOf(agentModeAuthorizationEnabled)
    }
    var agentModeAuthorizationMethodValue by rememberSaveable {
        mutableStateOf(agentModeAuthorizationMethod)
    }
    var languageValue by rememberSaveable {
        mutableStateOf(language)
    }
    var themeModeValue by rememberSaveable {
        mutableStateOf(themeMode)
    }
    var defaultChatModelKeyValue by rememberSaveable { mutableStateOf(defaultChatModelKey) }
    var defaultTitleModelKeyValue by rememberSaveable { mutableStateOf(defaultTitleModelKey) }
    var defaultNamingModelKeyValue by rememberSaveable { mutableStateOf(defaultNamingModelKey) }
    var defaultCompactingModelKeyValue by rememberSaveable { mutableStateOf(defaultCompactingModelKey) }
    val strings = remember(languageValue) { labStringsFor(languageValue) }
    val enabledModelOptions = remember(providerConfigs) { providerConfigs.availableModelOptions() }

    // Track which provider is being edited
    var editingProviderId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingMcpServerId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingScheduledTaskId by rememberSaveable { mutableStateOf<String?>(null) }
    var lastObservedRootSetupIssue by rememberSaveable { mutableStateOf(rootSetupState.issue) }

    LaunchedEffect(rootSetupState.issue) {
        if (
            rootSetupState.issue == RootSetupIssue.Ready &&
            lastObservedRootSetupIssue != RootSetupIssue.Ready
        ) {
            agentModeAuthorizationEnabledValue = true
            agentModeAuthorizationMethodValue = AgentModeAuthorizationMethod.Root
        }
        lastObservedRootSetupIssue = rootSetupState.issue
    }

    fun persistAndExit() {
        val compatibilityOption = enabledModelOptions.firstOrNull()
        onSave(
            compatibilityOption?.providerType ?: provider,
            compatibilityOption?.apiKey ?: apiKey,
            compatibilityOption?.baseUrl ?: baseUrl,
            compatibilityOption?.modelId ?: modelId,
            systemPromptValue.text,
            tavilyApiKeyValue.text,
            normalizeTavilyBaseUrl(tavilyBaseUrlValue.text),
            normalizeLlmInactivityReconnectTimeoutSeconds(
                llmInactivityReconnectTimeoutValue.text.trim().toIntOrNull()
            ),
            keepTasksRunningInBackgroundValue,
            notifyOnTaskCompletionValue,
            agentWorkspaceModeValue,
            termuxEnvironmentVariablesValue,
            agentModeAuthorizationEnabledValue,
            agentModeAuthorizationMethodValue,
            languageValue,
            themeModeValue,
            defaultChatModelKeyValue,
            defaultTitleModelKeyValue,
            defaultNamingModelKeyValue,
            defaultCompactingModelKeyValue,
        )
        onBack()
    }

    fun persistAndReplayOnboarding() {
        val compatibilityOption = enabledModelOptions.firstOrNull()
        onSave(
            compatibilityOption?.providerType ?: provider,
            compatibilityOption?.apiKey ?: apiKey,
            compatibilityOption?.baseUrl ?: baseUrl,
            compatibilityOption?.modelId ?: modelId,
            systemPromptValue.text,
            tavilyApiKeyValue.text,
            normalizeTavilyBaseUrl(tavilyBaseUrlValue.text),
            normalizeLlmInactivityReconnectTimeoutSeconds(
                llmInactivityReconnectTimeoutValue.text.trim().toIntOrNull()
            ),
            keepTasksRunningInBackgroundValue,
            notifyOnTaskCompletionValue,
            agentWorkspaceModeValue,
            termuxEnvironmentVariablesValue,
            agentModeAuthorizationEnabledValue,
            agentModeAuthorizationMethodValue,
            languageValue,
            themeModeValue,
            defaultChatModelKeyValue,
            defaultTitleModelKeyValue,
            defaultNamingModelKeyValue,
            defaultCompactingModelKeyValue,
        )
        onReplayOnboarding()
    }

    fun persistAndReplayFollowUpOnboarding() {
        val compatibilityOption = enabledModelOptions.firstOrNull()
        onSave(
            compatibilityOption?.providerType ?: provider,
            compatibilityOption?.apiKey ?: apiKey,
            compatibilityOption?.baseUrl ?: baseUrl,
            compatibilityOption?.modelId ?: modelId,
            systemPromptValue.text,
            tavilyApiKeyValue.text,
            normalizeTavilyBaseUrl(tavilyBaseUrlValue.text),
            normalizeLlmInactivityReconnectTimeoutSeconds(
                llmInactivityReconnectTimeoutValue.text.trim().toIntOrNull()
            ),
            keepTasksRunningInBackgroundValue,
            notifyOnTaskCompletionValue,
            agentWorkspaceModeValue,
            termuxEnvironmentVariablesValue,
            agentModeAuthorizationEnabledValue,
            agentModeAuthorizationMethodValue,
            languageValue,
            themeModeValue,
            defaultChatModelKeyValue,
            defaultTitleModelKeyValue,
            defaultNamingModelKeyValue,
            defaultCompactingModelKeyValue,
        )
        onReplayFollowUpOnboarding()
    }

    // Local page navigation
    var currentPage by rememberSaveable { mutableStateOf(SettingsPage.Hub.name) }
    val page = SettingsPage.valueOf(currentPage)
    var rootSetupReturnPage by rememberSaveable { mutableStateOf(SettingsPage.Termux.name) }

    fun rootSetupReturnPageValue(): SettingsPage =
        runCatching { SettingsPage.valueOf(rootSetupReturnPage) }
            .getOrDefault(SettingsPage.Termux)

    fun openRootSetupProgress(returnPage: SettingsPage) {
        rootSetupReturnPage = returnPage.name
        currentPage = SettingsPage.RootSetupProgress.name
        onStartRootSetupFromSettings(returnPage.toRootSetupProgressReturnPage())
    }

    fun closeRootSetupProgress() {
        onDismissRootSetupProgress()
        currentPage = rootSetupReturnPageValue().name
    }

    fun runRootSetupAgain() {
        onStartRootSetupFromSettings(rootSetupReturnPageValue().toRootSetupProgressReturnPage())
    }

    LaunchedEffect(rootSetupProgressReturnPage) {
        val returnPage = rootSetupProgressReturnPage ?: return@LaunchedEffect
        rootSetupReturnPage = returnPage.toSettingsPage().name
        currentPage = SettingsPage.RootSetupProgress.name
    }

    // Determine parent page for back navigation
    fun parentPage(): SettingsPage = when (page) {
        SettingsPage.DefaultModels -> SettingsPage.Providers
        SettingsPage.DefaultChatModel,
        SettingsPage.DefaultTitleModel,
        SettingsPage.DefaultNamingModel,
        SettingsPage.DefaultCompactingModel -> SettingsPage.DefaultModels
        SettingsPage.AddProvider, SettingsPage.EditProvider -> SettingsPage.Providers
        SettingsPage.AddSkill -> SettingsPage.Skills
        SettingsPage.AddMcpServer, SettingsPage.EditMcpServer -> SettingsPage.McpServers
        SettingsPage.AddScheduledTask, SettingsPage.EditScheduledTask -> SettingsPage.ScheduledTasks
        SettingsPage.RootSetupProgress -> rootSetupReturnPageValue()
        else -> SettingsPage.Hub
    }

    BackHandler {
        when (page) {
            SettingsPage.Hub -> persistAndExit()
            SettingsPage.RootSetupProgress -> closeRootSetupProgress()
            else -> currentPage = parentPage().name
        }
    }

    AnimatedContent(
        targetState = page,
        transitionSpec = {
            val isForward = targetState.depth() > initialState.depth()
            val enterSlide = slideInHorizontally(
                animationSpec = tween(PageTransitionDuration, easing = PageTransitionEasing),
                initialOffsetX = { if (isForward) it / 3 else -it / 3 },
            ) + fadeIn(tween(PageTransitionDuration, easing = PageTransitionEasing))
            val exitSlide = slideOutHorizontally(
                animationSpec = tween(PageTransitionDuration, easing = PageTransitionEasing),
                targetOffsetX = { if (isForward) -it / 3 else it / 3 },
            ) + fadeOut(tween(PageTransitionDuration, easing = PageTransitionEasing))
            enterSlide togetherWith exitSlide
        },
        label = "settings_page_transition",
    ) { targetPage ->
        when (targetPage) {
            SettingsPage.Hub -> SettingsHub(
                strings = strings,
                generalSettingsSummary = strings.generalSettingsSummary(
                    language = languageValue,
                    themeMode = themeModeValue,
                ),
                activeProviderName = providerConfigs.count { it.isEnabled }.let { enabledCount ->
                    when {
                        enabledCount > 1 -> tr(strings, "$enabledCount providers enabled", "已启用 $enabledCount 个提供方")
                        enabledCount == 1 -> providerConfigs.firstOrNull { it.isEnabled }?.name.orEmpty()
                        enabledModelOptions.isNotEmpty() -> enabledModelOptions.first().fullLabel
                        else -> provider.displayName
                    }
                },
                systemPromptSnippet = systemPromptValue.text.take(60),
                tavilyConfigured = tavilyApiKeyValue.text.isNotBlank(),
                reliabilitySummary = buildString {
                    append(
                        "Reconnect after ${
                            normalizeLlmInactivityReconnectTimeoutSeconds(
                                llmInactivityReconnectTimeoutValue.text.trim().toIntOrNull()
                            )
                        }s"
                    )
                    append(" · ")
                    append(
                        if (keepTasksRunningInBackgroundValue) {
                            "Background runs on"
                        } else {
                            "Background runs off"
                        }
                    )
                },
                enabledModelCount = enabledModelOptions.size,
                termuxReady = termuxSetupState.isReady,
                agentModeReady = agentModeAuthorizationEnabledValue &&
                    termuxSetupState.isReady &&
                    agentModeAuthorizationState.isReady,
                skillCount = installedSkills.size,
                mcpServerCount = mcpServers.size,
                scheduledTaskCount = scheduledTasks.size,
                onReplayOnboarding = ::persistAndReplayOnboarding,
                onNavigate = { page ->
                    if (page == SettingsPage.AgentMode && !termuxSetupState.isReady) {
                        Toast.makeText(
                            context,
                            tr(strings, "Complete Termux setup before configuring GUI Control.", "请先完成 Termux 设置，再配置图形控制。"),
                            Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        currentPage = page.name
                    }
                },
                onBack = ::persistAndExit,
            )

            SettingsPage.General -> GeneralSettingsPageV2(
                strings = strings,
                selectedLanguage = languageValue,
                onLanguageSelected = {
                    languageValue = it
                    onUpdateLanguage(it)
                },
                selectedThemeMode = themeModeValue,
                onThemeModeSelected = {
                    themeModeValue = it
                    onUpdateThemeMode(it)
                },
                onBack = { currentPage = SettingsPage.Hub.name },
            )

            SettingsPage.Providers -> ProvidersListPage(
                providerConfigs = providerConfigs,
                onSetProviderEnabled = onSetProviderEnabled,
                onOpenDefaultModels = { currentPage = SettingsPage.DefaultModels.name },
                onEdit = { id ->
                    editingProviderId = id
                    currentPage = SettingsPage.EditProvider.name
                },
                onRemove = onRemoveProviderConfig,
                onAddNew = { currentPage = SettingsPage.AddProvider.name },
                onBack = { currentPage = SettingsPage.Hub.name },
            )

            SettingsPage.DefaultModels -> DefaultModelsPage(
                modelOptions = enabledModelOptions,
                defaultChatModelKey = defaultChatModelKeyValue,
                defaultTitleModelKey = defaultTitleModelKeyValue,
                defaultNamingModelKey = defaultNamingModelKeyValue,
                defaultCompactingModelKey = defaultCompactingModelKeyValue,
                onOpenDefaultChatModel = { currentPage = SettingsPage.DefaultChatModel.name },
                onOpenDefaultTitleModel = { currentPage = SettingsPage.DefaultTitleModel.name },
                onOpenDefaultNamingModel = { currentPage = SettingsPage.DefaultNamingModel.name },
                onOpenDefaultCompactingModel = { currentPage = SettingsPage.DefaultCompactingModel.name },
                onBack = { currentPage = SettingsPage.Providers.name },
            )

            SettingsPage.DefaultChatModel -> ModelSelectionListPage(
                title = tr(strings, "Default Chat Model", "默认聊天模型"),
                subtitle = tr(strings, "Used for new chats and when a conversation has not selected a model yet.", "用于新建聊天，以及当前会话尚未单独选择模型时。"),
                selectedKey = defaultChatModelKeyValue,
                options = enabledModelOptions,
                automaticLabel = enabledModelOptions.findModelOption(
                    enabledModelOptions.resolveAutomaticModelKey(AutomaticModelPurpose.Chat)
                )?.fullLabel?.let { tr(strings, "Automatic · $it", "自动选择 · $it") }
                    ?: tr(strings, "Automatic", "自动选择"),
                automaticSubtitle = tr(strings, "Prioritize the SOTA models", "优先选择前沿模型"),
                onSelected = { defaultChatModelKeyValue = it },
                onBack = { currentPage = SettingsPage.DefaultModels.name },
            )

            SettingsPage.DefaultTitleModel -> ModelSelectionListPage(
                title = tr(strings, "Default Title Model", "默认标题模型"),
                subtitle = tr(strings, "Used when Lab automatically generates conversation titles.", "用于 Lab 自动生成会话标题。"),
                selectedKey = defaultTitleModelKeyValue,
                options = enabledModelOptions,
                automaticLabel = enabledModelOptions.findModelOption(
                    enabledModelOptions.resolveAutomaticModelKey(AutomaticModelPurpose.Title)
                        .ifBlank { enabledModelOptions.resolveAutomaticModelKey(AutomaticModelPurpose.Chat) }
                )?.fullLabel?.let { tr(strings, "Automatic · $it", "自动选择 · $it") }
                    ?: tr(strings, "Automatic", "自动选择"),
                automaticSubtitle = tr(strings, "Prioritize the SOTA models", "优先选择前沿模型"),
                onSelected = { defaultTitleModelKeyValue = it },
                onBack = { currentPage = SettingsPage.DefaultModels.name },
            )

            SettingsPage.DefaultNamingModel -> ModelSelectionListPage(
                title = tr(strings, "Default Naming Model", "默认命名模型"),
                subtitle = tr(strings, "Used for Skills and MCP naming.", "用于技能和 MCP 命名。"),
                selectedKey = defaultNamingModelKeyValue,
                options = enabledModelOptions,
                automaticLabel = enabledModelOptions.findModelOption(
                    enabledModelOptions.resolveAutomaticModelKey(AutomaticModelPurpose.Naming)
                        .ifBlank { enabledModelOptions.resolveAutomaticModelKey(AutomaticModelPurpose.Chat) }
                )?.fullLabel?.let { tr(strings, "Automatic · $it", "自动选择 · $it") }
                    ?: tr(strings, "Automatic", "自动选择"),
                automaticSubtitle = tr(strings, "Prioritize the SOTA models", "优先选择前沿模型"),
                onSelected = { defaultNamingModelKeyValue = it },
                onBack = { currentPage = SettingsPage.DefaultModels.name },
            )

            SettingsPage.DefaultCompactingModel -> ModelSelectionListPage(
                title = tr(strings, "Default Compacting Model", "默认压缩模型"),
                subtitle = tr(strings, "Used when /compact summarizes the current conversation.", "用于 /compact 总结当前会话。"),
                selectedKey = defaultCompactingModelKeyValue,
                options = enabledModelOptions,
                automaticLabel = enabledModelOptions.findModelOption(
                    enabledModelOptions.resolveAutomaticModelKey(AutomaticModelPurpose.Compacting)
                        .ifBlank { enabledModelOptions.resolveAutomaticModelKey(AutomaticModelPurpose.Chat) }
                )?.fullLabel?.let { tr(strings, "Automatic · $it", "自动选择 · $it") }
                    ?: tr(strings, "Automatic", "自动选择"),
                automaticSubtitle = tr(strings, "Prioritize efficient summary models", "优先选择高效总结模型"),
                onSelected = { defaultCompactingModelKeyValue = it },
                onBack = { currentPage = SettingsPage.DefaultModels.name },
            )

            SettingsPage.AddProvider -> ProviderEditPage(
                existingConfig = null,
                existingProviderIds = providerConfigs.map { it.providerId }.toSet(),
                isFetchingModels = isFetchingModels,
                onSave = { config ->
                    onUpsertProviderConfig(config)
                    currentPage = SettingsPage.Providers.name
                },
                onFetchModels = onFetchModels,
                onTestModelRoute = onTestModelRoute,
                onBack = { currentPage = SettingsPage.Providers.name },
            )

            SettingsPage.EditProvider -> {
                val configToEdit = providerConfigs.firstOrNull { it.id == editingProviderId }
                ProviderEditPage(
                    existingConfig = configToEdit,
                    existingProviderIds = providerConfigs.map { it.providerId }.toSet(),
                    isFetchingModels = isFetchingModels,
                    onSave = { config ->
                        onUpsertProviderConfig(config)
                        currentPage = SettingsPage.Providers.name
                    },
                    onFetchModels = onFetchModels,
                    onTestModelRoute = onTestModelRoute,
                    onBack = { currentPage = SettingsPage.Providers.name },
                )
            }

            SettingsPage.Personalization -> PersonalizationPage(
                title = strings.personalization,
                provider = provider,
                baseUrl = baseUrl,
                modelId = modelId,
                openAiChatInstructionRole = openAiChatInstructionRole,
                modelOptions = enabledModelOptions,
                systemPromptValue = systemPromptValue,
                onSystemPromptChanged = { systemPromptValue = it },
                onBack = { currentPage = SettingsPage.Hub.name },
            )

            SettingsPage.WebTools -> WebToolsPage(
                title = strings.webTools,
                tavilyApiKeyValue = tavilyApiKeyValue,
                onTavilyApiKeyChanged = { tavilyApiKeyValue = it },
                tavilyBaseUrlValue = tavilyBaseUrlValue,
                onTavilyBaseUrlChanged = { tavilyBaseUrlValue = it },
                onBack = { currentPage = SettingsPage.Hub.name },
            )

            SettingsPage.Reliability -> ReliabilityPage(
                title = strings.reliability,
                llmInactivityReconnectTimeoutValue = llmInactivityReconnectTimeoutValue,
                onLlmInactivityReconnectTimeoutChanged = { llmInactivityReconnectTimeoutValue = it },
                keepTasksRunningInBackground = keepTasksRunningInBackgroundValue,
                onKeepTasksRunningInBackgroundChanged = { keepTasksRunningInBackgroundValue = it },
                notifyOnTaskCompletion = notifyOnTaskCompletionValue,
                onNotifyOnTaskCompletionChanged = { notifyOnTaskCompletionValue = it },
                onBack = { currentPage = SettingsPage.Hub.name },
            )

            SettingsPage.Runtime -> RawAgentRuntimeSettingsPage(
                title = tr(strings, "Runtime", "运行时"),
                provider = provider,
                modelId = modelId,
                onBack = { currentPage = SettingsPage.Hub.name },
            )

            SettingsPage.Skills -> SkillsListPage(
                title = strings.agentSkills,
                installedSkills = installedSkills,
                onToggleSkillEnabled = onToggleSkillEnabled,
                onRemoveSkill = onRemoveSkill,
                onAddNew = { currentPage = SettingsPage.AddSkill.name },
                onBack = { currentPage = SettingsPage.Hub.name },
            )

            SettingsPage.AddSkill -> AddSkillPage(
                title = strings.agentSkills,
                onImportSkillFolder = onImportSkillFolder,
                onImportSkillZip = { callback ->
                    onImportSkillZip { success ->
                        callback(success)
                        if (success) currentPage = SettingsPage.Skills.name
                    }
                },
                onInstallSkillUrl = { url, callback ->
                    onInstallSkillUrl(url) { success ->
                        callback(success)
                        if (success) currentPage = SettingsPage.Skills.name
                    }
                },
                onBack = { currentPage = SettingsPage.Skills.name },
            )

            SettingsPage.McpServers -> McpServersListPage(
                title = strings.mcpServers,
                mcpServers = mcpServers,
                onToggleMcpServerEnabled = onToggleMcpServerEnabled,
                onRemoveMcpServer = onRemoveMcpServer,
                onTestMcpServer = onTestMcpServer,
                onEdit = { serverId ->
                    editingMcpServerId = serverId
                    currentPage = SettingsPage.EditMcpServer.name
                },
                onAddNew = { currentPage = SettingsPage.AddMcpServer.name },
                onBack = { currentPage = SettingsPage.Hub.name },
            )

            SettingsPage.AddMcpServer -> AddMcpServerPage(
                title = strings.mcpServers,
                existingServer = null,
                onSaveHttpMcpServer = { serverId, name, url, headers, connectTimeoutSeconds, requestTimeoutSeconds ->
                    onSaveHttpMcpServer(serverId, name, url, headers, connectTimeoutSeconds, requestTimeoutSeconds)
                    currentPage = SettingsPage.McpServers.name
                },
                onSaveStdIoMcpServer = { serverId, name, cmd, args, wd, env, connectTimeoutSeconds, requestTimeoutSeconds ->
                    onSaveStdIoMcpServer(serverId, name, cmd, args, wd, env, connectTimeoutSeconds, requestTimeoutSeconds)
                    currentPage = SettingsPage.McpServers.name
                },
                onBack = { currentPage = SettingsPage.McpServers.name },
            )

            SettingsPage.EditMcpServer -> AddMcpServerPage(
                title = strings.mcpServers,
                existingServer = mcpServers.firstOrNull { it.id == editingMcpServerId },
                onSaveHttpMcpServer = { serverId, name, url, headers, connectTimeoutSeconds, requestTimeoutSeconds ->
                    onSaveHttpMcpServer(serverId, name, url, headers, connectTimeoutSeconds, requestTimeoutSeconds)
                    currentPage = SettingsPage.McpServers.name
                },
                onSaveStdIoMcpServer = { serverId, name, cmd, args, wd, env, connectTimeoutSeconds, requestTimeoutSeconds ->
                    onSaveStdIoMcpServer(serverId, name, cmd, args, wd, env, connectTimeoutSeconds, requestTimeoutSeconds)
                    currentPage = SettingsPage.McpServers.name
                },
                onBack = { currentPage = SettingsPage.McpServers.name },
            )

            SettingsPage.ScheduledTasks -> ScheduledTasksPage(
                tasks = scheduledTasks,
                onToggleEnabled = onToggleScheduledTaskEnabled,
                onRemove = onRemoveScheduledTask,
                onEdit = { taskId ->
                    editingScheduledTaskId = taskId
                    currentPage = SettingsPage.EditScheduledTask.name
                },
                onAddNew = { currentPage = SettingsPage.AddScheduledTask.name },
                onBack = { currentPage = SettingsPage.Hub.name },
            )

            SettingsPage.AddScheduledTask -> ScheduledTaskEditPage(
                existingTask = null,
                onSave = { name, prompt, schedule, enabled ->
                    onSaveScheduledTask(null, name, prompt, schedule, enabled)
                    currentPage = SettingsPage.ScheduledTasks.name
                },
                onBack = { currentPage = SettingsPage.ScheduledTasks.name },
            )

            SettingsPage.EditScheduledTask -> ScheduledTaskEditPage(
                existingTask = scheduledTasks.firstOrNull { it.id == editingScheduledTaskId },
                onSave = { name, prompt, schedule, enabled ->
                    onSaveScheduledTask(editingScheduledTaskId, name, prompt, schedule, enabled)
                    currentPage = SettingsPage.ScheduledTasks.name
                },
                onBack = { currentPage = SettingsPage.ScheduledTasks.name },
            )

            SettingsPage.Termux -> TermuxSettingsPage(
                title = strings.termux,
                termuxSetupState = termuxSetupState,
                rootSetupState = rootSetupState,
                selectedWorkspaceMode = agentWorkspaceModeValue,
                environmentVariables = termuxEnvironmentVariablesValue,
                onWorkspaceModeSelected = { agentWorkspaceModeValue = it },
                onEnvironmentVariablesChanged = { termuxEnvironmentVariablesValue = it },
                onRequestTermuxPermission = onRequestTermuxPermission,
                onOpenAppPermissions = onOpenAppPermissions,
                onOpenTermuxSettings = onOpenTermuxSettings,
                onOpenTermux = onOpenTermux,
                onInstallTermux = onInstallTermux,
                onRefreshTermuxSetup = onRefreshTermuxSetup,
                onRefreshRootSetup = onRefreshRootSetup,
                onConfigureWithRoot = { openRootSetupProgress(SettingsPage.Termux) },
                onBack = { currentPage = SettingsPage.Hub.name },
            )

            SettingsPage.AgentMode -> AgentModeSettingsPage(
                title = strings.agentMode,
                termuxSetupState = termuxSetupState,
                agentModeAuthorizationEnabled = agentModeAuthorizationEnabledValue,
                agentModeAuthorizationMethod = agentModeAuthorizationMethodValue,
                agentModeAuthorizationState = agentModeAuthorizationState,
                rootSetupState = rootSetupState,
                onAgentModeAuthorizationEnabledChanged = { agentModeAuthorizationEnabledValue = it },
                onAgentModeAuthorizationMethodChanged = { agentModeAuthorizationMethodValue = it },
                agentModeDisplayState = agentModeDisplayState,
                onRequestShizukuPermission = onRequestShizukuPermission,
                onRefreshAgentModeAuthorization = onRefreshAgentModeAuthorization,
                onOpenShizuku = onOpenShizuku,
                onInstallShizuku = onInstallShizuku,
                onRequestTermuxPermission = onRequestTermuxPermission,
                onOpenAppPermissions = onOpenAppPermissions,
                onOpenTermuxSettings = onOpenTermuxSettings,
                onOpenTermux = onOpenTermux,
                onInstallTermux = onInstallTermux,
                onRefreshTermuxSetup = onRefreshTermuxSetup,
                onRefreshRootSetup = onRefreshRootSetup,
                onConfigureWithRoot = { openRootSetupProgress(SettingsPage.AgentMode) },
                onStopAgentModeDisplay = onStopAgentModeDisplay,
                onRefreshAgentModeDisplays = onRefreshAgentModeDisplays,
                onBack = { currentPage = SettingsPage.Hub.name },
            )

            SettingsPage.RootSetupProgress -> RootSetupProgressPage(
                rootSetupState = rootSetupState,
                termuxSetupState = termuxSetupState,
                agentModeAuthorizationEnabled = agentModeAuthorizationEnabledValue,
                agentModeAuthorizationMethod = agentModeAuthorizationMethodValue,
                agentModeAuthorizationState = agentModeAuthorizationState,
                onRunRootSetup = ::runRootSetupAgain,
                onBack = ::closeRootSetupProgress,
            )

            SettingsPage.Developer -> DeveloperSettingsPage(
                title = strings.developerSettings,
                onReplayFollowUpOnboarding = ::persistAndReplayFollowUpOnboarding,
                onImportAppData = onImportAppData,
                onExportAppData = onExportAppData,
                onExportLogs = onExportLogs,
                onClearDiagnostics = onClearDiagnostics,
                onForceUpdateCheckForTesting = onForceUpdateCheckForTesting,
                onBack = { currentPage = SettingsPage.Hub.name },
            )

            SettingsPage.About -> AboutPage(
                title = strings.about,
                appUpdate = appUpdate,
                onOpenWebsite = onOpenWebsite,
                onOpenPrivacyPolicy = onOpenPrivacyPolicy,
                onCheckForUpdates = onCheckForUpdates,
                onDownloadAndInstallUpdate = onDownloadAndInstallUpdate,
                onBack = { currentPage = SettingsPage.Hub.name },
            )
        }
    }
}

// -----------------------------------------------------------------------------
// Hub
// -----------------------------------------------------------------------------

@Composable
private fun SettingsHub(
    strings: LabStrings,
    generalSettingsSummary: String,
    activeProviderName: String,
    systemPromptSnippet: String,
    tavilyConfigured: Boolean,
    reliabilitySummary: String,
    enabledModelCount: Int,
    termuxReady: Boolean,
    agentModeReady: Boolean,
    skillCount: Int,
    mcpServerCount: Int,
    scheduledTaskCount: Int,
    onReplayOnboarding: () -> Unit,
    onNavigate: (SettingsPage) -> Unit,
    onBack: () -> Unit,
) {
    var topBarBodyHeightPx by remember { mutableIntStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val searchEntries = remember(
        strings,
        generalSettingsSummary,
        activeProviderName,
        systemPromptSnippet,
        tavilyConfigured,
        reliabilitySummary,
        termuxReady,
        skillCount,
        mcpServerCount,
        scheduledTaskCount,
    ) {
        settingsSearchEntries(
            strings = strings,
            generalSettingsSummary = generalSettingsSummary,
            activeProviderName = activeProviderName,
            systemPromptSnippet = systemPromptSnippet,
            tavilyConfigured = tavilyConfigured,
            reliabilitySummary = reliabilitySummary,
            termuxReady = termuxReady,
            skillCount = skillCount,
            mcpServerCount = mcpServerCount,
            scheduledTaskCount = scheduledTaskCount,
        )
    }
    val visibleSearchEntries = remember(searchEntries, searchQuery) {
        searchEntries
            .filter { entry ->
                settingsSearchMatches(
                    title = entry.title,
                    subtitle = entry.subtitle,
                    keywords = entry.keywords,
                    query = searchQuery,
                )
            }
            .take(8)
    }
    val density = LocalDensity.current
    val fallbackTopBarBodyHeight = with(density) {
        WindowInsets.statusBars.getTop(this).toDp() + 68.dp
    }
    val topBarBodyHeight = with(density) {
        if (topBarBodyHeightPx > 0) topBarBodyHeightPx.toDp() else fallbackTopBarBodyHeight
    }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = LabBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        LabScreenFrame(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = settingsContentTopPadding(topBarBodyHeight))
                    .padding(horizontal = 20.dp)
                    .imePadding()
                    .navigationBarsPadding(),
            ) {
                Spacer(Modifier.height(6.dp))
                SettingsStatusHero(
                    strings = strings,
                    activeProviderName = activeProviderName,
                    enabledModelCount = enabledModelCount,
                    termuxReady = termuxReady,
                    agentModeReady = agentModeReady,
                    skillCount = skillCount,
                    mcpServerCount = mcpServerCount,
                    scheduledTaskCount = scheduledTaskCount,
                )

                Spacer(Modifier.height(16.dp))

                SettingsSpotlightSearch(
                    query = searchQuery,
                    resultCount = visibleSearchEntries.size,
                    onQueryChange = { searchQuery = it },
                    onQuickQuery = { searchQuery = it },
                    onClear = { searchQuery = "" },
                )

                Spacer(Modifier.height(16.dp))

                if (searchQuery.isBlank()) {
                    SettingsGroupLabel(text = tr(strings, "Basics", "基础"))
                    SettingsCardGroup {
                        SettingsNavRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = strings.generalSettings,
                            subtitle = generalSettingsSummary.ifBlank { strings.generalSettingsHubHint },
                            onClick = { onNavigate(SettingsPage.General) },
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    SettingsGroupLabel(text = tr(strings, "Models and behavior", "模型与行为"))
                    SettingsCardGroup {
                        SettingsNavRow(
                            icon = Icons.Rounded.Cloud,
                            title = strings.modelProviders,
                            subtitle = activeProviderName,
                            onClick = { onNavigate(SettingsPage.Providers) },
                        )
                        CardDivider()
                        SettingsNavRow(
                            icon = Icons.Rounded.Person,
                            title = strings.personalization,
                            subtitle = systemPromptSnippet.ifBlank { strings.customInstructions },
                            onClick = { onNavigate(SettingsPage.Personalization) },
                        )
                        CardDivider()
                        SettingsNavRow(
                            icon = Icons.Rounded.Link,
                            title = strings.webTools,
                            subtitle = if (tavilyConfigured) {
                                strings.tavilyConfigured
                            } else {
                                strings.tavilyNotConfigured
                            },
                            onClick = { onNavigate(SettingsPage.WebTools) },
                        )
                        CardDivider()
                        SettingsNavRow(
                            icon = Icons.Rounded.Refresh,
                            title = strings.reliability,
                            subtitle = reliabilitySummary,
                            onClick = { onNavigate(SettingsPage.Reliability) },
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    SettingsGroupLabel(text = tr(strings, "Tools and environment", "工具与环境"))
                    SettingsCardGroup {
                        SettingsNavRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = tr(strings, "Runtime", "运行时"),
                            subtitle = tr(strings, "Unified action, session, observation", "统一动作、会话、观察"),
                            onClick = { onNavigate(SettingsPage.Runtime) },
                        )
                        CardDivider()
                        SettingsNavRow(
                            icon = Icons.Rounded.Extension,
                            title = strings.agentSkills,
                            subtitle = strings.skillCountSummary(skillCount),
                            onClick = { onNavigate(SettingsPage.Skills) },
                        )
                        CardDivider()
                        SettingsNavRow(
                            icon = Icons.Rounded.Code,
                            title = strings.mcpServers,
                            subtitle = strings.serverCountSummary(mcpServerCount),
                            onClick = { onNavigate(SettingsPage.McpServers) },
                        )
                        CardDivider()
                        SettingsNavRow(
                            icon = Icons.Rounded.Schedule,
                            title = tr(strings, "Scheduled Tasks", "定时任务"),
                            subtitle = if (scheduledTaskCount == 0) {
                                tr(strings, "No scheduled tasks", "暂无定时任务")
                            } else {
                                tr(strings, "$scheduledTaskCount configured", "已配置 $scheduledTaskCount 个")
                            },
                            onClick = { onNavigate(SettingsPage.ScheduledTasks) },
                        )
                        CardDivider()
                        SettingsNavRow(
                            icon = Icons.Rounded.Terminal,
                            title = strings.termux,
                            subtitle = if (termuxReady) strings.connected else strings.setupRequired,
                            onClick = { onNavigate(SettingsPage.Termux) },
                        )
                        CardDivider()
                        SettingsNavRow(
                            icon = LucideIcons.MousePointer2,
                            title = strings.agentMode,
                            subtitle = if (termuxReady) {
                                strings.agentModeSubtitle
                            } else {
                                tr(strings, "Requires Termux setup", "需要先配置 Termux")
                            },
                            enabled = termuxReady,
                            onClick = { onNavigate(SettingsPage.AgentMode) },
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    SettingsGroupLabel(text = tr(strings, "Maintenance", "维护"))
                    SettingsCardGroup {
                        SettingsNavRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = strings.getStartedTour,
                            subtitle = strings.getStartedTourSubtitle,
                            onClick = onReplayOnboarding,
                        )
                        CardDivider()
                        SettingsNavRow(
                            icon = Icons.Rounded.Code,
                            title = strings.developerSettings,
                            subtitle = strings.developerSettingsSubtitle,
                            onClick = { onNavigate(SettingsPage.Developer) },
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    SettingsCardGroup {
                        SettingsNavRow(
                            icon = Icons.Rounded.Info,
                            title = strings.about,
                            subtitle = "Release ${BuildConfig.VERSION_NAME}",
                            onClick = { onNavigate(SettingsPage.About) },
                        )
                    }
                } else {
                    SettingsSearchResults(
                        strings = strings,
                        entries = visibleSearchEntries,
                        onNavigate = { page ->
                            searchQuery = ""
                            onNavigate(page)
                        },
                    )
                }

                Spacer(Modifier.height(32.dp))
            }

            SettingsTopBarOverlay(
                modifier = Modifier.align(Alignment.TopCenter),
                title = strings.settings,
                onBack = onBack,
                onBodyHeightChanged = { topBarBodyHeightPx = it },
            )
        }
    }
}

@Composable
private fun SettingsSpotlightSearch(
    query: String,
    resultCount: Int,
    onQueryChange: (String) -> Unit,
    onQuickQuery: (String) -> Unit,
    onClear: () -> Unit,
) {
    val strings = rememberLabStrings()
    val isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese
    val helperText = when {
        query.isBlank() -> if (isChinese) "搜索设置、模型、工具、目标、SSH" else "Search settings, models, tools, Goal, SSH"
        resultCount == 0 -> if (isChinese) "没有匹配结果" else "No matches"
        else -> if (isChinese) "找到 $resultCount 项" else "$resultCount results"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(14.dp, RoundedCornerShape(26.dp), ambientColor = LabScrim.copy(alpha = 0.22f), spotColor = LabScrim.copy(alpha = 0.22f))
            .clip(RoundedCornerShape(26.dp))
            .background(LabSurface.copy(alpha = 0.96f))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(LabPrimary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = LabPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .weight(1f)
                    .settingsBringIntoViewOnFocus(),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = LabOnSurface,
                    fontWeight = FontWeight.Medium,
                ),
                cursorBrush = SolidColor(LabPrimary),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isBlank()) {
                            Text(
                                text = if (isChinese) "快速查找功能" else "Find a feature",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                color = LabOnSurfaceVariant.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            if (query.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(LabSurfaceHigh)
                        .labClickable(onClick = onClear),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = if (isChinese) "清除" else "Clear",
                        tint = LabOnSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        Text(
            text = helperText,
            style = MaterialTheme.typography.labelMedium,
            color = LabOnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (query.isBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SettingsSearchShortcutChip(
                    label = if (isChinese) "模型" else "Models",
                    query = if (isChinese) "模型" else "model",
                    onClick = onQuickQuery,
                )
                SettingsSearchShortcutChip(
                    label = if (isChinese) "环境" else "Control",
                    query = if (isChinese) "环境" else "control",
                    onClick = onQuickQuery,
                )
                SettingsSearchShortcutChip(
                    label = if (isChinese) "目标" else "Goal",
                    query = "goal",
                    onClick = onQuickQuery,
                )
                SettingsSearchShortcutChip(
                    label = "SSH",
                    query = "ssh",
                    onClick = onQuickQuery,
                )
                SettingsSearchShortcutChip(
                    label = if (isChinese) "日志" else "Logs",
                    query = if (isChinese) "日志" else "logs",
                    onClick = onQuickQuery,
                )
            }
        }
    }
}

@Composable
private fun SettingsSearchShortcutChip(
    label: String,
    query: String,
    onClick: (String) -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(LabSurfaceHigh.copy(alpha = 0.88f))
            .labClickable(pressedScale = 0.985f) { onClick(query) }
            .padding(horizontal = 11.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = LabOnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SettingsGroupLabel(
    text: String,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = LabOnSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun SettingsSearchResults(
    strings: LabStrings,
    entries: List<SettingsSearchEntry>,
    onNavigate: (SettingsPage) -> Unit,
) {
    if (entries.isEmpty()) {
        SettingsCardGroup {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "没有找到功能" else "No feature found",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = LabOnSurface,
                )
                Text(
                    text = if (strings.appLanguage == AppLanguage.SimplifiedChinese) {
                        "换个关键词，比如模型、SSH、目标、日志。"
                    } else {
                        "Try models, SSH, Goal, or logs."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                )
            }
        }
        return
    }

    SettingsCardGroup {
        entries.forEachIndexed { index, entry ->
            SettingsNavRow(
                icon = entry.icon,
                title = entry.title,
                subtitle = entry.subtitle,
                enabled = entry.enabled,
                onClick = { onNavigate(entry.page) },
            )
            if (index != entries.lastIndex) {
                CardDivider()
            }
        }
    }
}

@Composable
private fun SettingsStatusHero(
    strings: LabStrings,
    activeProviderName: String,
    enabledModelCount: Int,
    termuxReady: Boolean,
    agentModeReady: Boolean,
    skillCount: Int,
    mcpServerCount: Int,
    scheduledTaskCount: Int,
) {
    val isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(18.dp, RoundedCornerShape(28.dp), ambientColor = LabScrim, spotColor = LabScrim)
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(
                    colors = labBrandGradientColors()
                )
            )
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LabBrandMark(
                size = 46.dp,
                cornerRadius = 16.dp,
                glow = false,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isChinese) "Lab 控制台" else "Lab console",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = LabOnPrimary,
                )
                Text(
                    text = activeProviderName.ifBlank {
                        if (isChinese) "配置模型后即可开始" else "Configure a model to start"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnPrimary.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SettingsStatusPill(
                label = enabledModelCount.toString(),
                value = if (isChinese) "模型" else "Models",
                modifier = Modifier.weight(1f),
            )
            SettingsStatusPill(
                label = "$skillCount / $mcpServerCount",
                value = if (isChinese) "技能 / MCP" else "Skills / MCP",
                modifier = Modifier.weight(1f),
            )
            SettingsStatusPill(
                label = scheduledTaskCount.toString(),
                value = tr(strings, "Tasks", "任务"),
                modifier = Modifier.weight(1f),
            )
        }
        SettingsReadinessRail(
            steps = listOf(
                SettingsReadinessStep(
                    label = if (isChinese) "模型" else "Model",
                    active = enabledModelCount > 0,
                ),
                SettingsReadinessStep(
                    label = if (isChinese) "工具" else "Tools",
                    active = skillCount > 0 || mcpServerCount > 0,
                ),
                SettingsReadinessStep(
                    label = "Termux",
                    active = termuxReady,
                ),
                SettingsReadinessStep(
                    label = if (isChinese) "环境" else "Control",
                    active = agentModeReady,
                ),
            ),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SettingsCapabilityPill(
                label = if (isChinese) "目标可选" else "Goal opt-in",
                active = true,
            )
            SettingsCapabilityPill(
                label = if (isChinese) "流式输出" else "Streaming",
                active = enabledModelCount > 0,
            )
            SettingsCapabilityPill(
                label = "SSH",
                active = termuxReady,
            )
            SettingsCapabilityPill(
                label = if (isChinese) "图形控制" else "Control",
                active = agentModeReady,
            )
            SettingsCapabilityPill(
                label = "MCP",
                active = mcpServerCount > 0,
            )
            SettingsCapabilityPill(
                label = if (isChinese) "技能" else "Skills",
                active = skillCount > 0,
            )
        }
    }
}

private data class SettingsReadinessStep(
    val label: String,
    val active: Boolean,
)

@Composable
private fun SettingsReadinessRail(
    steps: List<SettingsReadinessStep>,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        steps.forEach { step ->
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (step.active) 7.dp else 5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(LabOnPrimary.copy(alpha = if (step.active) 0.92f else 0.22f)),
                )
                Text(
                    text = step.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = LabOnPrimary.copy(alpha = if (step.active) 0.92f else 0.54f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SettingsCapabilityPill(
    label: String,
    active: Boolean,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(LabOnPrimary.copy(alpha = if (active) 0.20f else 0.10f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(LabOnPrimary.copy(alpha = if (active) 0.96f else 0.42f)),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = LabOnPrimary.copy(alpha = if (active) 0.94f else 0.58f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SettingsStatusPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(LabOnPrimary.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = LabOnPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = LabOnPrimary.copy(alpha = 0.76f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private data class SettingsSearchEntry(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val keywords: List<String>,
    val page: SettingsPage,
    val enabled: Boolean = true,
)

internal fun settingsSearchMatches(
    title: String,
    subtitle: String,
    keywords: List<String>,
    query: String,
): Boolean {
    val normalizedQuery = query.settingsSearchNormalized()
    if (normalizedQuery.isBlank()) return false
    val haystack = (listOf(title, subtitle) + keywords)
        .joinToString(" ")
        .settingsSearchNormalized()
    return normalizedQuery
        .split(" ")
        .filter { it.isNotBlank() }
        .all { token -> haystack.contains(token) }
}

private fun String.settingsSearchNormalized(): String = lowercase(Locale.ROOT)
    .replace('_', ' ')
    .replace('-', ' ')
    .replace('/', ' ')
    .trim()

private fun settingsSearchEntries(
    strings: LabStrings,
    generalSettingsSummary: String,
    activeProviderName: String,
    systemPromptSnippet: String,
    tavilyConfigured: Boolean,
    reliabilitySummary: String,
    termuxReady: Boolean,
    skillCount: Int,
    mcpServerCount: Int,
    scheduledTaskCount: Int,
): List<SettingsSearchEntry> {
    val isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese
    return listOf(
        SettingsSearchEntry(
            icon = Icons.Rounded.AutoAwesome,
            title = strings.generalSettings,
            subtitle = generalSettingsSummary.ifBlank { strings.generalSettingsHubHint },
            keywords = listOf("general", "language", "theme", "中文", "语言", "主题"),
            page = SettingsPage.General,
        ),
        SettingsSearchEntry(
            icon = Icons.Rounded.Cloud,
            title = strings.modelProviders,
            subtitle = activeProviderName,
            keywords = listOf("provider", "model", "api", "key", "openai", "anthropic", "gemini", "grok", "deepseek", "anyrouter", "模型", "接口", "提供商"),
            page = SettingsPage.Providers,
        ),
        SettingsSearchEntry(
            icon = Icons.Rounded.Cloud,
            title = tr(strings, "Default models", "默认模型"),
            subtitle = tr(strings, "Choose chat, title, naming, and compacting models", "选择聊天、标题、命名与压缩模型"),
            keywords = listOf("default", "chat", "title", "naming", "compact", "默认", "聊天", "命名", "压缩"),
            page = SettingsPage.DefaultModels,
        ),
        SettingsSearchEntry(
            icon = Icons.Rounded.Person,
            title = strings.personalization,
            subtitle = systemPromptSnippet.ifBlank { strings.customInstructions },
            keywords = listOf("prompt", "instruction", "custom", "personal", "指令", "提示词", "个性化"),
            page = SettingsPage.Personalization,
        ),
        SettingsSearchEntry(
            icon = Icons.Rounded.Link,
            title = strings.webTools,
            subtitle = if (tavilyConfigured) strings.tavilyConfigured else strings.tavilyNotConfigured,
            keywords = listOf("web", "search", "tavily", "browser", "联网", "搜索"),
            page = SettingsPage.WebTools,
        ),
        SettingsSearchEntry(
            icon = Icons.Rounded.Refresh,
            title = strings.reliability,
            subtitle = reliabilitySummary,
            keywords = listOf("reconnect", "background", "notification", "recover", "稳定", "重连", "后台", "通知"),
            page = SettingsPage.Reliability,
        ),
        SettingsSearchEntry(
            icon = Icons.Rounded.AutoAwesome,
            title = tr(strings, "Runtime", "运行时"),
            subtitle = tr(strings, "Unified action, session, observation", "统一动作、会话、观察"),
            keywords = listOf("runtime", "driver", "live", "observation", "action", "session", "gui", "web", "tty", "ssh", "运行时", "驱动", "实时", "观察"),
            page = SettingsPage.Runtime,
        ),
        SettingsSearchEntry(
            icon = Icons.Rounded.Extension,
            title = strings.agentSkills,
            subtitle = strings.skillCountSummary(skillCount),
            keywords = listOf("skill", "tool", "extension", "工具", "技能", "扩展"),
            page = SettingsPage.Skills,
        ),
        SettingsSearchEntry(
            icon = Icons.Rounded.Code,
            title = strings.mcpServers,
            subtitle = strings.serverCountSummary(mcpServerCount),
            keywords = listOf("mcp", "server", "stdio", "http", "服务器"),
            page = SettingsPage.McpServers,
        ),
        SettingsSearchEntry(
            icon = Icons.Rounded.Schedule,
            title = tr(strings, "Scheduled Tasks", "定时任务"),
            subtitle = if (scheduledTaskCount == 0) {
                tr(strings, "No scheduled tasks", "暂无定时任务")
            } else {
                tr(strings, "$scheduledTaskCount configured", "已配置 $scheduledTaskCount 个")
            },
            keywords = listOf("schedule", "task", "time", "cron", "计划", "定时", "任务", "时间"),
            page = SettingsPage.ScheduledTasks,
        ),
        SettingsSearchEntry(
            icon = Icons.Rounded.Terminal,
            title = strings.termux,
            subtitle = if (termuxReady) strings.connected else strings.setupRequired,
            keywords = listOf("termux", "shell", "bash", "permission", "workspace", "终端", "权限", "工作区"),
            page = SettingsPage.Termux,
        ),
        SettingsSearchEntry(
            icon = LucideIcons.MousePointer2,
            title = strings.agentMode,
            subtitle = if (termuxReady) strings.agentModeSubtitle else tr(strings, "Requires Termux setup", "需要先配置 Termux"),
            keywords = listOf("agent", "goal", "screen", "display", "ssh", "remote", "代理", "目标", "屏幕", "远程"),
            page = SettingsPage.AgentMode,
            enabled = termuxReady,
        ),
        SettingsSearchEntry(
            icon = Icons.Rounded.Code,
            title = strings.developerSettings,
            subtitle = strings.developerSettingsSubtitle,
            keywords = listOf("developer", "debug", "logs", "export", "diagnostic", "开发者", "调试", "日志", "诊断"),
            page = SettingsPage.Developer,
        ),
        SettingsSearchEntry(
            icon = Icons.Rounded.Info,
            title = strings.about,
            subtitle = if (isChinese) "版本与链接" else "Version and links",
            keywords = listOf("about", "version", "privacy", "website", "关于", "版本", "隐私"),
            page = SettingsPage.About,
        ),
    )
}

// -----------------------------------------------------------------------------
// Providers List Page (Multi-Provider)
// -----------------------------------------------------------------------------

@Composable
private fun GeneralSettingsPage(
    strings: LabStrings,
    selectedLanguage: AppLanguage,
    onLanguageSelected: (AppLanguage) -> Unit,
    selectedThemeMode: AppThemeMode,
    onThemeModeSelected: (AppThemeMode) -> Unit,
    onBack: () -> Unit,
) {
    SubPageScaffold(title = strings.generalSettings, onBack = onBack) {
        SettingsCardGroup {
            Text(
                text = strings.language,
                style = MaterialTheme.typography.titleMedium,
                color = LabOnSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = strings.languageDescription,
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppLanguage.entries.forEach { option ->
                    SettingsChoiceRow(
                        title = strings.languageDisplayName(option),
                        subtitle = if (option == AppLanguage.English) {
                            "English interface"
                        } else {
                            "Simplified Chinese interface"
                        },
                        selected = option == selectedLanguage,
                        onClick = { onLanguageSelected(option) },
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        SettingsCardGroup {
            Text(
                text = strings.theme,
                style = MaterialTheme.typography.titleMedium,
                color = LabOnSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = strings.themeDescription,
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppThemeMode.entries.forEach { option ->
                    SettingsChoiceRow(
                        title = strings.themeDisplayName(option),
                        subtitle = if (option == AppThemeMode.Light) {
                            strings.lightThemeSubtitle
                        } else {
                            strings.darkThemeSubtitle
                        },
                        selected = option == selectedThemeMode,
                        onClick = { onThemeModeSelected(option) },
                    )
                }
            }
        }
    }
}

@Composable
private fun GeneralSettingsPageV2(
    strings: LabStrings,
    selectedLanguage: AppLanguage,
    onLanguageSelected: (AppLanguage) -> Unit,
    selectedThemeMode: AppThemeMode,
    onThemeModeSelected: (AppThemeMode) -> Unit,
    onBack: () -> Unit,
) {
    SubPageScaffold(title = strings.generalSettings, onBack = onBack) {
        SettingsCardGroup {
            SelectionDropdownField(
                label = strings.language,
                supportingText = strings.languageDescription,
                selectedLabel = strings.languageDisplayName(selectedLanguage),
                options = AppLanguage.entries.map { option ->
                    SelectionOption(
                        key = option.storageValue,
                        title = strings.languageDisplayName(option),
                        subtitle = if (option == AppLanguage.English) {
                            "English interface"
                        } else {
                            "Simplified Chinese interface"
                        },
                        selected = option == selectedLanguage,
                        onClick = { onLanguageSelected(option) },
                    )
                },
            )
        }

        Spacer(Modifier.height(16.dp))

        SettingsCardGroup {
            SelectionDropdownField(
                label = strings.theme,
                supportingText = strings.themeDescription,
                selectedLabel = strings.themeDisplayName(selectedThemeMode),
                options = AppThemeMode.entries.map { option ->
                    SelectionOption(
                        key = option.storageValue,
                        title = strings.themeDisplayName(option),
                        subtitle = strings.themeSubtitle(option),
                        selected = option == selectedThemeMode,
                        onClick = { onThemeModeSelected(option) },
                    )
                },
            )
        }
    }
}

@Composable
private fun TermuxEnvironmentVariablesSection(
    variables: List<TermuxEnvironmentVariable>,
    onVariablesChanged: (List<TermuxEnvironmentVariable>) -> Unit,
) {
    val strings = rememberLabStrings()
    SettingsCardGroup {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = tr(strings, "Environment variables", "环境变量"),
                style = MaterialTheme.typography.titleMedium,
                color = LabOnSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = tr(
                    strings,
                    "Injected into every Termux bash command, for example HTTP_PROXY or HTTPS_PROXY.",
                    "每次运行 Termux bash 命令时都会注入，例如 HTTP_PROXY 或 HTTPS_PROXY。",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))

            val rows = if (variables.isEmpty()) {
                listOf(TermuxEnvironmentVariable("", ""))
            } else {
                variables
            }
            fun commitRows(updatedRows: List<TermuxEnvironmentVariable>) {
                onVariablesChanged(
                    updatedRows.filter { it.name.isNotBlank() || it.value.isNotBlank() }
                )
            }
            rows.forEachIndexed { index, variable ->
                var nameValue by rememberSaveable(index, variable.name, stateSaver = TextFieldValue.Saver) {
                    mutableStateOf(TextFieldValue(variable.name))
                }
                var valueValue by rememberSaveable(index, variable.value, stateSaver = TextFieldValue.Saver) {
                    mutableStateOf(TextFieldValue(variable.value))
                }
                fun commitRow(name: String = nameValue.text, value: String = valueValue.text) {
                    val updated = rows.toMutableList()
                    updated[index] = TermuxEnvironmentVariable(name, value)
                    commitRows(updated)
                }

                LabTextField(
                    label = tr(strings, "Name", "名称"),
                    value = nameValue,
                    onValueChange = {
                        nameValue = it
                        commitRow(name = it.text)
                    },
                )
                LabTextField(
                    label = tr(strings, "Value", "值"),
                    value = valueValue,
                    onValueChange = {
                        valueValue = it
                        commitRow(value = it.text)
                    },
                )
                if (variable.name.isNotBlank() || variable.value.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    SettingsSubtleActionButton(
                        label = tr(strings, "Remove variable", "删除变量"),
                        onClick = {
                            commitRows(rows.filterIndexed { rowIndex, _ -> rowIndex != index })
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            SettingsSubtleActionButton(
                label = tr(strings, "Add variable", "添加变量"),
                onClick = { onVariablesChanged(variables + TermuxEnvironmentVariable("", "")) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ProvidersListPage(
    providerConfigs: List<LlmProviderConfig>,
    onSetProviderEnabled: (String, Boolean) -> Unit,
    onOpenDefaultModels: () -> Unit,
    onEdit: (String) -> Unit,
    onRemove: (String) -> Unit,
    onAddNew: () -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    SubPageScaffold(
        title = strings.modelProviders,
        onBack = onBack,
        trailingIcon = Icons.Rounded.Add,
        onTrailingAction = onAddNew,
    ) {
        if (providerConfigs.isEmpty()) {
            SettingsCardGroup {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        tr(strings, "No providers configured", "未配置模型提供方"),
                        style = MaterialTheme.typography.titleMedium,
                        color = LabOnSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tr(strings, "Add a provider to connect to an LLM API.", "添加提供方以连接大语言模型接口。"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = LabOnSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    SettingsActionButton(
                        label = tr(strings, "Add Provider", "添加提供方"),
                        onClick = onAddNew,
                    )
                }
            }
        } else {
            providerConfigs.forEach { config ->
                ProviderCard(
                    config = config,
                    onEnabledChange = { enabled -> onSetProviderEnabled(config.id, enabled) },
                    onEdit = { onEdit(config.id) },
                    onRemove = { onRemove(config.id) },
                )
                Spacer(Modifier.height(12.dp))
            }
        }

        Spacer(Modifier.height(8.dp))
        SettingsCardGroup {
            SettingsNavRow(
                icon = Icons.Rounded.AutoAwesome,
                title = tr(strings, "Default Models", "默认模型"),
                subtitle = tr(strings, "Choose dedicated defaults for chat, titles, naming, and compaction.", "为聊天、标题、命名和压缩分别设置默认模型。"),
                onClick = onOpenDefaultModels,
            )
        }
    }
}

@Composable
private fun DefaultModelsPage(
    modelOptions: List<ProviderModelOption>,
    defaultChatModelKey: String,
    defaultTitleModelKey: String,
    defaultNamingModelKey: String,
    defaultCompactingModelKey: String,
    onOpenDefaultChatModel: () -> Unit,
    onOpenDefaultTitleModel: () -> Unit,
    onOpenDefaultNamingModel: () -> Unit,
    onOpenDefaultCompactingModel: () -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    val automaticChatLabel = modelOptions.findModelOption(
        modelOptions.resolveAutomaticModelKey(AutomaticModelPurpose.Chat)
    )?.fullLabel
    val automaticTitleLabel = modelOptions.findModelOption(
        modelOptions.resolveAutomaticModelKey(AutomaticModelPurpose.Title)
            .ifBlank { modelOptions.resolveAutomaticModelKey(AutomaticModelPurpose.Chat) }
    )?.fullLabel
    val automaticNamingLabel = modelOptions.findModelOption(
        modelOptions.resolveAutomaticModelKey(AutomaticModelPurpose.Naming)
            .ifBlank { modelOptions.resolveAutomaticModelKey(AutomaticModelPurpose.Chat) }
    )?.fullLabel
    val automaticCompactingLabel = modelOptions.findModelOption(
        modelOptions.resolveAutomaticModelKey(AutomaticModelPurpose.Compacting)
            .ifBlank { modelOptions.resolveAutomaticModelKey(AutomaticModelPurpose.Chat) }
    )?.fullLabel
    SubPageScaffold(
        title = tr(strings, "Default Models", "默认模型"),
        onBack = onBack,
    ) {
        SettingsCardGroup {
            SettingsNavRow(
                icon = Icons.Rounded.AutoAwesome,
                title = tr(strings, "Default Chat Model", "默认聊天模型"),
                subtitle = if (defaultChatModelKey.isBlank()) {
                    automaticChatLabel?.let { tr(strings, "Automatic · $it", "自动选择 · $it") }
                        ?: tr(strings, "Automatic", "自动选择")
                } else {
                    modelOptions.findModelOption(defaultChatModelKey)?.fullLabel.orEmpty()
                },
                onClick = onOpenDefaultChatModel,
            )
            CardDivider()
            SettingsNavRow(
                icon = Icons.Rounded.Edit,
                title = tr(strings, "Default Title Model", "默认标题模型"),
                subtitle = if (defaultTitleModelKey.isBlank()) {
                    automaticTitleLabel?.let { tr(strings, "Automatic · $it", "自动选择 · $it") }
                        ?: tr(strings, "Automatic", "自动选择")
                } else {
                    modelOptions.findModelOption(defaultTitleModelKey)?.fullLabel.orEmpty()
                },
                onClick = onOpenDefaultTitleModel,
            )
            CardDivider()
            SettingsNavRow(
                icon = Icons.Rounded.Person,
                title = tr(strings, "Default Naming Model", "默认命名模型"),
                subtitle = if (defaultNamingModelKey.isBlank()) {
                    automaticNamingLabel?.let { tr(strings, "Automatic · $it", "自动选择 · $it") }
                        ?: tr(strings, "Automatic", "自动选择")
                } else {
                    modelOptions.findModelOption(defaultNamingModelKey)?.fullLabel.orEmpty()
                },
                onClick = onOpenDefaultNamingModel,
            )
            CardDivider()
            SettingsNavRow(
                icon = Icons.Rounded.AutoAwesome,
                title = tr(strings, "Default Compacting Model", "默认压缩模型"),
                subtitle = if (defaultCompactingModelKey.isBlank()) {
                    automaticCompactingLabel?.let { tr(strings, "Automatic · $it", "自动选择 · $it") }
                        ?: tr(strings, "Automatic", "自动选择")
                } else {
                    modelOptions.findModelOption(defaultCompactingModelKey)?.fullLabel.orEmpty()
                },
                onClick = onOpenDefaultCompactingModel,
            )
        }
    }
}

@Composable
private fun ProviderCard(
    config: LlmProviderConfig,
    onEnabledChange: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    val strings = rememberLabStrings()
    val availableModels = config.availableModels()
    val enabledModels = config.enabledModels()
    val isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese
    val providerIcon = when (config.providerType) {
        LlmProvider.AnyRouter -> Icons.Rounded.AutoAwesome
        LlmProvider.CodexCli -> Icons.Rounded.Terminal
        LlmProvider.VertexExpress -> Icons.Rounded.Cloud
        LlmProvider.AnthropicMessages -> LucideIcons.MousePointer2
        LlmProvider.OpenAiResponses,
        LlmProvider.OpenAiCompatible,
        LlmProvider.DeepSeekChat,
        LlmProvider.GrokChat -> Icons.Rounded.Code
    }
    val activeLabel = if (config.isEnabled) {
        if (isChinese) "已启用" else "Active"
    } else {
        if (isChinese) "未启用" else "Off"
    }
    val modelCountLabel = if (isChinese) {
        "${enabledModels.size}/${availableModels.size} 模型"
    } else {
        "${enabledModels.size}/${availableModels.size} models"
    }
    val modelPreview = enabledModels.take(2).joinToString(" · ").ifBlank {
        if (isChinese) "未选择模型" else "No model selected"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(28.dp), ambientColor = LabScrim.copy(alpha = 0.24f), spotColor = LabScrim.copy(alpha = 0.24f))
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        if (config.isEnabled) LabPrimary.copy(alpha = 0.14f) else LabSurface.copy(alpha = 0.98f),
                        LabSurfaceHigh.copy(alpha = 0.96f),
                    )
                )
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                LabPrimary.copy(alpha = if (config.isEnabled) 0.28f else 0.13f),
                                LabSurface.copy(alpha = 0.92f),
                            )
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = providerIcon,
                    contentDescription = null,
                    tint = if (config.isEnabled) LabPrimary else LabOnSurfaceVariant,
                    modifier = Modifier.size(23.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = config.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = LabOnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${config.providerType.displayName} · ${config.providerId}",
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            LabSwitch(
                checked = config.isEnabled,
                onCheckedChange = onEnabledChange,
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ProviderInfoPill(
                label = activeLabel,
                active = config.isEnabled,
            )
            ProviderInfoPill(
                label = modelCountLabel,
                active = enabledModels.isNotEmpty(),
            )
        }

        Text(
            text = modelPreview,
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ProviderCardAction(
                label = tr(strings, "Edit", "编辑"),
                icon = Icons.Rounded.Edit,
                onClick = onEdit,
                modifier = Modifier.weight(1f),
            )
            ProviderCardAction(
                label = tr(strings, "Remove", "移除"),
                icon = Icons.Rounded.Delete,
                onClick = onRemove,
                modifier = Modifier.weight(1f),
                destructive = true,
            )
        }
    }
}

@Composable
private fun ProviderInfoPill(
    label: String,
    active: Boolean,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (active) {
                    LabPrimary.copy(alpha = 0.13f)
                } else {
                    LabOnSurfaceVariant.copy(alpha = 0.08f)
                }
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (active) LabPrimary else LabOnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProviderCardAction(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (destructive) {
                    LabErrorContainer.copy(alpha = 0.82f)
                } else {
                    LabSurface.copy(alpha = 0.82f)
                }
            )
            .labClickable(
                haptic = if (destructive) LabHaptic.Reject else LabHaptic.Tap,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (destructive) LabError else LabOnSurfaceVariant,
            modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = if (destructive) LabError else LabOnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ModelSelectionListPage(
    title: String,
    subtitle: String,
    selectedKey: String,
    options: List<ProviderModelOption>,
    automaticLabel: String,
    automaticSubtitle: String,
    onSelected: (String) -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    val selectedOption = options.findModelOption(selectedKey)
    val isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese

    SubPageScaffold(
        title = title,
        onBack = onBack,
    ) {
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = LabOnSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))

        if (options.isEmpty()) {
            SettingsCardGroup {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = tr(strings, "No enabled models available", "没有可用的已启用模型"),
                        style = MaterialTheme.typography.titleMedium,
                        color = LabOnSurface,
                    )
                    Text(
                        text = tr(strings, "Enable at least one provider model first, then return here to choose a default.", "请先启用至少一个提供方模型，然后再回来选择默认模型。"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = LabOnSurfaceVariant,
                    )
                }
            }
            return@SubPageScaffold
        }

        SettingsCardGroup {
            ModelSelectionListRow(
                title = automaticLabel,
                subtitle = automaticSubtitle,
                detail = selectedOption?.parameterSummaryLabel(isChinese).orEmpty(),
                selected = selectedOption == null,
                onClick = { onSelected("") },
            )
            options.forEach { option ->
                CardDivider()
                ModelSelectionListRow(
                    title = option.fullLabel,
                    subtitle = option.providerName,
                    detail = listOf(
                        option.routeSummaryLabel(isChinese),
                        option.parameterSummaryLabel(isChinese),
                    ).joinToString("\n"),
                    selected = option.key == selectedOption?.key,
                    onClick = { onSelected(option.key) },
                )
            }
        }
    }
}

@Composable
private fun ModelSelectionListRow(
    title: String,
    subtitle: String,
    detail: String = "",
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) LabBackground.copy(alpha = 0.9f) else Color.Transparent)
            .labClickable(haptic = LabHaptic.Confirm, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = LabOnSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = LabOnSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant.copy(alpha = 0.82f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = null,
            tint = if (selected) LabPrimary else Color.Transparent,
            modifier = Modifier.size(22.dp),
        )
    }
}

// -----------------------------------------------------------------------------
// Provider Edit Page (Add/Edit)
// -----------------------------------------------------------------------------

@Composable
private fun ProviderEditPage(
    existingConfig: LlmProviderConfig?,
    existingProviderIds: Set<String>,
    isFetchingModels: Boolean,
    onSave: (LlmProviderConfig) -> Unit,
    onFetchModels: (LlmProviderConfig, (List<String>, List<ModelCapability>) -> Unit) -> Unit,
    onTestModelRoute: (LlmProviderConfig, (String) -> Unit) -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    val isNew = existingConfig == null
    val formState = rememberProviderFormState(existingConfig)

    SubPageScaffold(
        title = if (isNew) tr(strings, "Add Provider", "添加提供方") else tr(strings, "Edit Provider", "编辑提供方"),
        onBack = onBack,
        trailingIcon = Icons.Rounded.Check,
        trailingEnabled = formState.isValid(existingProviderIds),
        onTrailingAction = {
            onSave(formState.buildConfig())
            onBack()
        },
    ) {
        ProviderConfigurationForm(
            state = formState,
            existingProviderIds = existingProviderIds,
            isFetchingModels = isFetchingModels,
            onFetchModels = onFetchModels,
            onTestModelRoute = onTestModelRoute,
        )
    }
}
// -----------------------------------------------------------------------------
// Personalization sub-page
// -----------------------------------------------------------------------------

@Composable
private fun PersonalizationPage(
    title: String,
    provider: LlmProvider,
    baseUrl: String,
    modelId: String,
    openAiChatInstructionRole: OpenAiChatInstructionRole,
    modelOptions: List<ProviderModelOption>,
    systemPromptValue: TextFieldValue,
    onSystemPromptChanged: (TextFieldValue) -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    val activeRouteModelIds = remember(provider, baseUrl, modelOptions) {
        modelOptions
            .filter { option ->
                option.providerType == provider &&
                    option.baseUrl.trim().equals(baseUrl.trim(), ignoreCase = true)
            }
            .map { option -> option.modelId }
            .distinct()
    }
    val routePreview = remember(provider, baseUrl, modelId, openAiChatInstructionRole, activeRouteModelIds) {
        buildSystemInstructionRoutePreview(
            provider = provider,
            baseUrl = baseUrl,
            modelId = modelId,
            openAiChatInstructionRole = openAiChatInstructionRole,
            availableModelIds = activeRouteModelIds,
        )
    }
    val enabledRoutePreviews = remember(modelOptions) {
        buildSystemInstructionRoutePreviews(modelOptions)
    }
    var dynamicPlaceholderNow by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            dynamicPlaceholderNow = ZonedDateTime.now()
        }
    }
    val dynamicPlaceholderValues = remember(dynamicPlaceholderNow) {
        LabSystemInstructions.dynamicPlaceholderValues(dynamicPlaceholderNow)
    }
    SubPageScaffold(
        title = title,
        onBack = onBack,
        trailingIcon = Icons.Rounded.Check,
        onTrailingAction = onBack,
    ) {
        SettingsCardGroup {
            LabTextField(
                label = strings.customInstructions,
                value = systemPromptValue,
                onValueChange = onSystemPromptChanged,
                minLines = 8,
            )
        }

        Spacer(Modifier.height(12.dp))

        SettingsCardGroup {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = tr(strings, "Instruction interface", "指令接口"),
                    style = MaterialTheme.typography.titleMedium,
                    color = LabOnSurface,
                )
                Text(
                    text = tr(
                        strings,
                        "What you type above is sent through the selected model's standard system-instruction field. Blank content is not sent.",
                        "上方内容会通过当前模型支持的标准系统指令字段发送；留空则不发送。",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                )
                SystemInstructionRouteRow(
                    label = tr(strings, "Provider", "提供方"),
                    value = routePreview.providerName,
                )
                SystemInstructionRouteRow(
                    label = tr(strings, "Model", "模型"),
                    value = routePreview.modelId,
                )
                val routeText = routePreview.localizedRouteText(strings)
                if (routeText.isNotBlank()) {
                    SystemInstructionRouteRow(
                        label = tr(strings, "Route", "路由"),
                        value = routeText,
                    )
                }
                SystemInstructionRouteRow(
                    label = tr(strings, "Field", "字段"),
                    value = routePreview.fieldName,
                )
                SystemInstructionRouteRow(
                    label = tr(strings, "Payload", "载荷"),
                    value = routePreview.payloadShape,
                )
                SystemInstructionRouteRow(
                    label = tr(strings, "Protocol", "协议"),
                    value = routePreview.wireProtocol,
                )
                SystemInstructionRouteRow(
                    label = tr(strings, "Request", "请求"),
                    value = routePreview.requestEndpoint,
                )
                SystemInstructionRouteRow(
                    label = tr(strings, "Stream", "流式"),
                    value = routePreview.streamEndpoint,
                )
                SystemInstructionRouteRow(
                    label = tr(strings, "Storage", "存储"),
                    value = routePreview.storageName,
                )
                if (enabledRoutePreviews.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tr(strings, "Enabled model routes", "已启用模型路由"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = LabOnSurface,
                    )
                    enabledRoutePreviews.take(SystemInstructionRoutePreviewLimit).forEach { preview ->
                        SystemInstructionRouteRow(
                            label = "${preview.providerName}/${preview.modelId}",
                            value = "${preview.fieldName} · ${preview.payloadShape} · ${preview.wireProtocol}",
                        )
                    }
                    val hiddenCount = enabledRoutePreviews.size - SystemInstructionRoutePreviewLimit
                    if (hiddenCount > 0) {
                        Text(
                            text = tr(
                                strings,
                                "+$hiddenCount more routes follow the same standard mapping.",
                                "还有 $hiddenCount 条路由按同样标准映射。",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = LabOnSurfaceVariant,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        SettingsCardGroup {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = tr(strings, "Dynamic values", "动态值"),
                    style = MaterialTheme.typography.titleMedium,
                    color = LabOnSurface,
                )
                Text(
                    text = tr(
                        strings,
                        "These placeholders are resolved at send time, so time values stay fresh instead of being written as static text.",
                        "这些占位符会在发送时实时解析，时间信息不会作为静态文本写死。",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                )
                dynamicPlaceholderValues.forEach { placeholder ->
                    SystemInstructionRouteRow(
                        label = "{{${placeholder.name}}}",
                        value = placeholder.value,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = tr(
                strings,
                "Saved with Android Keystore AES-GCM and included in model requests so the selected provider can follow them.",
                "使用 Android Keystore AES-GCM 保存，并随模型请求发送，确保所选提供方可执行这些指令。",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = tr(
                strings,
                "Supports {{current_datetime}}, {{utc_datetime}}, {{current_date}}, {{current_time}}, {{timezone}}, {{unix_timestamp}}, and {{unix_timestamp_ms}}.",
                "支持 {{current_datetime}}、{{utc_datetime}}、{{current_date}}、{{current_time}}、{{timezone}}、{{unix_timestamp}} 和 {{unix_timestamp_ms}}。",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

internal data class SystemInstructionRoutePreview(
    val providerName: String,
    val configuredModelId: String,
    val modelId: String,
    val routingReason: String,
    val routeText: String,
    val fieldName: String,
    val payloadShape: String,
    val wireProtocol: String,
    val requestEndpoint: String,
    val streamEndpoint: String,
    val storageName: String,
)

private const val SystemInstructionRoutePreviewLimit = 8

internal fun buildSystemInstructionRoutePreview(
    provider: LlmProvider,
    baseUrl: String,
    modelId: String,
    openAiChatInstructionRole: OpenAiChatInstructionRole = OpenAiChatInstructionRole.Auto,
    availableModelIds: List<String> = emptyList(),
): SystemInstructionRoutePreview {
    val route = LabSystemInstructions.interfaceRouteFor(
        settings = AppSettings(
            provider = provider,
            baseUrl = baseUrl.trim().ifBlank { provider.defaultBaseUrl },
            modelId = modelId,
            openAiChatInstructionRole = openAiChatInstructionRole,
        ),
        availableModelIds = availableModelIds,
    )
    return SystemInstructionRoutePreview(
        providerName = provider.displayName,
        configuredModelId = route.configuredModelId,
        modelId = route.effectiveModelId,
        routingReason = route.routingReason,
        routeText = systemInstructionRouteText(route, isChinese = false),
        fieldName = route.systemInstructionField,
        payloadShape = route.systemInstructionPayloadShape,
        wireProtocol = route.wireProtocol,
        requestEndpoint = route.requestEndpoint,
        streamEndpoint = route.streamEndpoint,
        storageName = "Android Keystore AES-GCM",
    )
}

private fun SystemInstructionRoutePreview.localizedRouteText(strings: LabStrings): String =
    systemInstructionRouteText(
        configuredModelId = configuredModelId,
        effectiveModelId = modelId,
        routingReason = routingReason,
        isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese,
    )

private fun systemInstructionRouteText(
    route: LabModelInterfaceRoute,
    isChinese: Boolean,
): String = systemInstructionRouteText(
    configuredModelId = route.configuredModelId,
    effectiveModelId = route.effectiveModelId,
    routingReason = route.routingReason,
    isChinese = isChinese,
)

private fun systemInstructionRouteText(
    configuredModelId: String,
    effectiveModelId: String,
    routingReason: String,
    isChinese: Boolean,
): String {
    if (configuredModelId.isBlank()) return ""
    if (configuredModelId == effectiveModelId && routingReason == "direct") return ""
    return "$configuredModelId → $effectiveModelId · ${modelRouteReasonLabel(routingReason, isChinese)}"
}

private fun systemInstructionRouteText(route: LabModelInterfaceRoute): String {
    if (route.configuredModelId.isBlank()) return ""
    if (route.configuredModelId == route.effectiveModelId && route.routingReason == "direct") return ""
    return systemInstructionRouteText(route, isChinese = false)
}

internal fun buildSystemInstructionRoutePreviews(
    modelOptions: List<ProviderModelOption>,
): List<SystemInstructionRoutePreview> = modelOptions
    .map { option ->
        buildSystemInstructionRoutePreview(
            provider = option.providerType,
            baseUrl = option.baseUrl,
            modelId = option.modelId,
            openAiChatInstructionRole = option.openAiChatInstructionRole,
            availableModelIds = listOf(option.modelId),
        ).copy(providerName = option.providerId.ifBlank { option.providerName })
    }
    .distinctBy { preview ->
        listOf(
            preview.providerName,
            preview.modelId,
            preview.fieldName,
            preview.wireProtocol,
            preview.requestEndpoint,
        ).joinToString("|")
    }

@Composable
private fun SystemInstructionRouteRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(LabSurfaceHigh.copy(alpha = 0.72f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = LabOnSurfaceVariant,
            modifier = Modifier.weight(0.38f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = LabOnSurface,
            modifier = Modifier.weight(0.62f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// -----------------------------------------------------------------------------
// Skills List Page (Refactored)
// -----------------------------------------------------------------------------

@Composable
private fun ReliabilityPage(
    title: String,
    llmInactivityReconnectTimeoutValue: TextFieldValue,
    onLlmInactivityReconnectTimeoutChanged: (TextFieldValue) -> Unit,
    keepTasksRunningInBackground: Boolean,
    onKeepTasksRunningInBackgroundChanged: (Boolean) -> Unit,
    notifyOnTaskCompletion: Boolean,
    onNotifyOnTaskCompletionChanged: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    SubPageScaffold(
        title = title,
        onBack = onBack,
        trailingIcon = Icons.Rounded.Check,
        onTrailingAction = onBack,
    ) {
        Text(
            text = tr(strings, "Multitasking", "后台运行"),
            style = MaterialTheme.typography.labelLarge,
            color = LabOnSurface,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Spacer(Modifier.height(8.dp))

        SettingsCardGroup {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SettingsToggleRow(
                    title = tr(strings, "Keep tasks running in background", "保持任务后台运行"),
                    subtitle = tr(strings, "Uses an Android foreground service so active chats can keep working after you leave Lab.", "使用 Android 前台服务，让活动聊天在你离开 Lab 后继续运行。"),
                    checked = keepTasksRunningInBackground,
                    onCheckedChange = onKeepTasksRunningInBackgroundChanged,
                )
                Spacer(Modifier.height(4.dp))
                SettingsToggleRow(
                    title = tr(strings, "Notify when background tasks finish", "后台任务结束时通知"),
                    subtitle = tr(strings, "Shows a completion alert when a run ends while Lab is not on screen.", "当 Lab 不在屏幕上且运行结束时显示完成提醒。"),
                    checked = notifyOnTaskCompletion,
                    onCheckedChange = onNotifyOnTaskCompletionChanged,
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = tr(strings, "Reconnect", "重连"),
            style = MaterialTheme.typography.labelLarge,
            color = LabOnSurface,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Spacer(Modifier.height(8.dp))

        SettingsCardGroup {
            LabTextField(
                label = tr(strings, "Reconnect after idle seconds", "空闲多少秒后重连"),
                value = llmInactivityReconnectTimeoutValue,
                onValueChange = {
                    val digitsOnly = it.text.filter(Char::isDigit)
                    onLlmInactivityReconnectTimeoutChanged(
                        it.copy(
                            text = digitsOnly,
                            selection = androidx.compose.ui.text.TextRange(digitsOnly.length),
                        )
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = tr(strings, "If a request produces no response activity at all for this many seconds, Lab cancels that attempt and reconnects with backoff. Range: 30-3600 seconds.", "如果请求在指定秒数内没有任何响应活动，Lab 会取消该次尝试并按退避策略重连。范围：30-3600 秒。"),
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun WebToolsPage(
    title: String,
    tavilyApiKeyValue: TextFieldValue,
    onTavilyApiKeyChanged: (TextFieldValue) -> Unit,
    tavilyBaseUrlValue: TextFieldValue,
    onTavilyBaseUrlChanged: (TextFieldValue) -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    SubPageScaffold(
        title = title,
        onBack = onBack,
        trailingIcon = Icons.Rounded.Check,
        onTrailingAction = onBack,
    ) {
        SettingsCardGroup {
            LabTextField(
                label = tr(strings, "Tavily API Key", "Tavily API 密钥"),
                value = tavilyApiKeyValue,
                onValueChange = onTavilyApiKeyChanged,
            )
            CardDivider()
            LabTextField(
                label = tr(strings, "Tavily Base URL", "Tavily 基础地址"),
                value = tavilyBaseUrlValue,
                onValueChange = onTavilyBaseUrlChanged,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = tr(strings, "fetch_web_url works without extra setup. tavily_search uses this API key and Base URL; leave the URL blank to use the official Tavily endpoint.", "fetch_web_url 无需额外配置。tavily_search 使用这里的接口密钥和基础地址；留空则使用 Tavily 官方端点。"),
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun SkillsListPage(
    title: String,
    installedSkills: List<lab.app.data.InstalledSkill>,
    onToggleSkillEnabled: (String, Boolean) -> Unit,
    onRemoveSkill: (String) -> Unit,
    onAddNew: () -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    SubPageScaffold(
        title = title,
        onBack = onBack,
        trailingIcon = Icons.Rounded.Add,
        onTrailingAction = onAddNew,
    ) {
        Text(
            text = tr(strings, "Keep only the skills Lab should use.", "仅保留 Lab 可用的技能。"),
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        Spacer(Modifier.height(16.dp))

        if (installedSkills.isEmpty()) {
            SettingsCardGroup {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        tr(strings, "No skills installed", "未安装技能"),
                        style = MaterialTheme.typography.titleMedium,
                        color = LabOnSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tr(strings, "Import skills from a folder, zip, or remote URL.", "从文件夹、压缩包或远程地址导入技能。"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = LabOnSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    SettingsActionButton(
                        label = tr(strings, "Add Skill", "添加技能"),
                        onClick = onAddNew,
                    )
                }
            }
        } else {
            installedSkills.forEach { skill ->
                SkillCard(
                    skill = skill,
                    onToggleEnabled = { enabled -> onToggleSkillEnabled(skill.id, enabled) },
                    onRemove = { onRemoveSkill(skill.id) },
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun SkillCard(
    skill: lab.app.data.InstalledSkill,
    onToggleEnabled: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    val strings = rememberLabStrings()
    var expanded by rememberSaveable(skill.id) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(LabSurfaceHigh)
            .animateContentSize()
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = skill.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = LabOnSurface,
                )
                if (skill.description.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = skill.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = LabOnSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                ActionPreviewPill(label = skill.quickActionLabel())
            }
            IconButton(onClick = { expanded = !expanded }, modifier = Modifier.size(36.dp)) {
                Icon(
                    if (expanded) Icons.Rounded.ArrowDropDown else Icons.AutoMirrored.Rounded.ArrowForwardIos,
                    contentDescription = if (expanded) tr(strings, "Collapse", "收起") else tr(strings, "Expand", "展开"),
                    tint = LabOnSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = tr(strings, "Remove", "移除"),
                    tint = LabError,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        SettingsToggleRow(
            title = "",
            subtitle = "",
            checked = skill.isEnabled,
            onCheckedChange = onToggleEnabled,
        )
        if (expanded) {
            Spacer(Modifier.height(14.dp))
            Spacer(Modifier.height(14.dp))
            DetailLine(tr(strings, "Skill ID", "技能 ID"), skill.id)
            DetailLine(tr(strings, "Files", "文件"), "${skill.resourceEntries.size}")
            DetailLine(tr(strings, "Allowed tools", "允许的工具"), skill.allowedTools.ifEmpty { listOf(tr(strings, "Any", "任意")) }.joinToString(", "))
            if (skill.compatibility.isNotBlank()) {
                DetailLine(tr(strings, "Compatibility", "兼容性"), skill.compatibility)
            }
            if (skill.source.label.isNotBlank()) {
                DetailLine(tr(strings, "Source", "来源"), skill.source.label)
            }
            DetailLine(tr(strings, "Path", "路径"), skill.skillRootPath)
        }
    }
}

// -----------------------------------------------------------------------------
// Add Skill Page
// -----------------------------------------------------------------------------

@Composable
private fun AddSkillPage(
    title: String,
    onImportSkillFolder: () -> Unit,
    onImportSkillZip: ((Boolean) -> Unit) -> Unit,
    onInstallSkillUrl: (String, (Boolean) -> Unit) -> Unit,
    onBack: () -> Unit,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var skillUrlValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(""))
    }
    var isInstalling by remember { mutableStateOf(false) }
    val strings = rememberLabStrings()

    val tabOptions = listOf(
        tr(strings, "Folder", "文件夹"),
        "Zip",
        "URL",
    )

    SubPageScaffold(title = title, onBack = onBack) {
        Text(
            text = tr(strings, "Import skills from folder, zip, or URL.", "从文件夹、压缩包或地址导入技能。"),
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        Spacer(Modifier.height(16.dp))

        // Segmented button row
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            tabOptions.forEachIndexed { index, label ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = tabOptions.size),
                    onClick = { selectedTab = index },
                    selected = selectedTab == index,
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = LabPrimary,
                        activeContentColor = LabOnPrimary,
                        inactiveContainerColor = LabSurfaceHigh,
                        inactiveContentColor = LabOnSurface,
                    ),
                ) {
                    Text(label)
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        when (selectedTab) {
            0 -> {
                // Folder import
                SettingsCardGroup {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = LabOnSurfaceVariant,
                            modifier = Modifier.size(48.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            tr(strings, "Select a folder containing SKILL.md", "选择包含 SKILL.md 的文件夹"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = LabOnSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                        SettingsActionButton(
                            label = tr(strings, "Choose Folder", "选择文件夹"),
                            onClick = {
                                onImportSkillFolder()
                                // Will navigate back via callback on success
                            },
                        )
                    }
                }
            }

            1 -> {
                // Zip import
                SettingsCardGroup {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = LabOnSurfaceVariant,
                            modifier = Modifier.size(48.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            tr(strings, "Select a .zip file containing SKILL.md", "选择包含 SKILL.md 的 .zip 文件"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = LabOnSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                        SettingsActionButton(
                            label = tr(strings, "Choose Zip", "选择 Zip"),
                            onClick = {
                                onImportSkillZip {}
                            },
                        )
                    }
                }
            }

            2 -> {
                // URL import
                SettingsCardGroup {
                    LabTextField(
                        label = tr(strings, "Remote skill URL", "远程技能 URL"),
                        value = skillUrlValue,
                        onValueChange = { skillUrlValue = it },
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = tr(strings, "GitHub and zip links are supported.", "支持 GitHub 和压缩包链接。"),
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )

                Spacer(Modifier.height(16.dp))

                if (isInstalling) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = LabPrimary,
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(tr(strings, "Installing...", "安装中..."), color = LabOnSurfaceVariant)
                    }
                } else {
                    SettingsActionButton(
                        label = tr(strings, "Install from URL", "从 URL 安装"),
                        onClick = {
                            if (skillUrlValue.text.isNotBlank()) {
                                isInstalling = true
                                onInstallSkillUrl(skillUrlValue.text) { success ->
                                    isInstalling = false
                                    if (success) {
                                        skillUrlValue = TextFieldValue("")
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// MCP Servers List Page (Refactored)
// -----------------------------------------------------------------------------

@Composable
private fun McpServersListPage(
    title: String,
    mcpServers: List<lab.app.data.McpServerConfig>,
    onToggleMcpServerEnabled: (String, Boolean) -> Unit,
    onRemoveMcpServer: (String) -> Unit,
    onTestMcpServer: (String, McpServerTestOperation, (String) -> Unit) -> Unit,
    onEdit: (String) -> Unit,
    onAddNew: () -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    var testResultText by rememberSaveable { mutableStateOf("") }
    SubPageScaffold(
        title = title,
        onBack = onBack,
        trailingIcon = Icons.Rounded.Add,
        onTrailingAction = onAddNew,
    ) {
        Text(
            text = tr(strings, "Manage MCP servers, inspect each transport config, and keep only the connections you want active.", "管理 MCP 服务器，检查传输配置，并仅保留需要启用的连接。"),
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        Spacer(Modifier.height(16.dp))

        if (mcpServers.isEmpty()) {
            SettingsCardGroup {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        tr(strings, "No MCP servers", "没有 MCP 服务器"),
                        style = MaterialTheme.typography.titleMedium,
                        color = LabOnSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tr(strings, "Add HTTP or stdio servers to extend capabilities.", "添加 HTTP 或标准输入输出服务器来扩展能力。"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = LabOnSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    SettingsActionButton(
                        label = tr(strings, "Add Server", "添加服务器"),
                        onClick = onAddNew,
                    )
                }
            }
        } else {
            mcpServers.forEach { server ->
                McpServerCard(
                    server = server,
                    onToggleEnabled = { enabled -> onToggleMcpServerEnabled(server.id, enabled) },
                    onEdit = { onEdit(server.id) },
                    onRemove = { onRemoveMcpServer(server.id) },
                    onTest = { operation ->
                        onTestMcpServer(server.id, operation) { result ->
                            testResultText = result
                        }
                    },
                )
                Spacer(Modifier.height(12.dp))
            }
            if (testResultText.isNotBlank()) {
                SettingsCardGroup {
                    Text(
                        text = testResultText,
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = LabOnSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun McpServerCard(
    server: lab.app.data.McpServerConfig,
    onToggleEnabled: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onTest: (McpServerTestOperation) -> Unit,
) {
    val strings = rememberLabStrings()
    var expanded by rememberSaveable(server.id) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(LabSurfaceHigh)
            .animateContentSize()
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = server.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = LabOnSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = server.transport.transportType.storageValue.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = LabOnSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                ActionPreviewPill(label = server.quickActionLabel())
            }
            IconButton(onClick = { expanded = !expanded }, modifier = Modifier.size(36.dp)) {
                Icon(
                    if (expanded) Icons.Rounded.ArrowDropDown else Icons.AutoMirrored.Rounded.ArrowForwardIos,
                    contentDescription = if (expanded) tr(strings, "Collapse", "收起") else tr(strings, "Expand", "展开"),
                    tint = LabOnSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = tr(strings, "Edit", "编辑"),
                    tint = LabOnSurface,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = tr(strings, "Remove", "移除"),
                    tint = LabError,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        SettingsToggleRow(
            title = "",
            subtitle = "",
            checked = server.isEnabled,
            onCheckedChange = onToggleEnabled,
        )
        if (expanded) {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsSubtleActionButton(
                    label = tr(strings, "Tools", "工具"),
                    onClick = { onTest(McpServerTestOperation.ListTools) },
                    modifier = Modifier.weight(1f),
                )
                SettingsSubtleActionButton(
                    label = tr(strings, "Resources", "资源"),
                    onClick = { onTest(McpServerTestOperation.ListResources) },
                    modifier = Modifier.weight(1f),
                )
                SettingsSubtleActionButton(
                    label = tr(strings, "Prompts", "提示词"),
                    onClick = { onTest(McpServerTestOperation.ListPrompts) },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(14.dp))
            DetailLine(tr(strings, "Server ID", "服务器 ID"), server.id)
            DetailLine(tr(strings, "Quick action", "快捷操作"), server.quickActionLabel())
            DetailLine(tr(strings, "Transport", "传输方式"), server.transport.transportType.storageValue.uppercase())
            when (val transport = server.transport) {
                is lab.app.data.McpTransportConfig.StreamableHttp -> {
                    DetailLine("URL", transport.url)
                    DetailLine(tr(strings, "Headers", "请求头"), transport.headers.size.toString())
                }

                is lab.app.data.McpTransportConfig.StdIo -> {
                    DetailLine(tr(strings, "Command", "命令"), transport.command)
                    if (transport.workingDirectory.isNotBlank()) {
                        DetailLine(tr(strings, "Working dir", "工作目录"), transport.workingDirectory)
                    }
                    DetailLine(tr(strings, "Environment", "环境变量"), transport.environment.size.toString())
                }
            }
            DetailLine(tr(strings, "Connect timeout", "连接超时"), mcpTimeoutDisplay(server.connectTimeoutMillis))
            DetailLine(tr(strings, "Request timeout", "请求超时"), mcpTimeoutDisplay(server.requestTimeoutMillis))
        }
    }
}

// -----------------------------------------------------------------------------
// Scheduled Tasks
// -----------------------------------------------------------------------------

@Composable
private fun ScheduledTasksPage(
    tasks: List<ScheduledTask>,
    onToggleEnabled: (String, Boolean) -> Unit,
    onRemove: (String) -> Unit,
    onEdit: (String) -> Unit,
    onAddNew: () -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    SubPageScaffold(
        title = tr(strings, "Scheduled Tasks", "定时任务"),
        onBack = onBack,
        trailingIcon = Icons.Rounded.Add,
        onTrailingAction = onAddNew,
    ) {
        Text(
            text = tr(
                strings,
                "Lab wakes at the next matching time and runs the task prompt as an automated Agent turn.",
                "Lab 会在匹配时间唤起，并把任务提示词作为一次自动智能体运行。",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Spacer(Modifier.height(16.dp))

        if (tasks.isEmpty()) {
            SettingsCardGroup {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = tr(strings, "No scheduled tasks", "暂无定时任务"),
                        style = MaterialTheme.typography.titleMedium,
                        color = LabOnSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = tr(strings, "Create one manually, or ask the Agent to create one with its scheduling tool.", "可以手动创建，也可以让智能体通过定时任务工具创建。"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = LabOnSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    SettingsActionButton(
                        label = tr(strings, "Add Task", "新建任务"),
                        onClick = onAddNew,
                    )
                }
            }
        } else {
            tasks.sortedWith(compareBy<ScheduledTask> { it.nextRunAtMillis ?: Long.MAX_VALUE }.thenBy { it.name })
                .forEach { task ->
                    ScheduledTaskCard(
                        task = task,
                        onToggleEnabled = { enabled -> onToggleEnabled(task.id, enabled) },
                        onEdit = { onEdit(task.id) },
                        onRemove = { onRemove(task.id) },
                    )
                    Spacer(Modifier.height(12.dp))
                }
        }
    }
}

@Composable
private fun ScheduledTaskCard(
    task: ScheduledTask,
    onToggleEnabled: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    val strings = rememberLabStrings()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(LabSurfaceHigh)
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = LabOnSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = task.schedule.summary(),
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                )
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = strings.editMessage,
                    tint = LabOnSurface,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = strings.delete,
                    tint = LabError,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = task.prompt.take(160),
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurface,
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.nextRunAtMillis?.formatScheduledTaskTime()
                        ?.let { tr(strings, "Next run: $it", "下次运行：$it") }
                        ?: tr(strings, "No next run scheduled", "未安排下次运行"),
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                )
                Text(
                    text = if (task.createdBy == ScheduledTaskCreator.Agent) {
                        tr(strings, "Created by Agent", "由智能体创建")
                    } else {
                        tr(strings, "Created manually", "手动创建")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = LabOnSurfaceVariant,
                )
            }
            Switch(
                checked = task.isEnabled,
                onCheckedChange = onToggleEnabled,
            )
        }
    }
}

@Composable
private fun ScheduledTaskEditPage(
    existingTask: ScheduledTask?,
    onSave: (String, String, ScheduledTaskSchedule, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    val existingInterval = existingTask?.schedule as? ScheduledTaskSchedule.Interval
    val existingDaily = existingTask?.schedule as? ScheduledTaskSchedule.Daily
    val existingWeekly = existingTask?.schedule as? ScheduledTaskSchedule.Weekly
    var nameValue by rememberSaveable(existingTask?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(existingTask?.name.orEmpty()))
    }
    var promptValue by rememberSaveable(existingTask?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(existingTask?.prompt.orEmpty()))
    }
    var enabledValue by rememberSaveable(existingTask?.id) {
        mutableStateOf(existingTask?.isEnabled ?: true)
    }
    var scheduleMode by rememberSaveable(existingTask?.id) {
        mutableIntStateOf(
            when (existingTask?.schedule) {
                is ScheduledTaskSchedule.Daily -> 1
                is ScheduledTaskSchedule.Weekly -> 2
                else -> 0
            }
        )
    }
    var intervalMinutesValue by rememberSaveable(existingTask?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(((existingInterval?.intervalMillis ?: 60L * 60L * 1000L) / 60_000L).toString()))
    }
    var activeStartValue by rememberSaveable(existingTask?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(existingInterval?.activeStartMinuteOfDay?.let(::formatTaskMinute).orEmpty()))
    }
    var activeEndValue by rememberSaveable(existingTask?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(existingInterval?.activeEndMinuteOfDay?.let(::formatTaskMinute).orEmpty()))
    }
    var dailyTimesValue by rememberSaveable(existingTask?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(existingDaily?.timesMinutesOfDay?.joinToString(",") { formatTaskMinute(it) } ?: "09:00"))
    }
    var weeklyDaysValue by rememberSaveable(existingTask?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(existingWeekly?.daysOfWeek?.joinToString(",") ?: "1"))
    }
    var weeklyTimeValue by rememberSaveable(existingTask?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(existingWeekly?.minuteOfDay?.let(::formatTaskMinute) ?: "09:00"))
    }

    fun buildSchedule(): ScheduledTaskSchedule? = when (scheduleMode) {
        0 -> ScheduledTaskSchedule.Interval(
            intervalMillis = (intervalMinutesValue.text.trim().toLongOrNull() ?: 60L).coerceAtLeast(1L) * 60_000L,
            activeStartMinuteOfDay = parseTaskMinute(activeStartValue.text),
            activeEndMinuteOfDay = parseTaskMinute(activeEndValue.text),
        )
        1 -> parseTaskTimes(dailyTimesValue.text).takeIf { it.isNotEmpty() }?.let { times ->
            ScheduledTaskSchedule.Daily(timesMinutesOfDay = times)
        }
        else -> {
            val days = parseTaskDays(weeklyDaysValue.text)
            val time = parseTaskMinute(weeklyTimeValue.text)
            if (days.isEmpty() || time == null) null else ScheduledTaskSchedule.Weekly(days, time)
        }
    }

    SubPageScaffold(
        title = if (existingTask == null) {
            tr(strings, "Add Scheduled Task", "新建定时任务")
        } else {
            tr(strings, "Edit Scheduled Task", "编辑定时任务")
        },
        onBack = onBack,
        trailingIcon = Icons.Rounded.Check,
        trailingEnabled = nameValue.text.isNotBlank() && promptValue.text.isNotBlank(),
        onTrailingAction = {
            buildSchedule()?.let { schedule ->
                onSave(nameValue.text, promptValue.text, schedule, enabledValue)
            }
        },
    ) {
        SettingsCardGroup {
            LabTextField(
                label = tr(strings, "Name", "名称"),
                value = nameValue,
                onValueChange = { nameValue = it },
            )
            CardDivider()
            LabTextField(
                label = tr(strings, "Prompt", "提示词"),
                value = promptValue,
                minLines = 4,
                onValueChange = { promptValue = it },
            )
        }
        Spacer(Modifier.height(16.dp))
        SettingsCardGroup {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SettingsToggleRow(
                    title = tr(strings, "Enabled", "启用"),
                    subtitle = tr(strings, "Disabled tasks stay saved but do not wake Lab.", "关闭后任务仍会保存，但不会唤起 Lab。"),
                    checked = enabledValue,
                    onCheckedChange = { enabledValue = it },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            listOf(
                tr(strings, "Interval", "间隔"),
                tr(strings, "Daily", "每天"),
                tr(strings, "Weekly", "每周"),
            ).forEachIndexed { index, label ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = 3),
                    onClick = { scheduleMode = index },
                    selected = scheduleMode == index,
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = LabPrimary,
                        activeContentColor = LabOnPrimary,
                        inactiveContainerColor = LabSurfaceHigh,
                        inactiveContentColor = LabOnSurface,
                    ),
                ) {
                    Text(label)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        SettingsCardGroup {
            when (scheduleMode) {
                0 -> {
                    LabTextField(
                        label = tr(strings, "Every N minutes", "每隔多少分钟"),
                        value = intervalMinutesValue,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        onValueChange = { intervalMinutesValue = it.copy(text = it.text.filter(Char::isDigit)) },
                    )
                    CardDivider()
                    LabTextField(
                        label = tr(strings, "Active start HH:mm", "开始时间 HH:mm"),
                        value = activeStartValue,
                        onValueChange = { activeStartValue = it },
                    )
                    CardDivider()
                    LabTextField(
                        label = tr(strings, "Active end HH:mm", "结束时间 HH:mm"),
                        value = activeEndValue,
                        onValueChange = { activeEndValue = it },
                    )
                }
                1 -> LabTextField(
                    label = tr(strings, "Times HH:mm, comma separated", "时间 HH:mm，用逗号分隔"),
                    value = dailyTimesValue,
                    onValueChange = { dailyTimesValue = it },
                )
                else -> {
                    LabTextField(
                        label = tr(strings, "Days 1-7 or mon,tue", "星期 1-7 或 mon,tue"),
                        value = weeklyDaysValue,
                        onValueChange = { weeklyDaysValue = it },
                    )
                    CardDivider()
                    LabTextField(
                        label = tr(strings, "Time HH:mm", "时间 HH:mm"),
                        value = weeklyTimeValue,
                        onValueChange = { weeklyTimeValue = it },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = tr(
                strings,
                "Interval windows are optional. Leave start and end blank to run all day.",
                "间隔任务的时间窗口是可选的。开始和结束留空则全天运行。",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

// -----------------------------------------------------------------------------
// Add MCP Server Page
// -----------------------------------------------------------------------------

private fun mcpTimeoutSecondsText(timeoutMillis: Long): String =
    ((timeoutMillis.coerceAtLeast(1L) + 999L) / 1_000L).toString()

private fun mcpTimeoutDisplay(timeoutMillis: Long): String =
    if (timeoutMillis % 1_000L == 0L) {
        "${timeoutMillis / 1_000L} s"
    } else {
        "$timeoutMillis ms"
    }

@Composable
private fun AddMcpServerPage(
    title: String,
    existingServer: lab.app.data.McpServerConfig?,
    onSaveHttpMcpServer: (String?, String, String, String, String, String) -> Unit,
    onSaveStdIoMcpServer: (String?, String, String, String, String, String, String, String) -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    val isEditing = existingServer != null
    val existingHttpTransport = existingServer?.transport as? lab.app.data.McpTransportConfig.StreamableHttp
    val existingStdIoTransport = existingServer?.transport as? lab.app.data.McpTransportConfig.StdIo
    var selectedTab by rememberSaveable(existingServer?.id) {
        mutableIntStateOf(if (existingStdIoTransport != null) 1 else 0)
    }

    var httpServerNameValue by rememberSaveable(existingServer?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(existingServer?.displayName.orEmpty()))
    }
    var httpServerUrlValue by rememberSaveable(existingServer?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(existingHttpTransport?.url.orEmpty()))
    }
    var httpHeadersValue by rememberSaveable(existingServer?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(
            TextFieldValue(
                existingHttpTransport?.headers
                    ?.joinToString("\n") { header -> "${header.key}=${header.value}" }
                    .orEmpty()
            )
        )
    }

    var stdioServerNameValue by rememberSaveable(existingServer?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(existingServer?.displayName.orEmpty()))
    }
    var stdioCommandValue by rememberSaveable(existingServer?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(existingStdIoTransport?.command.orEmpty()))
    }
    var stdioArgumentsValue by rememberSaveable(existingServer?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(existingStdIoTransport?.arguments?.joinToString(" ").orEmpty()))
    }
    var stdioWorkingDirectoryValue by rememberSaveable(existingServer?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(existingStdIoTransport?.workingDirectory.orEmpty()))
    }
    var stdioEnvValue by rememberSaveable(existingServer?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(
            TextFieldValue(
                existingStdIoTransport?.environment
                    ?.joinToString("\n") { env -> "${env.key}=${env.value}" }
                    .orEmpty()
            )
        )
    }
    var connectTimeoutSecondsValue by rememberSaveable(existingServer?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(
            TextFieldValue(
                mcpTimeoutSecondsText(
                    existingServer?.connectTimeoutMillis ?: DefaultMcpConnectTimeoutMillis,
                )
            )
        )
    }
    var requestTimeoutSecondsValue by rememberSaveable(existingServer?.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(
            TextFieldValue(
                mcpTimeoutSecondsText(
                    existingServer?.requestTimeoutMillis ?: DefaultMcpRequestTimeoutMillis,
                )
            )
        )
    }

    val tabOptions = listOf("HTTP", tr(strings, "Stdio", "标准输入输出"))

    SubPageScaffold(title = title, onBack = onBack) {
        Text(
            text = if (isEditing) {
                tr(strings, "Update the transport config and quick action source for this MCP server.", "更新此 MCP 服务器的传输配置和快捷操作来源。")
            } else {
                tr(strings, "Add an HTTP server for remote APIs or a stdio server for local Termux processes.", "添加 HTTP 服务器连接远程接口，或添加标准输入输出服务器连接本地 Termux 进程。")
            },
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        Spacer(Modifier.height(16.dp))

        // Segmented button row
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            tabOptions.forEachIndexed { index, label ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = tabOptions.size),
                    onClick = { selectedTab = index },
                    selected = selectedTab == index,
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = LabPrimary,
                        activeContentColor = LabOnPrimary,
                        inactiveContainerColor = LabSurfaceHigh,
                        inactiveContentColor = LabOnSurface,
                    ),
                ) {
                    Text(label)
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        when (selectedTab) {
            0 -> {
                // HTTP server
                SettingsCardGroup {
                    LabTextField(tr(strings, "Server name", "服务器名称"), httpServerNameValue) { httpServerNameValue = it }
                    CardDivider()
                    LabTextField(tr(strings, "Server URL", "服务器 URL"), httpServerUrlValue) { httpServerUrlValue = it }
                    CardDivider()
                    LabTextField(tr(strings, "Headers", "请求头"), httpHeadersValue, minLines = 2) { httpHeadersValue = it }
                    CardDivider()
                    LabTextField(
                        label = tr(strings, "Connect timeout seconds", "连接超时秒数"),
                        value = connectTimeoutSecondsValue,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    ) { connectTimeoutSecondsValue = it }
                    CardDivider()
                    LabTextField(
                        label = tr(strings, "Request timeout seconds", "请求超时秒数"),
                        value = requestTimeoutSecondsValue,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    ) { requestTimeoutSecondsValue = it }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    tr(
                        strings,
                        "Optional headers, one KEY=VALUE per line. Timeout range: $McpTimeoutSecondsRangeLabel seconds.",
                        "可选请求头，每行一个 KEY=VALUE。超时范围：$McpTimeoutSecondsRangeLabel 秒。",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Spacer(Modifier.height(16.dp))
                SettingsActionButton(
                    label = if (isEditing) tr(strings, "Save HTTP Server", "保存 HTTP 服务器") else tr(strings, "Add HTTP Server", "添加 HTTP 服务器"),
                    onClick = {
                        if (httpServerNameValue.text.isNotBlank() && httpServerUrlValue.text.isNotBlank()) {
                            onSaveHttpMcpServer(
                                existingServer?.id,
                                httpServerNameValue.text,
                                httpServerUrlValue.text,
                                httpHeadersValue.text,
                                connectTimeoutSecondsValue.text,
                                requestTimeoutSecondsValue.text,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            1 -> {
                // Stdio server
                SettingsCardGroup {
                    LabTextField(tr(strings, "Server name", "服务器名称"), stdioServerNameValue) { stdioServerNameValue = it }
                    CardDivider()
                    LabTextField(tr(strings, "Command", "命令"), stdioCommandValue, minLines = 2) { stdioCommandValue = it }
                    CardDivider()
                    LabTextField(tr(strings, "Arguments", "参数"), stdioArgumentsValue, minLines = 2) { stdioArgumentsValue = it }
                    CardDivider()
                    LabTextField(tr(strings, "Working directory", "工作目录"), stdioWorkingDirectoryValue) { stdioWorkingDirectoryValue = it }
                    CardDivider()
                    LabTextField(tr(strings, "Environment", "环境变量"), stdioEnvValue, minLines = 2) { stdioEnvValue = it }
                    CardDivider()
                    LabTextField(
                        label = tr(strings, "Connect timeout seconds", "连接超时秒数"),
                        value = connectTimeoutSecondsValue,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    ) { connectTimeoutSecondsValue = it }
                    CardDivider()
                    LabTextField(
                        label = tr(strings, "Request timeout seconds", "请求超时秒数"),
                        value = requestTimeoutSecondsValue,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    ) { requestTimeoutSecondsValue = it }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    tr(
                        strings,
                        "Optional environment variables, one KEY=VALUE per line. Timeout range: $McpTimeoutSecondsRangeLabel seconds.",
                        "可选环境变量，每行一个 KEY=VALUE。超时范围：$McpTimeoutSecondsRangeLabel 秒。",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Spacer(Modifier.height(16.dp))
                SettingsActionButton(
                    label = if (isEditing) tr(strings, "Save Stdio Server", "保存标准输入输出服务器") else tr(strings, "Add Stdio Server", "添加标准输入输出服务器"),
                    onClick = {
                        if (stdioServerNameValue.text.isNotBlank() && stdioCommandValue.text.isNotBlank()) {
                            onSaveStdIoMcpServer(
                                existingServer?.id,
                                stdioServerNameValue.text,
                                stdioCommandValue.text,
                                stdioArgumentsValue.text,
                                stdioWorkingDirectoryValue.text,
                                stdioEnvValue.text,
                                connectTimeoutSecondsValue.text,
                                requestTimeoutSecondsValue.text,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------
// Raw Agent Runtime
// -----------------------------------------------------------------------------

@Composable
private fun RawAgentRuntimeSettingsPage(
    title: String,
    provider: LlmProvider,
    modelId: String,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    val driverStatuses = runtimeDriverStatuses(
        strings = strings,
        provider = provider,
        modelId = modelId,
    )
    SubPageScaffold(
        title = title,
        onBack = onBack,
    ) {
        RuntimeOverviewPanel(
            strings = strings,
            statuses = driverStatuses,
        )

        Spacer(Modifier.height(16.dp))

        RuntimeDriverSection(
            strings = strings,
            statuses = driverStatuses,
        )

        Spacer(Modifier.height(16.dp))

        RuntimeWorkflowSection(
            strings = strings,
        )

        Spacer(Modifier.height(16.dp))

        RuntimePhaseSection(
            strings = strings,
            phase = RawAgentRuntimePhase.Phase1,
            tools = RawAgentRuntimeStandard.phaseOneTools,
        )

        Spacer(Modifier.height(16.dp))

        RuntimePhaseSection(
            strings = strings,
            phase = RawAgentRuntimePhase.Phase2,
            tools = RawAgentRuntimeStandard.minimumTools.filter { it.phase == RawAgentRuntimePhase.Phase2 },
        )

        Spacer(Modifier.height(16.dp))

        RuntimeContractSection(strings)
    }
}

@Composable
private fun RuntimeOverviewPanel(
    strings: LabStrings,
    statuses: List<RuntimeDriverStatus>,
) {
    val readyDrivers = statuses.count { it.ready }
    val driverCount = statuses.size
    val surfaceCount = RawAgentRuntimeSurface.entries.size
    SettingsCardGroup {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr(strings, "Runtime", "运行时"),
                        style = MaterialTheme.typography.titleLarge,
                        color = LabOnSurface,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = tr(
                            strings,
                            "GUI, WEB and TTY run inside Lab.",
                            "图形、网页、终端内置运行。",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = LabOnSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(12.dp))
                RuntimeStatePill(
                    label = tr(strings, "Ready", "就绪"),
                    value = "$readyDrivers/$driverCount",
                    color = if (readyDrivers == driverCount) LabSuccess else LabWarning,
                    containerColor = if (readyDrivers == driverCount) LabSuccessContainer else LabWarningContainer,
                )
            }

            Spacer(Modifier.height(14.dp))

            RuntimeMetricGrid(
                strings = strings,
                phaseOneCount = RawAgentRuntimeStandard.phaseOneTools.size,
                minimumCount = RawAgentRuntimeStandard.minimumTools.size,
                allCount = RawAgentRuntimeTool.entries.size,
                surfaceCount = surfaceCount,
            )

            Spacer(Modifier.height(14.dp))

            RuntimeFlowRail(strings)
        }
    }
}

@Composable
private fun RuntimeMetricGrid(
    strings: LabStrings,
    phaseOneCount: Int,
    minimumCount: Int,
    allCount: Int,
    surfaceCount: Int,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RuntimeMetricTile(
                label = tr(strings, "Phase 1", "一阶段"),
                value = phaseOneCount.toString(),
                color = LabPrimary,
                containerColor = LabPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            RuntimeMetricTile(
                label = tr(strings, "Minimum", "最小集"),
                value = minimumCount.toString(),
                color = LabSecondary,
                containerColor = LabSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RuntimeMetricTile(
                label = tr(strings, "All tools", "全工具"),
                value = allCount.toString(),
                color = LabInfo,
                containerColor = LabInfoContainer,
                modifier = Modifier.weight(1f),
            )
            RuntimeMetricTile(
                label = tr(strings, "Surfaces", "通道"),
                value = surfaceCount.toString(),
                color = LabSuccess,
                containerColor = LabSuccessContainer,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun RuntimeMetricTile(
    label: String,
    value: String,
    color: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(containerColor.copy(alpha = 0.76f))
            .padding(horizontal = 13.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = LabOnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
private fun RuntimeStatePill(
    label: String,
    value: String,
    color: Color,
    containerColor: Color,
) {
    Column(
        modifier = Modifier
            .widthIn(min = 82.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(containerColor.copy(alpha = 0.78f))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = color,
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = LabOnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuntimeFlowRail(strings: LabStrings) {
    val steps = listOf(
        tr(strings, "User", "用户"),
        tr(strings, "Loop", "循环"),
        tr(strings, "Model", "模型"),
        tr(strings, "Action", "动作"),
        tr(strings, "Driver", "驱动"),
        tr(strings, "Observation", "观察"),
        tr(strings, "Result", "结果"),
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        steps.forEachIndexed { index, step ->
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(LabSurfaceHigh)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(19.dp)
                        .clip(CircleShape)
                        .background(LabPrimary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = (index + 1).toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = LabPrimary,
                        maxLines = 1,
                    )
                }
                Text(
                    text = step,
                    style = MaterialTheme.typography.labelMedium,
                    color = LabOnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RuntimeDriverSection(
    strings: LabStrings,
    statuses: List<RuntimeDriverStatus>,
) {
    SettingsCardGroup {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            RuntimeSectionHeader(
                title = tr(strings, "Drivers", "驱动"),
                subtitle = tr(strings, "Built in first. Remote adapters are optional.", "内置优先，远端适配可选。"),
            )
            statuses.forEachIndexed { index, status ->
                RuntimeDriverRow(status)
                if (index < statuses.lastIndex) CardDivider()
            }
        }
    }
}

@Composable
private fun RuntimeDriverRow(status: RuntimeDriverStatus) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(
                    if (status.ready) {
                        LabPrimary.copy(alpha = 0.14f)
                    } else {
                        LabSurfaceHigh
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = driverIcon(status.driver),
                contentDescription = null,
                tint = if (status.ready) LabPrimary else LabOnSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = status.driver.displayName,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = LabOnSurface,
            )
            Text(
                text = status.detail,
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(if (status.ready) LabPrimaryContainer.copy(alpha = 0.72f) else LabSurfaceHigh)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = status.state,
                style = MaterialTheme.typography.labelMedium,
                color = if (status.ready) LabPrimary else LabOnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RuntimeWorkflowSection(strings: LabStrings) {
    val rows = remember {
        RawAgentRuntimeDriver.entries
            .filter { it.surface != RawAgentRuntimeSurface.Session }
            .map { driver ->
                RuntimeWorkflowRow(
                    driver = driver,
                    tools = RawAgentRuntimeTool.entries
                        .filter { it.driver == driver }
                        .joinToString(" / ") { it.wireName },
                )
            }
    }
    SettingsCardGroup {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            RuntimeSectionHeader(
                title = tr(strings, "Workflows", "流程"),
                subtitle = tr(strings, "Visible flow for every runtime surface.", "每个运行通道都有可视化流程。"),
            )
            rows.forEachIndexed { index, row ->
                RuntimeWorkflowItem(row)
                if (index < rows.lastIndex) CardDivider()
            }
        }
    }
}

private data class RuntimeWorkflowRow(
    val driver: RawAgentRuntimeDriver,
    val tools: String,
)

@Composable
private fun RuntimeWorkflowItem(row: RuntimeWorkflowRow) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(surfaceContainerColor(row.driver.surface)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = driverIcon(row.driver),
                contentDescription = null,
                tint = surfaceColor(row.driver.surface),
                modifier = Modifier.size(19.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = surfaceLabel(row.driver.surface),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = LabOnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = row.tools,
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        RuntimeMiniFlow(
            labels = listOf(
                row.driver.displayName,
                "action",
                "obs",
            ),
        )
    }
}

@Composable
private fun RuntimeMiniFlow(labels: List<String>) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEach { label ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(LabSurfaceHigh)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = LabOnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RuntimePhaseSection(
    strings: LabStrings,
    phase: RawAgentRuntimePhase,
    tools: List<RawAgentRuntimeTool>,
) {
    SettingsCardGroup {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            RuntimeSectionHeader(
                title = when (phase) {
                    RawAgentRuntimePhase.Phase1 -> tr(strings, "Phase 1 tools", "一阶段工具")
                    RawAgentRuntimePhase.Phase2 -> tr(strings, "Phase 2 tools", "二阶段工具")
                },
                subtitle = when (phase) {
                    RawAgentRuntimePhase.Phase1 -> tr(strings, "Session, observe, GUI, WEB and TTY loop.", "会话、观察、图形、网页、终端闭环。")
                    RawAgentRuntimePhase.Phase2 -> tr(strings, "Input, PTY, browser action, artifacts, stop and reset.", "输入、终端、浏览器、产物、停止、重置。")
                },
            )
            tools.forEachIndexed { index, tool ->
                RuntimeToolRow(tool)
                if (index < tools.lastIndex) CardDivider()
            }
        }
    }
}

@Composable
private fun RuntimeToolRow(tool: RawAgentRuntimeTool) {
    val requiredCount = tool.fields.count { it.required }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(surfaceContainerColor(tool.surface)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = surfaceIcon(tool.surface),
                contentDescription = null,
                tint = surfaceColor(tool.surface),
                modifier = Modifier.size(19.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tool.wireName,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = LabOnSurface,
            )
            Text(
                text = "${tool.driver.displayName} / ${surfaceLabel(tool.surface)}",
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(LabSurfaceHigh)
                .padding(horizontal = 10.dp, vertical = 7.dp)
                .widthIn(min = 54.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = tr(rememberLabStrings(), "$requiredCount req", "$requiredCount 必填"),
                style = MaterialTheme.typography.labelMedium,
                color = LabOnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RuntimeContractSection(strings: LabStrings) {
    val runtimeInterface = remember {
        RawAgentRuntimeStandard.modelInterfaceJson()
    }
    val runtimeTool = remember(runtimeInterface) {
        runtimeInterface.optString("tool_name", "runtime_action")
    }
    val runtimeStrict = remember(runtimeInterface) {
        runtimeInterface.optBoolean("runtime_action_function_strict", true)
    }
    val runtimeArguments = remember(runtimeInterface) {
        runtimeInterface.optString("runtime_action_arguments_schema", "tool_selected_object")
    }
    val actionFields = remember {
        RawAgentRuntimeStandard.actionEnvelopeJson().runtimeFields(
            preferred = listOf("tool", "session_id", "arguments", "unknown_arguments", "ssh_credentials_in_arguments"),
        )
    }
    val observationFields = remember {
        runtimeInterface
            .optJSONObject("observation_shape")
            ?.optJSONArray("top_level")
            ?.stringValues()
            .orEmpty()
    }
    val observationSections = remember {
        runtimeInterface
            .optJSONObject("observation_shape")
            ?.optJSONArray("observation")
            ?.stringValues()
            .orEmpty()
    }
    val auditFields = remember {
        runtimeInterface
            .optJSONObject("audit_event_shape")
            ?.optJSONArray("top_level")
            ?.stringValues()
            .orEmpty()
    }
    val policies = listOf(
        RuntimeContractRow(
            title = runtimeTool,
            value = "strict=$runtimeStrict / arguments=$runtimeArguments",
            icon = Icons.Rounded.Code,
            color = LabPrimary,
            containerColor = LabPrimaryContainer,
        ),
        RuntimeContractRow(
            title = tr(strings, "Action", "动作"),
            value = actionFields.joinToString(" / "),
            icon = Icons.Rounded.AutoAwesome,
            color = LabSecondary,
            containerColor = LabSecondaryContainer,
        ),
        RuntimeContractRow(
            title = tr(strings, "Observation", "观察"),
            value = observationFields.joinToString(" / "),
            icon = Icons.Rounded.Terminal,
            color = LabInfo,
            containerColor = LabInfoContainer,
        ),
        RuntimeContractRow(
            title = tr(strings, "Surfaces", "通道"),
            value = observationSections.joinToString(" / "),
            icon = Icons.Rounded.Link,
            color = LabWarning,
            containerColor = LabWarningContainer,
        ),
        RuntimeContractRow(
            title = tr(strings, "Audit", "审计"),
            value = auditFields.joinToString(" / "),
            icon = Icons.Rounded.Check,
            color = LabTertiary,
            containerColor = LabSecondaryContainer,
        ),
        RuntimeContractRow(
            title = tr(strings, "Policy", "策略"),
            value = tr(strings, "No credentials or direct SSH, browser, GUI Control in model output.", "模型输出不含凭证、直连 SSH、浏览器、图形控制。"),
            icon = Icons.Rounded.Check,
            color = LabSuccess,
            containerColor = LabSuccessContainer,
        ),
    )
    SettingsCardGroup {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            RuntimeSectionHeader(
                title = tr(strings, "Contract", "契约"),
                subtitle = tr(strings, "One action, observation, session, audit and artifact.", "统一动作、观察、会话、审计、产物。"),
            )
            policies.forEachIndexed { index, row ->
                RuntimeContractItem(row)
                if (index < policies.lastIndex) CardDivider()
            }
        }
    }
}

private data class RuntimeContractRow(
    val title: String,
    val value: String,
    val icon: ImageVector,
    val color: Color,
    val containerColor: Color,
)

@Composable
private fun RuntimeContractItem(row: RuntimeContractRow) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(row.containerColor.copy(alpha = 0.72f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = row.icon,
                contentDescription = null,
                tint = row.color,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = LabOnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = row.value,
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun JSONObject.runtimeFields(preferred: List<String>): List<String> {
    val keys = buildList {
        val iterator = keys()
        while (iterator.hasNext()) {
            add(iterator.next())
        }
    }
    return preferred.filter { it in keys } + keys.filter { it !in preferred }.sorted()
}

private fun JSONArray.stringValues(): List<String> = buildList {
    for (index in 0 until length()) {
        optString(index).takeIf { it.isNotBlank() }?.let(::add)
    }
}

private fun surfaceIcon(surface: RawAgentRuntimeSurface): ImageVector = when (surface) {
    RawAgentRuntimeSurface.Session -> Icons.Rounded.AutoAwesome
    RawAgentRuntimeSurface.Gui -> LucideIcons.MousePointer2
    RawAgentRuntimeSurface.Web -> Icons.Rounded.Link
    RawAgentRuntimeSurface.Ssh -> Icons.Rounded.Terminal
    RawAgentRuntimeSurface.Ftp -> Icons.Rounded.Folder
    RawAgentRuntimeSurface.Artifact -> Icons.Rounded.Folder
}

private fun surfaceColor(surface: RawAgentRuntimeSurface): Color = when (surface) {
    RawAgentRuntimeSurface.Session -> LabPrimary
    RawAgentRuntimeSurface.Gui -> LabSecondary
    RawAgentRuntimeSurface.Web -> LabInfo
    RawAgentRuntimeSurface.Ssh -> LabWarning
    RawAgentRuntimeSurface.Ftp -> LabTertiary
    RawAgentRuntimeSurface.Artifact -> LabSuccess
}

private fun surfaceContainerColor(surface: RawAgentRuntimeSurface): Color = when (surface) {
    RawAgentRuntimeSurface.Session -> LabPrimaryContainer.copy(alpha = 0.78f)
    RawAgentRuntimeSurface.Gui -> LabSecondaryContainer.copy(alpha = 0.78f)
    RawAgentRuntimeSurface.Web -> LabInfoContainer.copy(alpha = 0.78f)
    RawAgentRuntimeSurface.Ssh -> LabWarningContainer.copy(alpha = 0.78f)
    RawAgentRuntimeSurface.Ftp -> LabPrimaryContainer.copy(alpha = 0.78f)
    RawAgentRuntimeSurface.Artifact -> LabSuccessContainer.copy(alpha = 0.78f)
}

@Composable
private fun RuntimeSectionHeader(
    title: String,
    subtitle: String,
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = LabOnSurface,
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
        )
    }
}

private data class RuntimeDriverStatus(
    val driver: RawAgentRuntimeDriver,
    val state: String,
    val detail: String,
    val ready: Boolean,
)

private fun runtimeDriverStatuses(
    strings: LabStrings,
    provider: LlmProvider,
    modelId: String,
): List<RuntimeDriverStatus> =
    RawAgentRuntimeDriver.entries.map { driver ->
        when (driver) {
            RawAgentRuntimeDriver.Orchestrator -> RuntimeDriverStatus(
                driver = driver,
                state = tr(strings, "Live", "实时"),
                detail = tr(strings, "Validates action, session, observation, audit and artifact.", "校验动作、会话、观察、审计、产物。"),
                ready = true,
            )
            RawAgentRuntimeDriver.Web -> RuntimeDriverStatus(
                driver = driver,
                state = tr(strings, "Live", "实时"),
                detail = tr(strings, "web_read and navigation run through the built-in rendered WebView session with HTTP request fallback.", "网页读取和导航由内置 WebView 执行，必要时回退到 HTTP 请求。"),
                ready = true,
            )
            RawAgentRuntimeDriver.AgentDisplay -> RuntimeDriverStatus(
                driver = driver,
                state = tr(strings, "Live", "实时"),
                detail = tr(strings, "Enable Lab accessibility service for GUI Control.", "启用 Lab 无障碍服务后可控制界面。"),
                ready = true,
            )
            RawAgentRuntimeDriver.SshPty -> RuntimeDriverStatus(
                driver = driver,
                state = tr(strings, "Live", "实时"),
                detail = tr(strings, "Uses in-app SSH exec, SFTP and PTY channels.", "使用应用内 SSH 执行、SFTP 和终端通道。"),
                ready = true,
            )
            RawAgentRuntimeDriver.Ftp -> RuntimeDriverStatus(
                driver = driver,
                state = tr(strings, "Live", "实时"),
                detail = tr(strings, "Uses in-app FTP sessions for list, file transfer and remote file operations.", "使用应用内 FTP 会话执行列表、传输和远程文件操作。"),
                ready = true,
            )
            RawAgentRuntimeDriver.ArtifactStore -> RuntimeDriverStatus(
                driver = driver,
                state = tr(strings, "Live", "实时"),
                detail = tr(strings, "Stores screenshots, logs and files in runtime session artifacts.", "在运行时会话产物中保存截图、日志、文件。"),
                ready = true,
            )
        }
    }

private fun driverIcon(driver: RawAgentRuntimeDriver): ImageVector = when (driver) {
    RawAgentRuntimeDriver.Orchestrator -> Icons.Rounded.AutoAwesome
    RawAgentRuntimeDriver.AgentDisplay -> LucideIcons.MousePointer2
    RawAgentRuntimeDriver.Web -> Icons.Rounded.Link
    RawAgentRuntimeDriver.SshPty -> Icons.Rounded.Terminal
    RawAgentRuntimeDriver.Ftp -> Icons.Rounded.Folder
    RawAgentRuntimeDriver.ArtifactStore -> Icons.Rounded.Folder
}

private fun surfaceLabel(surface: RawAgentRuntimeSurface): String = when (surface) {
    RawAgentRuntimeSurface.Session -> "SESSION"
    RawAgentRuntimeSurface.Gui -> "GUI"
    RawAgentRuntimeSurface.Web -> "WEB"
    RawAgentRuntimeSurface.Ssh -> "TTY"
    RawAgentRuntimeSurface.Ftp -> "FTP"
    RawAgentRuntimeSurface.Artifact -> "ARTIFACT"
}

// -----------------------------------------------------------------------------
// Termux sub-page
// -----------------------------------------------------------------------------

@Composable
private fun TermuxSettingsPage(
    title: String,
    termuxSetupState: TermuxSetupState,
    rootSetupState: RootSetupState,
    selectedWorkspaceMode: AgentWorkspaceMode,
    environmentVariables: List<TermuxEnvironmentVariable>,
    onWorkspaceModeSelected: (AgentWorkspaceMode) -> Unit,
    onEnvironmentVariablesChanged: (List<TermuxEnvironmentVariable>) -> Unit,
    onRequestTermuxPermission: () -> Unit,
    onOpenAppPermissions: () -> Unit,
    onOpenTermuxSettings: () -> Unit,
    onOpenTermux: () -> Unit,
    onInstallTermux: () -> Unit,
    onRefreshTermuxSetup: () -> Unit,
    onRefreshRootSetup: () -> Unit,
    onConfigureWithRoot: () -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    var showAlreadyConfiguredDialog by rememberSaveable { mutableStateOf(false) }

    fun requestRootSetup() {
        if (termuxSetupState.isReady && !rootSetupState.isRunning) {
            showAlreadyConfiguredDialog = true
        } else {
            onConfigureWithRoot()
        }
    }

    if (showAlreadyConfiguredDialog) {
        RootSetupAlreadyConfiguredDialog(
            title = tr(strings, "Termux is already configured", "Termux 已配置完成"),
            body = tr(strings, "Termux commands work. Root setup is optional.", "Termux 命令可用，根配置可选。"),
            onDismiss = { showAlreadyConfiguredDialog = false },
            onContinue = {
                showAlreadyConfiguredDialog = false
                onConfigureWithRoot()
            },
        )
    }

    LaunchedEffect(Unit) {
        onRefreshRootSetup()
        onRefreshTermuxSetup()
        while (true) {
            delay(SettingsAutoRefreshIntervalMillis)
            onRefreshTermuxSetup()
        }
    }
    SubPageScaffold(
        title = title,
        onBack = onBack,
        trailingIcon = Icons.Rounded.Refresh,
        onTrailingAction = onRefreshTermuxSetup,
    ) {
        Text(
            text = tr(strings, "Lab runs local commands through Termux.", "Lab 通过 Termux 运行本地命令。"),
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        Spacer(Modifier.height(16.dp))

        WorkspaceModeSettingsSection(
            strings = strings,
            selectedWorkspaceMode = selectedWorkspaceMode,
            onWorkspaceModeSelected = onWorkspaceModeSelected,
        )

        Spacer(Modifier.height(16.dp))

        TermuxEnvironmentVariablesSection(
            variables = environmentVariables,
            onVariablesChanged = onEnvironmentVariablesChanged,
        )

        Spacer(Modifier.height(16.dp))

        SettingsCardGroup {
            RootSetupSettingsSection(
                title = tr(strings, "Root setup", "根配置"),
                rootSetupState = rootSetupState,
                body = rootSetupSettingsBody(rootSetupState, strings),
                onConfigureWithRoot = ::requestRootSetup,
            )
        }

        Spacer(Modifier.height(16.dp))

        if (termuxSetupState.isReady) {
            SettingsCardGroup {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(tr(strings, "Termux connected", "Termux 已连接"), style = MaterialTheme.typography.labelLarge, color = LabOnSurface)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        tr(strings, "Command probe passed.", "命令探测已通过。"),
                        style = MaterialTheme.typography.bodySmall,
                        color = LabOnSurfaceVariant,
                    )
                }
            }
        } else {
            TermuxSetupNotice(
                setupState = termuxSetupState,
                onRequestPermission = onRequestTermuxPermission,
                onOpenAppPermissions = onOpenAppPermissions,
                onOpenTermuxSettings = onOpenTermuxSettings,
                onOpenTermux = onOpenTermux,
                onInstallTermux = onInstallTermux,
                onRefresh = onRefreshTermuxSetup,
                showRefreshAction = false,
            )
        }
    }
}

@Composable
private fun WorkspaceModeSettingsSection(
    strings: LabStrings,
    selectedWorkspaceMode: AgentWorkspaceMode,
    onWorkspaceModeSelected: (AgentWorkspaceMode) -> Unit,
) {
    SettingsCardGroup {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = strings.workspaceMode,
                style = MaterialTheme.typography.titleMedium,
                color = LabOnSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = strings.workspaceModeDescription,
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsChoiceRow(
                    title = tr(strings, "Shared workspace", "共享工作区"),
                    subtitle = tr(
                        strings,
                        "All sessions use ~/.lab/workspace; uploads stay under uploads/.",
                        "所有会话使用 ~/.lab/workspace，上传保存在 uploads/。",
                    ),
                    selected = selectedWorkspaceMode == AgentWorkspaceMode.Shared,
                    onClick = { onWorkspaceModeSelected(AgentWorkspaceMode.Shared) },
                )
                SettingsChoiceRow(
                    title = tr(strings, "Session workspace", "独立工作区"),
                    subtitle = tr(
                        strings,
                        "Each session uses its own directory under ~/.lab/workspaces/.",
                        "每个会话使用 ~/.lab/workspaces/ 下的独立目录。",
                    ),
                    selected = selectedWorkspaceMode == AgentWorkspaceMode.PerSession,
                    onClick = { onWorkspaceModeSelected(AgentWorkspaceMode.PerSession) },
                )
            }
        }
    }
}

@Composable
private fun AgentModeSettingsPage(
    title: String,
    termuxSetupState: TermuxSetupState,
    agentModeAuthorizationEnabled: Boolean,
    agentModeAuthorizationMethod: AgentModeAuthorizationMethod,
    agentModeAuthorizationState: AgentModeAuthorizationState,
    rootSetupState: RootSetupState,
    onAgentModeAuthorizationEnabledChanged: (Boolean) -> Unit,
    onAgentModeAuthorizationMethodChanged: (AgentModeAuthorizationMethod) -> Unit,
    agentModeDisplayState: AgentModeDisplayState,
    onRequestShizukuPermission: () -> Unit,
    onRefreshAgentModeAuthorization: (Boolean, AgentModeAuthorizationMethod) -> Unit,
    onOpenShizuku: () -> Unit,
    onInstallShizuku: () -> Unit,
    onRequestTermuxPermission: () -> Unit,
    onOpenAppPermissions: () -> Unit,
    onOpenTermuxSettings: () -> Unit,
    onOpenTermux: () -> Unit,
    onInstallTermux: () -> Unit,
    onRefreshTermuxSetup: () -> Unit,
    onRefreshRootSetup: () -> Unit,
    onConfigureWithRoot: () -> Unit,
    onStopAgentModeDisplay: () -> Unit,
    onRefreshAgentModeDisplays: (AgentModeAuthorizationMethod) -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    var showAlreadyConfiguredDialog by rememberSaveable { mutableStateOf(false) }
    val agentModeConfigured = agentModeAuthorizationEnabled && agentModeAuthorizationState.isReady

    fun requestRootSetup() {
        if (agentModeConfigured && !rootSetupState.isRunning) {
            showAlreadyConfiguredDialog = true
        } else {
            onConfigureWithRoot()
        }
    }

    fun refreshAgentModeStatus() {
        onRefreshAgentModeAuthorization(
            agentModeAuthorizationEnabled,
            agentModeAuthorizationMethod,
        )
        onRefreshAgentModeDisplays(agentModeAuthorizationMethod)
    }

    if (!termuxSetupState.isReady) {
        LaunchedEffect(Unit) {
            onRefreshTermuxSetup()
        }
        SubPageScaffold(
            title = title,
            onBack = onBack,
            trailingIcon = Icons.Rounded.Refresh,
            onTrailingAction = onRefreshTermuxSetup,
        ) {
            SettingsCardGroup {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = tr(strings, "GUI Control is unavailable", "图形控制暂不可用"),
                        style = MaterialTheme.typography.labelLarge,
                        color = LabOnSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = tr(
                            strings,
                            "Configure Termux first. GUI Control uses its workspace and screenshots.",
                            "请先配置 Termux。图形控制需要工作区和截图流程。",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = LabOnSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            TermuxSetupNotice(
                setupState = termuxSetupState,
                onRequestPermission = onRequestTermuxPermission,
                onOpenAppPermissions = onOpenAppPermissions,
                onOpenTermuxSettings = onOpenTermuxSettings,
                onOpenTermux = onOpenTermux,
                onInstallTermux = onInstallTermux,
                onRefresh = onRefreshTermuxSetup,
                showRefreshAction = true,
            )
        }
        return
    }
    if (showAlreadyConfiguredDialog) {
        RootSetupAlreadyConfiguredDialog(
            title = tr(strings, "GUI Control is ready", "图形控制已配置完成"),
            body = if (agentModeAuthorizationMethod == AgentModeAuthorizationMethod.Root) {
                tr(
                    strings,
                    "Root GUI Control is authorized. Root setup is optional.",
                    "根权限图形控制已授权，根配置可选。",
                )
            } else {
                tr(
                    strings,
                    "GUI Control authorization is ready. Continuing switches it to Root.",
                    "图形控制授权已就绪，继续后会切换为根权限。",
                )
            },
            onDismiss = { showAlreadyConfiguredDialog = false },
            onContinue = {
                showAlreadyConfiguredDialog = false
                onConfigureWithRoot()
            },
        )
    }

    LaunchedEffect(agentModeAuthorizationEnabled, agentModeAuthorizationMethod) {
        onRefreshRootSetup()
        refreshAgentModeStatus()
        while (true) {
            delay(SettingsAutoRefreshIntervalMillis)
            refreshAgentModeStatus()
        }
    }
    SubPageScaffold(
        title = title,
        onBack = onBack,
        trailingIcon = Icons.Rounded.Refresh,
        onTrailingAction = ::refreshAgentModeStatus,
    ) {
        Text(
            text = tr(strings, "Authorize virtual-display tools with Shizuku or Root.", "使用 Shizuku 或根权限授权虚拟显示工具。"),
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        Spacer(Modifier.height(16.dp))

        SettingsCardGroup {
            Column(modifier = Modifier.padding(16.dp)) {
                SettingsToggleRow(
                    title = tr(strings, "GUI Control authorization", "图形控制授权"),
                    subtitle = tr(strings, "Enables virtual-display tools. Requires Shizuku or Root.", "启用虚拟显示工具，需要 Shizuku 或根权限。"),
                    checked = agentModeAuthorizationEnabled,
                    onCheckedChange = onAgentModeAuthorizationEnabledChanged,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = tr(strings, "Authorization method", "授权方式"),
                    style = MaterialTheme.typography.labelLarge,
                    color = LabOnSurface,
                )
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AgentModeAuthorizationMethod.entries.forEach { method ->
                        SettingsChoiceRow(
                            title = when (method) {
                                AgentModeAuthorizationMethod.Shizuku -> method.displayName
                                AgentModeAuthorizationMethod.Root -> tr(strings, "Root", "根权限")
                            },
                            subtitle = when (method) {
                                AgentModeAuthorizationMethod.Shizuku -> tr(strings, "Uses an elevated Shizuku service.", "使用提权的 Shizuku 服务。")
                                AgentModeAuthorizationMethod.Root -> tr(strings, "Uses root shell for privileged input.", "使用提权命令行输入。")
                            },
                            selected = agentModeAuthorizationMethod == method,
                            onClick = { onAgentModeAuthorizationMethodChanged(method) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = tr(strings, "Shizuku creates the display from its user service. Root mode is experimental.", "Shizuku 通过用户服务创建显示。根模式仍为实验功能。"),
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                AgentModeAuthorizationNotice(
                    enabled = agentModeAuthorizationEnabled,
                    method = agentModeAuthorizationMethod,
                    state = agentModeAuthorizationState,
                    onRequestShizukuPermission = onRequestShizukuPermission,
                    onOpenShizuku = onOpenShizuku,
                    onInstallShizuku = onInstallShizuku,
                )
                Spacer(Modifier.height(12.dp))
                RootSetupSettingsSection(
                    title = tr(strings, "Root setup", "根配置"),
                    rootSetupState = rootSetupState,
                    body = tr(
                        strings,
                        "Use su for Root GUI Control.",
                        "使用 su 准备根权限图形控制。",
                    ),
                    onConfigureWithRoot = ::requestRootSetup,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        SettingsCardGroup {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = tr(strings, "Virtual Display", "虚拟显示"),
                    style = MaterialTheme.typography.labelLarge,
                    color = LabOnSurface,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (agentModeDisplayState.isActive) {
                        tr(strings, "Display ${agentModeDisplayState.displayId ?: "-"} is active at ${agentModeDisplayState.width} x ${agentModeDisplayState.height}.", "显示 ${agentModeDisplayState.displayId ?: "-"} 正在运行，尺寸 ${agentModeDisplayState.width} x ${agentModeDisplayState.height}。")
                    } else {
                        tr(strings, "No GUI Control display is active.", "当前没有运行中的图形控制显示。")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                )
                if (agentModeDisplayState.latestWorkspacePath.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = agentModeDisplayState.latestWorkspacePath,
                        style = MaterialTheme.typography.bodySmall,
                        color = LabOnSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = tr(strings, "Visible displays", "可见显示"),
                    style = MaterialTheme.typography.labelMedium,
                    color = LabOnSurface,
                )
                Spacer(Modifier.height(8.dp))
                if (agentModeDisplayState.displays.isEmpty()) {
                    Text(
                        text = tr(strings, "No displays are currently visible to Lab.", "当前没有 Lab 可见的显示。"),
                        style = MaterialTheme.typography.bodySmall,
                        color = LabOnSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        agentModeDisplayState.displays.forEach { display ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                if (display.isLabDisplay) {
                                    LabPrimaryContainer.copy(alpha = 0.78f)
                                } else {
                                    LabBackground
                                }
                                    )
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr(strings, "Display ${display.displayId}", "显示 ${display.displayId}"),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = LabOnSurface,
                                    )
                                    Text(
                                        text = listOf(
                                            display.name.ifBlank { tr(strings, "Unnamed", "未命名") },
                                            "${display.width} x ${display.height}",
                                            if (display.isLabDisplay) "Lab" else "",
                                        ).filter { it.isNotBlank() }.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = LabOnSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                SettingsActionButton(
                    label = tr(strings, "Stop virtual display", "停止虚拟显示"),
                    onClick = onStopAgentModeDisplay,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = agentModeDisplayState.isActive,
                )
            }
        }
    }
}

@Composable
private fun RootSetupAlreadyConfiguredDialog(
    title: String,
    body: String,
    onDismiss: () -> Unit,
    onContinue: () -> Unit,
) {
    val strings = rememberLabStrings()
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .shadow(22.dp, RoundedCornerShape(28.dp), ambientColor = LabScrim, spotColor = LabScrim)
                .clip(RoundedCornerShape(28.dp))
                .background(LabSurfaceHigh)
                .padding(20.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = LabOnSurface,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = LabOnSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SettingsSubtleActionButton(
                    label = tr(strings, "Cancel", "取消"),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                SettingsActionButton(
                    label = tr(strings, "Continue", "继续"),
                    onClick = onContinue,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private enum class RootSetupProgressStepStatus {
    Pending,
    Active,
    Complete,
    Attention,
}

@Composable
private fun RootSetupProgressPage(
    rootSetupState: RootSetupState,
    termuxSetupState: TermuxSetupState,
    agentModeAuthorizationEnabled: Boolean,
    agentModeAuthorizationMethod: AgentModeAuthorizationMethod,
    agentModeAuthorizationState: AgentModeAuthorizationState,
    onRunRootSetup: () -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    val rootAgentModeReady = agentModeAuthorizationEnabled &&
        agentModeAuthorizationMethod == AgentModeAuthorizationMethod.Root &&
        agentModeAuthorizationState.isReady
    val rootStepStatus = when {
        rootSetupState.isRunning -> RootSetupProgressStepStatus.Active
        rootSetupState.isReady || rootSetupState.issue == RootSetupIssue.Available -> RootSetupProgressStepStatus.Complete
        rootSetupState.issue == RootSetupIssue.PermissionPending -> RootSetupProgressStepStatus.Active
        rootSetupState.issue == RootSetupIssue.Unavailable ||
            rootSetupState.issue == RootSetupIssue.PermissionDenied -> RootSetupProgressStepStatus.Attention
        else -> RootSetupProgressStepStatus.Pending
    }
    val termuxStepStatus = when {
        rootSetupState.isReady || termuxSetupState.isReady -> RootSetupProgressStepStatus.Complete
        rootSetupState.isRunning || rootSetupState.issue == RootSetupIssue.PermissionPending -> RootSetupProgressStepStatus.Active
        rootSetupState.issue == RootSetupIssue.TermuxNotInstalled ||
            rootSetupState.issue == RootSetupIssue.Failed -> RootSetupProgressStepStatus.Attention
        else -> RootSetupProgressStepStatus.Pending
    }
    val agentModeStepStatus = when {
        rootSetupState.isReady || rootAgentModeReady -> RootSetupProgressStepStatus.Complete
        rootSetupState.isRunning || rootSetupState.issue == RootSetupIssue.PermissionPending -> RootSetupProgressStepStatus.Active
        rootSetupState.issue == RootSetupIssue.PermissionDenied ||
            rootSetupState.issue == RootSetupIssue.Failed -> RootSetupProgressStepStatus.Attention
        else -> RootSetupProgressStepStatus.Pending
    }

    SubPageScaffold(
        title = tr(strings, "Root setup", "根配置"),
        onBack = onBack,
    ) {
        SettingsCardGroup {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(rootSetupProgressAccent(rootSetupState.issue).copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (rootSetupState.isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(34.dp),
                            strokeWidth = 3.dp,
                            color = LabPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = if (rootSetupState.isReady) Icons.Rounded.Check else Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = rootSetupProgressAccent(rootSetupState.issue),
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = rootSetupProgressTitle(rootSetupState.issue, strings),
                    style = MaterialTheme.typography.titleMedium,
                    color = LabOnSurface,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = rootSetupProgressBody(rootSetupState.issue, strings),
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                )
                if (rootSetupState.detail.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = rootSetupState.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = LabOnSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        SettingsCardGroup {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RootSetupProgressStep(
                    title = tr(strings, "Root access", "根权限访问"),
                    subtitle = tr(strings, "Detect su and wait for authorization.", "检测 su 并等待授权。"),
                    status = rootStepStatus,
                )
                RootSetupProgressStep(
                    title = tr(strings, "Termux command access", "Termux 命令访问"),
                    subtitle = tr(strings, "Enable external apps and grant command permission.", "启用外部应用并授予命令权限。"),
                    status = termuxStepStatus,
                )
                RootSetupProgressStep(
                    title = tr(strings, "Root GUI Control", "根权限图形控制"),
                    subtitle = tr(strings, "Select Root authorization.", "选择根权限授权。"),
                    status = agentModeStepStatus,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        when {
            rootSetupState.isRunning -> SettingsSubtleActionButton(
                label = tr(strings, "Back", "返回"),
                onClick = onBack,
                modifier = Modifier.fillMaxWidth(),
            )

            rootSetupState.isReady -> Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SettingsSubtleActionButton(
                    label = tr(strings, "Run again", "重新执行"),
                    onClick = onRunRootSetup,
                    modifier = Modifier.weight(1f),
                )
                SettingsActionButton(
                    label = tr(strings, "Done", "完成"),
                    onClick = onBack,
                    modifier = Modifier.weight(1f),
                )
            }

            else -> Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SettingsSubtleActionButton(
                    label = tr(strings, "Back", "返回"),
                    onClick = onBack,
                    modifier = Modifier.weight(1f),
                )
                SettingsActionButton(
                    label = tr(strings, "Try again", "重试"),
                    onClick = onRunRootSetup,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RootSetupProgressStep(
    title: String,
    subtitle: String,
    status: RootSetupProgressStepStatus,
) {
    val (containerColor, contentColor) = when (status) {
        RootSetupProgressStepStatus.Complete -> LabPrimaryContainer.copy(alpha = 0.72f) to LabPrimary
        RootSetupProgressStepStatus.Active -> LabPrimary.copy(alpha = 0.16f) to LabPrimary
        RootSetupProgressStepStatus.Attention -> LabErrorContainer.copy(alpha = 0.64f) to LabError
        RootSetupProgressStepStatus.Pending -> LabSurface to LabOnSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(LabSurface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(containerColor),
            contentAlignment = Alignment.Center,
        ) {
            if (status == RootSetupProgressStepStatus.Active) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = contentColor,
                )
            } else {
                Icon(
                    imageVector = when (status) {
                        RootSetupProgressStepStatus.Complete -> Icons.Rounded.Check
                        RootSetupProgressStepStatus.Attention -> Icons.Rounded.Info
                        RootSetupProgressStepStatus.Pending,
                        RootSetupProgressStepStatus.Active -> Icons.Rounded.Refresh
                    },
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = LabOnSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
            )
        }
    }
}

@Composable
private fun rootSetupProgressAccent(issue: RootSetupIssue): Color = when (issue) {
    RootSetupIssue.Ready -> LabPrimary
    RootSetupIssue.Running,
    RootSetupIssue.PermissionPending,
    RootSetupIssue.Available -> LabPrimary
    RootSetupIssue.PermissionDenied,
    RootSetupIssue.TermuxNotInstalled,
    RootSetupIssue.Failed -> LabError
    RootSetupIssue.Unknown,
    RootSetupIssue.Unavailable -> LabOnSurfaceVariant
}

private fun rootSetupProgressTitle(
    issue: RootSetupIssue,
    strings: LabStrings,
): String = when (issue) {
    RootSetupIssue.Running -> tr(strings, "Configuring Root", "正在配置根权限")
    RootSetupIssue.PermissionPending -> tr(strings, "Waiting for Root authorization", "正在等待根权限授权")
    RootSetupIssue.Ready -> tr(strings, "Root setup completed", "根配置已完成")
    RootSetupIssue.Available -> tr(strings, "Ready to start", "准备开始")
    RootSetupIssue.Unavailable -> tr(strings, "Root is unavailable", "根权限不可用")
    RootSetupIssue.PermissionDenied -> tr(strings, "Root authorization was not granted", "未获得根权限授权")
    RootSetupIssue.TermuxNotInstalled -> tr(strings, "Termux is required", "需要安装 Termux")
    RootSetupIssue.Failed -> tr(strings, "Setup did not complete", "配置未完成")
    RootSetupIssue.Unknown -> tr(strings, "Preparing setup", "正在准备配置")
}

private fun rootSetupProgressBody(
    issue: RootSetupIssue,
    strings: LabStrings,
): String = when (issue) {
    RootSetupIssue.Running -> tr(
        strings,
        "Requesting su and preparing Termux commands.",
        "正在请求 su 并准备 Termux 命令。",
    )

    RootSetupIssue.PermissionPending -> tr(
        strings,
        "Grant su to Lab, then refresh.",
        "授予 Lab su 后刷新。",
    )

    RootSetupIssue.Ready -> tr(
        strings,
        "Termux commands and Root GUI Control are ready.",
        "Termux 命令和根权限图形控制已就绪。",
    )

    RootSetupIssue.Available,
    RootSetupIssue.Unknown -> tr(
        strings,
        "Start setup to grant su and finish local access.",
        "开始配置后请求 su，并完成本机访问。",
    )

    RootSetupIssue.Unavailable -> tr(
        strings,
        "No su binary was detected on this device.",
        "当前设备未检测到 su。",
    )

    RootSetupIssue.PermissionDenied -> tr(
        strings,
        "Grant su to Lab, then retry Root setup.",
        "授予 Lab su 后重试根权限配置。",
    )

    RootSetupIssue.TermuxNotInstalled -> tr(
        strings,
        "Install Termux, then return.",
        "安装 Termux 后返回。",
    )

    RootSetupIssue.Failed -> tr(
        strings,
        "Setup failed. Review the detail and retry.",
        "配置失败。查看详情后重试。",
    )
}

@Composable
private fun RootSetupSettingsSection(
    title: String,
    rootSetupState: RootSetupState,
    body: String,
    onConfigureWithRoot: () -> Unit,
) {
    val strings = rememberLabStrings()
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                color = LabOnSurface,
            )
            if (rootSetupState.isRunning) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = LabPrimary,
                )
            }
        }
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
        )
        if (rootSetupState.detail.isNotBlank()) {
            Text(
                text = rootSetupState.detail,
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        SettingsSubtleActionButton(
            label = when (rootSetupState.issue) {
                RootSetupIssue.Running -> tr(strings, "Configuring...", "正在配置...")
                RootSetupIssue.PermissionPending -> tr(strings, "Refresh after granting Root", "授权根权限后刷新")
                RootSetupIssue.Ready -> tr(strings, "Run Root setup again", "重新执行根权限配置")
                RootSetupIssue.Unavailable -> tr(strings, "Try Root setup", "尝试根权限配置")
                else -> tr(strings, "Configure with Root", "使用根权限配置")
            },
            onClick = onConfigureWithRoot,
            modifier = Modifier.fillMaxWidth(),
            enabled = !rootSetupState.isRunning,
        )
    }
}

private fun rootSetupSettingsBody(
    rootSetupState: RootSetupState,
    strings: LabStrings,
): String = when (rootSetupState.issue) {
    RootSetupIssue.Ready -> tr(
        strings,
        "Root can wake Termux when needed.",
        "根权限可按需唤起 Termux。",
    )

    RootSetupIssue.Available,
    RootSetupIssue.PermissionPending,
    RootSetupIssue.Running -> tr(
        strings,
        "su can enable Termux commands and wake-up.",
        "su 可启用 Termux 命令和唤起能力。",
    )

    RootSetupIssue.Unavailable,
    RootSetupIssue.Unknown -> tr(
        strings,
        "On rooted devices, this skips manual Termux setup.",
        "已取得根权限的设备可跳过手动配置。",
    )

    RootSetupIssue.PermissionDenied,
    RootSetupIssue.TermuxNotInstalled,
    RootSetupIssue.Failed -> tr(
        strings,
        "Grant su and retry, or use manual setup below.",
        "授予 su 后重试，或使用下方手动配置。",
    )
}

@Composable
private fun AgentModeAuthorizationNotice(
    enabled: Boolean,
    method: AgentModeAuthorizationMethod,
    state: AgentModeAuthorizationState,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onInstallShizuku: () -> Unit,
) {
    val strings = rememberLabStrings()
    val statusText = when {
        enabled && method == AgentModeAuthorizationMethod.Root -> when (state.issue) {
            AgentModeAuthorizationIssue.Ready -> tr(strings, "Root authorization is ready.", "根权限授权已就绪。")
            AgentModeAuthorizationIssue.RootUnavailable -> tr(strings, "No su binary was detected on this device.", "此设备未检测到 su。")
            AgentModeAuthorizationIssue.RootPermissionMissing -> tr(strings, "Grant su to Lab, then refresh this status.", "请授予 Lab su 权限，然后刷新状态。")
            AgentModeAuthorizationIssue.RootPermissionDenied -> tr(strings, "Root authorization was denied. Grant su to Lab, then refresh this status.", "根权限授权被拒绝。请授予 Lab su 权限，然后刷新状态。")
            AgentModeAuthorizationIssue.Error -> state.detail.ifBlank {
                tr(strings, "Unable to inspect Root status.", "无法检查根权限状态。")
            }
            else -> state.detail.ifBlank {
                tr(strings, "Refresh Root status before using GUI Control.", "使用图形控制前刷新根权限状态。")
            }
        }
        !enabled -> tr(strings, "GUI Control authorization is off.", "图形控制授权已关闭。")
        method == AgentModeAuthorizationMethod.Root -> tr(strings, "Root mode requests su when GUI Control starts.", "根模式会在启动图形控制时请求 su。")
        else -> when (state.issue) {
            AgentModeAuthorizationIssue.Ready -> tr(strings, "Shizuku is running and Lab is authorized.", "Shizuku 正在运行，Lab 已获得授权。")
            AgentModeAuthorizationIssue.ShizukuNotInstalled -> tr(strings, "Install Shizuku before using Shizuku mode.", "使用 Shizuku 模式前，请先安装 Shizuku。")
            AgentModeAuthorizationIssue.ShizukuNotRunning -> tr(strings, "Start Shizuku, then refresh this status.", "先启动 Shizuku，然后刷新此状态。")
            AgentModeAuthorizationIssue.ShizukuPermissionMissing -> tr(strings, "Grant Lab permission in Shizuku before using GUI Control.", "使用图形控制前，请先在 Shizuku 中授予 Lab 权限。")
            AgentModeAuthorizationIssue.ShizukuPermissionDenied -> tr(strings, "Shizuku permission was denied. Request it again or enable Lab inside Shizuku.", "Shizuku 权限被拒绝。请重新请求授权，或在 Shizuku 中启用 Lab。")
            AgentModeAuthorizationIssue.Disabled -> tr(strings, "Save GUI Control settings, then refresh Shizuku.", "保存图形控制设置后刷新 Shizuku。")
            AgentModeAuthorizationIssue.RootUnavailable,
            AgentModeAuthorizationIssue.RootPermissionMissing,
            AgentModeAuthorizationIssue.RootPermissionDenied -> state.detail.ifBlank {
                tr(strings, "Switch to Root mode to inspect Root status.", "切换到根模式以检查根权限状态。")
            }
            AgentModeAuthorizationIssue.Error -> state.detail.ifBlank {
                tr(strings, "Unable to inspect Shizuku status.", "无法检查 Shizuku 状态。")
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = tr(strings, "Authorization status", "授权状态"),
            style = MaterialTheme.typography.labelLarge,
            color = LabOnSurface,
        )
        Text(
            text = if (state.issue == AgentModeAuthorizationIssue.Error && state.detail.isNotBlank()) {
                state.detail
            } else {
                statusText
            },
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
        )

        when {
            !enabled || method == AgentModeAuthorizationMethod.Root -> Unit

            state.issue == AgentModeAuthorizationIssue.ShizukuNotInstalled -> {
                SettingsSubtleActionButton(
                    label = tr(strings, "Install Shizuku", "安装 Shizuku"),
                    onClick = onInstallShizuku,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            state.issue == AgentModeAuthorizationIssue.ShizukuNotRunning -> {
                SettingsSubtleActionButton(
                    label = tr(strings, "Open Shizuku", "打开 Shizuku"),
                    onClick = onOpenShizuku,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            state.issue == AgentModeAuthorizationIssue.ShizukuPermissionMissing ||
                state.issue == AgentModeAuthorizationIssue.ShizukuPermissionDenied -> {
                SettingsSubtleActionButton(
                    label = tr(strings, "Grant access", "授予权限"),
                    onClick = onRequestShizukuPermission,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            else -> Unit
        }
    }
}

@Composable
private fun DeveloperSettingsPage(
    title: String,
    onReplayFollowUpOnboarding: () -> Unit,
    onImportAppData: () -> Unit,
    onExportAppData: () -> Unit,
    onExportLogs: () -> Unit,
    onClearDiagnostics: () -> Unit,
    onForceUpdateCheckForTesting: () -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    SubPageScaffold(title = title, onBack = onBack) {
        Text(
            text = tr(strings, "Logs, import, replay.", "日志、导入、重播。"),
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        Spacer(Modifier.height(16.dp))

        SettingsCardGroup {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = tr(strings, "Data", "数据"),
                    style = MaterialTheme.typography.labelLarge,
                    color = LabOnSurface,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = tr(strings, "Import or export local JSON.", "导入或导出本地 JSON。"),
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                SettingsSubtleActionButton(
                    label = tr(strings, "Import app data", "导入应用数据"),
                    onClick = onImportAppData,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                SettingsSubtleActionButton(
                    label = tr(strings, "Export app data", "导出应用数据"),
                    onClick = onExportAppData,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        SettingsCardGroup {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = tr(strings, "Logs", "日志"),
                    style = MaterialTheme.typography.labelLarge,
                    color = LabOnSurface,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = tr(strings, "Export logs and diagnostics.", "导出日志和诊断。"),
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                SettingsSubtleActionButton(
                    label = tr(strings, "Export logs", "导出日志"),
                    onClick = onExportLogs,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                SettingsSubtleActionButton(
                    label = tr(strings, "Clear diagnostics", "清理诊断"),
                    onClick = onClearDiagnostics,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        SettingsCardGroup {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = tr(strings, "Update test", "更新测试"),
                    style = MaterialTheme.typography.labelLarge,
                    color = LabOnSurface,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = tr(
                        strings,
                        "Show the latest update prompt.",
                        "显示最新更新提示。",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                SettingsSubtleActionButton(
                    label = tr(strings, "Show update prompt", "显示更新提示"),
                    onClick = onForceUpdateCheckForTesting,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        SettingsCardGroup {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = tr(strings, "Setup replay", "重播设置"),
                    style = MaterialTheme.typography.labelLarge,
                    color = LabOnSurface,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = tr(strings, "Replay Termux, GUI Control, Tavily, Skills, MCP.", "重播 Termux、图形控制、Tavily、技能、MCP。"),
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                SettingsSubtleActionButton(
                    label = tr(strings, "Replay setup", "重播设置"),
                    onClick = onReplayFollowUpOnboarding,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------
// Shared building blocks
// -----------------------------------------------------------------------------

// Sub-page scaffold

@Composable
private fun AboutPage(
    title: String,
    appUpdate: AppUpdateUiState,
    onOpenWebsite: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadAndInstallUpdate: () -> Unit,
    onBack: () -> Unit,
) {
    val strings = rememberLabStrings()
    val updateSubtitle = when {
        appUpdate.isDownloading -> appUpdate.downloadProgress?.let { progress ->
            tr(strings, "Downloading ${(progress * 100).toInt()}%", "正在下载 ${(progress * 100).toInt()}%")
        } ?: tr(strings, "Downloading update", "正在下载更新")
        appUpdate.isChecking -> tr(strings, "Checking GitHub Releases", "正在检查 GitHub 发布")
        appUpdate.availableRelease != null -> tr(
            strings,
            "Lab ${appUpdate.availableRelease.versionName} is available",
            "Lab ${appUpdate.availableRelease.versionName} 可更新",
        )
        else -> tr(strings, "Check GitHub Releases for a newer APK", "检查 GitHub 发布中的新 APK")
    }
    val releaseLabel = tr(strings, "Release ${BuildConfig.VERSION_NAME}", "版本 ${BuildConfig.VERSION_NAME}")
    SubPageScaffold(title = title, onBack = onBack) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LabBrandMark(
                size = 112.dp,
                cornerRadius = 32.dp,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Lab",
                style = MaterialTheme.typography.titleLarge,
                color = LabOnSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = releaseLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = LabOnSurfaceVariant,
            )
        }

        Spacer(Modifier.height(24.dp))

        SettingsCardGroup {
            AboutInfoRow(label = tr(strings, "Author", "作者"), value = "Lab")
            CardDivider()
            AboutInfoRow(label = tr(strings, "Version", "版本"), value = releaseLabel)
            CardDivider()
            SettingsNavRow(
                icon = Icons.Rounded.Refresh,
                title = tr(strings, "Check for updates", "检查更新"),
                subtitle = updateSubtitle,
                onClick = onCheckForUpdates,
            )
            CardDivider()
            SettingsNavRow(
                icon = Icons.Rounded.Link,
                title = tr(strings, "Website", "网站"),
                subtitle = LabWebsiteUrl.removePrefix("https://"),
                onClick = onOpenWebsite,
            )
            CardDivider()
            SettingsNavRow(
                icon = Icons.Rounded.Link,
                title = tr(strings, "Privacy Policy", "隐私政策"),
                subtitle = LabPrivacyPolicyUrl.removePrefix("https://"),
                onClick = onOpenPrivacyPolicy,
            )
        }

        if (appUpdate.availableRelease != null) {
            Spacer(Modifier.height(16.dp))
            SettingsActionButton(
                label = if (appUpdate.isDownloading) {
                    updateSubtitle
                } else {
                    tr(strings, "Download and install", "下载并安装")
                },
                onClick = onDownloadAndInstallUpdate,
                enabled = !appUpdate.isDownloading,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun AboutInfoRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = LabOnSurfaceVariant,
            modifier = Modifier.width(84.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = LabOnSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SubPageScaffold(
    title: String,
    onBack: () -> Unit,
    trailingIcon: ImageVector? = null,
    trailingEnabled: Boolean = true,
    onTrailingAction: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var topBarBodyHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val fallbackTopBarBodyHeight = with(density) {
        WindowInsets.statusBars.getTop(this).toDp() + 68.dp
    }
    val topBarBodyHeight = with(density) {
        if (topBarBodyHeightPx > 0) topBarBodyHeightPx.toDp() else fallbackTopBarBodyHeight
    }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = LabBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = settingsContentTopPadding(topBarBodyHeight))
                    .padding(horizontal = 20.dp)
                    .imePadding()
                    .navigationBarsPadding(),
            ) {
                Spacer(Modifier.height(6.dp))
                content()
                Spacer(Modifier.height(32.dp))
            }

            SettingsTopBarOverlay(
                modifier = Modifier.align(Alignment.TopCenter),
                title = title,
                onBack = onBack,
                trailingIcon = trailingIcon,
                trailingEnabled = trailingEnabled,
                onTrailingAction = onTrailingAction,
                onBodyHeightChanged = { topBarBodyHeightPx = it },
            )
        }
    }
}

// Top bar

@Composable
private fun SettingsTopBarOverlay(
    modifier: Modifier = Modifier,
    title: String,
    onBack: () -> Unit,
    trailingIcon: ImageVector? = null,
    trailingEnabled: Boolean = true,
    onTrailingAction: (() -> Unit)? = null,
    onBodyHeightChanged: (Int) -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(settingsTopOverlayBodyGradient())
                .onSizeChanged { onBodyHeightChanged(it.height) },
        ) {
            SettingsTopBar(
                title = title,
                onBack = onBack,
                trailingIcon = trailingIcon,
                trailingEnabled = trailingEnabled,
                onTrailingAction = onTrailingAction,
            )
        }
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(SettingsTopFadeHeight)
                .background(settingsTopOverlayTailGradient())
        )
    }
}

@Composable
private fun SettingsTopBar(
    title: String,
    onBack: () -> Unit,
    trailingIcon: ImageVector? = null,
    trailingEnabled: Boolean = true,
    onTrailingAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsCircleButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = LabOnSurface,
        )
        if (trailingIcon != null && onTrailingAction != null) {
            SettingsCircleButton(
                icon = trailingIcon,
                contentDescription = title,
                enabled = trailingEnabled,
                onClick = onTrailingAction,
            )
        } else {
            Spacer(Modifier.size(44.dp))
        }
    }
}

@Composable
private fun SettingsCircleButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .shadow(10.dp, RoundedCornerShape(50), ambientColor = LabScrim, spotColor = LabScrim)
            .clip(RoundedCornerShape(50))
            .background(if (enabled) LabSurface else LabSurface.copy(alpha = 0.55f))
            .labClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (enabled) LabOnSurface else LabOnSurface.copy(alpha = 0.45f),
        )
    }
}
