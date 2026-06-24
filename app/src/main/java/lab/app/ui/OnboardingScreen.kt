package lab.app.ui

import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lab.app.data.AgentModeAuthorizationMethod
import lab.app.data.AppLanguage
import lab.app.data.AutomaticModelPurpose
import lab.app.data.LlmProvider
import lab.app.data.LlmProviderConfig
import lab.app.data.LlmTopKRangeLabel
import lab.app.data.LlmMaxTokensRangeLabel
import lab.app.data.LlmTemperatureRangeLabel
import lab.app.data.LlmTopPRangeLabel
import lab.app.data.LlmPenaltyRangeLabel
import lab.app.data.maxLlmTemperatureForModel
import lab.app.data.ModelCapability
import lab.app.data.ModelParameterSupport
import lab.app.data.availableModelOptions
import lab.app.data.defaultModelIdsForProvider
import lab.app.data.findModelOption
import lab.app.data.inferModelParameterSupport
import lab.app.data.normalizeRoutableModelIds
import lab.app.data.reasoningEffortOptionsForModel
import lab.app.data.requiresApiKey
import lab.app.data.resolveAutomaticModelKey
import lab.app.data.RootSetupIssue
import lab.app.data.RootSetupState
import lab.app.data.usesOfficialGeminiOrVertexEndpoint
import lab.app.data.verbosityOptionsForModel
import lab.app.termux.TermuxSetupIssue
import lab.app.termux.TermuxSetupState
import lab.app.termux.TermuxContract
import lab.app.R
import lab.app.ui.theme.LabBackground
import lab.app.ui.theme.LabOnPrimary
import lab.app.ui.theme.LabOnSurface
import lab.app.ui.theme.LabOnSurfaceVariant
import lab.app.ui.theme.LabOutlineSoft
import lab.app.ui.theme.LabPrimary
import lab.app.ui.theme.LabSecondary
import lab.app.ui.theme.LabSurface
import lab.app.ui.theme.LabSurfaceHigh
import lab.app.ui.theme.LabAccent
import lab.app.ui.theme.LabWarning
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val StepFadeDuration = 560
private const val MessageTravelDuration = 1_520
private const val ContentFadeDuration = 920
private const val MessageSettleDelayMillis = 800L
private const val MessageMinDurationMillis = 1_000L
private const val MessageMaxDurationMillis = 3_300L

private val TourEasing = CubicBezierEasing(0.22f, 0.84f, 0.18f, 1f)
private val InitialOnboardingSteps = listOf(
    OnboardingStep.Landing,
    OnboardingStep.ProviderSetup,
    OnboardingStep.TermuxSetup,
    OnboardingStep.AccessibilitySetup,
    OnboardingStep.AgentModeAuthorization,
    OnboardingStep.TavilySetup,
    OnboardingStep.SkillsOverview,
    OnboardingStep.McpOverview,
)
private val FollowUpOnboardingSteps = listOf(
    OnboardingStep.TermuxSetup,
    OnboardingStep.AccessibilitySetup,
    OnboardingStep.AgentModeAuthorization,
    OnboardingStep.TavilySetup,
    OnboardingStep.SkillsOverview,
    OnboardingStep.McpOverview,
)

private val TourBackground: Color
    get() = LabBackground
private val TourTextPrimary: Color
    get() = LabOnSurface
private val TourTextSecondary: Color
    get() = LabOnSurfaceVariant
private val TourTextTertiary: Color
    get() = LabOnSurfaceVariant.copy(alpha = 0.72f)
private val TourDivider: Color
    get() = LabOutlineSoft
private val TourSurface: Color
    get() = LabSurfaceHigh
private val TourButton: Color
    get() = LabPrimary
private val TourBlue: Color
    get() = LabPrimary
private val TourGreen: Color
    get() = LabSecondary
private val TourGold: Color
    get() = LabWarning
private val TourPurple: Color
    get() = LabAccent

private fun tr(strings: LabStrings, english: String, chinese: String): String =
    if (strings.appLanguage == AppLanguage.SimplifiedChinese) chinese else english

private enum class ProviderTourStage {
    PickProvider,
    Credentials,
    Model,
}

private fun OnboardingStep.flowSteps(): List<OnboardingStep> = when (this) {
    OnboardingStep.Landing,
    OnboardingStep.ProviderSetup -> InitialOnboardingSteps

    OnboardingStep.TermuxSetup,
    OnboardingStep.AccessibilitySetup,
    OnboardingStep.AgentModeAuthorization,
    OnboardingStep.TavilySetup,
    OnboardingStep.SkillsOverview,
    OnboardingStep.McpOverview -> FollowUpOnboardingSteps
}

