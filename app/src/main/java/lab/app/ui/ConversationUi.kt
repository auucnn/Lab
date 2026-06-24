package lab.app.ui

import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import lab.app.R
import lab.app.data.AgentGoal
import lab.app.data.AgentGoalStatus
import lab.app.data.AppLanguage
import lab.app.data.AgentModeDisplayState
import lab.app.data.PendingSessionInput
import lab.app.data.ProviderModelOption
import lab.app.data.SessionExecutionState
import lab.app.data.SessionFollowUpMode
import lab.app.termux.TermuxSetupState
import lab.app.ui.theme.LabBackground
import lab.app.ui.theme.LabBackgroundGradientTop
import lab.app.ui.theme.LabOnSurface
import lab.app.ui.theme.LabOnSurfaceVariant
import lab.app.ui.theme.LabPrimary
import lab.app.ui.theme.LabPrimaryContainer
import lab.app.ui.theme.LabScrim
import lab.app.ui.theme.LabSecondary
import lab.app.ui.theme.LabSurface
import lab.app.ui.theme.LabSurfaceHigh
import lab.app.ui.theme.LabSurfaceHigher
import lab.app.ui.theme.LabAccent
import lab.app.ui.theme.LabComposerShadow
import lab.app.ui.theme.LabControlShadow
import lab.app.ui.theme.LabError
import lab.app.ui.theme.LabHeroCyan
import lab.app.ui.theme.LabHeroPink
import lab.app.ui.theme.LabInfo
import lab.app.ui.theme.LabInfoContainer
import lab.app.ui.theme.LabOnPrimary
import lab.app.ui.theme.LabOnSuccessContainer
import lab.app.ui.theme.LabSuccess
import lab.app.ui.theme.LabSuccessContainer
import lab.app.ui.theme.LabTertiary
import lab.app.ui.theme.LabWarning
import lab.app.ui.theme.LabWarningContainer
import lab.app.ui.theme.labAgentBackdropColorStops
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import org.json.JSONObject

private sealed interface ConversationListItem {
    val key: String

    data class Message(
        val message: ChatMessage,
    ) : ConversationListItem {
        override val key: String = message.id
    }

    data class AssistantGroup(
        val messages: List<ChatMessage>,
    ) : ConversationListItem {
        override val key: String = messages.firstOrNull()?.responseGroupId
            ?: messages.firstOrNull()?.id
            ?: "assistant-group"
    }

    data class CompactStatus(
        val message: ChatMessage,
    ) : ConversationListItem {
        override val key: String = message.id
    }
}

private data class StarterPromptAction(
    val icon: ImageVector,
    val label: String,
    val subtitle: String,
    val iconTint: Color,
)

private val ConversationTopFadeHeight = 64.dp
private val ConversationTopContentGap = 8.dp
private val ConversationBottomContentGap = 28.dp
private val ComposerCardShape = RoundedCornerShape(26.dp)
private val ComposerFocusedCardShape = RoundedCornerShape(28.dp)
private val ModelSelectorPanelMaxHeight = 340.dp
private val ComposerActionPanelMaxHeight = 332.dp
private val ComposerFollowUpPanelMaxHeight = 172.dp
private const val MinimumWallClockMillis = 946_684_800_000L
private val ComposerMeasuredTextMinHeight = 22.dp
private val ComposerMeasuredTextMaxHeight = 132.dp
private val LabMotionEasing = CubicBezierEasing(0.22f, 0.84f, 0.18f, 1f)

internal enum class PendingGenerationIndicator {
    None,
    Thinking,
    Status,
}

internal fun conversationListTopPadding(topBarBodyHeight: Dp): Dp =
    topBarBodyHeight + ConversationTopFadeHeight + ConversationTopContentGap

internal fun conversationListBottomPadding(
    composerBodyHeight: Dp,
    imeBottom: Dp,
    gap: Dp = ConversationBottomContentGap,
): Dp {
    fun Dp.safeAtLeastZero(): Dp = if (value.isFinite()) coerceAtLeast(0.dp) else 0.dp

    return composerBodyHeight.safeAtLeastZero() + imeBottom.safeAtLeastZero() + gap.safeAtLeastZero()
}

internal fun visibleAgentToolSlotCount(environmentControlAvailable: Boolean): Int =
    if (environmentControlAvailable) 1 else 0

internal fun boundedComposerMeasuredTextHeight(rawHeight: Dp): Dp {
    val rawValue = rawHeight.value
    if (!rawValue.isFinite()) return ComposerMeasuredTextMinHeight
    return rawHeight.coerceIn(
        ComposerMeasuredTextMinHeight,
        ComposerMeasuredTextMaxHeight,
    )
}

internal fun pendingGenerationIndicator(
    isSending: Boolean,
    pendingAssistantText: String,
    pendingStatusText: String,
    hasVisiblePendingReasoning: Boolean = false,
    hasVisiblePendingWork: Boolean = false,
    lastVisibleMessageAuthor: MessageAuthor? = null,
): PendingGenerationIndicator = when {
    !isSending -> PendingGenerationIndicator.None
    pendingStatusText.isNotBlank() -> PendingGenerationIndicator.Status
    hasVisiblePendingReasoning -> PendingGenerationIndicator.None
    hasVisiblePendingWork -> PendingGenerationIndicator.None
    lastVisibleMessageAuthor == MessageAuthor.Agent -> PendingGenerationIndicator.None
    pendingAssistantText.isBlank() -> PendingGenerationIndicator.Thinking
    else -> PendingGenerationIndicator.None
}

internal fun conversationComposerPlaceholderText(
    strings: LabStrings,
    hasText: Boolean,
    hasAttachments: Boolean,
    agentGoalSet: Boolean,
): String {
    val isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese
    return when {
        hasText -> ""
        hasAttachments -> if (isChinese) "添加上下文备注" else "Add context notes"
        agentGoalSet -> if (isChinese) "补充目标约束或下一步" else "Add Goal constraints or next step"
        else -> if (isChinese) "描述任务，或点目标开启" else "Describe a task, or tap Goal to set an objective"
    }
}

internal fun shouldRenderPendingGenerationBlock(
    isSending: Boolean,
    pendingResponseBlocks: List<AssistantResponseBlock>,
    pendingToolInvocations: List<ChatToolInvocation>,
    pendingStatusText: String,
    lastVisibleAgentText: String?,
): Boolean {
    val hasPendingContent = pendingResponseBlocks.isNotEmpty() ||
        pendingToolInvocations.isNotEmpty() ||
        isSending
    if (!hasPendingContent) return false

    val pendingText = pendingResponseBlocks.visibleText().trim()
    val lastAgentText = lastVisibleAgentText?.trim().orEmpty()
    val isCommittedTextEcho = pendingText.isNotBlank() &&
        lastAgentText.isNotBlank() &&
        pendingText == lastAgentText &&
        pendingToolInvocations.isEmpty() &&
        pendingStatusText.isBlank()
    return !isCommittedTextEcho
}

internal fun hasVisibleReasoningStatus(trace: ReasoningTrace): Boolean =
    trace.latestStatusText.isNotBlank() ||
        trace.rawText.isNotBlank() ||
        trace.hasTimelineContent ||
        trace.completedAtMillis != null

private fun topOverlayBodyGradient(): Brush = Brush.verticalGradient(
    colorStops = arrayOf(
        0.0f to LabBackground,
        0.44f to LabBackground,
        0.72f to LabBackground.copy(alpha = 0.96f),
        1.0f to LabBackground.copy(alpha = 0.88f),
    )
)

