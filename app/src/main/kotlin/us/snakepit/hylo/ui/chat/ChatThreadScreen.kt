@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package us.snakepit.hylo.ui.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Queue
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import us.snakepit.hylo.core.database.entity.PendingSubmissionEntity
import us.snakepit.hylo.core.designsystem.component.AgentPolygonAvatar
import us.snakepit.hylo.core.designsystem.component.HyloFloatingComposerBar
import us.snakepit.hylo.core.designsystem.component.HyloLoadingIndicator
import us.snakepit.hylo.core.designsystem.component.HyloSplitSendButton
import us.snakepit.hylo.core.designsystem.component.HyloSplitSendMode
import us.snakepit.hylo.core.designsystem.component.HyloWavyProgressBar
import us.snakepit.hylo.core.designsystem.motion.HyloMotion
import us.snakepit.hylo.core.designsystem.shape.HyloShapeTokens
import us.snakepit.hylo.core.designsystem.type.HyloMonoFontFamily
import us.snakepit.hylo.core.genui.parser.GenUiDirectiveParser
import us.snakepit.hylo.core.genui.parser.MessageSegment
import us.snakepit.hylo.core.genui.safety.GenUiSafetyFilter
import us.snakepit.hylo.core.genui.state.GenUiBoardRepository
import us.snakepit.hylo.core.genui.state.GenUiGatewayTarget
import us.snakepit.hylo.core.genui.state.GenUiLivingBoardRegistry
import us.snakepit.hylo.core.genui.ui.GenUiBoardHost
import us.snakepit.hylo.core.genui.ui.GenUiStreamingPlaceholderCard
import us.snakepit.hylo.core.network.ConnectionStatus
import us.snakepit.hylo.core.protocol.ApprovalResult
import us.snakepit.hylo.core.protocol.CanonicalPendingAdmission
import us.snakepit.hylo.core.protocol.ClarifyResult
import us.snakepit.hylo.core.protocol.ModelOptionProvider
import us.snakepit.hylo.core.protocol.ValueResult
import java.util.Locale

/**
 * Wave 2 Atelier Switchboard Active Chat Thread (`W2-D6`, `W2-D7`, `W2-D8`, `W2-D9`,
 * `docs/creative/DIRECTION-wave2-chat.md` §2-§5).
 *
 * - Borderless assistant prose (`MarkdownContent`) interleaved natively with inline
 *   `GenUiBoardHost` for every `::blocks{id="<8hex>"}` directive and `plugin.card` blocks payload.
 * - Right-aligned `20.dp`/`4.dp`-tail user capsules + crash-durable pending outbox capsules.
 * - Coalesced tool-call pills running `HyloWavyProgressBar` strictly while active and settling to
 *   a quiet check + count when finished.
 * - Layered console dock (`ServerRequestDeck` + `QueuedAdmissionsStrip` +
 *   `HyloFloatingComposerBar` / `HyloSplitSendButton`) + `FLAG_SECURE` `SecretVaultSheet`.
 */