@Composable
fun OnboardingScreen(
    initialStep: OnboardingStep,
    replayMode: Boolean,
    existingProviderConfig: LlmProviderConfig?,
    isFetchingModels: Boolean,
    termuxSetupState: TermuxSetupState,
    rootSetupState: RootSetupState,
    accessibilityReady: Boolean,
    agentModeAuthorizationMethod: AgentModeAuthorizationMethod,
    tavilyApiKey: String,
    installedSkillCount: Int,
    mcpServerCount: Int,
    onFetchModels: (LlmProviderConfig, (List<String>, List<ModelCapability>) -> Unit) -> Unit,
    onSkip: () -> Unit,
    onClose: () -> Unit,
    onCompleteProviderSetup: (LlmProviderConfig) -> Unit,
    onSaveTavilyApiKey: (String) -> Unit,
    onRequestTermuxPermission: () -> Unit,
    onOpenAppPermissions: () -> Unit,
    onOpenTermuxSettings: () -> Unit,
    onOpenTermux: () -> Unit,
    onInstallTermux: () -> Unit,
    onRefreshTermuxSetup: () -> Unit,
    onRefreshRootSetup: () -> Unit,
    onConfigureWithRoot: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRefreshAccessibility: () -> Unit,
    onSaveAgentModeAuthorization: (Boolean, AgentModeAuthorizationMethod) -> Unit,
    onCompleteFollowUp: () -> Unit,
    onExploreSettings: () -> Unit,
) {
    val strings = rememberLabStrings()
    var currentStep by rememberSaveable(initialStep, replayMode) {
        mutableStateOf(initialStep)
    }
    var tavilyApiKeyValue by rememberSaveable(initialStep, replayMode, tavilyApiKey) {
        mutableStateOf(tavilyApiKey)
    }
    val formState = rememberProviderFormState(existingProviderConfig)
    var selectedProvider by rememberSaveable(initialStep, replayMode, existingProviderConfig?.id) {
        mutableStateOf(existingProviderConfig?.providerType)
    }
    val steps = remember(initialStep) { initialStep.flowSteps() }

    fun indexOf(step: OnboardingStep): Int = steps.indexOf(step).coerceAtLeast(0)
    fun continueAfterLocalAccessSetup() {
        currentStep = OnboardingStep.AccessibilitySetup
    }
    fun continueAfterTermuxStep() {
        currentStep = OnboardingStep.AccessibilitySetup
    }

    AnimatedContent(
        targetState = currentStep,
        transitionSpec = {
            fadeIn(
                animationSpec = tween(
                    durationMillis = StepFadeDuration,
                    delayMillis = 180,
                    easing = TourEasing,
                )
            ) togetherWith fadeOut(
                animationSpec = tween(
                    durationMillis = 180,
                    easing = TourEasing,
                )
            )
        },
        label = "onboarding_step_transition",
    ) { step ->
        val stepIndex = indexOf(step) + 1
        when (step) {
            OnboardingStep.Landing -> LandingStep(
                stepIndex = stepIndex,
                stepCount = steps.size,
                replayMode = replayMode,
                onPrimary = { currentStep = OnboardingStep.ProviderSetup },
                onSecondary = if (replayMode) onClose else onSkip,
            )

            OnboardingStep.ProviderSetup -> ProviderSetupStep(
                stepIndex = stepIndex,
                stepCount = steps.size,
                replayMode = replayMode,
                selectedProvider = selectedProvider,
                formState = formState,
                isFetchingModels = isFetchingModels,
                onSelectProvider = { provider ->
                    selectedProvider = provider
                    formState.applyProviderDefaults(provider)
                },
                onFetchModels = onFetchModels,
                onExit = if (replayMode) onClose else onSkip,
                onClose = if (replayMode) onClose else onSkip,
                onReturnToLanding = { currentStep = OnboardingStep.Landing },
                onComplete = {
                    onCompleteProviderSetup(formState.buildConfig())
                    currentStep = OnboardingStep.TermuxSetup
                },
            )

            OnboardingStep.TermuxSetup -> TermuxStep(
                stepIndex = stepIndex,
                stepCount = steps.size,
                setupState = termuxSetupState,
                rootSetupState = rootSetupState,
                onClose = onClose,
                onContinue = ::continueAfterTermuxStep,
                onRootConfigured = ::continueAfterLocalAccessSetup,
                onRequestPermission = onRequestTermuxPermission,
                onOpenAppPermissions = onOpenAppPermissions,
                onOpenTermuxSettings = onOpenTermuxSettings,
                onOpenTermux = onOpenTermux,
                onInstallTermux = onInstallTermux,
                onRefresh = onRefreshTermuxSetup,
                onRefreshRootSetup = onRefreshRootSetup,
                onConfigureWithRoot = onConfigureWithRoot,
            )

            OnboardingStep.AccessibilitySetup -> AccessibilityStep(
                stepIndex = stepIndex,
                stepCount = steps.size,
                accessibilityReady = accessibilityReady,
                onBack = { currentStep = OnboardingStep.TermuxSetup },
                onClose = onClose,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onRefresh = onRefreshAccessibility,
                onContinue = { currentStep = OnboardingStep.AgentModeAuthorization },
            )

            OnboardingStep.AgentModeAuthorization -> AgentModeAuthorizationStep(
                stepIndex = stepIndex,
                stepCount = steps.size,
                initialMethod = agentModeAuthorizationMethod,
                onBack = { currentStep = OnboardingStep.AccessibilitySetup },
                onClose = onClose,
                onContinue = { enabled, method ->
                    onSaveAgentModeAuthorization(enabled, method)
                    currentStep = OnboardingStep.TavilySetup
                },
            )

            OnboardingStep.TavilySetup -> TavilyStep(
                stepIndex = stepIndex,
                stepCount = steps.size,
                value = tavilyApiKeyValue,
                onValueChange = { tavilyApiKeyValue = it },
                onBack = {
                    currentStep = OnboardingStep.AgentModeAuthorization
                },
                onClose = onClose,
                onContinue = {
                    val trimmed = tavilyApiKeyValue.trim()
                    if (trimmed.isNotBlank()) {
                        onSaveTavilyApiKey(trimmed)
                    }
                    currentStep = OnboardingStep.SkillsOverview
                },
            )

            OnboardingStep.SkillsOverview -> SummaryStep(
                stepIndex = stepIndex,
                stepCount = steps.size,
                message = tr(strings, "Add Skills later for reusable workflows.", "之后可添加技能，复用常用流程。"),
                title = tr(strings, "Skills", "技能"),
                icon = Icons.Rounded.Extension,
                accent = TourGold,
                lineOne = if (installedSkillCount == 0) {
                    tr(strings, "No Skills needed now.", "现在可跳过。")
                } else {
                    tr(strings, "$installedSkillCount Skills are already installed.", "已经安装了 $installedSkillCount 个技能。")
                },
                lineTwo = tr(strings, "Prompts, checks, templates.", "提示词、检查项、模板。"),
                chips = listOf(tr(strings, "Prompts", "提示词"), tr(strings, "Checks", "检查项"), tr(strings, "Templates", "模板")),
                primaryLabel = strings.continueLabel,
                onPrimary = { currentStep = OnboardingStep.McpOverview },
                secondaryLabel = strings.back,
                onSecondary = { currentStep = OnboardingStep.TavilySetup },
                onClose = onClose,
            )

            OnboardingStep.McpOverview -> SummaryStep(
                stepIndex = stepIndex,
                stepCount = steps.size,
                message = tr(strings, "Connect MCP servers later for live docs, search, and APIs.", "之后可连接 MCP 服务器，接入实时文档、搜索和接口。"),
                title = "MCP",
                icon = Icons.Rounded.Cloud,
                accent = TourBlue,
                lineOne = if (mcpServerCount == 0) {
                    tr(strings, "Leave this for later.", "可稍后配置。")
                } else {
                    tr(strings, "$mcpServerCount MCP servers are already available.", "已经有 $mcpServerCount 个 MCP 服务器可用。")
                },
                lineTwo = tr(strings, "Extends Lab beyond local tools.", "扩展本地工具以外的能力。"),
                chips = listOf(tr(strings, "Docs", "文档"), tr(strings, "Search", "搜索"), tr(strings, "APIs", "接口")),
                primaryLabel = strings.done,
                onPrimary = onCompleteFollowUp,
                secondaryLabel = tr(strings, "Open settings", "打开设置"),
                onSecondary = onExploreSettings,
                tertiaryLabel = strings.back,
                onTertiary = { currentStep = OnboardingStep.SkillsOverview },
                onClose = onClose,
            )
        }
    }
}

@Composable
private fun LandingStep(
    stepIndex: Int,
    stepCount: Int,
    replayMode: Boolean,
    onPrimary: () -> Unit,
    onSecondary: () -> Unit,
) {
    val strings = rememberLabStrings()
    var visible by remember(stepIndex, replayMode) { mutableStateOf(false) }
    LaunchedEffect(stepIndex, replayMode) {
        delay(180)
        visible = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TourBackground),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            TourChromeBar(
                stepIndex = stepIndex,
                stepCount = stepCount,
                onBack = null,
                topRightLabel = if (replayMode) if (strings.appLanguage == AppLanguage.SimplifiedChinese) "关闭" else "Close" else if (strings.appLanguage == AppLanguage.SimplifiedChinese) "跳过" else "Skip",
                onTopRight = onSecondary,
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 28.dp, top = 4.dp, end = 28.dp, bottom = 20.dp),
            ) {
                Spacer(modifier = Modifier.weight(0.72f))
                AnimatedVisibility(
                    visible = visible,
                    enter = fadeIn(
                        animationSpec = tween(
                            durationMillis = ContentFadeDuration,
                            easing = TourEasing,
                        )
                    ),
                    label = "landing_content",
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.lab_mark),
                            contentDescription = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "Lab 图标" else "Lab icon",
                            modifier = Modifier
                                .size(104.dp),
                        )
                        Spacer(modifier = Modifier.height(28.dp))
                        Text(
                            text = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "欢迎使用 Lab" else "Welcome to Lab",
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = TourTextPrimary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "在设备上运行、可与一切协作的智能体。" else "The on-device agent that works with everything.",
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TourTextSecondary,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1.28f))
                AnimatedVisibility(
                    visible = visible,
                    enter = fadeIn(
                        animationSpec = tween(
                            durationMillis = ContentFadeDuration,
                            delayMillis = 220,
                            easing = TourEasing,
                        )
                    ),
                    label = "landing_actions",
                ) {
                    Button(
                        onClick = onPrimary,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TourButton,
                            contentColor = LabOnPrimary,
                        ),
                    ) {
                        Text(if (strings.appLanguage == AppLanguage.SimplifiedChinese) "开始使用" else "Get started")
                    }
                }
            }
        }
    }
}

@Composable
private fun TourChromeBar(
    stepIndex: Int,
    stepCount: Int,
    onBack: (() -> Unit)?,
    topRightLabel: String,
    onTopRight: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(TourBackground),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 28.dp, vertical = 14.dp),
        ) {
            StepTopBar(
                stepIndex = stepIndex,
                stepCount = stepCount,
                onBack = onBack,
                topRightLabel = topRightLabel,
                onTopRight = onTopRight,
            )
        }
    }
}