private fun topOverlayTailGradient(): Brush = Brush.verticalGradient(
    colorStops = arrayOf(
        0.0f to LabBackground,
        0.52f to LabBackground.copy(alpha = 0.92f),
        0.82f to LabBackground.copy(alpha = 0.28f),
        1.0f to Color.Transparent,
    )
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConversationScreen(
    conversationStateKey: String,
    messages: List<ChatMessage>,
    workspaceDirectory: String,
    pendingToolInvocations: List<ChatToolInvocation>,
    pendingToolInvocationStateKey: String,
    pendingResponseBlocks: List<AssistantResponseBlock>,
    pendingAssistantText: String,
    pendingStatusText: String,
    pendingStatusDetail: String,
    activeTurnStartedAtMillis: Long?,
    isCompacting: Boolean,
    pendingInputs: List<PendingSessionInput>,
    inputValue: String,
    draftAttachments: List<ChatAttachment>,
    modelOptions: List<ProviderModelOption>,
    selectedModelKey: String,
    environmentControlAvailable: Boolean,
    agentModeDisplayState: AgentModeDisplayState,
    agentGoal: AgentGoal?,
    agentGoalAutoResumeEnabled: Boolean,
    draftGoalEnabled: Boolean,
    allowRootImageRead: Boolean = false,
    isEditing: Boolean,
    termuxSetupState: TermuxSetupState,
    showStarterPromptHint: Boolean,
    showTermuxSetupNotice: Boolean,
    onInputChanged: (String) -> Unit,
    onModelSelected: (String) -> Unit,
    onRemoveDraftAttachment: (String) -> Unit,
    onPauseAgentGoal: () -> Unit,
    onResumeAgentGoal: () -> Unit,
    onEditAgentGoal: () -> Unit,
    onClearAgentGoal: () -> Unit,
    onSetDraftGoalEnabled: (Boolean) -> Unit,
    onCancelEdit: () -> Unit,
    onSend: () -> Unit,
    onQueueFollowUp: () -> Unit,
    onSteerFollowUp: () -> Unit,
    onMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    onNewChat: () -> Unit,
    onPickImages: () -> Unit,
    onPickFiles: () -> Unit,
    onSaveAttachment: (ChatAttachment) -> Unit,
    onOpenLink: (String) -> Unit,
    onEditMessage: (String) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onRedoAgentMessage: (String) -> Unit,
    onRetryUserMessage: (String) -> Unit,
    onSwitchUserMessageBranch: (String, Int) -> Unit,
    onCopyMessage: (ChatMessage) -> Unit,
    onRequestTermuxPermission: () -> Unit,
    onOpenAppPermissions: () -> Unit,
    onOpenTermuxSettings: () -> Unit,
    onOpenTermux: () -> Unit,
    onInstallTermux: () -> Unit,
    onRefreshTermuxSetup: () -> Unit,
    onAttachAgentModePreviewSurface: (Surface) -> Unit,
    onDetachAgentModePreviewSurface: (Surface) -> Unit,
    onPauseGeneration: () -> Unit,
    onDismissTermuxSetupNotice: () -> Unit,
    onDismissStarterPromptHint: () -> Unit,
    isSending: Boolean,
) {
    val listState = rememberSaveable(
        conversationStateKey,
        saver = LazyListState.Saver,
    ) {
        LazyListState()
    }
    val conversationItems = remember(messages) { buildConversationListItems(messages) }
    val compactSuggestionText = remember(messages) { compactCommandSuggestionText(messages) }
    val lastVisibleMessageAuthor = remember(messages) {
        messages.lastOrNull { message ->
            message.displayKind == MessageDisplayKind.Standard
        }?.author
    }
    val lastVisibleAgentText = remember(messages) {
        messages.lastOrNull { message ->
            message.displayKind == MessageDisplayKind.Standard &&
                message.author == MessageAuthor.Agent
        }?.text
    }
    var previewAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
    var shouldAutoFollow by rememberSaveable(conversationStateKey) { mutableStateOf(true) }
    var topBarBodyHeightPx by remember { mutableIntStateOf(0) }
    var composerBodyHeightPx by remember { mutableIntStateOf(0) }
    var pendingGenerationHeightPx by remember { mutableIntStateOf(0) }
    var composerFocused by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val fallbackTopBarBodyHeight = with(density) {
        WindowInsets.statusBars.getTop(this).toDp() + 68.dp
    }
    val topBarBodyHeight = with(density) {
        if (topBarBodyHeightPx > 0) topBarBodyHeightPx.toDp() else fallbackTopBarBodyHeight
    }
    val composerBodyHeight = with(density) {
        if (composerBodyHeightPx > 0) composerBodyHeightPx.toDp() else 112.dp
    }
    val imeBottom = with(density) {
        WindowInsets.ime.getBottom(this).toDp()
    }
    val animatedImeBottom by animateDpAsState(
        targetValue = imeBottom,
        animationSpec = tween(durationMillis = 260, easing = LabMotionEasing),
        label = "conversation_empty_ime_bottom",
    )
    val animatedImeBottomPx = with(density) { animatedImeBottom.roundToPx() }
    val conversationScrollConnection = remember(listState) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput) {
                    shouldAutoFollow = listState.isAtConversationBottom()
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                shouldAutoFollow = listState.isAtConversationBottom()
                return Velocity.Zero
            }
        }
    }
    val showJumpToLatest by remember {
        derivedStateOf {
            !shouldAutoFollow &&
                listState.layoutInfo.totalItemsCount > 0 &&
                !listState.isAtConversationBottom()
        }
    }

    suspend fun scrollToConversationBottom() {
        val lastItemIndex = listState.layoutInfo.totalItemsCount - 1
        if (lastItemIndex >= 0) {
            listState.scrollToItem(lastItemIndex)
        }
    }

    LaunchedEffect(listState, shouldAutoFollow, animatedImeBottomPx, composerBodyHeightPx) {
        if (!shouldAutoFollow) return@LaunchedEffect
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()
            listOf(
                layoutInfo.totalItemsCount,
                lastVisibleItem?.index ?: -1,
                lastVisibleItem?.offset ?: 0,
                lastVisibleItem?.size ?: 0,
            )
        }
            .distinctUntilChanged()
            .collect {
                if (
                    shouldAutoFollow &&
                    !listState.isScrollInProgress &&
                    listState.layoutInfo.totalItemsCount > 0
                ) {
                    scrollToConversationBottom()
                }
            }
    }
    val autoFollowContentKey = remember(
        conversationItems,
        pendingInputs,
        pendingResponseBlocks,
        pendingAssistantText,
        pendingToolInvocations,
        pendingStatusText,
        pendingStatusDetail,
        isCompacting,
        isSending,
    ) {
        buildString {
            append(conversationItems.lastOrNull()?.key.orEmpty())
            append('|')
            append(pendingInputs.joinToString("|") { "${it.id}:${it.preview.length}:${it.attachmentCount}" })
            append('|')
            append(
                pendingResponseBlocks.joinToString("|") { block ->
                    when (block) {
                        is AssistantResponseBlock.Text -> "${block.id}:text:${block.text.length}"
                        is AssistantResponseBlock.ToolGroup -> block.toolInvocations.joinToString(
                            prefix = "${block.id}:tools:",
                            separator = ",",
                        ) { invocation ->
                            "${invocation.id}:${invocation.isRunning}:${invocation.outputJson.length}"
                        }
                        is AssistantResponseBlock.Reasoning -> buildString {
                            append("${block.id}:reasoning:")
                            append(block.trace.rawText.length)
                            append(':')
                            append(block.trace.latestStatusText.length)
                            append(':')
                            append(block.trace.completedAtMillis ?: 0L)
                            append(':')
                            append(block.trace.chunks.joinToString(",") { chunk ->
                                "${chunk.id}:${chunk.title.length}:${chunk.detail.length}:${chunk.isPending}:${chunk.timelineOrder}"
                            })
                            append(':')
                            append(block.trace.toolInvocations.joinToString(",") { invocation ->
                                "${invocation.id}:${invocation.isRunning}:${invocation.outputJson.length}:${invocation.startedAtMillis}:${invocation.completedAtMillis ?: 0L}:${invocation.timelineOrder}"
                            })
                        }
                    }
                }
            )
            append('|')
            append(pendingAssistantText.length)
            append('|')
            append(
                pendingToolInvocations.joinToString("|") { invocation ->
                    "${invocation.id}:${invocation.isRunning}:${invocation.outputJson.length}"
                }
            )
            append('|')
            append(pendingStatusText)
            append('|')
            append(pendingStatusDetail)
            append('|')
            append(isCompacting)
            append('|')
            append(isSending)
        }
    }
    LaunchedEffect(
        autoFollowContentKey,
        pendingGenerationHeightPx,
        animatedImeBottomPx,
        composerBodyHeightPx,
        shouldAutoFollow,
    ) {
        if (!shouldAutoFollow || listState.layoutInfo.totalItemsCount == 0) return@LaunchedEffect
        withFrameNanos { }
        if (shouldAutoFollow && !listState.isScrollInProgress) {
            scrollToConversationBottom()
        }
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
            if (messages.isEmpty()) {
                ConversationEmptyState(
                    modifier = Modifier.padding(
                        top = topBarBodyHeight + 20.dp,
                        bottom = composerBodyHeight + animatedImeBottom + 16.dp,
                    ),
                    inputFocused = composerFocused,
                    onStarterGoalClick = { onSetDraftGoalEnabled(true) },
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(conversationScrollConnection),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = conversationListTopPadding(topBarBodyHeight),
                        bottom = conversationListBottomPadding(
                            composerBodyHeight = composerBodyHeight,
                            imeBottom = animatedImeBottom,
                        ),
                    ),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    items(conversationItems, key = { it.key }) { item ->
                        when (item) {
                            is ConversationListItem.Message -> {
                                val message = item.message
                                ConversationMessageBubble(
                                    message = message,
                                    actionsEnabled = !isSending,
                                    workspaceDirectory = workspaceDirectory,
                                    allowRootImageRead = allowRootImageRead,
                                    onOpenAttachment = { previewAttachment = it },
                                    onOpenLink = onOpenLink,
                                    onEdit = { onEditMessage(message.id) },
                                    onDelete = { onDeleteMessage(message.id) },
                                    onCopy = { onCopyMessage(message) },
                                    onRedo = { onRedoAgentMessage(message.id) },
                                    onRetry = { onRetryUserMessage(message.id) },
                                    onSwitchBranch = { delta -> onSwitchUserMessageBranch(message.id, delta) },
                                )
                            }

                            is ConversationListItem.AssistantGroup -> {
                                val lastMessage = item.messages.last()
                                ConversationAssistantGroupBubble(
                                    messages = item.messages,
                                    actionsEnabled = !isSending,
                                    workspaceDirectory = workspaceDirectory,
                                    allowRootImageRead = allowRootImageRead,
                                    onOpenAttachment = { previewAttachment = it },
                                    onOpenLink = onOpenLink,
                                    onCopy = {
                                        onCopyMessage(
                                            lastMessage.copy(
                                                text = item.messages.joinToString("\n\n") { message -> message.text }
                                                    .trim(),
                                            )
                                        )
                                    },
                                    onRedo = { onRedoAgentMessage(lastMessage.id) },
                                    onDelete = { onDeleteMessage(lastMessage.id) },
                                )
                            }

                            is ConversationListItem.CompactStatus -> {
                                CompactStatusDivider(text = item.message.text.ifBlank { "Context compacted" })
                            }
                        }
                    }
                    if (isCompacting) {
                        item(key = "compact-running-status") {
                            CompactStatusDivider(
                                text = "Compacting context",
                                isRunning = true,
                            )
                        }
                    }
                    if (
                        shouldRenderPendingGenerationBlock(
                            isSending = isSending,
                            pendingResponseBlocks = pendingResponseBlocks,
                            pendingToolInvocations = pendingToolInvocations,
                            pendingStatusText = pendingStatusText,
                            lastVisibleAgentText = lastVisibleAgentText,
                        )
                    ) {
                        item(key = "pending-generation-block") {
                            val indicator = pendingGenerationIndicator(
                                isSending = isSending,
                                pendingAssistantText = pendingAssistantText,
                                pendingStatusText = pendingStatusText,
                                hasVisiblePendingWork = pendingResponseBlocks.hasVisiblePendingWork() ||
                                    pendingToolInvocations.isNotEmpty(),
                                lastVisibleMessageAuthor = lastVisibleMessageAuthor,
                                hasVisiblePendingReasoning = pendingResponseBlocks.any {
                                    it is AssistantResponseBlock.Reasoning &&
                                        hasVisibleReasoningStatus(it.trace)
                                },
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onSizeChanged { pendingGenerationHeightPx = it.height }
                                    .animateContentSize(),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                PendingAssistantTimeline(
                                    blocks = pendingResponseBlocks,
                                    workspaceDirectory = workspaceDirectory,
                                    allowRootImageRead = allowRootImageRead,
                                    onOpenLink = onOpenLink,
                                    pendingToolInvocationStateKey = pendingToolInvocationStateKey,
                                    pendingToolInvocations = pendingToolInvocations,
                                    activeTurnStartedAtMillis = activeTurnStartedAtMillis,
                                    environmentControlAvailable = environmentControlAvailable,
                                    agentModeDisplayState = agentModeDisplayState,
                                    onAttachAgentModePreviewSurface = onAttachAgentModePreviewSurface,
                                    onDetachAgentModePreviewSurface = onDetachAgentModePreviewSurface,
                                )
                                when (indicator) {
                                    PendingGenerationIndicator.Thinking -> {
                                        ConversationThinkingIndicator(
                                            agentGoal = agentGoal,
                                            toolSlotCount = visibleAgentToolSlotCount(environmentControlAvailable),
                                            environmentControlAvailable = environmentControlAvailable,
                                        )
                                    }

                                    PendingGenerationIndicator.Status -> {
                                        ReconnectingStatusCard(
                                            text = pendingStatusText,
                                            detail = pendingStatusDetail,
                                            modifier = Modifier.padding(top = 6.dp),
                                        )
                                    }

                                    PendingGenerationIndicator.None -> Unit
                                }
                            }
                        }
                    }
                    items(pendingInputs, key = { it.id }) { pendingInput ->
                        PendingSessionInputBubble(pendingInput = pendingInput)
                    }
                    item(key = "conversation-bottom-anchor") {
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                        )
                    }
                }
            }

            ConversationTopOverlay(
                modifier = Modifier.align(Alignment.TopCenter),
                onBodyHeightChanged = { topBarBodyHeightPx = it },
                modelOptions = modelOptions,
                selectedModelKey = selectedModelKey,
                onMenu = onMenu,
                onOpenSettings = onOpenSettings,
                onModelSelected = onModelSelected,
                onNewChat = onNewChat,
                agentGoal = agentGoal,
                agentGoalAutoResumeEnabled = agentGoalAutoResumeEnabled,
                isSending = isSending,
            )

            AnimatedVisibility(
                visible = showJumpToLatest,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = composerBodyHeight + animatedImeBottom + 12.dp),
                enter = fadeIn(animationSpec = tween(durationMillis = 180, easing = LabMotionEasing)) +
                    slideInVertically(
                        animationSpec = tween(durationMillis = 240, easing = LabMotionEasing),
                        initialOffsetY = { it / 2 },
                    ) +
                    scaleIn(
                        initialScale = 0.92f,
                        animationSpec = tween(durationMillis = 240, easing = LabMotionEasing),
                    ),
                exit = fadeOut(animationSpec = tween(durationMillis = 140, easing = LabMotionEasing)) +
                    slideOutVertically(
                        animationSpec = tween(durationMillis = 180, easing = LabMotionEasing),
                        targetOffsetY = { it / 2 },
                    ) +
                    scaleOut(
                        targetScale = 0.96f,
                        animationSpec = tween(durationMillis = 180, easing = LabMotionEasing),
                    ),
            ) {
                JumpToLatestButton(
                    onClick = {
                        shouldAutoFollow = true
                        scope.launch {
                            scrollToConversationBottom()
                        }
                    },
                )
            }

            ConversationComposerOverlay(
                modifier = Modifier.align(Alignment.BottomCenter),
                conversationStateKey = conversationStateKey,
                onBodyHeightChanged = { composerBodyHeightPx = it },
                value = inputValue,
                attachments = draftAttachments,
                environmentControlAvailable = environmentControlAvailable,
                agentGoal = agentGoal,
                agentGoalAutoResumeEnabled = agentGoalAutoResumeEnabled,
                draftGoalEnabled = draftGoalEnabled,
                activeTurnStartedAtMillis = activeTurnStartedAtMillis,
                pendingInputCount = pendingInputs.size,
                isEditing = isEditing,
                termuxSetupState = termuxSetupState,
                isSending = isSending,
                showStarterPromptHint = showStarterPromptHint,
                showTermuxSetupNotice = showTermuxSetupNotice,
                compactSuggestionText = compactSuggestionText,
                onValueChange = onInputChanged,
                onRemoveAttachment = onRemoveDraftAttachment,
                onPauseAgentGoal = onPauseAgentGoal,
                onResumeAgentGoal = onResumeAgentGoal,
                onEditAgentGoal = onEditAgentGoal,
                onClearAgentGoal = onClearAgentGoal,
                onSetDraftGoalEnabled = onSetDraftGoalEnabled,
                onCancelEdit = onCancelEdit,
                onPickImages = onPickImages,
                onPickFiles = onPickFiles,
                onRequestTermuxPermission = onRequestTermuxPermission,
                onOpenAppPermissions = onOpenAppPermissions,
                onOpenTermuxSettings = onOpenTermuxSettings,
                onOpenTermux = onOpenTermux,
                onInstallTermux = onInstallTermux,
                onRefreshTermuxSetup = onRefreshTermuxSetup,
                onPauseGeneration = onPauseGeneration,
                onDismissTermuxSetupNotice = onDismissTermuxSetupNotice,
                onDismissStarterPromptHint = onDismissStarterPromptHint,
                onFocusChanged = { composerFocused = it },
                onSend = onSend,
                onQueueFollowUp = onQueueFollowUp,
                onSteerFollowUp = onSteerFollowUp,
            )


            previewAttachment?.let { attachment ->
                AttachmentPreviewDialog(
                    attachment = attachment,
                    onDismiss = { previewAttachment = null },
                    onSave = { onSaveAttachment(attachment) },
                )
            }
        }
    }
}

private fun LazyListState.isAtConversationBottom(): Boolean {
    val layoutInfo = layoutInfo
    if (layoutInfo.totalItemsCount == 0) return true
    val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull() ?: return true
    val isLastItemVisible = lastVisibleItem.index == layoutInfo.totalItemsCount - 1
    val distanceFromBottom = layoutInfo.viewportEndOffset - (lastVisibleItem.offset + lastVisibleItem.size)
    return isLastItemVisible && distanceFromBottom >= -32
}

