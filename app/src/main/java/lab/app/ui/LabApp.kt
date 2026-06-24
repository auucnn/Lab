package lab.app.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Patterns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.content.FileProvider
import lab.app.data.LabPrivacyPolicyUrl
import lab.app.data.LabWebsiteUrl
import lab.app.data.AgentModeAuthorizationMethod
import lab.app.data.AppSettings
import lab.app.data.AutomaticModelPurpose
import lab.app.data.LlmProviderConfig
import lab.app.data.ProviderModelOption
import lab.app.data.buildModelOptionKey
import lab.app.data.WorkspaceFileBridge
import lab.app.data.availableModelOptions
import lab.app.data.inferModelParameterSupport
import lab.app.data.resolveAutomaticModelKey
import lab.app.termux.TermuxContract
import lab.app.termux.TermuxSetupIssue
import lab.app.termux.TermuxSetupState
import lab.app.ui.theme.LabBackground
import lab.app.ui.theme.LabOnPrimary
import lab.app.ui.theme.LabLink
import lab.app.ui.theme.LabOnSurface
import lab.app.ui.theme.LabOnSurfaceVariant
import lab.app.ui.theme.LabPrimary
import lab.app.ui.theme.LabScrim
import lab.app.ui.theme.LabSurface
import lab.app.ui.theme.LabTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File


private sealed interface PendingSaveTarget {
    data class Attachment(val attachment: ChatAttachment) : PendingSaveTarget
    data class WorkspaceFile(val rawLink: String) : PendingSaveTarget
}

private const val ScreenTransitionDuration = 320
private val ScreenTransitionEasing = CubicBezierEasing(0.22f, 0.84f, 0.18f, 1f)
private const val AssistantLocalFileOpenByteLimit = 32 * 1024 * 1024
private const val AssistantLocalFileCacheDirectory = "assistant-local-open"
private const val PrivacyPolicyAnnotationTag = "privacy_policy"

private fun tr(strings: LabStrings, english: String, chinese: String): String =
    if (strings.appLanguage == lab.app.data.AppLanguage.SimplifiedChinese) chinese else english

private fun AppScreen.depth(): Int = when (this) {
    AppScreen.Onboarding -> 0
    AppScreen.Chat -> 1
    AppScreen.Settings -> 2
}

@Composable
fun LabApp(
    viewModel: LabViewModel = viewModel(),
    onPrivacyPolicyAccepted: () -> Unit = {},
) {
    val uiState = viewModel.uiState.collectAsStateWithLifecycle().value
    val strings = remember(uiState.settings.language) { labStringsFor(uiState.settings.language) }

    LabLocalization(uiState.settings.language) {
        LabTheme(themeMode = uiState.settings.themeMode) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = LabBackground,
            ) {
                LabAppContent(
                    viewModel = viewModel,
                    uiState = uiState,
                    strings = strings,
                    onPrivacyPolicyAccepted = onPrivacyPolicyAccepted,
                )
            }
        }
    }
}