@Composable
private fun ConversationStepPage(
    stepIndex: Int,
    stepCount: Int,
    message: String,
    onBack: (() -> Unit)?,
    topRightLabel: String,
    onTopRight: () -> Unit,
    isExiting: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val pageKey = remember(stepIndex, stepCount, message) { "$stepIndex/$stepCount:$message" }
    val contentVisible = rememberStepContentVisible(pageKey, message)
    val topPadding by animateDpAsState(
        targetValue = if (contentVisible) 56.dp else 168.dp,
        animationSpec = tween(
            durationMillis = MessageTravelDuration,
            easing = TourEasing,
        ),
        label = "tour_message_travel",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TourBackground),
    ) {
        AnimatedVisibility(
            visible = !isExiting,
            enter = fadeIn(animationSpec = tween(durationMillis = 0)),
            exit = fadeOut(
                animationSpec = tween(
                    durationMillis = 280,
                    easing = TourEasing,
                )
            ),
            label = "step_page_visibility",
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .navigationBarsPadding(),
            ) {
                TourChromeBar(
                    stepIndex = stepIndex,
                    stepCount = stepCount,
                    onBack = onBack,
                    topRightLabel = topRightLabel,
                    onTopRight = onTopRight,
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 28.dp, top = 12.dp, end = 28.dp, bottom = 20.dp),
                ) {
                    Spacer(modifier = Modifier.height(topPadding))
                    StreamingStepMessage(
                        playKey = pageKey,
                        text = message,
                    )
                    Spacer(modifier = Modifier.height(32.dp))
                    AnimatedVisibility(
                        visible = contentVisible,
                        enter = fadeIn(
                            animationSpec = tween(
                                durationMillis = ContentFadeDuration,
                                delayMillis = 180,
                                easing = TourEasing,
                            )
                        ),
                        exit = fadeOut(animationSpec = tween(durationMillis = 180)),
                        label = "step_content_fade",
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                            content = content,
                        )
                    }
                    Spacer(modifier = Modifier.height(28.dp))
                }
            }
        }
    }
}