@Composable
private fun JumpToLatestButton(
    onClick: () -> Unit,
) {
    val strings = rememberLabStrings()
    Row(
        modifier = Modifier
            .shadow(16.dp, RoundedCornerShape(999.dp), ambientColor = LabScrim, spotColor = LabScrim)
            .clip(RoundedCornerShape(999.dp))
            .background(LabSurface.copy(alpha = 0.96f))
            .labClickable(haptic = LabHaptic.Confirm, onClick = onClick)
            .padding(start = 14.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(LabPrimary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowDownward,
                contentDescription = null,
                tint = LabPrimary,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "跳到最新" else "Latest",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = LabOnSurface,
        )
    }
}


@Composable
private fun ConversationTopOverlay(
    modifier: Modifier = Modifier,
    onBodyHeightChanged: (Int) -> Unit,
    modelOptions: List<ProviderModelOption>,
    selectedModelKey: String,
    agentGoal: AgentGoal?,
    agentGoalAutoResumeEnabled: Boolean,
    isSending: Boolean,
    onMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    onModelSelected: (String) -> Unit,
    onNewChat: () -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(topOverlayBodyGradient())
                .onSizeChanged { onBodyHeightChanged(it.height) },
        ) {
            ConversationTopBar(
                modelOptions = modelOptions,
                selectedModelKey = selectedModelKey,
                agentGoal = agentGoal,
                agentGoalAutoResumeEnabled = agentGoalAutoResumeEnabled,
                isSending = isSending,
                onMenu = onMenu,
                onOpenSettings = onOpenSettings,
                onModelSelected = onModelSelected,
                onNewChat = onNewChat,
            )
        }
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(ConversationTopFadeHeight)
                .background(topOverlayTailGradient())
        )
    }
}

@Composable
private fun ConversationTopBar(
    modifier: Modifier = Modifier,
    modelOptions: List<ProviderModelOption>,
    selectedModelKey: String,
    agentGoal: AgentGoal?,
    agentGoalAutoResumeEnabled: Boolean,
    isSending: Boolean,
    onMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    onModelSelected: (String) -> Unit,
    onNewChat: () -> Unit,
) {
    val strings = rememberLabStrings()
    var modelMenuExpanded by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 15.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeaderCircleButton(
                icon = Icons.Rounded.Menu,
                contentDescription = strings.menu,
                onClick = onMenu,
                size = 44.dp,
                containerColor = LabSurface.copy(alpha = 0.96f),
            )
            ConversationModelSelector(
                options = modelOptions,
                selectedModelKey = selectedModelKey,
                agentGoal = agentGoal,
                agentGoalAutoResumeEnabled = agentGoalAutoResumeEnabled,
                isSending = isSending,
                expanded = modelMenuExpanded,
                onExpandedChange = { expanded -> modelMenuExpanded = expanded },
                onEmptyClick = onOpenSettings,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            )
            HeaderCircleButton(
                icon = LucideIcons.SquarePen,
                contentDescription = strings.newChat,
                onClick = onNewChat,
                size = 44.dp,
                containerColor = LabSurface.copy(alpha = 0.96f),
            )
        }
        AnimatedVisibility(
            visible = modelMenuExpanded && modelOptions.isNotEmpty(),
            enter = fadeIn(animationSpec = tween(durationMillis = 180, easing = LabMotionEasing)) +
                slideInVertically(
                    animationSpec = tween(durationMillis = 240, easing = LabMotionEasing),
                    initialOffsetY = { -it / 4 },
                ),
            exit = fadeOut(animationSpec = tween(durationMillis = 140, easing = LabMotionEasing)) +
                slideOutVertically(
                    animationSpec = tween(durationMillis = 200, easing = LabMotionEasing),
                    targetOffsetY = { -it / 4 },
                ),
        ) {
            ModelSelectorPanel(
                options = modelOptions,
                selectedModelKey = selectedModelKey,
                onSelected = { modelKey ->
                    modelMenuExpanded = false
                    onModelSelected(modelKey)
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

internal fun conversationModelSelectorSubtitle(
    providerName: String,
    agentGoal: AgentGoal?,
    agentGoalAutoResumeEnabled: Boolean,
    isSending: Boolean,
    isChinese: Boolean,
): String {
    val provider = providerName.trim()
    val goalLabel = compactAgentGoalStatusLabel(
        goal = agentGoal,
        autoResumeEnabled = agentGoalAutoResumeEnabled,
        isRunning = isSending,
        isChinese = isChinese,
    ) ?: return provider
    return "$provider · $goalLabel"
}

@Composable
private fun ConversationModelSelector(
    options: List<ProviderModelOption>,
    selectedModelKey: String,
    agentGoal: AgentGoal?,
    agentGoalAutoResumeEnabled: Boolean,
    isSending: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onEmptyClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = rememberLabStrings()
    val selectedOption = options.firstOrNull { it.key == selectedModelKey } ?: options.firstOrNull()
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220, easing = LabMotionEasing),
        label = "model_selector_arrow",
    )
    val fallbackLabel = if (strings.appLanguage == AppLanguage.SimplifiedChinese) {
        "配置模型"
    } else {
        "Set up model"
    }
    val fallbackSubtitle = if (strings.appLanguage == AppLanguage.SimplifiedChinese) {
        "点按进入设置"
    } else {
        "Tap to open settings"
    }
    val selectedSubtitle = selectedOption
        ?.providerName
        ?.takeIf { it.isNotBlank() }
        ?.let { providerName ->
            conversationModelSelectorSubtitle(
                providerName = providerName,
                agentGoal = agentGoal,
                agentGoalAutoResumeEnabled = agentGoalAutoResumeEnabled,
                isSending = isSending,
                isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese,
            )
        }
        ?: fallbackSubtitle

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(
                    if (expanded) {
                        LabSurface.copy(alpha = 0.92f)
                    } else {
                        LabSurface.copy(alpha = 0.72f)
                    }
                )
                .labClickable(pressedScale = 0.98f) {
                    if (options.isEmpty()) {
                        onEmptyClick()
                    } else {
                        onExpandedChange(!expanded)
                    }
                }
                .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Column(
                modifier = Modifier.widthIn(max = 190.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = selectedOption?.chatLabel ?: fallbackLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = LabOnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = selectedSubtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = LabOnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ArrowDropDown,
                contentDescription = null,
                tint = LabOnSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = arrowRotation },
            )
        }
    }
}