@Composable
private fun LabAppContent(
    viewModel: LabViewModel,
    uiState: LabUiState,
    strings: LabStrings,
    onPrivacyPolicyAccepted: () -> Unit,
) {
    val drawerState = rememberDrawerState(initialValue = androidx.compose.material3.DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboardManager = LocalClipboardManager.current
    val workspaceFileBridge = remember(context) { WorkspaceFileBridge(context) }
    val activeSession = uiState.sessions.firstOrNull { it.id == uiState.currentSessionId }
    val activeProviderConfig = uiState.providerConfigs.firstOrNull { it.isEnabled }
        ?: uiState.providerConfigs.firstOrNull()
    val currentSessionExecution = uiState.sessionExecutionStates[uiState.currentSessionId]
    val currentMessages = activeSession?.messages.orEmpty()
    val effectiveTermuxSetupState = effectiveTermuxSetupState(
        setupState = uiState.termuxSetupState,
        termuxSetupCompleted = uiState.settings.termuxSetupCompleted,
    )
    val agentModeReady = uiState.settings.agentModeAuthorizationEnabled &&
        effectiveTermuxSetupState.isReady &&
        uiState.agentModeAuthorizationState.isReady
    val environmentControlAvailable = agentModeReady
    val conversationModelOptions = remember(uiState.providerConfigs, uiState.settings) {
        buildConversationModelOptions(
            settings = uiState.settings,
            providerConfigs = uiState.providerConfigs,
        )
    }
    val selectedConversationModelKey = remember(
        activeSession?.selectedModelKey,
        uiState.draftSelectedModelKey,
        uiState.settings.defaultChatModelKey,
        conversationModelOptions,
    ) {
        resolveConversationModelKey(
            session = activeSession,
            draftSelectedModelKey = uiState.draftSelectedModelKey,
            defaultChatModelKey = uiState.settings.defaultChatModelKey,
            options = conversationModelOptions,
        )
    }
    val pendingToolInvocations = currentSessionExecution?.pendingToolInvocations.orEmpty()
    val pendingResponseBlocks = currentSessionExecution?.pendingResponseBlocks.orEmpty()
    val pendingAssistantText = currentSessionExecution?.pendingAssistantText.orEmpty()
    val pendingInputs = currentSessionExecution?.pendingInputs.orEmpty()
    val isCurrentSessionRunning = currentSessionExecution?.isRunning == true
    val currentWorkspaceDirectory = workspaceFileBridge.workspaceDirectory(
        sessionId = uiState.currentSessionId,
        mode = uiState.settings.agentWorkspaceMode,
    )

    LaunchedEffect(viewModel, context) {
        viewModel.transientMessages.collectLatest { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(uiState.appUpdate.pendingInstallUri) {
        val installUri = uiState.appUpdate.pendingInstallUri
        if (installUri.isNotBlank()) {
            requestApkInstall(context, Uri.parse(installUri))
            viewModel.consumePendingUpdateInstallUri()
        }
    }
    LaunchedEffect(uiState.settings.privacyPolicyAccepted) {
        if (uiState.settings.privacyPolicyAccepted) {
            onPrivacyPolicyAccepted()
        }
    }

    var pendingSaveTarget by remember { mutableStateOf<PendingSaveTarget?>(null) }
    var pendingSessionExportId by remember { mutableStateOf<String?>(null) }
    var pendingSkillZipCompletion by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    var pendingTermuxPermissionSource by remember { mutableStateOf("unknown") }
    val onPickedDocuments: (List<Uri>) -> Unit = { uris ->
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        viewModel.appendDraftAttachments(uris)
    }
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
        onResult = onPickedDocuments,
    )
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents(),
        onResult = onPickedDocuments,
    )
    val skillFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { treeUri ->
            if (treeUri != null) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                viewModel.installSkillFromDirectory(treeUri)
            }
        },
    )
    val skillZipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { zipUri ->
            val completion = pendingSkillZipCompletion
            pendingSkillZipCompletion = null
            if (zipUri != null) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        zipUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                viewModel.installSkillFromZip(zipUri) { success ->
                    completion?.invoke(success)
                }
            } else {
                completion?.invoke(false)
            }
        },
    )
    val saveAttachmentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
        onResult = { destinationUri ->
            val saveTarget = pendingSaveTarget
            pendingSaveTarget = null

            if (saveTarget == null || destinationUri == null) {
                return@rememberLauncherForActivityResult
            }

            scope.launch {
                val didSave = withContext(Dispatchers.IO) {
                    when (saveTarget) {
                        is PendingSaveTarget.Attachment -> saveAttachmentToDocument(
                            context = context,
                            attachment = saveTarget.attachment,
                            destinationUri = destinationUri,
                        )

                        is PendingSaveTarget.WorkspaceFile -> workspaceFileBridge.saveWorkspaceFileToDocument(
                            path = workspaceFileBridge.resolveLinkPath(saveTarget.rawLink),
                            destinationUri = destinationUri,
                        )
                    }
                }
                Toast.makeText(
                    context,
                    if (didSave) strings.fileSaved else strings.couldNotSaveFile,
                    Toast.LENGTH_SHORT,
                ).show()
            }
        },
    )
    val sessionExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
        onResult = { destinationUri ->
            val sessionId = pendingSessionExportId
            pendingSessionExportId = null
            if (sessionId != null && destinationUri != null) {
                viewModel.exportSessionToUri(sessionId, destinationUri)
            }
        },
    )
    val appDataExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
        onResult = { destinationUri ->
            if (destinationUri != null) {
                viewModel.exportAllDataToUri(destinationUri)
            }
        },
    )
    val logExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
        onResult = { destinationUri ->
            if (destinationUri != null) {
                viewModel.exportLogsToUri(destinationUri)
            }
        },
    )
    val appDataImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { sourceUri ->
            if (sourceUri != null) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        sourceUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                viewModel.importAllDataFromUri(sourceUri)
            }
        },
    )
    val termuxPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            val source = pendingTermuxPermissionSource
            pendingTermuxPermissionSource = "unknown"
            viewModel.trackPermissionResult(
                permission = "termux_run_command",
                granted = granted,
                source = source,
            )
            viewModel.refreshTermuxSetup()
            Toast.makeText(
                context,
                if (granted) strings.termuxAccessGranted else strings.termuxAccessNotGranted,
                Toast.LENGTH_SHORT,
            ).show()
        },
    )
    fun requestTermuxPermission(source: String) {
        viewModel.trackTermuxSetupStarted(source)
        viewModel.trackPermissionRequested(
            permission = "termux_run_command",
            source = source,
        )
        pendingTermuxPermissionSource = source
        termuxPermissionLauncher.launch(TermuxContract.RunCommandPermission)
    }

    fun startTermuxSetupAction(
        source: String,
        action: () -> Unit,
    ) {
        viewModel.trackTermuxSetupStarted(source)
        action()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshTermuxSetup()
                viewModel.refreshAgentModeAuthorization()
                viewModel.refreshAccessibilityState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (drawerState.isOpen) {
        BackHandler {
            scope.launch { drawerState.close() }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = uiState.currentScreen != AppScreen.Onboarding,
        scrimColor = LabScrim,
        drawerContent = {
            ConversationDrawer(
                sessions = uiState.sessions,
                selectedSessionId = uiState.currentSessionId,
                sessionExecutionStates = uiState.sessionExecutionStates,
                unviewedCompletedSessionIds = uiState.unviewedCompletedSessionIds,
                onNewChat = {
                    viewModel.startNewChat()
                    scope.launch { drawerState.close() }
                },
                onSessionSelected = { sessionId ->
                    viewModel.selectSession(sessionId)
                    scope.launch { drawerState.close() }
                },
                onRenameSession = viewModel::renameSession,
                onExportSession = { session ->
                    pendingSessionExportId = session.id
                    sessionExportLauncher.launch("${session.title.ifBlank { "lab-session" }}.json")
                },
                onDeleteSession = viewModel::deleteSession,
                onSettingsSelected = {
                    scope.launch {
                        drawerState.close()
                        viewModel.openSettings()
                    }
                },
            )
        },
    ) {
        if (!uiState.isStartupRouteResolved) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LabBackground)
            )
        } else {
            AnimatedContent(
                targetState = uiState.currentScreen,
                transitionSpec = {
                    val isForward = targetState.depth() > initialState.depth()
                    val enterSlide = slideInHorizontally(
                        animationSpec = tween(ScreenTransitionDuration, easing = ScreenTransitionEasing),
                        initialOffsetX = { if (isForward) it / 3 else -it / 3 },
                    ) + fadeIn(tween(ScreenTransitionDuration, easing = ScreenTransitionEasing))
                    val exitSlide = slideOutHorizontally(
                        animationSpec = tween(ScreenTransitionDuration, easing = ScreenTransitionEasing),
                        targetOffsetX = { if (isForward) -it / 3 else it / 3 },
                    ) + fadeOut(tween(ScreenTransitionDuration, easing = ScreenTransitionEasing))
                    enterSlide togetherWith exitSlide
                },
                label = "app_screen_transition",
            ) { currentScreen ->
                when (currentScreen) {
                    AppScreen.Onboarding -> OnboardingScreen(
                        initialStep = uiState.onboardingStep,
                        replayMode = uiState.isOnboardingReplay,
                        existingProviderConfig = activeProviderConfig,
                        isFetchingModels = uiState.isFetchingModels,
                        termuxSetupState = effectiveTermuxSetupState,
                        rootSetupState = uiState.rootSetupState,
                        accessibilityReady = uiState.accessibilityReady,
                        agentModeAuthorizationMethod = uiState.settings.agentModeAuthorizationMethod,
                        tavilyApiKey = uiState.settings.tavilyApiKey,
                        installedSkillCount = uiState.installedSkills.size,
                        mcpServerCount = uiState.mcpServers.size,
                        onFetchModels = viewModel::fetchModels,
                        onSkip = viewModel::skipOnboarding,
                        onClose = viewModel::closeOnboarding,
                        onCompleteProviderSetup = viewModel::completeOnboardingProviderSetup,
                        onSaveTavilyApiKey = viewModel::saveOnboardingTavilyApiKey,
                        onRequestTermuxPermission = { requestTermuxPermission("onboarding_termux_permission") },
                        onOpenAppPermissions = {
                            startTermuxSetupAction("onboarding_app_permissions") { openAppPermissionSettings(context) }
                        },
                        onOpenTermuxSettings = {
                            startTermuxSetupAction("onboarding_termux_settings") { openTermuxSettings(context) }
                        },
                        onOpenTermux = {
                            startTermuxSetupAction("onboarding_open_termux") { openTermux(context) }
                        },
                        onInstallTermux = {
                            startTermuxSetupAction("onboarding_install_termux") { openTermuxInstallPage(context) }
                        },
                        onRefreshTermuxSetup = viewModel::refreshTermuxSetup,
                        onRefreshRootSetup = viewModel::refreshRootSetup,
                        onConfigureWithRoot = viewModel::configureLocalAccessWithRoot,
                        onOpenAccessibilitySettings = {
                            startTermuxSetupAction("onboarding_accessibility_settings") {
                                openAccessibilitySettings(context)
                            }
                        },
                        onRefreshAccessibility = viewModel::refreshAccessibilityState,
                        onSaveAgentModeAuthorization = { enabled, method ->
                            viewModel.saveOnboardingAgentModeAuthorization(enabled, method)
                            if (enabled && method == AgentModeAuthorizationMethod.Shizuku) {
                                viewModel.requestShizukuPermission()
                            }
                        },
                        onCompleteFollowUp = viewModel::completeFollowUpOnboarding,
                        onExploreSettings = viewModel::exploreSettingsFromOnboardingTour,
                    )

                    AppScreen.Chat -> ConversationScreen(
                    conversationStateKey = uiState.currentSessionId,
                    messages = currentMessages,
                    workspaceDirectory = currentWorkspaceDirectory,
                    pendingToolInvocations = pendingToolInvocations,
                    pendingToolInvocationStateKey = "pending-tools-${uiState.currentSessionId}",
                    pendingResponseBlocks = pendingResponseBlocks,
                    pendingAssistantText = pendingAssistantText,
                    pendingStatusText = currentSessionExecution?.pendingStatusText.orEmpty(),
                    pendingStatusDetail = currentSessionExecution?.pendingStatusDetail.orEmpty(),
                    activeTurnStartedAtMillis = currentSessionExecution?.activeTurnStartedAtMillis,
                    isCompacting = uiState.compactingSessionId == uiState.currentSessionId,
                    pendingInputs = pendingInputs,
                    inputValue = uiState.draftInput,
                    draftAttachments = uiState.draftAttachments,
                    modelOptions = conversationModelOptions,
                    selectedModelKey = selectedConversationModelKey,
                    environmentControlAvailable = environmentControlAvailable,
                    agentModeDisplayState = uiState.agentModeDisplayState,
                    agentGoal = activeSession?.agentGoal,
                    agentGoalAutoResumeEnabled = activeSession?.agentGoalAutoResumeEnabled == true,
                    draftGoalEnabled = uiState.draftGoalEnabled,
                    allowRootImageRead = uiState.rootSetupState.isReady ||
                        (
                            uiState.settings.agentModeAuthorizationEnabled &&
                                uiState.settings.agentModeAuthorizationMethod == AgentModeAuthorizationMethod.Root &&
                                uiState.agentModeAuthorizationState.isReady
                            ),
                    isEditing = uiState.editingMessageId != null,
                    termuxSetupState = effectiveTermuxSetupState,
                    showStarterPromptHint = uiState.showStarterPromptHint,
                    showTermuxSetupNotice = !uiState.awaitingFollowUpTour &&
                        !uiState.showFollowUpTourCard &&
                        !uiState.settings.termuxSetupNoticeDismissed,
                    onInputChanged = viewModel::updateDraftInput,
                    onModelSelected = viewModel::setCurrentChatModelSelection,
                    onRemoveDraftAttachment = viewModel::removeDraftAttachment,
                    onPauseAgentGoal = viewModel::pauseCurrentAgentGoal,
                    onResumeAgentGoal = viewModel::resumeCurrentAgentGoal,
                    onEditAgentGoal = viewModel::editCurrentAgentGoal,
                    onClearAgentGoal = viewModel::clearCurrentAgentGoal,
                    onSetDraftGoalEnabled = viewModel::setDraftGoalEnabled,
                    onCancelEdit = viewModel::cancelMessageEdit,
                    onSend = viewModel::sendCurrentMessage,
                    onQueueFollowUp = viewModel::queueCurrentMessage,
                    onSteerFollowUp = viewModel::steerCurrentMessage,
                    onMenu = { scope.launch { drawerState.open() } },
                    onOpenSettings = viewModel::openSettings,
                    onNewChat = viewModel::startNewChat,
                    onPickImages = {
                        imagePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onPickFiles = { filePicker.launch("*/*") },
                    onSaveAttachment = { attachment ->
                        pendingSaveTarget = PendingSaveTarget.Attachment(attachment)
                        saveAttachmentLauncher.launch(attachment.name)
                    },
                    onOpenLink = { rawLink ->
                        scope.launch {
                            handleAssistantLink(
                                context = context,
                                workspaceFileBridge = workspaceFileBridge,
                                rawLink = rawLink,
                                onSaveWorkspaceFile = {
                                    pendingSaveTarget = PendingSaveTarget.WorkspaceFile(rawLink)
                                    saveAttachmentLauncher.launch(
                                        workspaceFileBridge.resolveWorkspaceDownloadName(rawLink)
                                    )
                                },
                            )
                        }
                    },
                    onEditMessage = { messageId ->
                        activeSession?.let { viewModel.startEditingUserMessage(it.id, messageId) }
                    },
                    onDeleteMessage = { messageId ->
                        activeSession?.let { viewModel.deleteMessage(it.id, messageId) }
                    },
                    onRedoAgentMessage = { messageId ->
                        activeSession?.let { viewModel.redoAgentMessage(it.id, messageId) }
                    },
                    onRetryUserMessage = { messageId ->
                        activeSession?.let { viewModel.retryUserMessage(it.id, messageId) }
                    },
                    onSwitchUserMessageBranch = { messageId, delta ->
                        activeSession?.let { viewModel.switchUserMessageBranch(it.id, messageId, delta) }
                    },
                    onCopyMessage = { message ->
                        clipboardManager.setText(AnnotatedString(message.text))
                        Toast.makeText(context, strings.replyCopied, Toast.LENGTH_SHORT).show()
                    },
                    onRequestTermuxPermission = { requestTermuxPermission("chat_termux_permission") },
                    onOpenAppPermissions = {
                        startTermuxSetupAction("chat_app_permissions") { openAppPermissionSettings(context) }
                    },
                    onOpenTermuxSettings = {
                        startTermuxSetupAction("chat_termux_settings") { openTermuxSettings(context) }
                    },
                    onOpenTermux = {
                        startTermuxSetupAction("chat_open_termux") { openTermux(context) }
                    },
                    onInstallTermux = {
                        startTermuxSetupAction("chat_install_termux") { openTermuxInstallPage(context) }
                    },
                    onRefreshTermuxSetup = viewModel::refreshTermuxSetup,
                    onAttachAgentModePreviewSurface = viewModel::attachAgentModePreviewSurface,
                    onDetachAgentModePreviewSurface = viewModel::detachAgentModePreviewSurface,
                    onPauseGeneration = viewModel::pauseGeneration,
                    onDismissTermuxSetupNotice = viewModel::dismissTermuxSetupNotice,
                    onDismissStarterPromptHint = viewModel::dismissStarterPromptHint,
                    isSending = isCurrentSessionRunning,
                )

                    AppScreen.Settings -> SettingsScreen(
                    provider = uiState.settings.provider,
                    apiKey = uiState.settings.apiKey,
                    baseUrl = uiState.settings.baseUrl,
                    modelId = uiState.settings.modelId,
                    systemPrompt = uiState.settings.systemPrompt,
                    tavilyApiKey = uiState.settings.tavilyApiKey,
                    tavilyBaseUrl = uiState.settings.tavilyBaseUrl,
                    llmInactivityReconnectTimeoutSeconds = uiState.settings.llmInactivityReconnectTimeoutSeconds,
                    keepTasksRunningInBackground = uiState.settings.keepTasksRunningInBackground,
                    notifyOnTaskCompletion = uiState.settings.notifyOnTaskCompletion,
                    agentWorkspaceMode = uiState.settings.agentWorkspaceMode,
                    termuxEnvironmentVariables = uiState.settings.termuxEnvironmentVariables,
                    agentModeAuthorizationEnabled = uiState.settings.agentModeAuthorizationEnabled,
                    agentModeAuthorizationMethod = uiState.settings.agentModeAuthorizationMethod,
                    agentModeAuthorizationState = uiState.agentModeAuthorizationState,
                    rootSetupState = uiState.rootSetupState,
                    rootSetupProgressReturnPage = uiState.rootSetupProgressReturnPage,
                    language = uiState.settings.language,
                    themeMode = uiState.settings.themeMode,
                    defaultChatModelKey = uiState.settings.defaultChatModelKey,
                    defaultTitleModelKey = uiState.settings.defaultTitleModelKey,
                    defaultNamingModelKey = uiState.settings.defaultNamingModelKey,
                    defaultCompactingModelKey = uiState.settings.defaultCompactingModelKey,
                    openAiChatInstructionRole = uiState.settings.openAiChatInstructionRole,
                    agentModeDisplayState = uiState.agentModeDisplayState,
                    providerConfigs = uiState.providerConfigs,
                    scheduledTasks = uiState.scheduledTasks,
                    termuxSetupState = effectiveTermuxSetupState,
                    installedSkills = uiState.installedSkills,
                    mcpServers = uiState.mcpServers,
                    isFetchingModels = uiState.isFetchingModels,
                    appUpdate = uiState.appUpdate,
                    onSave = viewModel::saveSettings,
                    onUpdateLanguage = viewModel::updateAppLanguage,
                    onUpdateThemeMode = viewModel::updateAppThemeMode,
                    onUpsertProviderConfig = viewModel::upsertProviderConfig,
                    onRemoveProviderConfig = viewModel::removeProviderConfig,
                    onSetProviderEnabled = viewModel::setProviderEnabled,
                    onFetchModels = viewModel::fetchModels,
                    onTestModelRoute = viewModel::testModelRoute,
                    onImportSkillFolder = { skillFolderPicker.launch(null) },
                    onImportSkillZip = { onComplete ->
                        pendingSkillZipCompletion = onComplete
                        skillZipPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                    },
                    onInstallSkillUrl = { url, onComplete ->
                        viewModel.installSkillFromRemote(url, onComplete)
                    },
                    onToggleSkillEnabled = viewModel::setSkillEnabled,
                    onRemoveSkill = viewModel::removeSkill,
                    onSaveHttpMcpServer = viewModel::saveStreamableHttpMcpServer,
                    onSaveStdIoMcpServer = viewModel::saveStdIoMcpServer,
                    onToggleMcpServerEnabled = viewModel::setMcpServerEnabled,
                    onRemoveMcpServer = viewModel::removeMcpServer,
                    onTestMcpServer = viewModel::testMcpServer,
                    onSaveScheduledTask = viewModel::saveScheduledTask,
                    onToggleScheduledTaskEnabled = viewModel::setScheduledTaskEnabled,
                    onRemoveScheduledTask = viewModel::removeScheduledTask,
                    onRequestTermuxPermission = { requestTermuxPermission("settings_termux_permission") },
                    onImportAppData = {
                        appDataImportLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                    },
                    onExportAppData = {
                        appDataExportLauncher.launch("lab-data.json")
                    },
                    onExportLogs = {
                        logExportLauncher.launch("lab-logs.txt")
                    },
                    onClearDiagnostics = viewModel::clearDiagnosticHistory,
                    onOpenAppPermissions = {
                        startTermuxSetupAction("settings_app_permissions") { openAppPermissionSettings(context) }
                    },
                    onOpenTermuxSettings = {
                        startTermuxSetupAction("settings_termux_settings") { openTermuxSettings(context) }
                    },
                    onOpenTermux = {
                        startTermuxSetupAction("settings_open_termux") { openTermux(context) }
                    },
                    onInstallTermux = {
                        startTermuxSetupAction("settings_install_termux") { openTermuxInstallPage(context) }
                    },
                    onRefreshTermuxSetup = viewModel::refreshTermuxSetup,
                    onRefreshRootSetup = viewModel::refreshRootSetup,
                    onStartRootSetupFromSettings = viewModel::startRootSetupFromSettings,
                    onDismissRootSetupProgress = viewModel::dismissRootSetupProgress,
                    onRequestShizukuPermission = viewModel::requestShizukuPermission,
                    onRefreshAgentModeAuthorization = viewModel::refreshAgentModeAuthorization,
                    onOpenShizuku = { openShizuku(context) },
                    onInstallShizuku = { openShizukuInstallPage(context) },
                    onReplayOnboarding = viewModel::openOnboardingFromSettings,
                    onReplayFollowUpOnboarding = viewModel::openFollowUpOnboardingFromSettings,
                    onStopAgentModeDisplay = viewModel::stopAgentModeDisplay,
                    onRefreshAgentModeDisplays = viewModel::refreshAgentModeDisplays,
                    onOpenWebsite = { openExternalUrl(context, LabWebsiteUrl) },
                    onOpenPrivacyPolicy = { openExternalUrl(context, LabPrivacyPolicyUrl) },
                    onCheckForUpdates = viewModel::checkForUpdates,
                    onForceUpdateCheckForTesting = viewModel::forceUpdateCheckForTesting,
                    onDownloadAndInstallUpdate = viewModel::downloadAndInstallUpdate,
                    onBack = viewModel::closeSettings,
                )
        }
            }
        }

        if (uiState.isStartupRouteResolved && !uiState.settings.privacyPolicyAccepted) {
            PrivacyPolicyConsentDialog(
                strings = strings,
                onOpenPolicy = { openPrivacyPolicy(context) },
                onAccept = viewModel::acceptPrivacyPolicy,
                onDecline = { (context as? Activity)?.finishAffinity() },
            )
        }
        val availableUpdate = uiState.appUpdate.availableRelease
        if (
            uiState.appUpdate.showAvailableDialog &&
            availableUpdate != null &&
            uiState.settings.privacyPolicyAccepted
        ) {
            AppUpdateAvailableDialog(
                strings = strings,
                updateState = uiState.appUpdate,
                onDismiss = viewModel::dismissUpdateAvailableDialog,
                onDownloadAndInstall = viewModel::downloadAndInstallUpdate,
            )
        }
    }
}