@Composable
private fun ProviderSetupStep(
    stepIndex: Int,
    stepCount: Int,
    replayMode: Boolean,
    selectedProvider: LlmProvider?,
    formState: ProviderFormState,
    isFetchingModels: Boolean,
    onSelectProvider: (LlmProvider) -> Unit,
    onFetchModels: (LlmProviderConfig, (List<String>, List<ModelCapability>) -> Unit) -> Unit,
    onExit: () -> Unit,
    onClose: () -> Unit,
    onReturnToLanding: () -> Unit,
    onComplete: () -> Unit,
) {
    val strings = rememberLabStrings()
    var stage by rememberSaveable(stepIndex, replayMode) { mutableStateOf(ProviderTourStage.PickProvider) }
    var isFinishing by rememberSaveable(stepIndex, replayMode) { mutableStateOf(false) }
    val provider = selectedProvider
    val isLoadingModels = formState.isFetchingModelsLocally || isFetchingModels
    val modelChoices = remember(provider, formState.baseUrl, formState.cachedModels) {
        prioritizedModelOptions(
            provider = provider,
            baseUrl = formState.baseUrl,
            cachedModels = formState.cachedModels,
        )
    }
    val canContinueFromCredentials = provider != null &&
        formState.baseUrl.trim().isNotBlank() &&
        (!provider.requiresApiKey(formState.baseUrl) || formState.apiKey.trim().isNotBlank())

    val message = when (stage) {
        ProviderTourStage.PickProvider -> if (strings.appLanguage == AppLanguage.SimplifiedChinese) "首先，我们来选择你的模型提供方。" else "First, let's choose your model provider."
        ProviderTourStage.Credentials -> if (strings.appLanguage == AppLanguage.SimplifiedChinese) "很好。填入密钥和基础 URL，然后我会获取模型。" else "Great. Add your key and base URL. I'll fetch the models after this."
        ProviderTourStage.Model -> if (strings.appLanguage == AppLanguage.SimplifiedChinese) "选好模型和生成参数后，继续完成本地权限配置。" else "Pick the model and generation settings, then finish local access setup."
    }
    val backAction: (() -> Unit)? = when (stage) {
        ProviderTourStage.PickProvider -> onReturnToLanding
        ProviderTourStage.Credentials -> { { stage = ProviderTourStage.PickProvider } }
        ProviderTourStage.Model -> { { stage = ProviderTourStage.Credentials } }
    }

    LaunchedEffect(isFinishing) {
        if (isFinishing) {
            delay(320)
            onComplete()
        }
    }

    ConversationStepPage(
        stepIndex = stepIndex,
        stepCount = stepCount,
        message = message,
        onBack = backAction,
        topRightLabel = if (replayMode) if (strings.appLanguage == AppLanguage.SimplifiedChinese) "关闭" else "Close" else if (strings.appLanguage == AppLanguage.SimplifiedChinese) "跳过" else "Skip",
        onTopRight = if (replayMode) onClose else onExit,
        isExiting = isFinishing,
    ) {
        AnimatedContent(
            targetState = stage,
            transitionSpec = {
                fadeIn(
                    animationSpec = tween(
                        durationMillis = ContentFadeDuration,
                        delayMillis = 160,
                        easing = TourEasing,
                    )
                ) togetherWith fadeOut(
                    animationSpec = tween(
                        durationMillis = 160,
                        easing = TourEasing,
                    )
                )
            },
            label = "provider_stage_transition",
        ) { currentStage ->
            when (currentStage) {
                ProviderTourStage.PickProvider -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        ProviderStageButton(
                            label = "OpenAI Responses",
                            subtitle = "OpenAI Responses API",
                            provider = LlmProvider.OpenAiResponses,
                            onClick = {
                                onSelectProvider(LlmProvider.OpenAiResponses)
                                stage = ProviderTourStage.Credentials
                            },
                        )
                        ProviderStageButton(
                            label = "OpenAI Chat Com...",
                            subtitle = "OpenAI Chat Completions API",
                            provider = LlmProvider.OpenAiCompatible,
                            onClick = {
                                onSelectProvider(LlmProvider.OpenAiCompatible)
                                stage = ProviderTourStage.Credentials
                            },
                        )
                        ProviderStageButton(
                            label = "Codex CLI",
                            subtitle = "Native Codex CLI bridge",
                            provider = LlmProvider.CodexCli,
                            onClick = {
                                onSelectProvider(LlmProvider.CodexCli)
                                stage = ProviderTourStage.Credentials
                            },
                        )
                        ProviderStageButton(
                            label = "AnyRouter",
                            subtitle = "Codex and Claude compatible API",
                            provider = LlmProvider.AnyRouter,
                            onClick = {
                                onSelectProvider(LlmProvider.AnyRouter)
                                stage = ProviderTourStage.Credentials
                            },
                        )
                        ProviderStageButton(
                            label = "DeepSeek",
                            subtitle = "Official DeepSeek API",
                            provider = LlmProvider.DeepSeekChat,
                            onClick = {
                                onSelectProvider(LlmProvider.DeepSeekChat)
                                stage = ProviderTourStage.Credentials
                            },
                        )
                        ProviderStageButton(
                            label = "Gemini",
                            subtitle = "Gemini GenerateContent API",
                            provider = LlmProvider.VertexExpress,
                            onClick = {
                                onSelectProvider(LlmProvider.VertexExpress)
                                stage = ProviderTourStage.Credentials
                            },
                        )
                        ProviderStageButton(
                            label = "Anthropic",
                            subtitle = "Anthropic Messages API",
                            provider = LlmProvider.AnthropicMessages,
                            onClick = {
                                onSelectProvider(LlmProvider.AnthropicMessages)
                                stage = ProviderTourStage.Credentials
                            },
                        )
                        ProviderStageButton(
                            label = "Grok",
                            subtitle = "xAI Chat Completions API",
                            provider = LlmProvider.GrokChat,
                            onClick = {
                                onSelectProvider(LlmProvider.GrokChat)
                                stage = ProviderTourStage.Credentials
                            },
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "你以后可以在设置中更改。" else "You can change this later in Settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TourTextSecondary,
                        )
                    }
                }

                ProviderTourStage.Credentials -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        TinyLabel(
                            text = when (provider) {
                                LlmProvider.OpenAiResponses -> if (strings.appLanguage == AppLanguage.SimplifiedChinese) "正在使用 OpenAI Responses" else "Using OpenAI Responses"
                                LlmProvider.OpenAiCompatible -> if (strings.appLanguage == AppLanguage.SimplifiedChinese) "正在使用 OpenAI Chat Completions" else "Using OpenAI Chat Completions"
                                LlmProvider.CodexCli -> if (strings.appLanguage == AppLanguage.SimplifiedChinese) "正在使用 Codex CLI" else "Using Codex CLI"
                                LlmProvider.AnyRouter -> if (strings.appLanguage == AppLanguage.SimplifiedChinese) "正在使用 AnyRouter" else "Using AnyRouter"
                                LlmProvider.DeepSeekChat -> if (strings.appLanguage == AppLanguage.SimplifiedChinese) "正在使用 DeepSeek" else "Using DeepSeek"
                                LlmProvider.VertexExpress -> if (strings.appLanguage == AppLanguage.SimplifiedChinese) "正在使用 Gemini" else "Using Gemini"
                                LlmProvider.AnthropicMessages -> if (strings.appLanguage == AppLanguage.SimplifiedChinese) "正在使用 Anthropic" else "Using Anthropic"
                                LlmProvider.GrokChat -> if (strings.appLanguage == AppLanguage.SimplifiedChinese) "正在使用 Grok" else "Using Grok"
                                null -> if (strings.appLanguage == AppLanguage.SimplifiedChinese) "选择请求格式" else "Choose a request format"
                            },
                            color = when (provider) {
                                LlmProvider.VertexExpress -> TourBlue
                                LlmProvider.AnthropicMessages -> TourPurple
                                LlmProvider.AnyRouter -> TourPurple
                                LlmProvider.GrokChat -> TourBlue
                                LlmProvider.DeepSeekChat -> TourBlue
                                else -> TourGreen
                            },
                        )
                        MinimalInputField(
                            label = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "API 密钥" else "API key",
                            value = formState.apiKey,
                            placeholder = if (provider?.requiresApiKey(formState.baseUrl) == true) {
                                if (strings.appLanguage == AppLanguage.SimplifiedChinese) "此格式需要" else "Required for this format"
                            } else {
                                if (strings.appLanguage == AppLanguage.SimplifiedChinese) "可选" else "Optional"
                            },
                            onValueChange = { formState.apiKey = it },
                        )
                        MinimalInputField(
                            label = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "基础 URL" else "Base URL",
                            value = formState.baseUrl,
                            placeholder = "https://...",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            onValueChange = { formState.baseUrl = it },
                        )
                        PrimaryActionButton(
                            label = if (isLoadingModels) if (strings.appLanguage == AppLanguage.SimplifiedChinese) "正在加载模型..." else "Loading models..." else if (strings.appLanguage == AppLanguage.SimplifiedChinese) "下一步" else "Next",
                            enabled = canContinueFromCredentials && !isLoadingModels,
                            onClick = {
                                formState.isFetchingModelsLocally = true
                                onFetchModels(formState.buildConfig()) { models, capabilities ->
                                    val ordered = prioritizedModelOptions(
                                        provider = provider,
                                        baseUrl = formState.baseUrl,
                                        cachedModels = models,
                                    )
                                    val capabilityMap = capabilities.associateBy { it.modelId }
                                    formState.cachedModels = ordered
                                    formState.modelCapabilities = ordered.map { model ->
                                        capabilityMap[model] ?: ModelCapability(
                                            modelId = model,
                                            parameters = inferModelParameterSupport(
                                                provider ?: formState.selectedProvider,
                                                model,
                                            ),
                                        )
                                    }
                                    formState.enabledModelIds = ordered
                                    if (ordered.isNotEmpty()) {
                                        formState.modelId = ordered.first()
                                    }
                                    formState.isFetchingModelsLocally = false
                                    stage = ProviderTourStage.Model
                                }
                            },
                            isLoading = isLoadingModels,
                        )
                    }
                }

                ProviderTourStage.Model -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        Text(
                            text = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "如果我能找到更合适的模型，我会把它们排在前面。" else "I'll place the best matches first when I can find them.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TourTextSecondary,
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            modelChoices.take(8).forEach { model ->
                                ModelOptionButton(
                                    label = model,
                                    selected = formState.modelId.trim().equals(model, ignoreCase = true),
                                    onClick = {
                                        formState.modelId = model
                                        formState.enabledModelIds = (listOf(model) + formState.enabledModelIds)
                                            .map(String::trim)
                                            .filter(String::isNotEmpty)
                                            .distinct()
                                    },
                                )
                            }
                        }
                        MinimalInputField(
                            label = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "模型" else "Model",
                            value = if (modelChoices.any { it.equals(formState.modelId.trim(), ignoreCase = true) }) {
                                ""
                            } else {
                                formState.modelId
                            },
                            placeholder = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "或者输入你自己的模型" else "Or type your own model",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            onValueChange = { value ->
                                formState.modelId = value
                                val trimmed = value.trim()
                                if (trimmed.isNotEmpty()) {
                                    formState.enabledModelIds = (listOf(trimmed) + formState.enabledModelIds)
                                        .map(String::trim)
                                        .filter(String::isNotEmpty)
                                        .distinct()
                                }
                            },
                        )
                        provider?.let { selectedProvider ->
                            val selectedModel = formState.modelId.trim()
                            val parameterSupport = formState.modelCapabilities
                                .firstOrNull { it.modelId.equals(selectedModel, ignoreCase = true) }
                                ?.parameters
                                ?: inferModelParameterSupport(selectedProvider, selectedModel)
                            OnboardingGenerationParamsSection(
                                appLanguage = strings.appLanguage,
                                provider = selectedProvider,
                                modelId = selectedModel,
                                support = parameterSupport,
                                temperature = formState.temperature,
                                onTemperatureChange = { formState.temperature = it },
                                topP = formState.topP,
                                onTopPChange = { formState.topP = it },
                                maxTokens = formState.maxTokens,
                                onMaxTokensChange = { formState.maxTokens = it },
                                reasoningEffort = formState.reasoningEffort,
                                onReasoningEffortChange = { formState.reasoningEffort = it },
                                verbosity = formState.verbosity,
                                onVerbosityChange = { formState.verbosity = it },
                                topK = formState.topK,
                                onTopKChange = { formState.topK = it },
                                presencePenalty = formState.presencePenalty,
                                onPresencePenaltyChange = { formState.presencePenalty = it },
                                frequencyPenalty = formState.frequencyPenalty,
                                onFrequencyPenaltyChange = { formState.frequencyPenalty = it },
                                seed = formState.seed,
                                onSeedChange = { formState.seed = it },
                            )
                        }
                        PrimaryActionButton(
                            label = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "继续配置" else "Continue setup",
                            enabled = provider != null && formState.isValid(emptySet()),
                            onClick = { isFinishing = true },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TermuxStep(
    stepIndex: Int,
    stepCount: Int,
    setupState: TermuxSetupState,
    rootSetupState: RootSetupState,
    onClose: () -> Unit,
    onContinue: () -> Unit,
    onRootConfigured: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenAppPermissions: () -> Unit,
    onOpenTermuxSettings: () -> Unit,
    onOpenTermux: () -> Unit,
    onInstallTermux: () -> Unit,
    onRefresh: () -> Unit,
    onRefreshRootSetup: () -> Unit,
    onConfigureWithRoot: () -> Unit,
) {
    val strings = rememberLabStrings()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var shouldAutoContinue by rememberSaveable(stepIndex) { mutableStateOf(!setupState.isReady) }
    var showRootSetupPrompt by rememberSaveable(stepIndex) { mutableStateOf(true) }
    fun copyTermuxSetupCommand() {
        clipboardManager.setText(AnnotatedString(TermuxContract.ExternalAppsSetupCommand))
        Toast.makeText(
            context,
            if (strings.appLanguage == AppLanguage.SimplifiedChinese) "已复制 Termux 配置命令" else "Termux setup command copied",
            Toast.LENGTH_SHORT,
        ).show()
    }
    fun copyTermuxSetupCommandAndOpenTermux() {
        copyTermuxSetupCommand()
        onOpenTermux()
    }

    LaunchedEffect(stepIndex) {
        onRefreshRootSetup()
    }
    LaunchedEffect(showRootSetupPrompt, rootSetupState.isReady) {
        if (showRootSetupPrompt && rootSetupState.isReady) {
            delay(820)
            onRootConfigured()
        }
    }
    LaunchedEffect(showRootSetupPrompt, setupState.isReady) {
        if (!showRootSetupPrompt && shouldAutoContinue && setupState.isReady) {
            shouldAutoContinue = false
            delay(820)
            onContinue()
        }
    }

    ConversationStepPage(
        stepIndex = stepIndex,
        stepCount = stepCount,
        message = tr(
            strings,
            "Give Lab local access so tools can run on this device.",
            "授予本机访问权限，让工具可在设备上运行。",
        ),
        onBack = null,
        topRightLabel = strings.close,
        onTopRight = onClose,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (showRootSetupPrompt) {
                RootSetupPrompt(
                    rootSetupState = rootSetupState,
                    onUseRoot = onConfigureWithRoot,
                    onContinueManual = { showRootSetupPrompt = false },
                    onRootConfigured = onRootConfigured,
                    onInstallTermux = onInstallTermux,
                )
            } else {
                StepLead(
                    icon = Icons.Rounded.Terminal,
                    accent = termuxStatusColor(setupState.issue),
                    title = strings.termux,
                    body = termuxStatusSentence(setupState, strings.appLanguage),
                )
                when (setupState.issue) {
                    TermuxSetupIssue.Ready -> TourActionRow(
                        primaryLabel = strings.continueLabel,
                        onPrimary = onContinue,
                        secondaryLabel = strings.refresh,
                        onSecondary = onRefresh,
                    )

                    TermuxSetupIssue.NotInstalled -> TourActionRow(
                        primaryLabel = strings.install,
                        onPrimary = onInstallTermux,
                        secondaryLabel = strings.skip,
                        onSecondary = onContinue,
                    )

                    TermuxSetupIssue.PermissionMissing -> {
                        TourActionRow(
                            primaryLabel = strings.grantAccess,
                            onPrimary = onRequestPermission,
                            secondaryLabel = strings.skip,
                            onSecondary = onContinue,
                        )
                        SecondaryTextAction(label = tr(strings, "App settings", "应用设置"), onClick = onOpenAppPermissions)
                    }

                    TermuxSetupIssue.ExternalAppsDisabled -> {
                        TourActionRow(
                            primaryLabel = if (setupState.previouslyConfigured) tr(strings, "Open", "\u6253\u5f00") else tr(strings, "Copy and Open Termux", "复制并打开 Termux"),
                            onPrimary = if (setupState.previouslyConfigured) onOpenTermux else ::copyTermuxSetupCommandAndOpenTermux,
                            secondaryLabel = strings.skip,
                            onSecondary = onContinue,
                        )
                    }

                    TermuxSetupIssue.DispatchFailed -> {
                        TourActionRow(
                            primaryLabel = if (setupState.previouslyConfigured) tr(strings, "Open", "\u6253\u5f00") else strings.openTermux,
                            onPrimary = onOpenTermux,
                            secondaryLabel = strings.skip,
                            onSecondary = onContinue,
                        )
                        if (!setupState.previouslyConfigured) {
                            SecondaryTextAction(label = tr(strings, "Copy setup command", "复制配置命令"), onClick = ::copyTermuxSetupCommand)
                            SecondaryTextAction(label = tr(strings, "Termux settings", "Termux 设置"), onClick = onOpenTermuxSettings)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccessibilityStep(
    stepIndex: Int,
    stepCount: Int,
    accessibilityReady: Boolean,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRefresh: () -> Unit,
    onContinue: () -> Unit,
) {
    val strings = rememberLabStrings()
    var didAutoContinue by rememberSaveable(stepIndex) { mutableStateOf(false) }

    LaunchedEffect(accessibilityReady) {
        if (accessibilityReady && !didAutoContinue) {
            didAutoContinue = true
            delay(720)
            onContinue()
        }
    }

    ConversationStepPage(
        stepIndex = stepIndex,
        stepCount = stepCount,
        message = tr(
            strings,
            "Enable Lab accessibility so GUI actions can observe, click, type, and capture the screen.",
            "启用 Lab 无障碍服务，让图形动作可以观察、点击、输入和截图。",
        ),
        onBack = onBack,
        topRightLabel = strings.close,
        onTopRight = onClose,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            StepLead(
                icon = Icons.Rounded.VerifiedUser,
                accent = if (accessibilityReady) TourGreen else TourGold,
                title = tr(strings, "Accessibility", "无障碍"),
                body = if (accessibilityReady) {
                    tr(strings, "GUI Control is ready.", "图形控制已就绪。")
                } else {
                    tr(
                        strings,
                        "Android requires you to enable this service in system settings.",
                        "Android 要求你在系统设置中手动启用此服务。",
                    )
                },
            )
            if (accessibilityReady) {
                TourActionRow(
                    primaryLabel = strings.continueLabel,
                    onPrimary = onContinue,
                    secondaryLabel = strings.refresh,
                    onSecondary = onRefresh,
                )
            } else {
                TourActionRow(
                    primaryLabel = tr(strings, "Open Accessibility", "打开无障碍"),
                    onPrimary = onOpenAccessibilitySettings,
                    secondaryLabel = strings.refresh,
                    onSecondary = onRefresh,
                )
                SecondaryTextAction(
                    label = strings.continueLabel,
                    onClick = onContinue,
                )
            }
        }
    }
}

@Composable
private fun RootSetupPrompt(
    rootSetupState: RootSetupState,
    onUseRoot: () -> Unit,
    onContinueManual: () -> Unit,
    onRootConfigured: () -> Unit,
    onInstallTermux: () -> Unit,
) {
    val strings = rememberLabStrings()
    StepLead(
        icon = Icons.Rounded.VerifiedUser,
        accent = when (rootSetupState.issue) {
            RootSetupIssue.Ready -> TourGreen
            RootSetupIssue.Available,
            RootSetupIssue.PermissionPending,
            RootSetupIssue.Running -> TourBlue
            RootSetupIssue.PermissionDenied,
            RootSetupIssue.TermuxNotInstalled,
            RootSetupIssue.Failed -> TourGold
            RootSetupIssue.Unknown,
            RootSetupIssue.Unavailable -> TourTextSecondary
        },
        title = tr(strings, "Root shortcut", "根配置"),
        body = rootSetupPromptBody(rootSetupState, strings),
    )

    when (rootSetupState.issue) {
        RootSetupIssue.Running,
        RootSetupIssue.PermissionPending -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    color = TourBlue,
                )
                Text(
                    text = tr(strings, "Waiting for root authorization...", "正在等待根权限授权..."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TourTextSecondary,
                )
            }
            SecondaryTextAction(
                label = tr(strings, "Continue manual setup", "继续手动配置"),
                onClick = onContinueManual,
            )
        }

        RootSetupIssue.Ready -> TourActionRow(
            primaryLabel = strings.continueLabel,
            onPrimary = onRootConfigured,
            secondaryLabel = tr(strings, "Manual setup", "手动配置"),
            onSecondary = onContinueManual,
        )

        RootSetupIssue.TermuxNotInstalled -> TourActionRow(
            primaryLabel = strings.install,
            onPrimary = onInstallTermux,
            secondaryLabel = tr(strings, "Continue manual setup", "继续手动配置"),
            onSecondary = onContinueManual,
        )

        RootSetupIssue.Available -> {
            TourActionRow(
                primaryLabel = tr(strings, "Use Root setup", "使用根配置"),
                onPrimary = onUseRoot,
                secondaryLabel = tr(strings, "Continue manual setup", "继续手动配置"),
                onSecondary = onContinueManual,
            )
        }

        RootSetupIssue.Unknown,
        RootSetupIssue.Unavailable,
        RootSetupIssue.PermissionDenied,
        RootSetupIssue.Failed -> TourActionRow(
            primaryLabel = tr(strings, "Use Root setup", "使用根配置"),
            onPrimary = onUseRoot,
            secondaryLabel = tr(strings, "Continue manual setup", "继续手动配置"),
            onSecondary = onContinueManual,
        )
    }
}

private fun rootSetupPromptBody(
    rootSetupState: RootSetupState,
    strings: LabStrings,
): String = when (rootSetupState.issue) {
    RootSetupIssue.Unknown -> tr(
        strings,
        "Root can finish setup.",
        "根权限可完成本机配置。",
    )

    RootSetupIssue.Available -> tr(
        strings,
        "Grant su to skip manual Termux setup.",
        "授予 su，可跳过手动配置。",
    )

    RootSetupIssue.Running -> tr(
        strings,
        "Enabling Termux commands and Root device control.",
        "正在启用 Termux 命令和根权限设备控制。",
    )

    RootSetupIssue.PermissionPending -> rootSetupState.detail.ifBlank {
        tr(strings, "Grant su to Lab, then retry.", "授予 Lab su 后重试。")
    }

    RootSetupIssue.Ready -> tr(
        strings,
        "Root is ready.",
        "根权限已就绪。",
    )

    RootSetupIssue.Unavailable -> tr(
        strings,
        "Try Root, or continue manually.",
        "可尝试根权限，或手动继续。",
    )

    RootSetupIssue.PermissionDenied -> rootSetupState.detail.ifBlank {
        tr(strings, "Root access was denied or timed out.", "根权限访问被拒绝或超时。")
    }

    RootSetupIssue.TermuxNotInstalled -> tr(
        strings,
        "Install Termux first, then retry.",
        "先安装 Termux，再重试。",
    )

    RootSetupIssue.Failed -> rootSetupState.detail.ifBlank {
        tr(strings, "Root failed. Retry or continue manually.", "根权限失败，可重试或手动继续。")
    }
}

@Composable
private fun AgentModeAuthorizationStep(
    stepIndex: Int,
    stepCount: Int,
    initialMethod: AgentModeAuthorizationMethod,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onContinue: (Boolean, AgentModeAuthorizationMethod) -> Unit,
) {
    val strings = rememberLabStrings()
    ConversationStepPage(
        stepIndex = stepIndex,
        stepCount = stepCount,
        message = tr(strings, "GUI Control needs Root or Shizuku.", "图形控制需要根权限或 Shizuku。"),
        onBack = onBack,
        topRightLabel = strings.close,
        onTopRight = onClose,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            StepLead(
                icon = Icons.Rounded.SmartToy,
                accent = TourGreen,
                title = strings.agentMode,
                body = tr(strings, "Choose a method, or set it later.", "选择授权方式，或稍后配置。"),
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AgentModeStageButton(
                    label = "Shizuku",
                    subtitle = tr(strings, "Use Shizuku when it is installed.", "已安装 Shizuku 时使用。"),
                    drawableRes = R.drawable.shizuku_mark,
                    onClick = { onContinue(true, AgentModeAuthorizationMethod.Shizuku) },
                )
                AgentModeStageButton(
                    label = tr(strings, "Root", "根权限"),
                    subtitle = tr(strings, "Use root access on rooted devices.", "已取得根权限的设备使用提权输入。"),
                    drawableRes = R.drawable.root_mark,
                    onClick = { onContinue(true, AgentModeAuthorizationMethod.Root) },
                )
                AgentModeStageButton(
                    label = strings.skip,
                    subtitle = tr(strings, "Set GUI Control later in Settings.", "稍后在设置中配置图形控制。"),
                    drawableRes = R.drawable.skip_mark,
                    onClick = { onContinue(false, initialMethod) },
                )
            }
        }
    }
}

@Composable
private fun TavilyStep(
    stepIndex: Int,
    stepCount: Int,
    value: String,
    onValueChange: (String) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onContinue: () -> Unit,
) {
    val strings = rememberLabStrings()
    ConversationStepPage(
        stepIndex = stepIndex,
        stepCount = stepCount,
        message = tr(strings, "Search is optional.", "搜索可选。"),
        onBack = onBack,
        topRightLabel = strings.close,
        onTopRight = onClose,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            BrandStepLead(
                drawableRes = R.drawable.tavily_mark,
                title = "Tavily",
                body = tr(strings, "URL fetch works without it.", "网页抓取无需配置。"),
            )
            MinimalInputField(
                label = tr(strings, "API key", "API 密钥"),
                value = value,
                placeholder = tr(strings, "Paste it here", "粘贴到这里"),
                onValueChange = onValueChange,
            )
            PrimaryActionButton(
                label = strings.continueLabel,
                onClick = onContinue,
            )
        }
    }
}

@Composable
private fun SummaryStep(
    stepIndex: Int,
    stepCount: Int,
    message: String,
    title: String,
    icon: ImageVector,
    accent: Color,
    lineOne: String,
    lineTwo: String,
    chips: List<String>,
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    tertiaryLabel: String? = null,
    onTertiary: (() -> Unit)? = null,
    onClose: () -> Unit,
) {
    val strings = rememberLabStrings()
    ConversationStepPage(
        stepIndex = stepIndex,
        stepCount = stepCount,
        message = message,
        onBack = onTertiary,
        topRightLabel = strings.close,
        onTopRight = onClose,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            StepLead(
                icon = icon,
                accent = accent,
                title = title,
                body = lineOne,
            )
            Text(
                text = lineTwo,
                style = MaterialTheme.typography.bodyMedium,
                color = TourTextSecondary,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                chips.forEach { chip ->
                    PassiveChip(label = chip)
                }
            }
            PrimaryActionButton(
                label = primaryLabel,
                onClick = onPrimary,
            )
            if (secondaryLabel != null && onSecondary != null) {
                SecondaryTextAction(
                    label = secondaryLabel,
                    onClick = onSecondary,
                )
            }
            if (tertiaryLabel != null && onTertiary != null) {
                SecondaryTextAction(
                    label = tertiaryLabel,
                    onClick = onTertiary,
                    color = TourTextSecondary,
                )
            }
        }
    }
}

@Composable
private fun rememberStepContentVisible(
    key: Any,
    message: String,
): Boolean {
    var visible by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key, message) {
        visible = false
        delay(messageRevealDuration(message) + MessageSettleDelayMillis)
        visible = true
    }
    return visible
}