@Composable
private fun ModelSelectorPanel(
    options: List<ProviderModelOption>,
    selectedModelKey: String,
    onSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = rememberLabStrings()
    val selectedOption = options.firstOrNull { it.key == selectedModelKey } ?: options.firstOrNull()

    Column(
        modifier = modifier
            .shadow(18.dp, RoundedCornerShape(28.dp), ambientColor = LabScrim, spotColor = LabScrim)
            .clip(RoundedCornerShape(28.dp))
            .background(LabSurface.copy(alpha = 0.98f))
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ModelSelectorPanelHeader(
            selectedOption = selectedOption,
            optionCount = options.size,
            isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = ModelSelectorPanelMaxHeight)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            options.forEachIndexed { index, option ->
                val isSelected = option.key == selectedOption?.key
                val isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            if (isSelected) {
                                LabPrimaryContainer.copy(alpha = 0.48f)
                            } else {
                                Color.Transparent
                            }
                        )
                        .labClickable {
                            onSelected(option.key)
                        }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = option.chatLabel,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = LabOnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = option.providerName.ifBlank { option.providerId },
                            style = MaterialTheme.typography.labelMedium,
                            color = LabOnSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = option.routeSummaryLabel(isChinese),
                            style = MaterialTheme.typography.bodySmall,
                            color = LabOnSurfaceVariant.copy(alpha = 0.82f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = option.parameterSummaryLabel(isChinese),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = LabOnSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            modelFeatureLabels(option, strings).forEach { label ->
                                ModelFeaturePill(label = label)
                            }
                        }
                    }
                    if (isSelected) {
                        Spacer(Modifier.width(10.dp))
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = LabOnSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                if (index != options.lastIndex) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp)
                            .height(1.dp)
                            .background(LabOnSurfaceVariant.copy(alpha = 0.10f)),
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelSelectorPanelHeader(
    selectedOption: ProviderModelOption?,
    optionCount: Int,
    isChinese: Boolean,
) {
    val title = if (isChinese) "选择执行模型" else "Choose execution model"
    val subtitle = selectedOption?.let { option ->
        "${option.providerName.ifBlank { option.providerId }} · ${option.routeSummaryLabel(isChinese)}"
    } ?: if (isChinese) {
        "先在设置中添加模型"
    } else {
        "Add a model in settings first"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        LabPrimaryContainer.copy(alpha = 0.42f),
                        LabSurfaceHigh.copy(alpha = 0.68f),
                    )
                )
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(LabPrimary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = LabPrimary,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = LabOnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(LabSurface.copy(alpha = 0.68f))
                .padding(horizontal = 9.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (isChinese) "${optionCount}项" else "$optionCount",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = LabOnSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

private fun modelFeatureLabels(
    option: ProviderModelOption,
    strings: LabStrings,
): List<String> {
    val isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese
    return option.parameters
        .copy(toolCalling = option.toolCalling)
        .modelCapabilityPillLabels(isChinese)
        .take(3)
}

@Composable
private fun ModelFeaturePill(
    label: String,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(LabSurfaceHigh.copy(alpha = 0.88f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = LabOnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutonomousAgentSignalPanel(
    ui: AutonomousAgentStatusUi,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val panelShape = if (compact) RoundedCornerShape(24.dp) else RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .clip(panelShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        LabSurface.copy(alpha = 0.72f),
                        LabPrimaryContainer.copy(alpha = 0.42f),
                    )
                )
            )
            .padding(horizontal = if (compact) 14.dp else 12.dp, vertical = if (compact) 13.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 32.dp else 28.dp)
                    .clip(CircleShape)
                    .background(LabPrimary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = LabPrimary,
                    modifier = Modifier.size(if (compact) 18.dp else 16.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = ui.title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = LabOnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = ui.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                    maxLines = if (compact) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AutonomousAgentPhaseRail(ui.phases)
        FlowRow(
            modifier = Modifier
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            ui.chips.forEach { chip ->
                AutonomousAgentChip(label = chip)
            }
        }
    }
}

@Composable
private fun AutonomousAgentPhaseRail(
    phases: List<AutonomousAgentPhaseUi>,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        phases.forEach { phase ->
            val segmentColor = when {
                phase.isActive -> LabPrimary
                phase.isDone -> LabSuccess
                else -> LabSurfaceHigh.copy(alpha = 0.72f)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (phase.isActive) 7.dp else 5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(segmentColor),
                )
                Text(
                    text = phase.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (phase.isActive) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 10.sp,
                    ),
                    color = if (phase.isActive) LabOnSurface else LabOnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun AutonomousAgentChip(
    label: String,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(LabSurface.copy(alpha = 0.68f))
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(LabPrimary),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = LabOnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConversationEmptyState(
    modifier: Modifier = Modifier,
    inputFocused: Boolean,
    onStarterGoalClick: () -> Unit,
) {
    val strings = rememberLabStrings()
    val isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese
    val starterActions = remember(isChinese) {
        listOf(
            StarterPromptAction(
                icon = Icons.Rounded.AutoAwesome,
                label = if (isChinese) "开启目标" else "Set Goal",
                subtitle = if (isChinese) "可恢复目标" else "Recoverable goal",
                iconTint = LabPrimary,
            ),
        )
    }
    val titleOffset by animateDpAsState(
        targetValue = if (inputFocused) (-34).dp else (-24).dp,
        animationSpec = tween(durationMillis = 260, easing = LabMotionEasing),
        label = "empty_state_title_offset",
    )
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
            .offset(y = titleOffset),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .shadow(22.dp, RoundedCornerShape(34.dp), ambientColor = LabScrim, spotColor = LabScrim)
                .clip(RoundedCornerShape(34.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            LabSurface.copy(alpha = 0.98f),
                            LabPrimaryContainer.copy(alpha = 0.58f),
                            LabSurface.copy(alpha = 0.94f),
                        ),
                    )
                ),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 58.dp, y = (-54).dp)
                    .size(168.dp)
                    .blur(
                        radius = 34.dp,
                        edgeTreatment = BlurredEdgeTreatment.Unbounded,
                    )
                    .clip(CircleShape)
                    .background(LabHeroCyan.copy(alpha = 0.22f)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (-52).dp, y = 58.dp)
                    .size(148.dp)
                    .blur(
                        radius = 32.dp,
                        edgeTreatment = BlurredEdgeTreatment.Unbounded,
                    )
                    .clip(CircleShape)
                    .background(LabHeroPink.copy(alpha = 0.20f)),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LabHeroOrb()
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (isChinese) "选择工作方式" else "Choose how to work",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 25.sp,
                            lineHeight = 31.sp,
                            letterSpacing = 0.sp,
                        ),
                        color = LabOnSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = if (isChinese) {
                            "聊天直接发送；目标可恢复。"
                        } else {
                            "Chat sends directly; Goal can resume."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = LabOnSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                AutonomousAgentSignalPanel(
                    ui = autonomousAgentStatusUi(
                        goal = null,
                        isRunning = false,
                        isChinese = isChinese,
                    ),
                    compact = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    starterActions.forEach { action ->
                        EmptyStatePromptRow(
                            icon = action.icon,
                            title = action.label,
                            subtitle = action.subtitle,
                            iconTint = action.iconTint,
                            onClick = onStarterGoalClick,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyStatePromptRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconTint: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(LabSurface.copy(alpha = 0.72f))
            .labClickable(pressedScale = 0.985f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(iconTint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = LabOnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ArrowUpward,
            contentDescription = null,
            tint = LabOnSurfaceVariant.copy(alpha = 0.62f),
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = 45f },
        )
    }
}

@Composable
private fun LabHeroOrb() {
    val rotation by rememberInfiniteTransition(label = "lab_hero_orb").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "lab_hero_orb_rotation",
    )
    Box(
        modifier = Modifier
            .size(76.dp)
            .shadow(22.dp, CircleShape, ambientColor = LabPrimary.copy(alpha = 0.18f), spotColor = LabPrimary.copy(alpha = 0.18f))
            .clip(CircleShape)
            .background(
                Brush.sweepGradient(
                    colors = listOf(
                        LabPrimary,
                        LabHeroCyan,
                        LabHeroPink,
                        LabAccent,
                        LabPrimary,
                    )
                )
            )
            .graphicsLayer { rotationZ = rotation },
        contentAlignment = Alignment.Center,
    ) {
        LabBrandMark(
            size = 54.dp,
            cornerRadius = 18.dp,
            glow = false,
            modifier = Modifier.graphicsLayer { rotationZ = -rotation },
        )
    }
}

@Composable
private fun EmptyStateChip(
    icon: ImageVector,
    label: String,
    iconTint: Color,
    onClick: () -> Unit,
) {
    val strings = rememberLabStrings()
    Row(
        modifier = Modifier
            .shadow(8.dp, RoundedCornerShape(999.dp), ambientColor = LabControlShadow, spotColor = LabControlShadow)
            .clip(RoundedCornerShape(999.dp))
            .background(LabSurface.copy(alpha = 0.98f))
            .labClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(19.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
            color = LabOnSurfaceVariant,
        )
    }
}

@Composable
private fun ConversationThinkingIndicator(
    agentGoal: AgentGoal?,
    toolSlotCount: Int,
    environmentControlAvailable: Boolean,
) {
    val strings = rememberLabStrings()
    val isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AutonomousAgentSignalPanel(
            ui = autonomousAgentStatusUi(
                goal = agentGoal,
                isRunning = true,
                toolSlotCount = toolSlotCount,
                environmentControlAvailable = environmentControlAvailable,
                isChinese = isChinese,
            ),
            compact = true,
            modifier = Modifier.fillMaxWidth(),
        )
        ShimmerStatusText(
            text = if (isChinese) "正在主动探测" else "Inspecting autonomously",
        )
    }
}

@Composable
private fun PendingAssistantTimeline(
    blocks: List<AssistantResponseBlock>,
    workspaceDirectory: String,
    allowRootImageRead: Boolean,
    onOpenLink: (String) -> Unit,
    pendingToolInvocationStateKey: String,
    pendingToolInvocations: List<ChatToolInvocation>,
    activeTurnStartedAtMillis: Long?,
    environmentControlAvailable: Boolean,
    agentModeDisplayState: AgentModeDisplayState,
    onAttachAgentModePreviewSurface: (Surface) -> Unit,
    onDetachAgentModePreviewSurface: (Surface) -> Unit,
) {
    val visiblePendingInvocations = pendingToolInvocations.filterNot { it.isAgentModeDisplayInvocation() }
    val blockAgentModeInvocations = blocks.flatMap { it.agentModeToolInvocations() }
    val pendingAgentModeInvocations = pendingToolInvocations.filter { it.isAgentModeDisplayInvocation() }
    val agentModeToolInvocation = (blockAgentModeInvocations + pendingAgentModeInvocations).lastOrNull()
        ?: pendingToolInvocations.lastOrNull()
    val agentModePreviewVisible =
        environmentControlAvailable &&
            agentModeDisplayState.isActive
    val firstAgentModeBlockIndex = blocks.firstAgentModeBlockIndex().let { index ->
        if (index >= 0) index else if (agentModePreviewVisible) 0 else -1
    }
    val agentModeOverlayText = if (agentModePreviewVisible) {
        blocks.lastTextBlockAfterAgentMode().orEmpty()
    } else {
        ""
    }
    if (blocks.isEmpty()) {
        if (agentModePreviewVisible) {
            AgentModePreviewPanel(
                displayState = agentModeDisplayState,
                toolInvocation = agentModeToolInvocation,
                overlayText = agentModeOverlayText,
                workspaceDirectory = workspaceDirectory,
                allowRootImageRead = allowRootImageRead,
                onOpenLink = onOpenLink,
                onAttachSurface = onAttachAgentModePreviewSurface,
                onDetachSurface = onDetachAgentModePreviewSurface,
            )
        }
        if (visiblePendingInvocations.isNotEmpty()) {
            val pendingToolsDurationMillis by produceState(
                initialValue = workDurationMillisForToolInvocations(visiblePendingInvocations),
                visiblePendingInvocations,
            ) {
                val recordedStartedAtMillis = visiblePendingInvocations
                    .mapNotNull { it.startedAtMillis.takeIf { timestamp -> timestamp > 0L } }
                    .plus(listOfNotNull(activeTurnStartedAtMillis?.takeIf { it > 0L }))
                    .filter { it >= MinimumWallClockMillis }
                    .minOrNull()
                val startedRealtimeMillis = SystemClock.elapsedRealtime()
                while (true) {
                    value = if (recordedStartedAtMillis != null) {
                        workDurationMillisForToolInvocations(
                            visiblePendingInvocations,
                            endAtMillis = System.currentTimeMillis(),
                        )
                    } else {
                        fallbackDurationMillis(startedRealtimeMillis)
                    }
                    kotlinx.coroutines.delay(1_000L)
                }
            }
            AgentWorkingStatusHeader(
                title = formatWorkedSummaryTitle(pendingToolsDurationMillis),
            )
            ToolInvocationList(
                toolInvocations = visiblePendingInvocations,
                stateKey = pendingToolInvocationStateKey,
                autoExpand = true,
            )
        }
        return
    }

    val workingDurationMillis by produceState(initialValue = workDurationMillisForBlocks(blocks), blocks.firstOrNull()?.id) {
        val recordedStartedAtMillis = listOfNotNull(
            blocks.workStartedAtMillis(),
            activeTurnStartedAtMillis?.takeIf { it >= MinimumWallClockMillis },
        ).minOrNull()
        val startedRealtimeMillis = SystemClock.elapsedRealtime()
        while (true) {
            value = if (recordedStartedAtMillis != null) {
                workDurationMillisForBlocks(blocks, endAtMillis = System.currentTimeMillis())
            } else {
                fallbackDurationMillis(startedRealtimeMillis)
            }
            kotlinx.coroutines.delay(1_000L)
        }
    }
    val shouldShowWorkingDisclosure = blocks.any { block ->
        when (block) {
            is AssistantResponseBlock.Text -> block.text.isNotBlank()
            is AssistantResponseBlock.ToolGroup -> block.toolInvocations.isNotEmpty()
            is AssistantResponseBlock.Reasoning -> hasVisibleReasoningStatus(block.trace)
        }
    }

    if (shouldShowWorkingDisclosure) {
        AgentWorkingStatusHeader(
            title = formatWorkedSummaryTitle(workingDurationMillis),
        )
        blocks.forEachIndexed { index, block ->
            if (agentModePreviewVisible && index == firstAgentModeBlockIndex) {
                AgentModePreviewPanel(
                    displayState = agentModeDisplayState,
                    toolInvocation = agentModeToolInvocation,
                    overlayText = agentModeOverlayText,
                    workspaceDirectory = workspaceDirectory,
                    allowRootImageRead = allowRootImageRead,
                    onOpenLink = onOpenLink,
                    onAttachSurface = onAttachAgentModePreviewSurface,
                    onDetachSurface = onDetachAgentModePreviewSurface,
                )
            }
            PendingAssistantTimelineBlock(
                block = block,
                index = index,
                isLastBlock = index == blocks.lastIndex,
                agentModePreviewVisible = agentModePreviewVisible,
                workspaceDirectory = workspaceDirectory,
                allowRootImageRead = allowRootImageRead,
                onOpenLink = onOpenLink,
                pendingToolInvocationStateKey = pendingToolInvocationStateKey,
                environmentControlAvailable = environmentControlAvailable,
                agentModeDisplayState = agentModeDisplayState,
                onAttachAgentModePreviewSurface = onAttachAgentModePreviewSurface,
                onDetachAgentModePreviewSurface = onDetachAgentModePreviewSurface,
            )
        }
    } else if (agentModePreviewVisible) {
        AgentModePreviewPanel(
            displayState = agentModeDisplayState,
            toolInvocation = agentModeToolInvocation,
            overlayText = agentModeOverlayText,
            workspaceDirectory = workspaceDirectory,
            allowRootImageRead = allowRootImageRead,
            onOpenLink = onOpenLink,
            onAttachSurface = onAttachAgentModePreviewSurface,
            onDetachSurface = onDetachAgentModePreviewSurface,
        )
    }
}

@Composable
private fun PendingAssistantTimelineBlock(
    block: AssistantResponseBlock,
    index: Int,
    isLastBlock: Boolean,
    agentModePreviewVisible: Boolean,
    workspaceDirectory: String,
    allowRootImageRead: Boolean,
    onOpenLink: (String) -> Unit,
    pendingToolInvocationStateKey: String,
    environmentControlAvailable: Boolean,
    agentModeDisplayState: AgentModeDisplayState,
    onAttachAgentModePreviewSurface: (Surface) -> Unit,
    onDetachAgentModePreviewSurface: (Surface) -> Unit,
) {
    when (block) {
        is AssistantResponseBlock.Text -> {
            if (!agentModePreviewVisible) {
                PendingAssistantResponseBlock(
                    text = block.text,
                    workspaceDirectory = workspaceDirectory,
                    allowRootImageRead = allowRootImageRead,
                    onOpenLink = onOpenLink,
                )
            }
        }

        is AssistantResponseBlock.ToolGroup -> {
            val visibleInvocations = if (agentModePreviewVisible) {
                block.toolInvocations.filterNot { it.isAgentModeDisplayInvocation() }
            } else {
                block.toolInvocations
            }
            val shouldShowAgentModePreview =
                !agentModePreviewVisible &&
                    isLastBlock &&
                    environmentControlAvailable &&
                    agentModeDisplayState.isActive &&
                    block.toolInvocations.any { it.toolName.equals("agent_display", ignoreCase = true) }
            if (shouldShowAgentModePreview) {
                AgentModePreviewPanel(
                    displayState = agentModeDisplayState,
                    toolInvocation = block.toolInvocations.lastOrNull(),
                    overlayText = "",
                    workspaceDirectory = workspaceDirectory,
                    allowRootImageRead = allowRootImageRead,
                    onOpenLink = onOpenLink,
                    onAttachSurface = onAttachAgentModePreviewSurface,
                    onDetachSurface = onDetachAgentModePreviewSurface,
                )
            } else if (visibleInvocations.isNotEmpty()) {
                ToolInvocationList(
                    toolInvocations = visibleInvocations,
                    stateKey = "$pendingToolInvocationStateKey-${block.id}",
                    autoExpand = isLastBlock,
                )
            }
        }

        is AssistantResponseBlock.Reasoning -> {
            if (hasVisibleReasoningStatus(block.trace)) {
                ReasoningTraceStatus(
                    trace = block.trace,
                    onOpenLink = onOpenLink,
                )
            }
        }
    }
}

private fun AssistantResponseBlock.agentModeToolInvocations(): List<ChatToolInvocation> = when (this) {
    is AssistantResponseBlock.ToolGroup -> toolInvocations.filter { it.isAgentModeDisplayInvocation() }
    is AssistantResponseBlock.Reasoning -> trace.toolInvocations.filter { it.isAgentModeDisplayInvocation() }
    is AssistantResponseBlock.Text -> emptyList()
}

private fun ChatToolInvocation.isAgentModeDisplayInvocation(): Boolean =
    toolName.equals("agent_display", ignoreCase = true)

private fun List<AssistantResponseBlock>.firstAgentModeBlockIndex(): Int =
    indexOfFirst { it.agentModeToolInvocations().isNotEmpty() }

private fun List<AssistantResponseBlock>.lastTextBlockAfterAgentMode(): String? {
    val firstAgentModeBlockIndex = firstAgentModeBlockIndex()
    if (firstAgentModeBlockIndex < 0) {
        return null
    }
    return drop(firstAgentModeBlockIndex + 1)
        .filterIsInstance<AssistantResponseBlock.Text>()
        .lastOrNull { it.text.isNotBlank() }
        ?.text
}

private fun List<AssistantResponseBlock>.visibleText(): String =
    filterIsInstance<AssistantResponseBlock.Text>()
        .joinToString("\n\n") { it.text }

private fun List<AssistantResponseBlock>.hasVisiblePendingWork(): Boolean =
    any { block ->
        when (block) {
            is AssistantResponseBlock.Text -> block.text.isNotBlank()
            is AssistantResponseBlock.ToolGroup -> block.toolInvocations.isNotEmpty()
            is AssistantResponseBlock.Reasoning -> hasVisibleReasoningStatus(block.trace)
        }
    }

private fun List<AssistantResponseBlock>.workStartedAtMillis(): Long? =
    flatMap { block ->
        when (block) {
            is AssistantResponseBlock.Text -> emptyList()
            is AssistantResponseBlock.ToolGroup -> block.toolInvocations.mapNotNull {
                it.startedAtMillis.takeIf { timestamp -> timestamp > 0L }
            }
            is AssistantResponseBlock.Reasoning -> buildList {
                block.trace.startedAtMillis.takeIf { it > 0L }?.let(::add)
                block.trace.chunks.forEach { chunk ->
                    chunk.createdAtMillis.takeIf { it > 0L }?.let(::add)
                }
                block.trace.toolInvocations.forEach { invocation ->
                    invocation.startedAtMillis.takeIf { it > 0L }?.let(::add)
                }
            }
        }
    }
        .filter { it >= MinimumWallClockMillis }
        .minOrNull()

private fun fallbackDurationMillis(startedRealtimeMillis: Long): Long =
    (SystemClock.elapsedRealtime() - startedRealtimeMillis).coerceAtLeast(1_000L)

private fun buildConversationListItems(
    messages: List<ChatMessage>,
): List<ConversationListItem> = buildList {
    var index = 0
    while (index < messages.size) {
        val message = messages[index]
        when (message.displayKind) {
            MessageDisplayKind.HiddenContext,
            MessageDisplayKind.HiddenInstruction -> {
                index += 1
                continue
            }

            MessageDisplayKind.CompactStatus -> {
                add(ConversationListItem.CompactStatus(message))
                index += 1
                continue
            }

            MessageDisplayKind.Standard -> Unit
        }
        val responseGroupId = message.responseGroupId
        if (
            message.author == MessageAuthor.Agent &&
            (!responseGroupId.isNullOrBlank() || isLegacyAssistantGroupStart(messages, index))
        ) {
            val groupedMessages = buildList {
                var groupIndex = index
                while (groupIndex < messages.size) {
                    val candidate = messages[groupIndex]
                    if (candidate.author != MessageAuthor.Agent) {
                        break
                    }
                    val matchesGroup = if (!responseGroupId.isNullOrBlank()) {
                        candidate.responseGroupId == responseGroupId
                    } else {
                        val offset = groupIndex - index
                        candidate.responseGroupId.isNullOrBlank() &&
                            candidate.createdAtMillis == message.createdAtMillis + offset
                    }
                    if (!matchesGroup) {
                        break
                    }
                    add(candidate)
                    groupIndex += 1
                }
            }
            if (groupedMessages.isNotEmpty()) {
                add(ConversationListItem.AssistantGroup(groupedMessages))
                index += groupedMessages.size
                continue
            }
        }
        add(ConversationListItem.Message(message))
        index += 1
    }
}

private fun compactCommandSuggestionText(messages: List<ChatMessage>): String {
    val visibleMessages = messages.filter {
        it.displayKind != MessageDisplayKind.HiddenContext &&
            it.displayKind != MessageDisplayKind.HiddenInstruction &&
            it.displayKind != MessageDisplayKind.CompactStatus
    }
    if (visibleMessages.size < 2) return "Compact this thread's context"
    val estimatedChars = visibleMessages.sumOf { message ->
        message.text.length +
            message.attachments.sumOf { attachment ->
                attachment.name.length + attachment.mimeType.length + attachment.workspacePath.length
            } +
            message.toolInvocations.sumOf { invocation ->
                invocation.toolName.length + invocation.argumentsJson.length + invocation.outputJson.length
            }
    }
    val percent = ((estimatedChars * 100L) / 120_000L).toInt().coerceIn(1, 100)
    return "Compact this thread's context (${percent}% full)"
}

@Composable
private fun CompactStatusDivider(
    text: String,
    isRunning: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(LabOnSurfaceVariant.copy(alpha = 0.08f)),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = if (isRunning) Icons.Rounded.RadioButtonUnchecked else Icons.Rounded.Check,
                contentDescription = null,
                tint = LabOnSurfaceVariant.copy(alpha = 0.82f),
                modifier = Modifier.size(15.dp),
            )
            if (isRunning) {
                ShimmerStatusText(
                    text = text,
                    modifier = Modifier.widthIn(max = 190.dp),
                    travelDurationMillis = 2200,
                    pauseDurationMillis = 700,
                )
            } else {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = LabOnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(LabOnSurfaceVariant.copy(alpha = 0.08f)),
        )
    }
}

@Composable
private fun CompactCommandSuggestion(
    text: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(LabSurfaceHigh.copy(alpha = 0.92f))
            .labClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(LabSurface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = LabOnSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = "Compact",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = LabOnSurface,
            maxLines = 1,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = LabOnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun isLegacyAssistantGroupStart(
    messages: List<ChatMessage>,
    index: Int,
): Boolean {
    val message = messages.getOrNull(index) ?: return false
    if (
        message.author != MessageAuthor.Agent ||
        !message.responseGroupId.isNullOrBlank()
    ) {
        return false
    }
    val next = messages.getOrNull(index + 1) ?: return false
    return next.author == MessageAuthor.Agent &&
        next.responseGroupId.isNullOrBlank() &&
        next.createdAtMillis == message.createdAtMillis + 1
}

@Composable
private fun PendingSessionInputBubble(
    pendingInput: PendingSessionInput,
) {
    val strings = rememberLabStrings()
    val modeLabel = when (pendingInput.mode) {
        SessionFollowUpMode.Queue -> strings.pendingInputModeLabel(true)
        SessionFollowUpMode.Steer -> strings.pendingInputModeLabel(false)
    }
    val attachmentLabel = when (pendingInput.attachmentCount) {
        0 -> null
        else -> strings.attachmentCountLabel(pendingInput.attachmentCount)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .shadow(8.dp, RoundedCornerShape(24.dp), ambientColor = LabScrim, spotColor = LabScrim)
                .clip(RoundedCornerShape(24.dp))
                .background(LabSurfaceHigh.copy(alpha = 0.96f))
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = modeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = LabOnSurfaceVariant,
                )
                attachmentLabel?.let { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = LabOnSurfaceVariant,
                    )
                }
            }
            Text(
                text = pendingInput.preview.ifBlank {
                    if (strings.appLanguage == AppLanguage.SimplifiedChinese) "补充上下文" else "Additional context"
                },
                style = MaterialTheme.typography.bodyLarge,
                color = LabOnSurface,
            )
        }
    }
}

@Composable
private fun ConversationComposerOverlay(
    modifier: Modifier = Modifier,
    conversationStateKey: String,
    onBodyHeightChanged: (Int) -> Unit,
    value: String,
    attachments: List<ChatAttachment>,
    environmentControlAvailable: Boolean,
    agentGoal: AgentGoal?,
    agentGoalAutoResumeEnabled: Boolean,
    draftGoalEnabled: Boolean,
    activeTurnStartedAtMillis: Long?,
    pendingInputCount: Int,
    isEditing: Boolean,
    termuxSetupState: TermuxSetupState,
    isSending: Boolean,
    showStarterPromptHint: Boolean,
    showTermuxSetupNotice: Boolean,
    compactSuggestionText: String,
    onValueChange: (String) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onPauseAgentGoal: () -> Unit,
    onResumeAgentGoal: () -> Unit,
    onEditAgentGoal: () -> Unit,
    onClearAgentGoal: () -> Unit,
    onSetDraftGoalEnabled: (Boolean) -> Unit,
    onCancelEdit: () -> Unit,
    onPickImages: () -> Unit,
    onPickFiles: () -> Unit,
    onRequestTermuxPermission: () -> Unit,
    onOpenAppPermissions: () -> Unit,
    onOpenTermuxSettings: () -> Unit,
    onOpenTermux: () -> Unit,
    onInstallTermux: () -> Unit,
    onRefreshTermuxSetup: () -> Unit,
    onPauseGeneration: () -> Unit,
    onDismissTermuxSetupNotice: () -> Unit,
    onDismissStarterPromptHint: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    onSend: () -> Unit,
    onQueueFollowUp: () -> Unit,
    onSteerFollowUp: () -> Unit,
) {
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val bottomLift by animateDpAsState(
        targetValue = if (imeVisible) 12.dp else 18.dp,
        animationSpec = tween(durationMillis = 260, easing = LabMotionEasing),
        label = "composer_bottom_lift",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.ime.only(WindowInsetsSides.Bottom))
            .navigationBarsPadding()
            .padding(bottom = bottomLift),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { onBodyHeightChanged(it.height) },
        ) {
            key(conversationStateKey) {
                ConversationComposerBar(
                    conversationStateKey = conversationStateKey,
                    value = value,
                    attachments = attachments,
                    environmentControlAvailable = environmentControlAvailable,
                    agentGoal = agentGoal,
                    agentGoalAutoResumeEnabled = agentGoalAutoResumeEnabled,
                    draftGoalEnabled = draftGoalEnabled,
                    activeTurnStartedAtMillis = activeTurnStartedAtMillis,
                    pendingInputCount = pendingInputCount,
                    isEditing = isEditing,
                    termuxSetupState = termuxSetupState,
                    isSending = isSending,
                    showStarterPromptHint = showStarterPromptHint,
                    showTermuxSetupNotice = showTermuxSetupNotice,
                    compactSuggestionText = compactSuggestionText,
                    onValueChange = onValueChange,
                    onRemoveAttachment = onRemoveAttachment,
                        onPauseAgentGoal = onPauseAgentGoal,
                    onResumeAgentGoal = onResumeAgentGoal,
                    onEditAgentGoal = onEditAgentGoal,
                    onClearAgentGoal = onClearAgentGoal,
                    onSetDraftGoalEnabled = onSetDraftGoalEnabled,
                    onCancelEdit = onCancelEdit,
                    onPickImages = onPickImages,
                    onPickFiles = onPickFiles,
                    onRequestTermuxPermission = onRequestTermuxPermission,
                    onOpenAppPermissions = onOpenAppPermissions,
                    onOpenTermuxSettings = onOpenTermuxSettings,
                    onOpenTermux = onOpenTermux,
                    onInstallTermux = onInstallTermux,
                    onRefreshTermuxSetup = onRefreshTermuxSetup,
                    onPauseGeneration = onPauseGeneration,
                    onDismissTermuxSetupNotice = onDismissTermuxSetupNotice,
                    onDismissStarterPromptHint = onDismissStarterPromptHint,
                    onFocusChanged = onFocusChanged,
                    onSend = onSend,
                    onQueueFollowUp = onQueueFollowUp,
                    onSteerFollowUp = onSteerFollowUp,
                )
            }
        }
    }
}

