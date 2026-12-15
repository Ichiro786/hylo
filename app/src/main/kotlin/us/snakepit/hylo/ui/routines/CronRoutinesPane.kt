@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package us.snakepit.hylo.ui.routines

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import us.snakepit.hylo.core.designsystem.component.HyloBottomSheet
import us.snakepit.hylo.core.designsystem.component.HyloGroupedRowContainer
import us.snakepit.hylo.core.designsystem.component.HyloLoadingIndicator
import us.snakepit.hylo.core.designsystem.component.HyloSegmentedDropdownMenu
import us.snakepit.hylo.core.designsystem.component.HyloSegmentedMenuItem
import us.snakepit.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import us.snakepit.hylo.core.designsystem.motion.HyloHapticEvent
import us.snakepit.hylo.core.designsystem.motion.HyloMotion
import us.snakepit.hylo.core.designsystem.motion.rememberHyloHaptics
import us.snakepit.hylo.core.designsystem.type.HyloMonoFontFamily
import us.snakepit.hylo.core.protocol.CronBlueprintEntry
import us.snakepit.hylo.core.protocol.CronJobItem
import us.snakepit.hylo.core.protocol.InboxItem

// ── Cron Routines Tab ────────────────────────────────────────────────────────────────────────────

@Composable
internal fun CronRoutinesPane(
    uiState: RoutinesUiState,
    viewModel: RoutinesViewModel,
    onOpenSession: (String, String, String, String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isCreateSheetOpen by remember { mutableStateOf(false) }
    var editingJob by remember { mutableStateOf<CronJobItem?>(null) }
    var pendingDeleteJob by remember { mutableStateOf<CronJobItem?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 12.dp,
            end = 16.dp,
            bottom = 12.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "cron_header_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Scheduled Routines (${uiState.cronJobs.size})",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Automated prompts & monitors across your Hermes profiles",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Button(
                    onClick = { isCreateSheetOpen = true },
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(RoutinesTestTags.NEW_CRON_BUTTON),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New Routine")
                }
            }
        }

        if (uiState.cronJobs.isEmpty()) {
            item(key = "cron_empty") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp),
                        )
                        Text(
                            text = "No scheduled routines yet",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Create a custom schedule or pick a ready-made template from Blueprints.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = uiState.cronJobs,
                key = { _, job -> job.id.ifBlank { job.name } },
            ) { idx, job ->
                CronJobCard(
                    job = job,
                    index = idx,
                    count = uiState.cronJobs.size,
                    isBusy = uiState.isBusy,
                    onTrigger = { viewModel.triggerCronRoutine(job) },
                    onPauseOrResume = { viewModel.pauseOrResumeCronRoutine(job) },
                    onOpenRuns = { viewModel.openCronJobRuns(job) },
                    onEdit = { editingJob = job },
                    onCancel = { viewModel.cancelCronRoutine(job) },
                    onDelete = { pendingDeleteJob = job },
                )
            }
        }
    }

    val deleteTargetJob = pendingDeleteJob
    if (deleteTargetJob != null) {
        val haptics = rememberHyloHaptics()
        AlertDialog(
            onDismissRequest = { pendingDeleteJob = null },
            title = { Text("Delete routine?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Permanently delete cron routine \"${deleteTargetJob.displayTitle}\"?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.REJECT)
                        pendingDeleteJob = null
                        viewModel.deleteCronRoutine(deleteTargetJob)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteJob = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    if (isCreateSheetOpen) {
        CronJobEditorSheet(
            existingJob = null,
            deliveryTargets = uiState.deliveryTargets.map { it.id }.ifEmpty { listOf("local", "inbox") },
            isBusy = uiState.isBusy,
            onDismiss = { isCreateSheetOpen = false },
            onSave = { name, schedule, prompt, deliver, model, workdir ->
                viewModel.createCronRoutine(
                    name = name,
                    schedule = schedule,
                    prompt = prompt,
                    deliver = deliver,
                    model = model,
                    workdir = workdir,
                    onComplete = { isCreateSheetOpen = false },
                )
            },
        )
    }

    editingJob?.let { job ->
        CronJobEditorSheet(
            existingJob = job,
            deliveryTargets = uiState.deliveryTargets.map { it.id }.ifEmpty { listOf("local", "inbox") },
            isBusy = uiState.isBusy,
            onDismiss = { editingJob = null },
            onSave = { name, schedule, prompt, deliver, _, _ ->
                viewModel.updateCronRoutine(
                    job = job,
                    name = name,
                    schedule = schedule,
                    prompt = prompt,
                    deliver = deliver,
                    onComplete = { editingJob = null },
                )
            },
        )
    }

    uiState.selectedJobForRuns?.let { job ->
        CronRunsSheet(
            job = job,
            runs = uiState.selectedJobRuns,
            isLoading = uiState.isLoadingRuns,
            machineId = uiState.machine?.machineId.orEmpty(),
            onDismiss = viewModel::closeCronJobRuns,
            onOpenSession = { sessionId, title, model ->
                viewModel.closeCronJobRuns()
                onOpenSession(
                    uiState.machine?.machineId.orEmpty(),
                    job.effectiveProfile,
                    sessionId,
                    title,
                    model,
                )
            },
        )
    }
}

@Composable
private fun CronJobCard(
    job: CronJobItem,
    index: Int,
    count: Int,
    isBusy: Boolean,
    onTrigger: () -> Unit,
    onPauseOrResume: () -> Unit,
    onOpenRuns: () -> Unit,
    onEdit: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val haptics = rememberHyloHaptics()
    val isPaused = !job.enabled || job.state.equals("paused", ignoreCase = true)
    val stateColor = when (job.state.lowercase()) {
        "error" -> MaterialTheme.colorScheme.errorContainer
        "paused" -> MaterialTheme.colorScheme.surfaceContainerHighest
        "completed" -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val onStateColor = when (job.state.lowercase()) {
        "error" -> MaterialTheme.colorScheme.onErrorContainer
        "paused" -> MaterialTheme.colorScheme.onSurfaceVariant
        "completed" -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    val cardBorderColor = MaterialTheme.colorScheme.outlineVariant

    HyloGroupedRowContainer(
        index = index,
        count = count,
        outerRadius = 20.dp,
        innerRadius = 6.dp,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag("${RoutinesTestTags.CRON_CARD_PREFIX}${job.id}"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = job.displayTitle,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(job.scheduleDisplay.ifBlank { "Custom schedule" })
                            append(" · @")
                            append(job.effectiveProfile)
                            append(" · ")
                            append(job.deliverDisplay)
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = CircleShape,
                    color = stateColor,
                ) {
                    Text(
                        text = job.state.ifBlank { if (isPaused) "paused" else "scheduled" },
                        style = MaterialTheme.typography.labelSmall,
                        color = onStateColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            if (job.prompt.isNotBlank()) {
                Text(
                    text = job.prompt,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!job.nextRunAt.isNullOrBlank() || !job.lastRunAt.isNullOrBlank()) {
                Text(
                    text = buildString {
                        if (!job.nextRunAt.isNullOrBlank()) append("Next: ${job.nextRunAt}")
                        if (!job.nextRunAt.isNullOrBlank() && !job.lastRunAt.isNullOrBlank()) append("  •  ")
                        if (!job.lastRunAt.isNullOrBlank()) append("Last: ${job.lastRunAt}")
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!job.lastError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ) {
                    Text(
                        text = "Last error: ${job.lastError}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        haptics(HyloHapticEvent.TAP)
                        onTrigger()
                    },
                    enabled = !isBusy,
                    border = BorderStroke(1.dp, cardBorderColor),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Run now")
                }

                OutlinedButton(
                    onClick = onPauseOrResume,
                    enabled = !isBusy,
                    border = BorderStroke(1.dp, cardBorderColor),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isPaused) "Resume" else "Pause")
                }

                var cronOverflowExpanded by remember { mutableStateOf(false) }
                Box {
                    IconButton(
                        onClick = { cronOverflowExpanded = true },
                        modifier = Modifier.defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        ),
                    ) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More actions for ${job.name}")
                    }
                    HyloSegmentedDropdownMenu(
                        expanded = cronOverflowExpanded,
                        onDismissRequest = { cronOverflowExpanded = false },
                    ) {
                        HyloSegmentedMenuItem(
                            text = "Runs",
                            icon = Icons.Rounded.History,
                            onClick = {
                                cronOverflowExpanded = false
                                onOpenRuns()
                            },
                        )
                        HyloSegmentedMenuItem(
                            text = "Edit",
                            icon = Icons.Rounded.Edit,
                            onClick = {
                                cronOverflowExpanded = false
                                onEdit()
                            },
                        )
                        HyloSegmentedMenuItem(
                            text = "Stop",
                            icon = Icons.Rounded.Stop,
                            enabled = !isBusy,
                            onClick = {
                                cronOverflowExpanded = false
                                onCancel()
                            },
                        )
                        HyloSegmentedMenuItem(
                            text = "Delete",
                            icon = Icons.Rounded.Delete,
                            isDestructive = true,
                            enabled = !isBusy,
                            onClick = {
                                cronOverflowExpanded = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CronJobEditorSheet(
    existingJob: CronJobItem?,
    deliveryTargets: List<String>,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, schedule: String, prompt: String, deliver: String, model: String?, workdir: String?) -> Unit,
) {
    var name by rememberSaveable(existingJob?.id) { mutableStateOf(existingJob?.name.orEmpty()) }
    var schedule by rememberSaveable(existingJob?.id) { mutableStateOf(existingJob?.scheduleDisplay.orEmpty().ifBlank { "every 1h" }) }
    var prompt by rememberSaveable(existingJob?.id) { mutableStateOf(existingJob?.prompt.orEmpty()) }
    var deliver by rememberSaveable(existingJob?.id) { mutableStateOf(existingJob?.deliverDisplay ?: "local") }
    var model by rememberSaveable(existingJob?.id) { mutableStateOf(existingJob?.model.orEmpty()) }
    var workdir by rememberSaveable(existingJob?.id) { mutableStateOf(existingJob?.workdir.orEmpty()) }
    val haptics = rememberHyloHaptics()

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (existingJob == null) "New Cron Routine" else "Edit Routine",
                style = MaterialTheme.typography.titleLargeEmphasized,
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Routine Name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RoutinesTestTags.CRON_SHEET_NAME),
            )

            OutlinedTextField(
                value = schedule,
                onValueChange = { schedule = it },
                label = { Text("Schedule (cron expr or 'every 30m', '0 9 * * *')") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RoutinesTestTags.CRON_SHEET_SCHEDULE),
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("every 30m", "every 2h", "0 9 * * *", "0 9 * * 1-5").forEach { preset ->
                    FilterChip(
                        selected = schedule.trim() == preset,
                        onClick = { schedule = preset },
                        label = {
                            Text(
                                text = preset,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            )
                        },
                    )
                }
            }

            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("Prompt") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RoutinesTestTags.CRON_SHEET_PROMPT),
            )

            Text(
                text = "Delivery Target",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                (deliveryTargets + listOf("local", "inbox")).distinct().forEach { target ->
                    FilterChip(
                        selected = deliver == target,
                        onClick = { deliver = target },
                        label = { Text(target) },
                    )
                }
            }

            if (existingJob == null) {
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model Override (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = workdir,
                    onValueChange = { workdir = it },
                    label = { Text("Working Directory (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                OutlinedButton(onClick = onDismiss) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        onSave(name, schedule, prompt, deliver, model, workdir)
                    },
                    enabled = !isBusy && schedule.isNotBlank(),
                    modifier = Modifier.testTag(RoutinesTestTags.CRON_SHEET_SUBMIT),
                ) {
                    Text(if (existingJob == null) "Create Routine" else "Save Changes")
                }
            }
        }
    }
}

@Composable
private fun CronRunsSheet(
    job: CronJobItem,
    runs: List<us.snakepit.hylo.core.protocol.CronRunRow>,
    isLoading: Boolean,
    machineId: String,
    onDismiss: () -> Unit,
    onOpenSession: (sessionId: String, title: String, model: String) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Runs · ${job.displayTitle}",
                style = MaterialTheme.typography.titleLargeEmphasized,
            )

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    HyloLoadingIndicator(contentDescription = "Loading runs")
                }
            } else if (runs.isEmpty()) {
                Text(
                    text = "No recorded runs yet for this routine.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(runs, key = { it.id.ifBlank { it.startedAtDisplay } }) { run ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = run.title?.takeIf { it.isNotBlank() } ?: run.id,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (run.isActive) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                        ) {
                                            Text(
                                                text = "running",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = buildString {
                                        if (run.startedAtDisplay.isNotBlank()) append(run.startedAtDisplay)
                                        if (run.messageCount > 0 || run.toolCallCount > 0) {
                                            if (isNotEmpty()) append(" · ")
                                            append("${run.messageCount} msgs, ${run.toolCallCount} tools")
                                        }
                                        if (run.inputTokens + run.outputTokens > 0) {
                                            if (isNotEmpty()) append(" · ")
                                            append("${run.inputTokens + run.outputTokens} tok")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                val previewText = run.preview
                                if (!previewText.isNullOrBlank()) {
                                    Text(
                                        text = previewText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (run.canOpenInChat && machineId.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            onOpenSession(
                                                run.id,
                                                run.title ?: job.displayTitle,
                                                run.model.orEmpty(),
                                            )
                                        },
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Open in Chat")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

// ── Automation Blueprints Gallery Tab ────────────────────────────────────────────────────────────

@Composable
internal fun BlueprintsGalleryPane(
    uiState: RoutinesUiState,
    viewModel: RoutinesViewModel,
    modifier: Modifier = Modifier,
) {
    var selectedBlueprint by remember { mutableStateOf<CronBlueprintEntry?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 12.dp,
            end = 16.dp,
            bottom = 12.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (uiState.blueprintCategories.isNotEmpty()) {
            item(key = "blueprint_categories") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = uiState.blueprintCategoryFilter == null,
                        onClick = { viewModel.setBlueprintCategoryFilter(null) },
                        label = { Text("All (${uiState.blueprints.size})") },
                    )
                    uiState.blueprintCategories.forEach { category ->
                        FilterChip(
                            selected = uiState.blueprintCategoryFilter.equals(category, ignoreCase = true),
                            onClick = { viewModel.setBlueprintCategoryFilter(category) },
                            label = { Text(category) },
                        )
                    }
                }
            }
        }

        if (uiState.filteredBlueprints.isEmpty()) {
            item(key = "blueprints_empty") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp),
                        )
                        Text("No blueprints available", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        } else {
            itemsIndexed(
                items = uiState.filteredBlueprints,
                key = { _, blueprint -> blueprint.key },
            ) { idx, blueprint ->
                HyloGroupedRowContainer(
                    index = idx,
                    count = uiState.filteredBlueprints.size,
                    outerRadius = 20.dp,
                    innerRadius = 6.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.testTag("${RoutinesTestTags.BLUEPRINT_CARD_PREFIX}${blueprint.key}"),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = blueprint.title.ifBlank { blueprint.key },
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                modifier = Modifier.weight(1f),
                            )
                            if (blueprint.category.isNotBlank()) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        text = blueprint.category,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        if (blueprint.description.isNotBlank()) {
                            Text(
                                text = blueprint.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val scheduleLabel = blueprint.scheduleHuman.ifBlank { blueprint.schedule }
                        if (scheduleLabel.isNotBlank()) {
                            Text(
                                text = "Schedule: $scheduleLabel",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            FilledTonalButton(
                                onClick = { selectedBlueprint = blueprint },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Configure & Install")
                            }
                        }
                    }
                }
            }
        }
    }

    selectedBlueprint?.let { bp ->
        BlueprintInstantiateSheet(
            blueprint = bp,
            isBusy = uiState.isBusy,
            onDismiss = { selectedBlueprint = null },
            onInstantiate = { values ->
                viewModel.instantiateBlueprint(
                    blueprintKey = bp.key,
                    values = values,
                    onComplete = { selectedBlueprint = null },
                )
            },
        )
    }
}

@Composable
private fun BlueprintInstantiateSheet(
    blueprint: CronBlueprintEntry,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onInstantiate: (Map<String, String>) -> Unit,
) {
    var fieldValues by rememberSaveable(blueprint.key) {
        mutableStateOf(
            blueprint.fields.associate { field -> field.name to field.defaultString },
        )
    }
    val haptics = rememberHyloHaptics()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = blueprint.title.ifBlank { blueprint.key },
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            if (blueprint.description.isNotBlank()) {
                Text(
                    text = blueprint.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider()

            blueprint.fields.forEach { field ->
                val current = fieldValues[field.name].orEmpty()
                val labelText = buildString {
                    append(field.label.ifBlank { field.name })
                    if (!field.optional) append(" *")
                }
                val optionLabels = field.optionLabels
                if (optionLabels.isNotEmpty() && field.strict) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(labelText, style = MaterialTheme.typography.labelMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            optionLabels.forEach { opt ->
                                FilterChip(
                                    selected = current == opt,
                                    onClick = { fieldValues = fieldValues + (field.name to opt) },
                                    label = { Text(opt) },
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = current,
                        onValueChange = { fieldValues = fieldValues + (field.name to it) },
                        label = { Text(labelText) },
                        supportingText = if (field.help.isNotBlank()) {
                            { Text(field.help) }
                        } else {
                            null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (optionLabels.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            optionLabels.take(6).forEach { opt ->
                                FilterChip(
                                    selected = current == opt,
                                    onClick = { fieldValues = fieldValues + (field.name to opt) },
                                    label = { Text(opt) },
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        onInstantiate(fieldValues.toMap())
                    },
                    enabled = !isBusy,
                    modifier = Modifier.testTag(RoutinesTestTags.BLUEPRINT_INSTANTIATE_SUBMIT),
                ) {
                    Text("Schedule Blueprint")
                }
            }
        }
    }
}

// ── Execution Inbox Tab (`inbox.list` / `inbox.read`) ────────────────────────────────────────────

@Composable
internal fun CronInboxPane(
    uiState: RoutinesUiState,
    viewModel: RoutinesViewModel,
    onOpenSession: (String, String, String, String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 12.dp,
            end = 16.dp,
            bottom = 12.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (uiState.inboxItems.isEmpty()) {
            item(key = "inbox_empty") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Inbox,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp),
                        )
                        Text("Routine Inbox is clear", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Cron runs configured with deliver=inbox appear here for review.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = uiState.inboxItems,
                key = { _, item -> item.sessionId.ifBlank { "${item.jobId}_${item.deliveredAt}" } },
            ) { idx, item ->
                InboxEntryCard(
                    item = item,
                    index = idx,
                    count = uiState.inboxItems.size,
                    onOpen = {
                        if (item.unread) viewModel.markInboxItemRead(item.sessionId, read = true)
                        onOpenSession(
                            uiState.machine?.machineId.orEmpty(),
                            uiState.activeProfileName,
                            item.sessionId,
                            item.jobName.ifBlank { "Routine Run" },
                            "",
                        )
                    },
                    onToggleRead = { viewModel.markInboxItemRead(item.sessionId, read = item.unread) },
                )
            }
        }
    }
}

@Composable
private fun InboxEntryCard(
    item: InboxItem,
    index: Int,
    count: Int,
    onOpen: () -> Unit,
    onToggleRead: () -> Unit,
) {
    HyloGroupedRowContainer(
        index = index,
        count = count,
        outerRadius = 20.dp,
        innerRadius = 6.dp,
        containerColor = if (item.unread) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        contentColor = if (item.unread) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        modifier = Modifier.testTag("${RoutinesTestTags.INBOX_ITEM_PREFIX}${item.sessionId}"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.jobName.ifBlank { item.jobId.ifBlank { "Cron Delivery" } },
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.running) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            text = "running",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                } else if (item.unread) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                        Text(
                            text = "new",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (item.preview.isNotBlank()) {
                Text(
                    text = item.preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = onOpen,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open Session")
                }
                OutlinedButton(
                    onClick = onToggleRead,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(Icons.Rounded.MarkEmailRead, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (item.unread) "Mark read" else "Mark unread")
                }
            }
        }
    }
}