@Composable
private fun StepTopBar(
    stepIndex: Int,
    stepCount: Int,
    onBack: (() -> Unit)?,
    topRightLabel: String,
    onTopRight: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = TourTextPrimary,
                )
            }
        } else {
            Spacer(modifier = Modifier.size(40.dp))
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(stepCount) { index ->
                Box(
                    modifier = Modifier
                        .width(if (index + 1 == stepIndex) 20.dp else 7.dp)
                        .height(7.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (index + 1 == stepIndex) TourTextPrimary else TourDivider),
                )
            }
        }

        TextButton(onClick = onTopRight) {
            Text(
                text = topRightLabel,
                color = TourTextSecondary,
            )
        }
    }
}

@Composable
private fun StreamingStepMessage(
    playKey: Any,
    text: String,
) {
    var revealed by remember(playKey, text) { mutableStateOf("") }
    LaunchedEffect(playKey, text) {
        revealed = ""
        splitRevealUnits(text).forEach { unit ->
            delay(revealUnitDelay(unit))
            revealed += unit
        }
    }
    Text(
        text = revealed.ifEmpty { " " },
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Medium),
        color = TourTextPrimary,
    )
}

@Composable
private fun StepLead(
    icon: ImageVector,
    accent: Color,
    title: String,
    body: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TourTextPrimary,
            )
        }
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = TourTextSecondary,
        )
    }
}