@Composable
private fun ConversationComposerBar(
    modifier: Modifier = Modifier,
    conversationStateKey: String,
    value: String,
    attachments: List<ChatAttachment>,
    environmentControlAvailable: Boolean,
    agentGoal: AgentGoal?,
    agentGoalAutoResumeEnabled: Boolean,
    draftGoalEnabled: Boolean,
    activeTurnStartedAtMillis: Long?,
    pendingInputCount: Int,
    isEditing: Boolean,
    termuxSetupState: TermuxSetupState,
    isSending: Boolean,
    showStarterPromptHint: Boolean,
    showTermuxSetupNotice: Boolean,
    compactSuggestionText: String,
    onValueChange: (String) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onPauseAgentGoal: () -> Unit,
    onResumeAgentGoal: () -> Unit,
    onEditAgentGoal: () -> Unit,
    onClearAgentGoal: () -> Unit,
    onSetDraftGoalEnabled: (Boolean) -> Unit,
    onCancelEdit: () -> Unit,
    onPickImages: () -> Unit,
    onPickFiles: () -> Unit,
    onRequestTermuxPermission: () -> Unit,
    onOpenAppPermissions: () -> Unit,
    onOpenTermuxSettings: () -> Unit,
    onOpenTermux: () -> Unit,
    onInstallTermux: () -> Unit,
    onRefreshTermuxSetup: () -> Unit,
    onPauseGeneration: () -> Unit,
    onDismissTermuxSetupNotice: () -> Unit,
    onDismissStarterPromptHint: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    onSend: () -> Unit,
    onQueueFollowUp: () -> Unit,
    onSteerFollowUp: () -> Unit,
) {
    val strings = rememberLabStrings()
    var attachmentMenuExpanded by remember(conversationStateKey) { mutableStateOf(false) }
    val attachmentMenuVisibility = remember(conversationStateKey) { MutableTransitionState(false) }
    attachmentMenuVisibility.targetState = attachmentMenuExpanded
    var followUpMenuExpanded by remember(conversationStateKey) { mutableStateOf(false) }
    val followUpMenuVisibility = remember(conversationStateKey) { MutableTransitionState(false) }
    followUpMenuVisibility.targetState = followUpMenuExpanded
    var textFieldFocused by remember { mutableStateOf(false) }
    var measuredTextLineCount by remember { mutableIntStateOf(1) }
    var measuredTextHeight by remember { mutableStateOf(22.dp) }
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val selectedToolSlotCount = visibleAgentToolSlotCount(environmentControlAvailable)
    val composerPlaceholder = conversationComposerPlaceholderText(
        strings = strings,
        hasText = value.isNotBlank(),
        hasAttachments = attachments.isNotEmpty(),
        agentGoalSet = agentGoal?.isSet == true || draftGoalEnabled,
    )
    val hasDraft = value.isNotBlank() || attachments.isNotEmpty()
    val showCompactSuggestion = compactSuggestionText.isNotBlank() &&
        attachments.isEmpty() &&
        value.isNotBlank() &&
        "/compact".startsWith(value.trim(), ignoreCase = true)
    val canSendDraft = attachments.all { it.workspaceState == AttachmentWorkspaceState.Ready }
    val showPauseButton = isSending && !hasDraft
    val showSubmitButton = !isSending || hasDraft
    val keepPlusSeparated = value.isNotBlank()
    val plusSeparated = keepPlusSeparated || (textFieldFocused && imeVisible)
    val explicitTextLineCount = if (value.isBlank()) {
        1
    } else {
        value.count { it == '\n' } + 1
    }
    val composerTextLineCount = if (value.isBlank()) {
        1
    } else {
        maxOf(explicitTextLineCount, measuredTextLineCount).coerceIn(1, 5)
    }
    val isMultilineComposer = composerTextLineCount > 1
    val composerTextStyle = MaterialTheme.typography.bodyLarge.copy(
        color = LabOnSurface,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both,
        ),
    )
    val fieldTopPadding = when {
        isMultilineComposer -> 12.dp
        else -> 8.dp
    }
    val fieldBottomPadding = when {
        isMultilineComposer -> 12.dp
        else -> 8.dp
    }
    LaunchedEffect(plusSeparated) {
        onFocusChanged(plusSeparated)
    }
    fun runAfterAttachmentMenuDismiss(action: () -> Unit) {
        attachmentMenuExpanded = false
        action()
    }
    val composerHorizontalPadding by animateDpAsState(
        targetValue = when {
            plusSeparated -> 14.dp
            else -> 30.dp
        },
        animationSpec = tween(durationMillis = 260, easing = LabMotionEasing),
        label = "composer_horizontal_padding",
    )
    val fieldStartPadding by animateDpAsState(
        targetValue = if (plusSeparated) 50.dp else 0.dp,
        animationSpec = tween(durationMillis = 260, easing = LabMotionEasing),
        label = "composer_field_start",
    )
    val fieldContentStartPadding by animateDpAsState(
        targetValue = if (plusSeparated) 18.dp else 52.dp,
        animationSpec = tween(durationMillis = 260, easing = LabMotionEasing),
        label = "composer_field_content_start",
    )
    val safeMeasuredTextHeight = boundedComposerMeasuredTextHeight(measuredTextHeight)
    val fieldMinHeight by animateDpAsState(
        targetValue = maxOf(
            if (plusSeparated) 56.dp else 50.dp,
            safeMeasuredTextHeight + fieldTopPadding + fieldBottomPadding,
        ),
        animationSpec = tween(durationMillis = 260, easing = LabMotionEasing),
        label = "composer_field_min_height",
    )
    val plusShadowElevation by animateDpAsState(
        targetValue = if (plusSeparated) 10.dp else 0.dp,
        animationSpec = tween(durationMillis = 260, easing = LabMotionEasing),
        label = "composer_plus_shadow",
    )
    val plusRotation by animateFloatAsState(
        targetValue = if (attachmentMenuExpanded) 45f else 0f,
        animationSpec = tween(durationMillis = 220, easing = LabMotionEasing),
        label = "composer_plus_rotation",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = composerHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        agentGoal?.takeIf { it.isSet }?.let { goal ->
            AgentGoalProgressRow(
                goal = goal,
                autoResumeEnabled = agentGoalAutoResumeEnabled,
                isSending = isSending,
                toolSlotCount = selectedToolSlotCount,
                environmentControlAvailable = environmentControlAvailable,
                activeTurnStartedAtMillis = activeTurnStartedAtMillis,
                pendingInputCount = pendingInputCount,
                onPause = onPauseAgentGoal,
                onResume = onResumeAgentGoal,
                onEdit = onEditAgentGoal,
                onClear = onClearAgentGoal,
            )
        }
        if (showTermuxSetupNotice) {
            TermuxSetupNotice(
                setupState = termuxSetupState,
                onRequestPermission = onRequestTermuxPermission,
                onOpenAppPermissions = onOpenAppPermissions,
                onOpenTermuxSettings = onOpenTermuxSettings,
                onOpenTermux = onOpenTermux,
                onInstallTermux = onInstallTermux,
                onRefresh = onRefreshTermuxSetup,
                onDismiss = onDismissTermuxSetupNotice,
            )
        }
        if (showStarterPromptHint) {
            SurfaceNotice(
                title = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "你的第一条提示已准备好" else "Your first prompt is ready",
                subtitle = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "点击发送来测试 Lab。" else "Tap send to test Lab.",
                actionLabel = strings.hide,
                onAction = onDismissStarterPromptHint,
                actionEnabled = true,
            )
        }
        if (isEditing) {
            SurfaceNotice(
                title = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "正在编辑较早的消息" else "Editing earlier message",
                subtitle = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "发送后会替换它之后的回复。" else "Sending will replace the replies that came after it.",
                actionLabel = strings.cancel,
                onAction = onCancelEdit,
                actionEnabled = true,
            )
        }
        AnimatedVisibility(
            visible = showCompactSuggestion,
            enter = fadeIn(animationSpec = tween(durationMillis = 160, easing = LabMotionEasing)) +
                slideInVertically(
                    animationSpec = tween(durationMillis = 220, easing = LabMotionEasing),
                    initialOffsetY = { it / 3 },
                ),
            exit = fadeOut(animationSpec = tween(durationMillis = 120, easing = LabMotionEasing)) +
                slideOutVertically(
                    animationSpec = tween(durationMillis = 180, easing = LabMotionEasing),
                    targetOffsetY = { it / 3 },
                ),
        ) {
            CompactCommandSuggestion(
                onClick = { onValueChange("/compact") },
                text = compactSuggestionText,
            )
        }
        AnimatedVisibility(
            visible = value.isBlank() && attachments.isEmpty() && !isEditing,
            enter = fadeIn(animationSpec = tween(durationMillis = 180, easing = LabMotionEasing)) +
                slideInVertically(
                    animationSpec = tween(durationMillis = 240, easing = LabMotionEasing),
                    initialOffsetY = { it / 3 },
                ),
            exit = fadeOut(animationSpec = tween(durationMillis = 120, easing = LabMotionEasing)) +
                slideOutVertically(
                    animationSpec = tween(durationMillis = 180, easing = LabMotionEasing),
                    targetOffsetY = { it / 3 },
                ),
        ) {
            ComposerQuickActionDock(
                environmentControlAvailable = environmentControlAvailable,
                goalEnabled = agentGoal?.isSet == true || draftGoalEnabled,
                onGoal = {
                    if (agentGoal?.isSet == true) {
                        onEditAgentGoal()
                    } else {
                        onSetDraftGoalEnabled(!draftGoalEnabled)
                    }
                },
            )
        }
        if (attachments.isNotEmpty()) {
            ComposerAttachmentTray(
                attachments = attachments,
                onRemoveAttachment = onRemoveAttachment,
            )
        }
        AnimatedVisibility(
            visibleState = attachmentMenuVisibility,
            enter = fadeIn(animationSpec = tween(durationMillis = 180, easing = LabMotionEasing)) +
                slideInVertically(
                    animationSpec = tween(durationMillis = 240, easing = LabMotionEasing),
                    initialOffsetY = { it / 5 },
                ),
            exit = fadeOut(animationSpec = tween(durationMillis = 140, easing = LabMotionEasing)) +
                slideOutVertically(
                    animationSpec = tween(durationMillis = 200, easing = LabMotionEasing),
                    targetOffsetY = { it / 5 },
                ),
        ) {
            ComposerActionPanel(
                onCollapse = { attachmentMenuExpanded = false },
                onPickImages = { runAfterAttachmentMenuDismiss(onPickImages) },
                onPickFiles = { runAfterAttachmentMenuDismiss(onPickFiles) },
            )
        }
        AnimatedVisibility(
            visibleState = followUpMenuVisibility,
            enter = fadeIn(animationSpec = tween(durationMillis = 180, easing = LabMotionEasing)) +
                slideInVertically(
                    animationSpec = tween(durationMillis = 240, easing = LabMotionEasing),
                    initialOffsetY = { it / 5 },
                ),
            exit = fadeOut(animationSpec = tween(durationMillis = 140, easing = LabMotionEasing)) +
                slideOutVertically(
                    animationSpec = tween(durationMillis = 200, easing = LabMotionEasing),
                    targetOffsetY = { it / 5 },
                ),
        ) {
            ComposerFollowUpPanel(
                onCollapse = { followUpMenuExpanded = false },
                onSteerFollowUp = {
                    followUpMenuExpanded = false
                    onSteerFollowUp()
                },
                onQueueFollowUp = {
                    followUpMenuExpanded = false
                    onQueueFollowUp()
                },
            )
        }

        val fieldShape = if (plusSeparated) ComposerFocusedCardShape else ComposerCardShape
        val fieldControlAlignment = if (isMultilineComposer) Alignment.Bottom else Alignment.CenterVertically
        val fieldTextAlignment = if (isMultilineComposer) Alignment.TopStart else Alignment.CenterStart
        val plusButtonAlignment = if (isMultilineComposer) Alignment.BottomStart else Alignment.CenterStart
        Box(
            modifier = Modifier
                .fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = fieldStartPadding)
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .offset(y = 8.dp)
                        .blur(
                            radius = 22.dp,
                            edgeTreatment = BlurredEdgeTreatment.Unbounded,
                        )
                        .clip(fieldShape)
                        .background(LabComposerShadow),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = fieldMinHeight)
                        .animateContentSize(
                            animationSpec = tween(durationMillis = 320, easing = LabMotionEasing),
                        )
                        .clip(fieldShape)
                        .background(LabSurface)
                        .padding(
                            start = fieldContentStartPadding,
                            end = 8.dp,
                            top = fieldTopPadding,
                            bottom = fieldBottomPadding,
                        ),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = fieldControlAlignment,
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = safeMeasuredTextHeight),
                            contentAlignment = fieldTextAlignment,
                        ) {
                            if (value.isBlank()) {
                                Text(
                                    text = composerPlaceholder,
                                    style = composerTextStyle,
                                    color = LabOnSurfaceVariant.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = value,
                                onValueChange = onValueChange,
                                enabled = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { focusState ->
                                        if (textFieldFocused != focusState.isFocused) {
                                            textFieldFocused = focusState.isFocused
                                        }
                                    },
                                textStyle = composerTextStyle,
                                maxLines = 5,
                                onTextLayout = { textLayoutResult ->
                                    val lineCount = textLayoutResult.lineCount.coerceIn(1, 5)
                                    if (measuredTextLineCount != lineCount) {
                                        measuredTextLineCount = lineCount
                                    }
                                    val visibleLineBottom = textLayoutResult.getLineBottom(lineCount - 1)
                                    val visibleLineTop = textLayoutResult.getLineTop(0)
                                    val textHeight = with(density) {
                                        (visibleLineBottom - visibleLineTop).toDp()
                                    }.let(::boundedComposerMeasuredTextHeight)
                                    if (measuredTextHeight != textHeight) {
                                        measuredTextHeight = textHeight
                                    }
                                },
                                cursorBrush = SolidColor(LabOnSurface),
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (showPauseButton) {
                            ComposerPauseButton(
                                onClick = onPauseGeneration,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        if (showSubmitButton) {
                            ComposerSubmitButton(
                                hasDraft = hasDraft,
                                canSendDraft = canSendDraft,
                                isSending = isSending,
                                onClick = {
                                    if (!hasDraft || !canSendDraft) return@ComposerSubmitButton
                                    if (isSending) {
                                        attachmentMenuExpanded = false
                                        followUpMenuExpanded = true
                                    } else {
                                        onSend()
                                    }
                                },
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier.align(plusButtonAlignment)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .shadow(plusShadowElevation, CircleShape, ambientColor = LabControlShadow, spotColor = LabControlShadow)
                        .clip(CircleShape)
                        .background(if (plusSeparated) LabSurface else Color.Transparent)
                        .labClickable {
                            followUpMenuExpanded = false
                            attachmentMenuExpanded = !attachmentMenuExpanded
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "添加上下文" else "Add context",
                        tint = LabOnSurface,
                        modifier = Modifier
                            .size(27.dp)
                            .graphicsLayer { rotationZ = plusRotation },
                    )
                }
            }
        }
    }
}

@Composable
private fun ComposerActionPanel(
    onCollapse: () -> Unit,
    onPickImages: () -> Unit,
    onPickFiles: () -> Unit,
) {
    val strings = rememberLabStrings()
    val isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(14.dp, RoundedCornerShape(28.dp), ambientColor = LabScrim, spotColor = LabScrim)
            .clip(RoundedCornerShape(28.dp))
            .background(LabSurface.copy(alpha = 0.98f))
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = if (isChinese) "给智能体添加上下文" else "Add context for Agent",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = LabOnSurface,
                )
                Text(
                    text = if (isChinese) "只保留必要入口，展开后不遮挡对话" else "Only essential inputs, expanded without covering chat",
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(LabSurfaceHigh)
                    .labClickable(onClick = onCollapse)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isChinese) "收起" else "Collapse",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = LabOnSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = ComposerActionPanelMaxHeight)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ComposerPlusMenuRow(
                title = if (isChinese) "照片" else "Photos",
                subtitle = if (isChinese) "作为可视上下文交给智能体" else "Give visual context to Agent",
                icon = Icons.Rounded.Image,
                iconTint = LabSuccess,
                iconContainerColor = LabSurfaceHigh,
                onClick = onPickImages,
            )
            ComposerPlusMenuRow(
                title = if (isChinese) "文件" else "Files",
                subtitle = if (isChinese) "作为任务资料交给智能体" else "Give task files to Agent",
                icon = Icons.Rounded.AttachFile,
                iconTint = LabOnSurface,
                iconContainerColor = LabSurfaceHigh,
                onClick = onPickFiles,
            )
        }
    }
}