@Composable
fun ChatThreadScreen(
    uiState: ChatThreadUiState,
    genUiRepository: GenUiBoardRepository,
    genUiLivingRegistry: GenUiLivingBoardRegistry,
    isExpandedWidth: Boolean,
    showBackButton: Boolean,
    onNavigateBack: () -> Unit,
    onDraftChanged: (String) -> Unit,
    onSendPrompt: (textOverride: String?, queued: Boolean) -> Unit,
    onRetryOutbox: () -> Unit,
    onStopTurn: () -> Unit,
    onSteerTurn: () -> Unit,
    onUndoLastTurn: () -> Unit,
    onLoadOlderTranscript: () -> Unit,
    onSteerQueuedAdmission: (String) -> Unit,
    onReplaceQueuedAdmission: (admissionId: String, updatedText: String) -> Unit,
    onResumeHeldQueue: () -> Unit,
    onAttachPhotos: (List<android.net.Uri>) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onRenameSession: (String) -> Unit,
    onArchiveSession: () -> Unit,
    onDeleteSession: () -> Unit,
    onOpenAgentSwitcher: () -> Unit,
    onLoadModelOptions: () -> Unit = {},
    onSelectSessionModel: (modelId: String, providerSlug: String?) -> Unit = { _, _ -> },
    onConfirmExpensiveModelSwitch: () -> Unit = {},
    onDismissExpensiveModelSwitch: () -> Unit = {},
    onRespondApproval: (String, ApprovalResult) -> Unit,
    onRespondClarify: (String, ClarifyResult) -> Unit,
    onRespondSecret: (String, ValueResult) -> Unit,
    onRejectSecret: (String) -> Unit,
    modifier: Modifier = Modifier,
    connectionBannerContent: (@Composable () -> Unit)? = null,
) {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    var showRenameDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var showUsageDialog by rememberSaveable { mutableStateOf(false) }
    var showModelPickerSheet by rememberSaveable { mutableStateOf(false) }
    var editingQueuedAdmission by remember { mutableStateOf<CanonicalPendingAdmission?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4),
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAttachPhotos(uris)
        }
    }

    // Map occurrenceKey -> LazyColumn item index so Living Board "Updated above · vN" pills jump smoothly.
    val headerOffset = if (uiState.canLoadOlderTranscript) 1 else 0
    val occurrenceKeyToTimelineIdx = remember(uiState.timeline, headerOffset) {
        val indexMap = HashMap<String, Int>()
        uiState.timeline.forEachIndexed { itemIdx, item ->
            if (item is TimelineItem.AssistantTurn) {
                for (part in item.parts) {
                    when (part) {
                        is AssistantTurnPart.ProseSegment -> {
                            val segments = GenUiDirectiveParser.parse(
                                text = part.rawText,
                                isStreaming = item.isTurnStreaming && !part.isSealed,
                            )
                            segments.forEachIndexed { segIdx, seg ->
                                if (seg is MessageSegment.GenUiBoard) {
                                    indexMap["${part.partId}_seg_${segIdx}_${seg.blockId}"] =
                                        headerOffset + itemIdx
                                }
                            }
                        }
                        is AssistantTurnPart.PluginBoard -> {
                            indexMap["${part.partId}_plugin_${part.blockId}"] = headerOffset + itemIdx
                        }
                        is AssistantTurnPart.ToolGroup -> Unit
                    }
                }
            }
        }
        indexMap
    }

    val totalTimelineCount = headerOffset + uiState.timeline.size + uiState.pendingOutbox.size
    val tailItemKey = uiState.pendingOutbox.lastOrNull()?.let { "outbox_${it.submissionId}" }
        ?: uiState.timeline.lastOrNull()?.itemKey
    LaunchedEffect(uiState.activeSessionId, tailItemKey) {
        if (totalTimelineCount > 0 && tailItemKey != null && !uiState.isLoadingOlderTranscript) {
            listState.animateScrollToItem((totalTimelineCount - 1).coerceAtLeast(0))
        }
    }

    val horizontalGutter: Dp = if (isExpandedWidth) 24.dp else 16.dp

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag(ChatTestTags.CHAT_THREAD_PANE),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                ActiveChatTopBar(
                    uiState = uiState,
                    showBackButton = showBackButton,
                    isExpandedWidth = isExpandedWidth,
                    onBack = onNavigateBack,
                    onOpenRename = { showRenameDialog = true },
                    onOpenModelPicker = {
                        showModelPickerSheet = true
                        onLoadModelOptions()
                    },
                    onOpenUsageDetails = { showUsageDialog = true },
                    onOpenAgentSwitcher = onOpenAgentSwitcher,
                    onUndoLastTurn = onUndoLastTurn,
                    onArchiveSession = onArchiveSession,
                    onRequestDelete = { showDeleteDialog = true },
                )

                if (connectionBannerContent != null) {
                    connectionBannerContent()
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                )

                if (uiState.isLoadingTranscript && uiState.timeline.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(36.dp),
                            contentDescription = "Loading conversation",
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag(ChatTestTags.CHAT_TIMELINE_LIST),
                        contentPadding = PaddingValues(
                            top = 12.dp,
                            bottom = 168.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        if (uiState.canLoadOlderTranscript) {
                            item(key = "load_older_transcript") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalGutter),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    OutlinedButton(
                                        onClick = onLoadOlderTranscript,
                                        enabled = !uiState.isLoadingOlderTranscript,
                                        shape = HyloShapeTokens.Full,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .testTag(ChatTestTags.CHAT_LOAD_OLDER_TRANSCRIPT_BUTTON),
                                    ) {
                                        if (uiState.isLoadingOlderTranscript) {
                                            HyloLoadingIndicator(
                                                modifier = Modifier.size(16.dp),
                                                contentDescription = "Loading older messages",
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                        }
                                        Text(
                                            text = "Load older",
                                            style = MaterialTheme.typography.labelLargeEmphasized,
                                        )
                                    }
                                }
                            }
                        }

                        items(
                            items = uiState.timeline,
                            key = { it.itemKey },
                        ) { item ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalGutter),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(max = 720.dp)
                                        .fillMaxWidth(),
                                ) {
                                    when (item) {
                                        is TimelineItem.CompactionDivider -> {
                                            CompactionDividerRow(item = item)
                                        }

                                        is TimelineItem.UserMessage -> {
                                            UserPromptCapsule(
                                                item = item,
                                                isExpandedWidth = isExpandedWidth,
                                            )
                                        }

                                        is TimelineItem.AssistantTurn -> {
                                            AssistantTurnBlock(
                                                turn = item,
                                                sessionId = uiState.activeSessionId.orEmpty(),
                                                genUiTarget = uiState.genUiTarget,
                                                genUiRepository = genUiRepository,
                                                genUiLivingRegistry = genUiLivingRegistry,
                                                onSendGenUiPrompt = { prompt ->
                                                    GenUiSafetyFilter.sanitizePromptToRun(prompt)?.let { safePrompt ->
                                                        onSendPrompt(safePrompt, false)
                                                    }
                                                },
                                                onPrefillComposer = onDraftChanged,
                                                onJumpToOwner = { ownerKey ->
                                                    val targetIndex = occurrenceKeyToTimelineIdx[ownerKey]
                                                    if (targetIndex != null) {
                                                        coroutineScope.launch {
                                                            listState.animateScrollToItem(targetIndex)
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        items(
                            items = uiState.pendingOutbox,
                            key = { "pending_outbox_${it.submissionId}" },
                        ) { pending ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalGutter),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(max = 720.dp)
                                        .fillMaxWidth(),
                                ) {
                                    PendingOutboxCapsule(
                                        entity = pending,
                                        isConnected = uiState.connectionStatus is ConnectionStatus.Connected,
                                        isExpandedWidth = isExpandedWidth,
                                        onRetry = onRetryOutbox,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Layered Floating Bottom Console Dock (`DIRECTION-wave2-chat.md` §3)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 744.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!uiState.statusNotice.isNullOrBlank()) {
                        Surface(
                            shape = HyloShapeTokens.Medium,
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = uiState.statusNotice,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }

                    ServerRequestDeck(
                        inlineRequests = uiState.inlineServerRequests,
                        onRespondApproval = onRespondApproval,
                        onRespondClarify = onRespondClarify,
                    )

                    if (uiState.pendingAdmissions.isNotEmpty() || uiState.queueHeld == true) {
                        QueuedAdmissionsStrip(
                            pendingAdmissions = uiState.pendingAdmissions,
                            queueHeld = uiState.queueHeld == true,
                            onSteerNow = onSteerQueuedAdmission,
                            onRequestEdit = { admission -> editingQueuedAdmission = admission },
                            onResumeQueue = onResumeHeldQueue,
                        )
                    }

                    FloatingComposerDock(
                        uiState = uiState,
                        onDraftChanged = onDraftChanged,
                        onLaunchPhotoPicker = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        onRemoveAttachment = onRemoveAttachment,
                        onSendPrompt = { queued -> onSendPrompt(null, queued) },
                        onSteerTurn = onSteerTurn,
                        onStopTurn = onStopTurn,
                        onUndoLastTurn = onUndoLastTurn,
                        onResumeHeldQueue = onResumeHeldQueue,
                    )
                }
            }
        }
    }

    // Screenshot-protected FLAG_SECURE Secret/Vault sheet (`W2-D8`)
    val activeSecretReq = uiState.activeSecretRequest
    if (activeSecretReq != null) {
        SecretVaultSheet(
            request = activeSecretReq,
            onSubmitValue = onRespondSecret,
            onCancelRequest = onRejectSecret,
        )
    }

    if (showRenameDialog) {
        RenameSessionDialog(
            initialTitle = uiState.sessionTitle,
            onConfirm = { newTitle ->
                showRenameDialog = false
                onRenameSession(newTitle)
            },
            onDismiss = { showRenameDialog = false },
        )
    }

    if (showDeleteDialog) {
        DeleteSessionConfirmDialog(
            sessionTitle = uiState.sessionTitle,
            onConfirmDelete = {
                showDeleteDialog = false
                onDeleteSession()
            },
            onDismiss = { showDeleteDialog = false },
        )
    }

    if (showUsageDialog) {
        ContextUsagePopoverDialog(
            usage = uiState.usageSummary,
            onDismiss = { showUsageDialog = false },
        )
    }

    if (showModelPickerSheet) {
        SessionModelPickerSheet(
            profileName = uiState.profileName,
            currentModel = uiState.modelLabel,
            activeProviderSlug = uiState.activeProviderSlug,
            providers = uiState.modelProviders,
            isLoading = uiState.isLoadingModels,
            isSwitching = uiState.isSwitchingModel,
            onRefresh = onLoadModelOptions,
            onSelectModel = { modelId, providerSlug ->
                showModelPickerSheet = false
                onSelectSessionModel(modelId, providerSlug)
            },
            onDismiss = { showModelPickerSheet = false },
        )
    }

    val pendingExpensiveConfirm = uiState.pendingExpensiveModelConfirmation
    if (pendingExpensiveConfirm != null) {
        AlertDialog(
            onDismissRequest = onDismissExpensiveModelSwitch,
            title = {
                Text(
                    text = "Confirm model switch",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = pendingExpensiveConfirm.message,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmExpensiveModelSwitch,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Switch for this chat")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissExpensiveModelSwitch,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    val editingQueued = editingQueuedAdmission
    if (editingQueued != null) {
        EditQueuedAdmissionDialog(
            admission = editingQueued,
            onConfirm = { updatedText ->
                editingQueuedAdmission = null
                onReplaceQueuedAdmission(editingQueued.admissionId, updatedText)
            },
            onDismiss = { editingQueuedAdmission = null },
        )
    }
}

@Composable
private fun ActiveChatTopBar(
    uiState: ChatThreadUiState,
    showBackButton: Boolean,
    isExpandedWidth: Boolean,
    onBack: () -> Unit,
    onOpenRename: () -> Unit,
    onOpenModelPicker: () -> Unit,
    onOpenUsageDetails: () -> Unit,
    onOpenAgentSwitcher: () -> Unit,
    onUndoLastTurn: () -> Unit,
    onArchiveSession: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    var actionsMenuOpen by remember { mutableStateOf(false) }
    val usageLabel = uiState.usageSummary.badgeLabel
    val trailingInset = if (usageLabel != null) 108.dp else 56.dp
    val leadingInset = if (showBackButton) 56.dp else 8.dp
    val symmetricCenterPadding = maxOf(leadingInset, trailingInset)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .padding(
                horizontal = if (isExpandedWidth) 16.dp else 8.dp,
                vertical = if (isExpandedWidth) 8.dp else 4.dp,
            ),
    ) {
        if (showBackButton) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .testTag(ChatTestTags.CHAT_BACK_BUTTON),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to chats",
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = symmetricCenterPadding)
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                .clip(HyloShapeTokens.Small)
                .clickable(role = Role.Button, onClick = onOpenModelPicker)
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .testTag(ChatTestTags.CHAT_MODEL_PICKER_BUTTON),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = uiState.sessionTitle.ifBlank { "New chat" },
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag(ChatTestTags.CHAT_TITLE_BUTTON),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "@${uiState.profileName} · ${uiState.modelShortLabel}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = HyloMonoFontFamily,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = "Change model for this chat",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (usageLabel != null) {
                ContextUsageMeterChip(
                    usage = uiState.usageSummary,
                    label = usageLabel,
                    onClick = onOpenUsageDetails,
                )
            }

            Box {
                AgentPolygonAvatar(
                    shapeId = uiState.agentShapeId,
                    contentDescription = "Session actions for ${uiState.agentDisplayName}",
                    monogram = uiState.agentDisplayName.take(1).uppercase(),
                    active = uiState.isRunning,
                    visualSize = 36.dp,
                    onClick = { actionsMenuOpen = true },
                    modifier = Modifier.testTag(ChatTestTags.CHAT_AGENT_OVERFLOW_AVATAR),
                )

                DropdownMenu(
                    expanded = actionsMenuOpen,
                    onDismissRequest = { actionsMenuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Change model") },
                        leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                        onClick = {
                            actionsMenuOpen = false
                            onOpenModelPicker()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Switch agent") },
                        leadingIcon = { Icon(Icons.Rounded.SmartToy, contentDescription = null) },
                        onClick = {
                            actionsMenuOpen = false
                            onOpenAgentSwitcher()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Rename thread") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            actionsMenuOpen = false
                            onOpenRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Undo last turn") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null) },
                        enabled = !uiState.isRunning && uiState.timeline.isNotEmpty(),
                        onClick = {
                            actionsMenuOpen = false
                            onUndoLastTurn()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Archive") },
                        leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null) },
                        onClick = {
                            actionsMenuOpen = false
                            onArchiveSession()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            actionsMenuOpen = false
                            onRequestDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ContextUsageMeterChip(
    usage: ContextUsageSummary,
    label: String,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val pct = usage.resolvedPercent ?: 0
    val (containerColor, inkColor, barColor) = when {
        pct >= 92 -> Triple(colorScheme.errorContainer, colorScheme.onErrorContainer, colorScheme.error)
        pct >= 80 -> Triple(colorScheme.tertiaryContainer, colorScheme.onTertiaryContainer, colorScheme.tertiary)
        else -> Triple(colorScheme.surfaceContainerHigh, colorScheme.onSurface, colorScheme.primary)
    }
    val barFraction = (pct / 100f).coerceIn(0.08f, 1f)

    Box(
        modifier = Modifier
            .defaultMinSize(
                minWidth = HyloMotion.MinimumTouchTarget,
                minHeight = HyloMotion.MinimumTouchTarget,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = "Context window usage $label"
            }
            .testTag(ChatTestTags.CHAT_USAGE_CHIP),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = HyloShapeTokens.Full,
            color = containerColor,
            contentColor = inkColor,
            modifier = Modifier.height(32.dp),
        ) {
            Column(
                modifier = Modifier
                    .width(IntrinsicSize.Max)
                    .padding(horizontal = 10.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = HyloMonoFontFamily,
                    ),
                    color = inkColor,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .clip(HyloShapeTokens.Full)
                        .background(inkColor.copy(alpha = 0.18f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(barFraction)
                            .height(2.dp)
                            .background(barColor),
                    )
                }
            }
        }
    }
}

@Composable
private fun UserPromptCapsule(
    item: TimelineItem.UserMessage,
    isExpandedWidth: Boolean,
) {
    val maxCapsuleWidth = if (isExpandedWidth) 440.dp else 304.dp
    val capsuleShape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = 20.dp,
        bottomEnd = 4.dp,
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (item.attachments.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (att in item.attachments) {
                    Surface(
                        shape = HyloShapeTokens.Medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = att.path.substringAfterLast('/').take(24),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                            )
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier
                .widthIn(max = maxCapsuleWidth)
                .testTag("${ChatTestTags.CHAT_USER_CAPSULE_PREFIX}${item.itemKey}"),
            shape = capsuleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Text(
                text = item.text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun PendingOutboxCapsule(
    entity: PendingSubmissionEntity,
    isConnected: Boolean,
    isExpandedWidth: Boolean,
    onRetry: () -> Unit,
) {
    val maxCapsuleWidth = if (isExpandedWidth) 440.dp else 304.dp
    val capsuleShape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = 20.dp,
        bottomEnd = 4.dp,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = 0.78f }
            .testTag("${ChatTestTags.CHAT_PENDING_CAPSULE_PREFIX}${entity.submissionId}"),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Surface(
            onClick = onRetry,
            modifier = Modifier.widthIn(max = maxCapsuleWidth),
            shape = capsuleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Text(
                text = entity.text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        Text(
            text = if (isConnected) "Sending..." else "Waiting to reconnect",
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = HyloMonoFontFamily,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AssistantTurnBlock(
    turn: TimelineItem.AssistantTurn,
    sessionId: String,
    genUiTarget: GenUiGatewayTarget?,
    genUiRepository: GenUiBoardRepository,
    genUiLivingRegistry: GenUiLivingBoardRegistry,
    onSendGenUiPrompt: (String) -> Unit,
    onPrefillComposer: (String) -> Unit,
    onJumpToOwner: (String) -> Unit,
) {
    // Borderless assistant container directly on `surface` (`DIRECTION-wave2-chat.md` §2.B)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${ChatTestTags.CHAT_ASSISTANT_TURN_PREFIX}${turn.itemKey}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (turn.reasoning.isNotBlank() || turn.isReasoningStreaming) {
            CollapsibleReasoningDisclosure(
                turnKey = turn.itemKey,
                reasoningText = turn.reasoning,
                isStreaming = turn.isReasoningStreaming,
            )
        }

        for (part in turn.parts) {
            when (part) {
                is AssistantTurnPart.ProseSegment -> {
                    val isActivelyStreamingProse = turn.isTurnStreaming && !part.isSealed
                    val segments = remember(part.rawText, isActivelyStreamingProse) {
                        GenUiDirectiveParser.parse(
                            text = part.rawText,
                            isStreaming = isActivelyStreamingProse,
                        )
                    }

                    segments.forEachIndexed { segIdx, segment ->
                        when (segment) {
                            is MessageSegment.Markdown -> {
                                StreamingProseRailWrapper(
                                    isStreaming = isActivelyStreamingProse && segIdx == segments.lastIndex,
                                    railTag = "${ChatTestTags.CHAT_STREAMING_RAIL_PREFIX}${part.partId}_$segIdx",
                                ) {
                                    MarkdownContent(
                                        markdown = segment.text,
                                        keyPrefix = "${part.partId}_md_$segIdx",
                                    )
                                }
                            }

                            is MessageSegment.GenUiStreamingPlaceholder -> {
                                GenUiStreamingPlaceholderCard()
                            }

                            is MessageSegment.GenUiBoard -> {
                                val target = genUiTarget ?: GenUiGatewayTarget(
                                    machineId = "local",
                                    baseUrl = "https://localhost",
                                    allowPrivateCleartext = false,
                                )
                                GenUiBoardHost(
                                    blockId = segment.blockId,
                                    sessionId = sessionId,
                                    occurrenceKey = "${part.partId}_seg_${segIdx}_${segment.blockId}",
                                    target = target,
                                    repository = genUiRepository,
                                    livingRegistry = genUiLivingRegistry,
                                    onSendPrompt = onSendGenUiPrompt,
                                    onPrefillComposer = onPrefillComposer,
                                    onJumpToOwner = onJumpToOwner,
                                )
                            }
                        }
                    }
                }

                is AssistantTurnPart.PluginBoard -> {
                    val target = genUiTarget ?: GenUiGatewayTarget(
                        machineId = "local",
                        baseUrl = "https://localhost",
                        allowPrivateCleartext = false,
                    )
                    GenUiBoardHost(
                        blockId = part.blockId,
                        sessionId = sessionId,
                        occurrenceKey = "${part.partId}_plugin_${part.blockId}",
                        target = target,
                        repository = genUiRepository,
                        livingRegistry = genUiLivingRegistry,
                        onSendPrompt = onSendGenUiPrompt,
                        onPrefillComposer = onPrefillComposer,
                        onJumpToOwner = onJumpToOwner,
                    )
                }

                is AssistantTurnPart.ToolGroup -> {
                    GroupedToolCallsPill(group = part)
                }
            }
        }

        if (turn.isTurnStreaming && turn.parts.isEmpty() && !turn.isReasoningStreaming) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HyloLoadingIndicator(
                    modifier = Modifier.size(18.dp),
                    contentDescription = "Generating response",
                )
            }
        }

        if (!turn.turnError.isNullOrBlank()) {
            Surface(
                shape = HyloShapeTokens.Small,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = turn.turnError,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }
    }
}

@Composable
private fun StreamingProseRailWrapper(
    isStreaming: Boolean,
    railTag: String,
    content: @Composable () -> Unit,
) {
    val railAlpha by animateFloatAsState(
        targetValue = if (isStreaming) 0.45f else 0f,
        animationSpec = HyloMotion.effectsFast(),
        label = "streaming_prose_rail_alpha",
    )

    if (isStreaming || railAlpha > 0.02f) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .fillMaxHeight()
                    .clip(HyloShapeTokens.ExtraSmall)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = railAlpha))
                    .testTag(railTag),
            )
            Box(modifier = Modifier.weight(1f)) {
                content()
            }
        }
    } else {
        content()
    }
}

@Composable
private fun CollapsibleReasoningDisclosure(
    turnKey: String,
    reasoningText: String,
    isStreaming: Boolean,
) {
    var expanded by rememberSaveable(turnKey) { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = HyloMotion.spatialDefault(),
        label = "reasoning_chevron",
    )
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        shape = HyloShapeTokens.Medium,
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(horizontal = 12.dp)
                    .testTag("${ChatTestTags.CHAT_REASONING_TOGGLE_PREFIX}$turnKey"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isStreaming) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(16.dp),
                        contentDescription = "Thinking",
                    )
                    Text(
                        text = "Thinking...",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Thought process",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse thoughts" else "Expand thoughts",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(chevronRotation),
                )
            }

            AnimatedVisibility(
                visible = expanded && reasoningText.isNotBlank(),
                enter = expandVertically(animationSpec = HyloMotion.spatialDefault()) +
                    fadeIn(animationSpec = HyloMotion.effectsFast()),
                exit = shrinkVertically(animationSpec = HyloMotion.spatialDefault()) +
                    fadeOut(animationSpec = HyloMotion.effectsFast()),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(colorScheme.outlineVariant),
                    )
                    Text(
                        text = reasoningText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupedToolCallsPill(
    group: AssistantTurnPart.ToolGroup,
) {
    var expanded by rememberSaveable(group.partId) { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = HyloMotion.spatialFast(),
        label = "tool_group_chevron",
    )
    val colorScheme = MaterialTheme.colorScheme
    val isActive = group.runningCount > 0

    Surface(
        shape = HyloShapeTokens.Large,
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${ChatTestTags.CHAT_TOOL_GROUP_PREFIX}${group.partId}"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isActive) {
                    val activeHeadline = if (group.runningCount > 1) {
                        "Running ${group.runningCount} tools"
                    } else {
                        "Running ${group.activeToolName}"
                    }
                    Text(
                        text = activeHeadline,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = HyloShapeTokens.ExtraSmall,
                        color = colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = "${group.completedCount}/${group.tools.size}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = HyloMonoFontFamily,
                            ),
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                } else {
                    Icon(
                        imageVector = if (group.hasFailed) {
                            Icons.Rounded.Error
                        } else {
                            Icons.Rounded.CheckCircle
                        },
                        contentDescription = null,
                        tint = if (group.hasFailed) colorScheme.error else colorScheme.tertiary,
                        modifier = Modifier.size(18.dp),
                    )
                    val total = group.tools.size
                    Text(
                        text = "Used $total ${if (total == 1) "tool" else "tools"}",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    val duration = group.totalDurationSeconds
                    if (duration != null) {
                        Text(
                            text = String.format(Locale.US, "%.1fs", duration),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = HyloMonoFontFamily,
                            ),
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse tool details" else "Expand tool details",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(chevronRotation),
                )
            }

            // Strictly active-only wavy bar (`DIRECTION-wave2-chat.md` §2.E & Anti-Pattern #3)
            if (isActive) {
                HyloWavyProgressBar(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                        .testTag("${ChatTestTags.CHAT_TOOL_WAVY_BAR_PREFIX}${group.partId}"),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = HyloMotion.spatialDefault()) +
                    fadeIn(animationSpec = HyloMotion.effectsFast()),
                exit = shrinkVertically(animationSpec = HyloMotion.spatialDefault()) +
                    fadeOut(animationSpec = HyloMotion.effectsFast()),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    group.tools.forEachIndexed { idx, tool ->
                        if (idx > 0) {
                            HorizontalDivider(
                                color = colorScheme.outlineVariant.copy(alpha = 0.35f),
                            )
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = tool.name,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = HyloMonoFontFamily,
                                    ),
                                    color = colorScheme.onSurface,
                                )
                                val badge = when (tool.status) {
                                    ToolExecutionStatus.GENERATING -> "generating"
                                    ToolExecutionStatus.RUNNING ->
                                        tool.progressPercent?.let { "$it%" } ?: "running"
                                    ToolExecutionStatus.COMPLETED ->
                                        tool.durationSeconds?.let { String.format(Locale.US, "%.1fs", it) } ?: "done"
                                    ToolExecutionStatus.FAILED -> "failed"
                                }
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                    ),
                                    color = if (tool.status == ToolExecutionStatus.FAILED) {
                                        colorScheme.error
                                    } else {
                                        colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            if (tool.argSummary.isNotBlank()) {
                                Text(
                                    text = tool.argSummary,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                    ),
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!tool.outputPreview.isNullOrBlank()) {
                                Surface(
                                    shape = HyloShapeTokens.Small,
                                    color = colorScheme.surfaceContainerLowest,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = tool.outputPreview,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = HyloMonoFontFamily,
                                        ),
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(8.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactionDividerRow(
    item: TimelineItem.CompactionDivider,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("${ChatTestTags.CHAT_COMPACTION_DIVIDER_PREFIX}${item.itemKey}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = colorScheme.outlineVariant.copy(alpha = 0.6f),
        )
        Surface(
            shape = HyloShapeTokens.Full,
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
        ) {
            Text(
                text = "Context compacted",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = HyloMonoFontFamily,
                ),
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = colorScheme.outlineVariant.copy(alpha = 0.6f),
        )
    }
}

@Composable
private fun QueuedAdmissionsStrip(
    pendingAdmissions: List<CanonicalPendingAdmission>,
    queueHeld: Boolean,
    onSteerNow: (String) -> Unit,
    onRequestEdit: (CanonicalPendingAdmission) -> Unit,
    onResumeQueue: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val firstAdmission = pendingAdmissions.firstOrNull()

    Surface(
        shape = HyloShapeTokens.Large,
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.CHAT_QUEUED_STRIP),
    ) {
        // Header stacked above the actions: on a 320-360dp phone a single row starved the preview
        // whenever both a queued prompt and the held-queue control were present.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val label = if (queueHeld && pendingAdmissions.isEmpty()) {
                    "Queue paused"
                } else {
                    "Queued (${pendingAdmissions.size})"
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = colorScheme.primary,
                )
                if (firstAdmission != null && firstAdmission.text.isNotBlank()) {
                    Text(
                        text = firstAdmission.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (firstAdmission != null || queueHeld) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (firstAdmission != null) {
                        Surface(
                            onClick = { onSteerNow(firstAdmission.admissionId) },
                            shape = HyloShapeTokens.Full,
                            color = colorScheme.primaryContainer,
                            contentColor = colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(ChatTestTags.CHAT_QUEUED_STEER_NOW),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            ) {
                                Text(
                                    text = "Steer now",
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                )
                            }
                        }

                        IconButton(
                            onClick = { onRequestEdit(firstAdmission) },
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag(ChatTestTags.CHAT_QUEUED_EDIT),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit queued prompt",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    if (queueHeld) {
                        Surface(
                            onClick = onResumeQueue,
                            shape = HyloShapeTokens.Full,
                            color = colorScheme.tertiaryContainer,
                            contentColor = colorScheme.onTertiaryContainer,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(ChatTestTags.CHAT_QUEUED_RESUME),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            ) {
                                Text(
                                    text = "Resume queue",
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun FloatingComposerDock(
    uiState: ChatThreadUiState,
    onDraftChanged: (String) -> Unit,
    onLaunchPhotoPicker: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onSendPrompt: (queued: Boolean) -> Unit,
    onSteerTurn: () -> Unit,
    onStopTurn: () -> Unit,
    onUndoLastTurn: () -> Unit,
    onResumeHeldQueue: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    var splitMenuExpanded by remember { mutableStateOf(false) }
    val composerFieldState = remember(uiState.activeSessionId) {
        TextFieldState(initialText = uiState.draftText)
    }
    val latestOnDraftChanged by rememberUpdatedState(onDraftChanged)
    LaunchedEffect(uiState.activeSessionId, uiState.draftText) {
        if (composerFieldState.text.toString() != uiState.draftText) {
            composerFieldState.setTextAndPlaceCursorAtEnd(uiState.draftText)
        }
    }
    LaunchedEffect(composerFieldState) {
        snapshotFlow { composerFieldState.text.toString() }.collect { latest ->
            latestOnDraftChanged(latest)
        }
    }

    val hasDraftContent = uiState.draftText.isNotBlank() || uiState.readyAttachments.isNotEmpty()
    val splitMode = when {
        !uiState.isRunning -> HyloSplitSendMode.SEND
        uiState.draftText.isBlank() -> HyloSplitSendMode.STOP
        else -> HyloSplitSendMode.STEER
    }
    val leadEnabled = when (splitMode) {
        HyloSplitSendMode.SEND -> hasDraftContent && !uiState.hasUploadingAttachment
        HyloSplitSendMode.STOP -> true
        HyloSplitSendMode.STEER -> uiState.draftText.isNotBlank() && !uiState.hasUploadingAttachment
    }

    HyloFloatingComposerBar(
        modifier = Modifier.testTag(ChatTestTags.CHAT_COMPOSER_BAR),
        topContent = if (uiState.draftAttachments.isNotEmpty()) {
            {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, start = 8.dp, end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = uiState.draftAttachments,
                        key = { it.localId },
                    ) { attachment ->
                        DraftAttachmentThumbnailPill(
                            attachment = attachment,
                            onRemove = { onRemoveAttachment(attachment.localId) },
                        )
                    }
                }
            }
        } else {
            null
        },
    ) {
        IconButton(
            onClick = onLaunchPhotoPicker,
            modifier = Modifier
                .defaultMinSize(
                    minWidth = HyloMotion.MinimumTouchTarget,
                    minHeight = HyloMotion.MinimumTouchTarget,
                )
                .testTag(ChatTestTags.CHAT_ATTACH_PHOTO_BUTTON),
        ) {
            Icon(
                imageVector = Icons.Rounded.AddPhotoAlternate,
                contentDescription = "Attach image",
                tint = colorScheme.onSurfaceVariant,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 44.dp)
                .padding(vertical = 10.dp, horizontal = 4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (uiState.draftText.isEmpty()) {
                val placeholder = if (uiState.isRunning) {
                    "Steer or queue..."
                } else {
                    "Ask ${uiState.agentDisplayName}..."
                }
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                state = composerFieldState,
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(colorScheme.primary),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Default,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ChatTestTags.CHAT_COMPOSER_INPUT),
            )
        }

        // Dedicated Stop pill ONLY when isRunning && draftText.isNotBlank() (`DIRECTION-wave2-chat.md` §3.3)
        if (uiState.isRunning && uiState.draftText.isNotBlank()) {
            Box(
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .clickable(role = Role.Button, onClick = onStopTurn)
                    .semantics { contentDescription = "Stop turn" }
                    .testTag(ChatTestTags.CHAT_DEDICATED_STOP_BUTTON),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = HyloShapeTokens.Full,
                    color = colorScheme.errorContainer,
                    contentColor = colorScheme.onErrorContainer,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        HyloSplitSendButton(
            mode = splitMode,
            enabled = leadEnabled,
            expanded = splitMenuExpanded,
            onLeadClick = {
                when (splitMode) {
                    HyloSplitSendMode.SEND -> onSendPrompt(false)
                    HyloSplitSendMode.STEER -> onSteerTurn()
                    HyloSplitSendMode.STOP -> onStopTurn()
                }
            },
            onExpandToggle = { splitMenuExpanded = it },
            modifier = Modifier.testTag(ChatTestTags.CHAT_SPLIT_SEND_BUTTON),
        ) {
            DropdownMenuItem(
                text = { Text("Queue prompt") },
                leadingIcon = { Icon(Icons.Rounded.Queue, contentDescription = null) },
                enabled = hasDraftContent && !uiState.hasUploadingAttachment,
                modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_QUEUE),
                onClick = {
                    splitMenuExpanded = false
                    onSendPrompt(true)
                },
            )

            DropdownMenuItem(
                text = { Text("Steer mid-turn") },
                leadingIcon = { Icon(Icons.Rounded.Bolt, contentDescription = null) },
                enabled = uiState.isRunning && uiState.draftText.isNotBlank(),
                modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_STEER),
                onClick = {
                    splitMenuExpanded = false
                    onSteerTurn()
                },
            )

            if (uiState.isRunning) {
                DropdownMenuItem(
                    text = { Text("Stop turn") },
                    leadingIcon = { Icon(Icons.Rounded.Stop, contentDescription = null) },
                    modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_STOP),
                    onClick = {
                        splitMenuExpanded = false
                        onStopTurn()
                    },
                )
            }

            if (uiState.queueHeld == true) {
                DropdownMenuItem(
                    text = { Text("Resume queue") },
                    leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                    modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_RESUME_QUEUE),
                    onClick = {
                        splitMenuExpanded = false
                        onResumeHeldQueue()
                    },
                )
            }

            DropdownMenuItem(
                text = { Text("Undo last turn") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null) },
                enabled = !uiState.isRunning && uiState.timeline.isNotEmpty(),
                modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_UNDO),
                onClick = {
                    splitMenuExpanded = false
                    onUndoLastTurn()
                },
            )
        }
    }
}

@Composable
private fun DraftAttachmentThumbnailPill(
    attachment: DraftImageAttachment,
    onRemove: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(64.dp)
            .testTag("${ChatTestTags.CHAT_ATTACHMENT_PILL_PREFIX}${attachment.localId}"),
    ) {
        Surface(
            shape = HyloShapeTokens.Medium,
            color = colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            modifier = Modifier
                .size(56.dp)
                .align(Alignment.BottomStart),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (!attachment.previewUriString.isNullOrBlank()) {
                    AsyncImage(
                        model = attachment.previewUriString,
                        contentDescription = attachment.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Image,
                        contentDescription = attachment.displayName,
                        tint = colorScheme.onSurfaceVariant,
                    )
                }
                if (attachment.isUploading) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colorScheme.scrim.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(20.dp),
                            color = colorScheme.inverseOnSurface,
                            contentDescription = "Uploading image",
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .size(HyloMotion.MinimumTouchTarget)
                .align(Alignment.TopEnd)
                .clickable(role = Role.Button, onClick = onRemove)
                .semantics { contentDescription = "Remove ${attachment.displayName}" }
                .testTag("${ChatTestTags.CHAT_ATTACHMENT_REMOVE_PREFIX}${attachment.localId}"),
            contentAlignment = Alignment.TopEnd,
        ) {
            Surface(
                shape = CircleShape,
                color = colorScheme.inverseSurface,
                contentColor = colorScheme.inverseOnSurface,
                modifier = Modifier.size(22.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ContextUsagePopoverDialog(
    usage: ContextUsageSummary,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Context window",
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (usage.model.isNotBlank()) {
                    Text(
                        text = "Model: ${usage.model}",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = HyloMonoFontFamily,
                        ),
                    )
                }
                val used = usage.contextUsedTokens ?: usage.promptTokens
                val cap = usage.contextMaxTokens
                Text(
                    text = if (cap != null && cap > 0L) {
                        "Context: $used / $cap tokens (${usage.resolvedPercent ?: 0}%)"
                    } else {
                        "Context used: $used tokens"
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = HyloMonoFontFamily,
                    ),
                )
                Text(
                    text = "Prompt: ${usage.promptTokens} · Completion: ${usage.completionTokens}",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = HyloMonoFontFamily,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) {
                Text("Close")
            }
        },
    )
}

@Composable
private fun EditQueuedAdmissionDialog(
    admission: CanonicalPendingAdmission,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by rememberSaveable(admission.admissionId) { mutableStateOf(admission.text) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Edit queued prompt",
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                maxLines = 5,
                shape = HyloShapeTokens.Small,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHAT_QUEUED_EDIT_INPUT),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(draft) },
                enabled = draft.trim().isNotEmpty(),
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHAT_QUEUED_EDIT_SAVE),
            ) {
                Text("Update", style = MaterialTheme.typography.labelLargeEmphasized)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun SessionModelPickerSheet(
    profileName: String,
    currentModel: String,
    activeProviderSlug: String,
    providers: List<ModelOptionProvider>,
    isLoading: Boolean,
    isSwitching: Boolean,
    onRefresh: () -> Unit,
    onSelectModel: (modelId: String, providerSlug: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val query = searchQuery.trim()
    val normalizedCurrentModel = currentModel.trim()

    val filteredProviders = remember(providers, query) {
        providers.mapNotNull { provider ->
            val orderedModels = buildList {
                provider.featuredModels.orEmpty().forEach { m ->
                    if (m.isNotBlank() && m !in this) add(m)
                }
                provider.models.forEach { m ->
                    if (m.isNotBlank() && m !in this) add(m)
                }
            }
            val matches = if (query.isEmpty()) {
                orderedModels.take(40)
            } else {
                orderedModels.filter { modelId ->
                    modelId.contains(query, ignoreCase = true) ||
                        provider.name.contains(query, ignoreCase = true) ||
                        provider.slug.contains(query, ignoreCase = true)
                }
            }
            if (matches.isEmpty()) null else provider to matches
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag(ChatTestTags.CHAT_MODEL_PICKER_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Model for this chat",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = "Applies to this chat only. New chats start with @$profileName's default model.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search models or providers") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear model search")
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ChatTestTags.CHAT_MODEL_PICKER_SEARCH),
            )

            if (isLoading && filteredProviders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(32.dp),
                        contentDescription = "Loading available models",
                    )
                }
            } else if (filteredProviders.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = if (query.isNotEmpty()) {
                            "No models matching \"$query\"."
                        } else {
                            "No models available from gateway."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    OutlinedButton(
                        onClick = onRefresh,
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text("Refresh models")
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    for ((provider, models) in filteredProviders) {
                        item(key = "provider_hdr_${provider.slug}") {
                            Text(
                                text = provider.name.ifBlank { provider.slug }.uppercase(Locale.US),
                                style = MaterialTheme.typography.labelSmallEmphasized,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                        item(key = "provider_group_${provider.slug}") {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                models.forEachIndexed { index, modelId ->
                                    val matchesModel = normalizedCurrentModel.equals(modelId, ignoreCase = true) ||
                                        normalizedCurrentModel.equals("${provider.slug}/$modelId", ignoreCase = true)
                                    val isSelected = matchesModel && (
                                        activeProviderSlug.isBlank() ||
                                            activeProviderSlug.equals(provider.slug, ignoreCase = true)
                                        )
                                    SegmentedListItem(
                                        selected = isSelected,
                                        enabled = !isSwitching,
                                        onClick = {
                                            onSelectModel(
                                                modelId,
                                                provider.slug.takeIf { it.isNotBlank() },
                                            )
                                        },
                                        shapes = ListItemDefaults.segmentedShapes(
                                            index = index,
                                            count = models.size,
                                        ),
                                        colors = ListItemDefaults.segmentedColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            selectedTrailingContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        ),
                                        trailingContent = if (isSelected) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = "Selected model",
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .testTag("${ChatTestTags.CHAT_MODEL_OPTION_PREFIX}${provider.slug}_$modelId"),
                                        content = {
                                            Text(
                                                text = modelId,
                                                style = if (isSelected) {
                                                    MaterialTheme.typography.labelLargeEmphasized
                                                } else {
                                                    MaterialTheme.typography.bodyMedium
                                                }.copy(fontFamily = HyloMonoFontFamily),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