@Composable
private fun BrandStepLead(
    @DrawableRes drawableRes: Int,
    title: String,
    body: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BrandMarkBadge(drawableRes = drawableRes)
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TourTextPrimary,
            )
        }
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = TourTextSecondary,
        )
    }
}

@Composable
private fun TinyLabel(
    text: String,
    color: Color,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
    )
}

@Composable
private fun ProviderStageButton(
    label: String,
    subtitle: String,
    provider: LlmProvider,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(86.dp),
        shape = RoundedCornerShape(26.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = TourSurface,
            contentColor = TourTextPrimary,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ProviderBrandBadge(provider = provider)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = TourTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TourTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ProviderBrandBadge(
    provider: LlmProvider,
) {
    BrandMarkBadge(drawableRes = providerBrandDrawable(provider))
}

@DrawableRes
private fun providerBrandDrawable(provider: LlmProvider): Int = when (provider) {
    LlmProvider.OpenAiResponses -> R.drawable.openai_mark
    LlmProvider.OpenAiCompatible -> R.drawable.openai_mark
    LlmProvider.CodexCli -> R.drawable.openai_mark
    LlmProvider.AnyRouter -> R.drawable.openai_mark
    LlmProvider.DeepSeekChat -> R.drawable.openai_mark
    LlmProvider.VertexExpress -> R.drawable.googlecloud_mark
    LlmProvider.AnthropicMessages -> R.drawable.anthropic_mark
    LlmProvider.GrokChat -> R.drawable.openai_mark
}

@Composable
private fun BrandMarkBadge(
    @DrawableRes drawableRes: Int,
) {
    val imageSize = if (drawableRes == R.drawable.openai_mark) 30.dp else 32.dp
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(LabSurface),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(id = drawableRes),
            contentDescription = null,
            modifier = Modifier.size(imageSize),
        )
    }
}