@Composable
private fun ComposerFollowUpPanel(
    onCollapse: () -> Unit,
    onSteerFollowUp: () -> Unit,
    onQueueFollowUp: () -> Unit,
) {
    val strings = rememberLabStrings()
    val isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(14.dp, RoundedCornerShape(28.dp), ambientColor = LabScrim, spotColor = LabScrim)
            .clip(RoundedCornerShape(28.dp))
            .background(LabSurface.copy(alpha = 0.98f))
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = if (isChinese) "运行中发送" else "Send while running",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = LabOnSurface,
                )
                Text(
                    text = if (isChinese) "选择引导当前任务或排队下一轮" else "Steer the run or queue the next turn",
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(LabSurfaceHigh)
                    .labClickable(onClick = onCollapse)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isChinese) "收起" else "Collapse",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = LabOnSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = ComposerFollowUpPanelMaxHeight),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ComposerPlusMenuRow(
                title = if (isChinese) "引导当前运行" else "Steer current run",
                icon = Icons.Rounded.AutoAwesome,
                iconTint = LabWarning,
                iconContainerColor = LabWarningContainer,
                onClick = onSteerFollowUp,
            )
            ComposerPlusMenuRow(
                title = if (isChinese) "排队下一轮" else "Queue next turn",
                icon = Icons.Rounded.ArrowUpward,
                iconTint = LabInfo,
                iconContainerColor = LabInfoContainer,
                onClick = onQueueFollowUp,
            )
        }
    }
}