@Composable
private fun PrivacyPolicyConsentDialog(
    strings: LabStrings,
    onOpenPolicy: () -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        containerColor = LabSurface,
        titleContentColor = LabOnSurface,
        textContentColor = LabOnSurfaceVariant,
        title = {
            Text(
                text = tr(strings, "Privacy Policy", "\u9690\u79c1\u653f\u7b56"),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            val policyText = tr(strings, "Privacy Policy", "\u9690\u79c1\u653f\u7b56")
            val annotatedText = buildAnnotatedString {
                append(tr(strings, "Please review and agree to Lab's ", "\u4f7f\u7528 Lab \u524d\uff0c\u8bf7\u5148\u9605\u8bfb\u5e76\u540c\u610f\u6211\u4eec\u7684"))
                pushStringAnnotation(
                    tag = PrivacyPolicyAnnotationTag,
                    annotation = LabPrivacyPolicyUrl,
                )
                withStyle(SpanStyle(color = LabLink)) {
                    append(policyText)
                }
                pop()
                append(tr(strings, " before using the app.", "\u3002"))
            }
            LabAnnotatedText(
                text = annotatedText,
                annotationTag = PrivacyPolicyAnnotationTag,
                style = MaterialTheme.typography.bodyMedium,
                color = LabOnSurfaceVariant,
                onAnnotationClick = { onOpenPolicy() },
            )
        },
        confirmButton = {
            Button(
                onClick = onAccept,
                colors = ButtonDefaults.buttonColors(
                    containerColor = LabPrimary,
                    contentColor = LabOnPrimary,
                ),
            ) {
                Text(text = tr(strings, "Agree", "\u540c\u610f"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDecline) {
                Text(
                    text = tr(strings, "Decline", "\u4e0d\u540c\u610f"),
                    color = LabOnSurfaceVariant,
                )
            }
        },
    )
}

@Composable
private fun AppUpdateAvailableDialog(
    strings: LabStrings,
    updateState: AppUpdateUiState,
    onDismiss: () -> Unit,
    onDownloadAndInstall: () -> Unit,
) {
    val release = updateState.availableRelease ?: return
    val progress = updateState.downloadProgress
    AlertDialog(
        onDismissRequest = {
            if (!updateState.isDownloading) onDismiss()
        },
        containerColor = LabSurface,
        titleContentColor = LabOnSurface,
        textContentColor = LabOnSurfaceVariant,
        title = {
            Text(
                text = tr(strings, "Update available", "\u53d1\u73b0\u65b0\u7248\u672c"),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column {
                Text(
                    text = tr(
                        strings,
                        "Lab ${release.versionName} is available. You can download the APK and install it now.",
                        "Lab ${release.versionName} \u5df2\u53ef\u7528\uff0c\u53ef\u4ee5\u7acb\u5373\u4e0b\u8f7d APK \u5e76\u5b89\u88c5\u3002",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = LabOnSurfaceVariant,
                )
                if (updateState.isDownloading) {
                    Spacer(Modifier.height(16.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = LabPrimary,
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text = if (progress != null) {
                                "${(progress * 100).toInt()}%"
                            } else {
                                tr(strings, "Downloading...", "\u6b63\u5728\u4e0b\u8f7d...")
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = LabOnSurface,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDownloadAndInstall,
                enabled = !updateState.isDownloading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = LabPrimary,
                    contentColor = LabOnPrimary,
                ),
            ) {
                Text(
                    text = tr(strings, "Download and install", "\u4e0b\u8f7d\u5e76\u5b89\u88c5"),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !updateState.isDownloading,
            ) {
                Text(
                    text = tr(strings, "Later", "\u7a0d\u540e"),
                    color = LabOnSurfaceVariant,
                )
            }
        },
    )
}

private fun saveAttachmentToDocument(
    context: android.content.Context,
    attachment: ChatAttachment,
    destinationUri: Uri,
): Boolean = runCatching {
    val resolver = context.contentResolver
    val sourceUri = Uri.parse(attachment.uri)
    val expectedSize = resolver.openAssetFileDescriptor(sourceUri, "r")?.use { descriptor ->
        descriptor.length.takeIf { it >= 0L }
    }
    var copiedBytes = 0L
    resolver.openInputStream(sourceUri)?.use { input ->
        resolver.openOutputStream(destinationUri, "w")?.use { output ->
            copiedBytes = input.copyTo(output)
            output.flush()
        }
    } != null && (expectedSize == null || expectedSize == copiedBytes)
}.getOrDefault(false)

private suspend fun handleAssistantLink(
    context: android.content.Context,
    workspaceFileBridge: WorkspaceFileBridge,
    rawLink: String,
    onSaveWorkspaceFile: () -> Unit,
) {
    parseAssistantLocalFileLink(rawLink)?.let { localPath ->
        openAssistantLocalFile(
            context = context,
            workspaceFileBridge = workspaceFileBridge,
            absolutePath = localPath,
        )
        return
    }

    val normalizedLink = normalizeAssistantLink(rawLink)
    if (looksLikeWorkspaceFileLink(normalizedLink)) {
        onSaveWorkspaceFile()
        return
    }

    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalizedLink)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    launchIntentSafely(context, intent) {
        Toast.makeText(context, "Unable to open that link", Toast.LENGTH_SHORT).show()
    }
}

private suspend fun openAssistantLocalFile(
    context: android.content.Context,
    workspaceFileBridge: WorkspaceFileBridge,
    absolutePath: String,
) {
    val resolvedFile = runCatching {
        withContext(Dispatchers.IO) {
            val directFile = File(absolutePath)
            if (directFile.exists() && directFile.isFile && directFile.canRead()) {
                return@withContext directFile
            }

            val payload = workspaceFileBridge.readWorkspaceFile(
                path = absolutePath,
                byteLimit = AssistantLocalFileOpenByteLimit,
            ).getOrThrow()
            val exportDirectory = File(context.cacheDir, AssistantLocalFileCacheDirectory).apply {
                mkdirs()
            }
            val fileName = payload.absolutePath.substringAfterLast('/').ifBlank { "file" }
            File(exportDirectory, fileName).apply {
                outputStream().use { output ->
                    output.write(payload.bytes)
                    output.flush()
                }
            }
        }
    }.getOrElse {
        Toast.makeText(context, "Unable to open that file", Toast.LENGTH_SHORT).show()
        return
    }
    val contentUri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        resolvedFile,
    )
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(contentUri, "*/*")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    launchIntentSafely(context, intent) {
        Toast.makeText(context, "Unable to open that file", Toast.LENGTH_SHORT).show()
    }
}

private fun requestApkInstall(
    context: android.content.Context,
    apkUri: Uri,
) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(apkUri, "application/vnd.android.package-archive")
        putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    launchIntentSafely(context, intent) {
        Toast.makeText(context, "Unable to open the APK installer", Toast.LENGTH_SHORT).show()
    }
}

private fun normalizeAssistantLink(rawLink: String): String {
    val trimmed = rawLink.trim().removeSurrounding("<", ">")
    if (trimmed.isBlank()) return trimmed
    if (looksLikeWorkspaceFileLink(trimmed)) return trimmed
    if (trimmed.contains("://")) return trimmed
    if (trimmed.startsWith("www.", ignoreCase = true)) {
        return "https://$trimmed"
    }
    return if (Patterns.WEB_URL.matcher(trimmed).matches() && !trimmed.startsWith("/")) {
        "https://$trimmed"
    } else {
        trimmed
    }
}

private fun looksLikeWorkspaceFileLink(rawLink: String): Boolean {
    val trimmed = rawLink.trim()
    if (trimmed.isBlank()) return false
    if (trimmed.startsWith("file://", ignoreCase = true)) return true
    if (trimmed.startsWith("~/")) return true
    if (trimmed.startsWith("/")) return true
    return false
}

private fun buildConversationModelOptions(
    settings: AppSettings,
    providerConfigs: List<LlmProviderConfig>,
): List<ProviderModelOption> {
    val configuredOptions = providerConfigs.availableModelOptions()
    if (configuredOptions.isNotEmpty()) {
        return configuredOptions
    }
    return listOf(
        ProviderModelOption(
            key = buildModelOptionKey("legacy", settings.modelId),
            providerConfigId = "legacy",
            providerId = settings.provider.storageValue,
            providerName = settings.provider.displayName,
            providerType = settings.provider,
            apiKey = settings.apiKey,
            baseUrl = settings.baseUrl,
            modelId = settings.modelId,
            customHeaders = settings.customHeaders,
            parameters = inferModelParameterSupport(settings.provider, settings.modelId),
            basicFunctionCallingCompatibilityMode = settings.basicFunctionCallingCompatibilityMode,
            temperature = settings.temperature,
            topP = settings.topP,
            maxTokens = settings.maxTokens,
            reasoningEffort = settings.reasoningEffort,
            verbosity = settings.verbosity,
            topK = settings.topK,
            presencePenalty = settings.presencePenalty,
            frequencyPenalty = settings.frequencyPenalty,
            seed = settings.seed,
            stopSequences = settings.stopSequences,
            extraBodyJson = settings.extraBodyJson,
            fullLabel = "${settings.provider.storageValue}/${settings.modelId}",
            chatLabel = settings.modelId,
        )
    ).filter { it.modelId.isNotBlank() && it.baseUrl.isNotBlank() }
}

private fun resolveConversationModelKey(
    session: ChatSession?,
    draftSelectedModelKey: String,
    defaultChatModelKey: String,
    options: List<ProviderModelOption>,
): String {
    val preferredKey = session?.selectedModelKey
        ?.takeIf { key -> options.any { it.key == key } }
        ?: draftSelectedModelKey.takeIf { key -> options.any { it.key == key } }
        ?: defaultChatModelKey.takeIf { key -> options.any { it.key == key } }
    return preferredKey ?: options.resolveAutomaticModelKey(AutomaticModelPurpose.Chat)
}

private fun openAppPermissionSettings(
    context: android.content.Context,
) {
    val managePermissionsIntent = Intent("android.intent.action.MANAGE_APP_PERMISSIONS").apply {
        putExtra(Intent.EXTRA_PACKAGE_NAME, context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val fallbackIntent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}"),
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    launchIntentSafely(context, managePermissionsIntent) {
        launchIntentSafely(context, fallbackIntent)
    }
}

private fun openTermuxSettings(
    context: android.content.Context,
) {
    val intent = Intent().apply {
        setClassName(TermuxContract.PackageName, TermuxContract.TermuxSettingsActivity)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    launchIntentSafely(context, intent) {
        openTermux(context)
    }
}

private fun openTermux(
    context: android.content.Context,
) {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(TermuxContract.PackageName)
        ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    if (launchIntent != null) {
        launchIntentSafely(context, launchIntent)
    } else {
        openTermuxInstallPage(context)
    }
}

private fun openAccessibilitySettings(
    context: android.content.Context,
) {
    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    launchIntentSafely(context, intent)
}

private fun openTermuxInstallPage(
    context: android.content.Context,
) {
    val intent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("https://f-droid.org/en/packages/com.termux/"),
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    launchIntentSafely(context, intent)
}

private fun openShizuku(
    context: android.content.Context,
) {
    val launchIntent = listOf(
        "moe.shizuku.privileged.api",
        "moe.shizuku.manager",
    ).firstNotNullOfOrNull { packageName ->
        context.packageManager.getLaunchIntentForPackage(packageName)
            ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    }
    if (launchIntent != null) {
        launchIntentSafely(context, launchIntent)
    } else {
        openShizukuInstallPage(context)
    }
}

private fun openShizukuInstallPage(
    context: android.content.Context,
) {
    val intent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("https://shizuku.rikka.app/download/"),
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    launchIntentSafely(context, intent)
}

private fun openPrivacyPolicy(
    context: android.content.Context,
) {
    openExternalUrl(context, LabPrivacyPolicyUrl)
}

private fun openExternalUrl(
    context: android.content.Context,
    url: String,
) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    launchIntentSafely(context, intent) {
        Toast.makeText(context, "Unable to open that link", Toast.LENGTH_SHORT).show()
    }
}

private fun launchIntentSafely(
    context: android.content.Context,
    intent: Intent,
    fallback: (() -> Unit)? = null,
) {
    val launchResult = runCatching {
        context.startActivity(intent)
    }
    if (launchResult.isSuccess) {
        return
    }

    val failure = launchResult.exceptionOrNull()
    if (failure is ActivityNotFoundException || failure is SecurityException) {
        if (fallback != null) {
            fallback()
        } else {
            Toast.makeText(context, "Unable to open that screen", Toast.LENGTH_SHORT).show()
        }
    } else if (fallback != null) {
        fallback()
    } else {
        Toast.makeText(context, "Unable to open that screen", Toast.LENGTH_SHORT).show()
    }
}

private fun effectiveTermuxSetupState(
    setupState: TermuxSetupState,
    termuxSetupCompleted: Boolean,
): TermuxSetupState = if (termuxSetupCompleted && setupState.issue == TermuxSetupIssue.ExternalAppsDisabled) {
    setupState.copy(
        issue = TermuxSetupIssue.DispatchFailed,
        detail = "",
        previouslyConfigured = true,
    )
} else {
    setupState.copy(
        previouslyConfigured = setupState.previouslyConfigured || termuxSetupCompleted,
    )
}


// SettingsScreen is now in SettingsScreen.kt