@Composable
private fun AgentModeStageButton(
    label: String,
    subtitle: String,
    @DrawableRes drawableRes: Int,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(86.dp),
        shape = RoundedCornerShape(26.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = TourSurface,
            contentColor = TourTextPrimary,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            BrandMarkBadge(drawableRes = drawableRes)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = TourTextPrimary,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TourTextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ModelOptionButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) TourButton else TourSurface,
            contentColor = if (selected) LabOnPrimary else TourTextPrimary,
        ),
    ) {
        Text(
            text = label,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Start,
        )
    }
}

@Composable
private fun OnboardingGenerationParamsSection(
    appLanguage: AppLanguage,
    provider: LlmProvider,
    modelId: String,
    support: ModelParameterSupport,
    temperature: String,
    onTemperatureChange: (String) -> Unit,
    topP: String,
    onTopPChange: (String) -> Unit,
    maxTokens: String,
    onMaxTokensChange: (String) -> Unit,
    reasoningEffort: String,
    onReasoningEffortChange: (String) -> Unit,
    verbosity: String,
    onVerbosityChange: (String) -> Unit,
    topK: String,
    onTopKChange: (String) -> Unit,
    presencePenalty: String,
    onPresencePenaltyChange: (String) -> Unit,
    frequencyPenalty: String,
    onFrequencyPenaltyChange: (String) -> Unit,
    seed: String,
    onSeedChange: (String) -> Unit,
) {
    val hasVisualParameters = support.temperature ||
        support.topP ||
        support.maxTokens ||
        support.reasoningEffort ||
        support.verbosity ||
        support.topK ||
        support.presencePenalty ||
        support.frequencyPenalty ||
        support.seed
    if (!hasVisualParameters) return

    val temperatureMax = maxLlmTemperatureForModel(provider, modelId)
    val temperatureRangeLabel = if (temperatureMax <= 1.0) LlmTopPRangeLabel else LlmTemperatureRangeLabel
    val temperatureOptions = if (temperatureMax <= 1.0) {
        listOf("", "0", "0.2", "0.7", "1")
    } else {
        listOf("", "0", "0.2", "0.7", "1", "1.5", "2")
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (appLanguage == AppLanguage.SimplifiedChinese) "生成参数" else "Generation settings",
            style = MaterialTheme.typography.labelLarge,
            color = TourTextSecondary,
        )
        if (support.reasoningEffort) {
            OnboardingChoiceRow(
                label = if (appLanguage == AppLanguage.SimplifiedChinese) "思考等级" else "Reasoning effort",
                selectedValue = reasoningEffort,
                options = reasoningEffortOptionsForModel(provider, modelId),
                defaultLabel = if (appLanguage == AppLanguage.SimplifiedChinese) "默认" else "Default",
                onSelected = onReasoningEffortChange,
            )
        }
        if (support.verbosity) {
            OnboardingChoiceRow(
                label = if (appLanguage == AppLanguage.SimplifiedChinese) "回答详略" else "Verbosity",
                selectedValue = verbosity,
                options = verbosityOptionsForModel(provider, modelId),
                defaultLabel = if (appLanguage == AppLanguage.SimplifiedChinese) "默认" else "Default",
                onSelected = onVerbosityChange,
            )
        }
        if (support.maxTokens) {
            OnboardingChoiceRow(
                label = if (appLanguage == AppLanguage.SimplifiedChinese) "最大输出 ($LlmMaxTokensRangeLabel)" else "Max output ($LlmMaxTokensRangeLabel)",
                selectedValue = maxTokens,
                options = listOf("", "1024", "4096", "8192", "16384", "32768", "65536", "131072", "262144", "1048576"),
                defaultLabel = if (appLanguage == AppLanguage.SimplifiedChinese) "默认" else "Default",
                onSelected = onMaxTokensChange,
            )
        }
        if (support.temperature) {
            OnboardingChoiceRow(
                label = if (appLanguage == AppLanguage.SimplifiedChinese) "温度 ($temperatureRangeLabel)" else "Temperature ($temperatureRangeLabel)",
                selectedValue = temperature,
                options = temperatureOptions,
                defaultLabel = if (appLanguage == AppLanguage.SimplifiedChinese) "默认" else "Default",
                onSelected = onTemperatureChange,
            )
        }
        if (support.topP) {
            OnboardingChoiceRow(
                label = "Top P ($LlmTopPRangeLabel)",
                selectedValue = topP,
                options = listOf("", "0.5", "0.8", "0.9", "1"),
                defaultLabel = if (appLanguage == AppLanguage.SimplifiedChinese) "默认" else "Default",
                onSelected = onTopPChange,
            )
        }
        if (support.topK) {
            OnboardingChoiceRow(
                label = "Top K ($LlmTopKRangeLabel)",
                selectedValue = topK,
                options = listOf("", "20", "32", "40", "64", "100", "1000"),
                defaultLabel = if (appLanguage == AppLanguage.SimplifiedChinese) "默认" else "Default",
                onSelected = onTopKChange,
            )
        }
        if (support.presencePenalty) {
            OnboardingChoiceRow(
                label = if (appLanguage == AppLanguage.SimplifiedChinese) "存在惩罚 ($LlmPenaltyRangeLabel)" else "Presence penalty ($LlmPenaltyRangeLabel)",
                selectedValue = presencePenalty,
                options = listOf("", "-2", "-1", "0", "0.5", "1", "2"),
                defaultLabel = if (appLanguage == AppLanguage.SimplifiedChinese) "默认" else "Default",
                onSelected = onPresencePenaltyChange,
            )
        }
        if (support.frequencyPenalty) {
            OnboardingChoiceRow(
                label = if (appLanguage == AppLanguage.SimplifiedChinese) "频率惩罚 ($LlmPenaltyRangeLabel)" else "Frequency penalty ($LlmPenaltyRangeLabel)",
                selectedValue = frequencyPenalty,
                options = listOf("", "-2", "-1", "0", "0.5", "1", "2"),
                defaultLabel = if (appLanguage == AppLanguage.SimplifiedChinese) "默认" else "Default",
                onSelected = onFrequencyPenaltyChange,
            )
        }
        if (support.seed) {
            OnboardingChoiceRow(
                label = "Seed",
                selectedValue = seed,
                options = listOf("", "1", "42", "1234"),
                defaultLabel = if (appLanguage == AppLanguage.SimplifiedChinese) "默认" else "Default",
                onSelected = onSeedChange,
            )
        }
    }
}

@Composable
private fun OnboardingChoiceRow(
    label: String,
    selectedValue: String,
    options: List<String>,
    defaultLabel: String,
    onSelected: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TourTextSecondary,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.distinct().forEach { option ->
                val selected = selectedValue.trim() == option
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (selected) TourButton else TourSurface)
                        .labClickable(haptic = LabHaptic.Confirm) { onSelected(option) }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = option.ifBlank { defaultLabel },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) LabOnPrimary else TourTextPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun PassiveChip(
    label: String,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(TourSurface)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = TourTextPrimary,
        )
    }
}