@Composable
private fun ComposerQuickActionDock(
    environmentControlAvailable: Boolean,
    goalEnabled: Boolean,
    onGoal: () -> Unit,
) {
    val strings = rememberLabStrings()
    val isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ComposerQuickActionChip(
            label = if (isChinese) "目标" else "Goal",
            subtitle = if (goalEnabled) {
                if (isChinese) "已开启" else "On"
            } else if (environmentControlAvailable) {
                if (isChinese) "可选目标 · 环境可控" else "Optional · control ready"
            } else {
                if (isChinese) "可选目标" else "Optional objective"
            },
            icon = Icons.Rounded.AutoAwesome,
            iconTint = LabPrimary,
            selected = goalEnabled,
            modifier = Modifier.weight(1f),
            onClick = onGoal,
        )
    }
}

@Composable
private fun ComposerQuickActionChip(
    label: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(
                if (selected) {
                    LabPrimary.copy(alpha = 0.16f)
                } else {
                    LabSurface.copy(alpha = 0.82f)
                }
            )
            .labClickable(pressedScale = 0.985f, onClick = onClick)
            .padding(start = 10.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(iconTint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(17.dp),
            )
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = LabOnSurface,
                maxLines = 1,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = LabOnSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AgentGoalProgressRow(
    goal: AgentGoal,
    autoResumeEnabled: Boolean,
    isSending: Boolean,
    toolSlotCount: Int,
    environmentControlAvailable: Boolean,
    activeTurnStartedAtMillis: Long?,
    pendingInputCount: Int,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onEdit: () -> Unit,
    onClear: () -> Unit,
) {
    val strings = rememberLabStrings()
    val isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese
    val statusUi = agentGoalStatusUi(goal, isChinese)
    val statusColor = when (goal.status) {
        AgentGoalStatus.Active -> LabPrimary
        AgentGoalStatus.Paused -> LabWarning
        AgentGoalStatus.Complete -> LabSuccess
        AgentGoalStatus.Blocked -> LabError
        AgentGoalStatus.UsageLimited -> LabError
        AgentGoalStatus.BudgetLimited -> LabWarning
    }
    val autonomousUi = autonomousAgentStatusUi(
        goal = goal,
        isRunning = isSending,
        toolSlotCount = toolSlotCount,
        environmentControlAvailable = environmentControlAvailable,
        isChinese = isChinese,
    )
    val recoveryUi = autonomousAgentRecoveryUi(
        goal = goal,
        autoResumeEnabled = autoResumeEnabled,
        isRunning = isSending,
        isChinese = isChinese,
    )
    val liveNowMillis by produceState(
        initialValue = System.currentTimeMillis(),
        key1 = isSending,
        key2 = activeTurnStartedAtMillis,
    ) {
        while (isSending && activeTurnStartedAtMillis != null) {
            value = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    val liveElapsedMillis = activeTurnStartedAtMillis
        ?.takeIf { isSending }
        ?.let { (liveNowMillis - it).coerceAtLeast(0L) }
    val liveMetrics = autonomousAgentLiveMetricsUi(
        goal = goal,
        autoResumeEnabled = autoResumeEnabled,
        isRunning = isSending,
        liveElapsedMillis = liveElapsedMillis,
        pendingInputCount = pendingInputCount,
        toolSlotCount = toolSlotCount,
        environmentControlAvailable = environmentControlAvailable,
        isChinese = isChinese,
    )
    var detailsExpanded by rememberSaveable(goal.objective, goal.status) { mutableStateOf(false) }
    val pulseTransition = rememberInfiniteTransition(label = "goal_status_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.68f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_120, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "goal_status_pulse_alpha",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(14.dp, RoundedCornerShape(28.dp), ambientColor = LabScrim, spotColor = LabScrim)
            .clip(RoundedCornerShape(26.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        LabSurface.copy(alpha = 0.98f),
                        LabPrimaryContainer.copy(alpha = 0.72f),
                    )
                )
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(statusColor.copy(alpha = if (goal.status == AgentGoalStatus.Active) pulseAlpha else 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor),
                )
            }
            Text(
                text = if (isChinese) "目标" else "Goal",
                style = MaterialTheme.typography.labelLarge,
                color = LabOnSurface,
                fontWeight = FontWeight.SemiBold,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(statusColor.copy(alpha = 0.12f))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = statusUi.statusLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = statusColor,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            GoalActionChip(
                label = if (detailsExpanded) {
                    if (isChinese) "收起" else "Collapse"
                } else {
                    if (isChinese) "展开" else "Expand"
                },
                onClick = { detailsExpanded = !detailsExpanded },
                containerColor = LabSurface.copy(alpha = 0.72f),
                contentColor = LabOnSurfaceVariant,
            )
        }
        Text(
            text = goal.objective,
            style = MaterialTheme.typography.bodyMedium,
            color = LabOnSurface,
            maxLines = if (detailsExpanded) 5 else 1,
            overflow = TextOverflow.Ellipsis,
        )
        AnimatedVisibility(
            visible = detailsExpanded,
            enter = fadeIn(animationSpec = tween(durationMillis = 180, easing = LabMotionEasing)) +
                slideInVertically(
                    animationSpec = tween(durationMillis = 240, easing = LabMotionEasing),
                    initialOffsetY = { -it / 5 },
                ),
            exit = fadeOut(animationSpec = tween(durationMillis = 140, easing = LabMotionEasing)) +
                slideOutVertically(
                    animationSpec = tween(durationMillis = 200, easing = LabMotionEasing),
                    targetOffsetY = { -it / 5 },
                ),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AutonomousAgentRecoveryBanner(
                    ui = recoveryUi,
                    metrics = liveMetrics,
                    modifier = Modifier.fillMaxWidth(),
                )
                AutonomousAgentSignalPanel(
                    ui = autonomousUi,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (statusUi.detailLines.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(LabSurface.copy(alpha = 0.58f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        statusUi.detailLines.forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = LabOnSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        if (!detailsExpanded && liveMetrics.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                liveMetrics.take(3).forEach { metric ->
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(15.dp))
                            .background(LabSurface.copy(alpha = 0.60f))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = metric.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = LabOnSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = metric.value,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = LabOnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            statusUi.primaryAction?.let { primaryAction ->
                GoalActionChip(
                    label = statusUi.primaryActionLabel,
                    onClick = if (primaryAction == AgentGoalPrimaryAction.Pause) onPause else onResume,
                    containerColor = LabPrimary.copy(alpha = 0.12f),
                    contentColor = LabPrimary,
                )
            }
            if (statusUi.canEdit) {
                GoalActionChip(
                    label = if (isChinese) "编辑" else "Edit",
                    onClick = onEdit,
                    containerColor = LabSecondary.copy(alpha = 0.12f),
                    contentColor = LabSecondary,
                )
            }
            GoalActionChip(
                label = if (isChinese) "清除" else "Clear",
                onClick = onClear,
                containerColor = LabSurface.copy(alpha = 0.72f),
                contentColor = LabOnSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutonomousAgentRecoveryBanner(
    ui: AutonomousAgentRecoveryUi,
    metrics: List<AutonomousAgentMetricUi>,
    modifier: Modifier = Modifier,
) {
    val toneColor = when (ui.tone) {
        AutonomousAgentRecoveryTone.Active -> LabSuccess
        AutonomousAgentRecoveryTone.Waiting -> LabInfo
        AutonomousAgentRecoveryTone.Paused -> LabWarning
        AutonomousAgentRecoveryTone.Complete -> LabSuccess
        AutonomousAgentRecoveryTone.Limited -> LabError
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(toneColor.copy(alpha = 0.10f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(toneColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = toneColor,
                    modifier = Modifier.size(15.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = ui.label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = LabOnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = ui.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            metrics.forEach { metric ->
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(15.dp))
                        .background(LabSurface.copy(alpha = 0.62f))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = metric.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = LabOnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = metric.value,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = LabOnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun GoalActionChip(
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(containerColor)
            .labClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ComposerPauseButton(
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(LabAccent)
            .labClickable(haptic = LabHaptic.Confirm, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .offset(x = 0.5.dp)
                .size(11.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(LabOnPrimary)
        )
    }
}

@Composable
private fun ComposerSubmitButton(
    hasDraft: Boolean,
    canSendDraft: Boolean,
    isSending: Boolean,
    onClick: () -> Unit,
) {
    val strings = rememberLabStrings()
    val enabled = hasDraft && canSendDraft
    val buttonColor = if (enabled) {
        LabAccent
    } else {
        LabSurfaceHigher
    }
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(buttonColor)
            .labClickable(
                enabled = enabled,
                haptic = if (enabled) LabHaptic.Confirm else LabHaptic.None,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.ArrowUpward,
            contentDescription = if (isSending) {
                if (strings.appLanguage == AppLanguage.SimplifiedChinese) "发送跟进" else "Send follow-up"
            } else {
                strings.send
            },
            tint = LabOnPrimary,
            modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun AgentModePreviewPanel(
    displayState: AgentModeDisplayState,
    toolInvocation: ChatToolInvocation?,
    overlayText: String = "",
    workspaceDirectory: String = "",
    allowRootImageRead: Boolean = false,
    onOpenLink: (String) -> Unit = {},
    onAttachSurface: (Surface) -> Unit,
    onDetachSurface: (Surface) -> Unit,
) {
    val strings = rememberLabStrings()
    val bitmap = remember(
        displayState.isActive,
        displayState.latestPreviewPath,
        displayState.lastUpdatedMillis,
    ) {
        if (displayState.isActive) return@remember null
        displayState.latestPreviewPath
            .takeIf { it.isNotBlank() }
            ?.let { BitmapFactory.decodeFile(it) }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(24.dp), ambientColor = LabScrim, spotColor = LabScrim)
            .clip(RoundedCornerShape(24.dp))
            .background(LabSurface)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (toolInvocation != null) {
            AgentModePreviewToolStatus(toolInvocation = toolInvocation)
        } else {
            AgentModePreviewHeader(displayState = displayState)
        }
        if (displayState.isActive || bitmap != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(agentModePreviewBackdropBrush()),
                contentAlignment = Alignment.Center,
            ) {
                var previewSize by remember { mutableStateOf(IntSize.Zero) }
                val density = LocalDensity.current
                val imagePaddingPx = with(density) { 10.dp.toPx() }
                val cursorOffset = remember(
                    previewSize,
                    displayState.width,
                    displayState.height,
                    displayState.cursorX,
                    displayState.cursorY,
                ) {
                    resolveAgentModeCursorOffset(
                        previewSize = previewSize,
                        imagePaddingPx = imagePaddingPx,
                        displayWidth = displayState.width,
                        displayHeight = displayState.height,
                        cursorX = displayState.cursorX,
                        cursorY = displayState.cursorY,
                    )
                }
                val animationDurationMillis = displayState.cursorAnimationDurationMillis.coerceIn(80, 1_200)
                val animatedCursorOffset by animateIntOffsetAsState(
                    targetValue = cursorOffset,
                    animationSpec = tween(durationMillis = animationDurationMillis, easing = LabMotionEasing),
                    label = "agent_mode_cursor_offset",
                )
                if (displayState.isActive) {
                    AgentModeLivePreviewSurface(
                        displayState = displayState,
                        onAttachSurface = onAttachSurface,
                        onDetachSurface = onDetachSurface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(10.dp)
                            .aspectRatio(
                                displayState.width.coerceAtLeast(1).toFloat() /
                                    displayState.height.coerceAtLeast(1).toFloat(),
                                matchHeightConstraintsFirst = true,
                            )
                            .clip(RoundedCornerShape(14.dp)),
                    )
                } else if (bitmap != null) {
                    Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "图形控制虚拟显示" else "GUI Control virtual display",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                        .clip(RoundedCornerShape(14.dp)),
                        contentScale = ContentScale.Fit,
                    )
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .onSizeChanged { previewSize = it },
                ) {
                    AgentModeCursor(
                        modifier = Modifier
                            .offset {
                                val tipInsetPx = with(density) { 5.dp.roundToPx() }
                                IntOffset(animatedCursorOffset.x - tipInsetPx, animatedCursorOffset.y - tipInsetPx)
                            }
                            .size(30.dp),
                    )
                    if (overlayText.isNotBlank()) {
                        val bubbleOffset = remember(
                            cursorOffset,
                            previewSize,
                            density,
                        ) {
                            resolveAgentModeBubbleOffset(
                                cursorOffset = cursorOffset,
                                previewSize = previewSize,
                                density = density,
                            )
                        }
                        val animatedBubbleOffset by animateIntOffsetAsState(
                            targetValue = bubbleOffset,
                            animationSpec = tween(durationMillis = animationDurationMillis, easing = LabMotionEasing),
                            label = "agent_mode_bubble_offset",
                        )
                        AgentModeCursorTextBubble(
                            text = overlayText,
                            workspaceDirectory = workspaceDirectory,
                            allowRootImageRead = allowRootImageRead,
                            onOpenLink = onOpenLink,
                            modifier = Modifier.offset { animatedBubbleOffset },
                        )
                    }
                }
            }
        } else {
            Text(
                text = strings.virtualDisplayPreview,
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AgentModeLivePreviewSurface(
    displayState: AgentModeDisplayState,
    onAttachSurface: (Surface) -> Unit,
    onDetachSurface: (Surface) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnAttachSurface by rememberUpdatedState(onAttachSurface)
    val latestOnDetachSurface by rememberUpdatedState(onDetachSurface)
    val latestDisplayState by rememberUpdatedState(displayState)
    var attachedSurface by remember { mutableStateOf<Surface?>(null) }
    var attachedDisplayKey by remember { mutableStateOf<String?>(null) }
    var previewView by remember { mutableStateOf<TextureView?>(null) }

    fun fixedWidth() = latestDisplayState.width.coerceAtLeast(1)
    fun fixedHeight() = latestDisplayState.height.coerceAtLeast(1)
    fun displayKey() = "${latestDisplayState.displayId ?: -1}:${fixedWidth()}x${fixedHeight()}"

    fun detach() {
        val surface = attachedSurface ?: return
        attachedSurface = null
        attachedDisplayKey = null
        latestOnDetachSurface(surface)
        surface.release()
    }

    fun attach(surfaceTexture: SurfaceTexture?) {
        if (surfaceTexture == null) return
        val targetDisplayKey = displayKey()
        if (attachedSurface?.isValid == true && attachedDisplayKey == targetDisplayKey) return
        if (attachedSurface != null) {
            detach()
        }
        surfaceTexture.setDefaultBufferSize(fixedWidth(), fixedHeight())
        val surface = Surface(surfaceTexture)
        attachedSurface = surface
        attachedDisplayKey = targetDisplayKey
        latestOnAttachSurface(surface)
    }

    DisposableEffect(Unit) {
        onDispose {
            previewView = null
            detach()
        }
    }

    LaunchedEffect(displayState.isActive, displayState.displayId, displayState.width, displayState.height) {
        while (displayState.isActive) {
            delay(500L)
            val currentView = previewView ?: continue
            val currentSurface = attachedSurface
            if (currentSurface?.isValid != true || attachedDisplayKey != displayKey()) {
                attach(currentView.surfaceTexture)
            }
        }
    }

    AndroidView(
        modifier = modifier.background(LabBackground),
        factory = { context ->
            TextureView(context).apply {
                previewView = this
                isOpaque = true
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(
                        surfaceTexture: SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) {
                        attach(surfaceTexture)
                    }

                    override fun onSurfaceTextureSizeChanged(
                        surfaceTexture: SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) {
                        surfaceTexture.setDefaultBufferSize(fixedWidth(), fixedHeight())
                        if (latestDisplayState.isActive) {
                            attach(surfaceTexture)
                        }
                    }

                    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                        detach()
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
                }
            }
        },
        update = { view ->
            previewView = view
            view.surfaceTexture?.setDefaultBufferSize(fixedWidth(), fixedHeight())
            if (displayState.isActive) {
                attach(view.surfaceTexture)
            } else {
                detach()
            }
        },
    )
}

@Composable
private fun AgentModeCursor(
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(R.drawable.mouse_pointer_2_white_fill),
        contentDescription = null,
        modifier = modifier,
    )
}

@Composable
private fun AgentModeCursorTextBubble(
    text: String,
    workspaceDirectory: String,
    allowRootImageRead: Boolean,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(text, scrollState.maxValue) {
        if (scrollState.maxValue > 0) {
            scrollState.scrollTo(scrollState.maxValue)
        }
    }
    Box(
        modifier = modifier
            .widthIn(max = 320.dp)
            .shadow(18.dp, RoundedCornerShape(12.dp), ambientColor = LabScrim, spotColor = LabScrim)
            .clip(RoundedCornerShape(12.dp))
            .background(LabSurface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Box(
            modifier = Modifier
                .heightIn(max = 104.dp)
                .verticalScroll(scrollState),
        ) {
            StreamingMarkdownContent(
                markdown = text,
                workspaceDirectory = workspaceDirectory,
                allowRootImageRead = allowRootImageRead,
                onLinkClick = onOpenLink,
            )
        }
    }
}

private fun resolveAgentModeCursorOffset(
    previewSize: IntSize,
    imagePaddingPx: Float,
    displayWidth: Int,
    displayHeight: Int,
    cursorX: Int?,
    cursorY: Int?,
): IntOffset {
    if (previewSize.width <= 0 || previewSize.height <= 0) return IntOffset.Zero
    val contentWidth = (previewSize.width - imagePaddingPx * 2f).coerceAtLeast(1f)
    val contentHeight = (previewSize.height - imagePaddingPx * 2f).coerceAtLeast(1f)
    val sourceWidth = displayWidth.coerceAtLeast(1)
    val sourceHeight = displayHeight.coerceAtLeast(1)
    val scale = minOf(contentWidth / sourceWidth, contentHeight / sourceHeight)
    val renderedWidth = sourceWidth * scale
    val renderedHeight = sourceHeight * scale
    val renderedLeft = imagePaddingPx + (contentWidth - renderedWidth) / 2f
    val renderedTop = imagePaddingPx + (contentHeight - renderedHeight) / 2f
    val cursorFractionX = cursorX?.let { it.toFloat() / sourceWidth } ?: 0.58f
    val cursorFractionY = cursorY?.let { it.toFloat() / sourceHeight } ?: 0.56f
    return IntOffset(
        x = (renderedLeft + renderedWidth * cursorFractionX.coerceIn(0f, 1f)).roundToInt(),
        y = (renderedTop + renderedHeight * cursorFractionY.coerceIn(0f, 1f)).roundToInt(),
    )
}

private fun resolveAgentModeBubbleOffset(
    cursorOffset: IntOffset,
    previewSize: IntSize,
    density: androidx.compose.ui.unit.Density,
): IntOffset {
    val bubbleMaxWidthPx = with(density) { 320.dp.roundToPx() }
    val bubbleMaxHeightPx = with(density) { 128.dp.roundToPx() }
    val horizontalGapPx = with(density) { 34.dp.roundToPx() }
    val verticalGapPx = with(density) { 34.dp.roundToPx() }
    val edgePaddingPx = with(density) { 8.dp.roundToPx() }
    val targetY = if (cursorOffset.y < previewSize.height / 2) {
        cursorOffset.y + verticalGapPx
    } else {
        cursorOffset.y - verticalGapPx - bubbleMaxHeightPx
    }
    return IntOffset(
        x = (cursorOffset.x + horizontalGapPx).coerceIn(
            edgePaddingPx,
            (previewSize.width - bubbleMaxWidthPx - edgePaddingPx).coerceAtLeast(edgePaddingPx),
        ),
        y = targetY.coerceIn(
            edgePaddingPx,
            (previewSize.height - edgePaddingPx).coerceAtLeast(edgePaddingPx),
        ),
    )
}

@Composable
private fun AgentModePreviewHeader(
    displayState: AgentModeDisplayState,
) {
    val strings = rememberLabStrings()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = LucideIcons.MousePointer2,
            contentDescription = null,
            tint = LabAccent,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = strings.agentMode,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
            color = LabOnSurface,
        )
        if (displayState.isLivePreviewActive) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(LabSuccessContainer)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(LabSuccess),
                )
                Text(
                    text = if (strings.appLanguage == AppLanguage.SimplifiedChinese) "实时" else "Live",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = LabOnSuccessContainer,
                )
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = displayState.displayId?.let {
                if (strings.appLanguage == AppLanguage.SimplifiedChinese) "显示 $it" else "display $it"
            } ?: if (strings.appLanguage == AppLanguage.SimplifiedChinese) "待机" else "standby",
            style = MaterialTheme.typography.labelSmall,
            color = LabOnSurfaceVariant,
        )
    }
}

@Composable
private fun AgentModePreviewToolStatus(
    toolInvocation: ChatToolInvocation,
) {
    val label = formatPendingAgentModeToolLabel(toolInvocation)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(LabSurfaceHigh)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = if (toolInvocation.toolName == "agent_display") {
                LucideIcons.MousePointer2
            } else {
                Icons.Rounded.AutoAwesome
            },
            contentDescription = null,
            tint = LabInfo,
            modifier = Modifier.size(16.dp),
        )
        if (toolInvocation.isRunning) {
            ShimmerStatusText(
                text = label,
                modifier = Modifier.weight(1f),
                travelDurationMillis = 2600,
                pauseDurationMillis = 900,
            )
        } else {
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = LabOnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun formatPendingAgentModeToolLabel(toolInvocation: ChatToolInvocation): String {
    val strings = rememberLabStrings()
    val arguments = parseJsonObject(toolInvocation.argumentsJson)
    return strings.toolInvocationTitleLabel(
        toolName = toolInvocation.toolName,
        isRunning = toolInvocation.isRunning,
        arguments = arguments,
    )
}

private fun parseJsonObject(rawValue: String): JSONObject? =
    if (rawValue.isBlank()) null else runCatching { JSONObject(rawValue) }.getOrNull()

private fun agentModePreviewBackdropBrush(): Brush = Brush.linearGradient(
    colorStops = labAgentBackdropColorStops(),
    start = Offset.Zero,
    end = Offset(900f, 620f),
)

@Composable
private fun ComposerActionChip(
    label: String,
    subtitle: String = "",
    icon: ImageVector,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .widthIn(max = 270.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(LabPrimary.copy(alpha = 0.12f))
            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = LabPrimary,
            modifier = Modifier.size(16.dp),
        )
        Column(
            modifier = Modifier.weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = LabPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = LabPrimary.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .size(18.dp)
                .labClickable(onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Remove",
                tint = LabPrimary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun ComposerPlusMenuRow(
    title: String,
    subtitle: String = "",
    icon: ImageVector,
    iconTint: Color,
    iconContainerColor: Color,
    onClick: () -> Unit,
    selected: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                if (selected) {
                    LabPrimary.copy(alpha = 0.10f)
                } else {
                    Color.Transparent
                }
            )
            .labClickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(iconContainerColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = LabOnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(LabPrimary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = LabPrimary,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}