@Composable
private fun MinimalInputField(
    label: String,
    value: String,
    placeholder: String,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onValueChange: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = TourTextSecondary,
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .tourBringIntoViewOnFocus(),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = TourTextPrimary),
            cursorBrush = SolidColor(TourTextPrimary),
            singleLine = true,
            keyboardOptions = keyboardOptions,
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 10.dp),
                ) {
                    if (value.isBlank()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = TourTextTertiary,
                        )
                    }
                    innerTextField()
                }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.tourBringIntoViewOnFocus(): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()

    bringIntoViewRequester(requester)
        .onFocusChanged { focusState ->
            if (focusState.isFocused) {
                scope.launch {
                    delay(250)
                    requester.bringIntoView()
                }
            }
        }
}

@Composable
private fun PrimaryActionButton(
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
    onClick: () -> Unit,
    isLoading: Boolean = false,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = TourButton,
            contentColor = LabOnPrimary,
            disabledContainerColor = TourDivider,
            disabledContentColor = TourTextSecondary,
        ),
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 1.8.dp,
                color = LabOnPrimary,
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(label)
    }
}

@Composable
private fun TourActionRow(
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String,
    onSecondary: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PrimaryActionButton(
            label = primaryLabel,
            modifier = Modifier.weight(1f),
            onClick = onPrimary,
        )
        TextButton(
            onClick = onSecondary,
            modifier = Modifier.weight(0.62f),
        ) {
            Text(
                text = secondaryLabel,
                color = TourTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SecondaryTextAction(
    label: String,
    onClick: () -> Unit,
    color: Color = TourTextPrimary,
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            color = color,
        )
    }
}

private fun splitRevealUnits(text: String): List<String> {
    if (text.isBlank()) return emptyList()
    val units = mutableListOf<String>()
    val builder = StringBuilder()
    text.forEach { char ->
        builder.append(char)
        val shouldSplit = char == ' ' || char == '\n' || char == '.' || char == '!' || char == '?' || char == ','
        if (shouldSplit) {
            units += builder.toString()
            builder.clear()
        }
    }
    if (builder.isNotEmpty()) {
        units += builder.toString()
    }
    return units
}

private fun revealUnitDelay(unit: String): Long {
    val trimmed = unit.trim()
    if (trimmed.isEmpty()) return 18L
    if (trimmed.length == 1 && trimmed.first() in setOf('.', ',', '!', '?')) return 180L
    return (80L + trimmed.length * 18L).coerceIn(96L, 240L)
}

private fun messageRevealDuration(message: String): Long {
    val total = splitRevealUnits(message).sumOf(::revealUnitDelay)
    return total.coerceIn(MessageMinDurationMillis, MessageMaxDurationMillis)
}

internal fun prioritizedModelOptions(
    provider: LlmProvider?,
    baseUrl: String,
    cachedModels: List<String>,
): List<String> {
    val configuredModels = provider?.let(::defaultModelIdsForProvider).orEmpty()
    val orderedModels = normalizeRoutableModelIds(
        providerType = provider ?: LlmProvider.OpenAiCompatible,
        modelIds = cachedModels + configuredModels,
    )
        .sortedWith(
            compareBy<String> { preferredModelRank(it) }
                .thenBy { providerModelRank(provider, it) }
                .thenBy { it.lowercase() },
        )
    return orderedModels.withAutomaticChatModelFirst(provider, baseUrl)
}

private fun preferredModelRank(model: String): Int {
    val normalized = model.lowercase()
    return when {
        normalized.contains("gpt-5.5") -> 0
        normalized.contains("gpt-5.4") -> 1
        normalized.contains("deepseek-v4-pro") -> 2
        normalized.contains("deepseek-v4-flash") -> 3
        normalized.contains("gemini-3-flash") || normalized.contains("gemini 3 flash") -> 4
        normalized.contains("gemini-3.1-pro") || normalized.contains("gemini 3.1 pro") -> 5
        normalized.contains("claude-4.6-sonnet") || normalized.contains("claude 4.6 sonnet") -> 6
        else -> 10
    }
}

private fun List<String>.withAutomaticChatModelFirst(
    provider: LlmProvider?,
    baseUrl: String,
): List<String> {
    if (isEmpty() || provider == null) return this
    if (provider == LlmProvider.AnyRouter) return this
    val onboardingConfig = LlmProviderConfig(
        id = "onboarding",
        providerId = provider.storageValue,
        name = provider.displayName,
        providerType = provider,
        apiKey = "",
        baseUrl = baseUrl,
        modelId = first(),
        cachedModels = this,
        enabledModelIds = this,
    )
    val options = listOf(onboardingConfig).availableModelOptions()
    val automaticModel = options.findModelOption(
        options.resolveAutomaticModelKey(AutomaticModelPurpose.Chat)
    )?.modelId ?: return this
    return (listOf(automaticModel) + filterNot { it.equals(automaticModel, ignoreCase = true) })
        .distinctBy { it.lowercase() }
}

private fun providerModelRank(
    provider: LlmProvider?,
    model: String,
): Int = when (provider) {
    LlmProvider.OpenAiResponses -> when {
        model.lowercase().contains("gpt") -> 0
        else -> 5
    }

    LlmProvider.OpenAiCompatible -> when {
        model.lowercase().contains("gpt") -> 0
        model.lowercase().contains("claude") -> 1
        model.lowercase().contains("gemini") -> 2
        else -> 5
    }

    LlmProvider.CodexCli -> when {
        model.lowercase().contains("gpt") -> 0
        else -> 5
    }

    LlmProvider.AnyRouter -> when {
        lab.app.data.isAnyRouterCodexModel(model) -> 0
        model.lowercase().contains("claude-opus") -> 1
        model.lowercase().contains("claude") -> 2
        model.lowercase().contains("gemini") -> 3
        else -> 5
    }

    LlmProvider.VertexExpress -> when {
        model.lowercase().contains("gemini") -> 0
        else -> 5
    }

    LlmProvider.DeepSeekChat -> when (model.lowercase()) {
        "deepseek-v4-pro" -> 0
        "deepseek-v4-flash" -> 1
        "deepseek-reasoner" -> 2
        "deepseek-chat" -> 3
        else -> 5
    }

    LlmProvider.GrokChat -> when {
        model.lowercase().contains("grok") -> 0
        else -> 5
    }
    LlmProvider.AnthropicMessages -> when {
        model.lowercase().contains("claude") -> 0
        else -> 5
    }

    null -> 5
}

private fun termuxStatusSentence(
    setupState: TermuxSetupState,
    appLanguage: AppLanguage,
): String = setupState.detail.ifBlank {
    when (setupState.issue) {
        TermuxSetupIssue.Ready -> if (appLanguage == AppLanguage.SimplifiedChinese) "本地工具已就绪。" else "Local tools are ready."
        TermuxSetupIssue.NotInstalled -> if (appLanguage == AppLanguage.SimplifiedChinese) "安装 Termux 后返回。" else "Install Termux, then return."
        TermuxSetupIssue.PermissionMissing -> if (appLanguage == AppLanguage.SimplifiedChinese) "在系统权限中授权命令。" else "Grant command permission in Android settings."
        TermuxSetupIssue.ExternalAppsDisabled -> if (setupState.previouslyConfigured) {
            if (appLanguage == AppLanguage.SimplifiedChinese) {
                "打开 Termux 后返回刷新。"
            } else {
                "Open Termux, then return and refresh."
            }
        } else if (appLanguage == AppLanguage.SimplifiedChinese) "复制命令，在 Termux 运行后刷新。" else "Copy the command, run it in Termux, then refresh."
        TermuxSetupIssue.DispatchFailed -> if (setupState.previouslyConfigured) {
            if (appLanguage == AppLanguage.SimplifiedChinese) {
                "打开 Termux 后返回刷新。"
            } else {
                "Open Termux, then return and refresh."
            }
        } else if (appLanguage == AppLanguage.SimplifiedChinese) "打开 Termux 后刷新。" else "Open Termux, then refresh."
    }
}

private fun termuxStatusColor(issue: TermuxSetupIssue): Color = when (issue) {
    TermuxSetupIssue.Ready -> TourGreen
    TermuxSetupIssue.NotInstalled -> TourGold
    TermuxSetupIssue.PermissionMissing -> TourGold
    TermuxSetupIssue.ExternalAppsDisabled -> TourPurple
    TermuxSetupIssue.DispatchFailed -> TourBlue
}
