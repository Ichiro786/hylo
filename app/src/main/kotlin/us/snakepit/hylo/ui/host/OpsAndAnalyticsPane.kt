@file:OptIn(ExperimentalLayoutApi::class)

package us.snakepit.hylo.ui.host

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import us.snakepit.hylo.core.designsystem.component.HyloConnectedButtonGroup
import us.snakepit.hylo.core.designsystem.component.HyloExpandableSection
import us.snakepit.hylo.core.designsystem.component.HyloGroupedRowContainer
import us.snakepit.hylo.core.designsystem.component.HyloSegmentedCardItem
import us.snakepit.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import us.snakepit.hylo.core.designsystem.motion.HyloHapticEvent
import us.snakepit.hylo.core.designsystem.motion.HyloMotion
import us.snakepit.hylo.core.designsystem.motion.rememberHyloHaptics
import us.snakepit.hylo.core.designsystem.type.HyloMonoFontFamily
import us.snakepit.hylo.system.notifications.HyloLiveUpdateManager
import us.snakepit.hylo.system.widget.HyloWidgetUpdater
import java.util.Locale

@Composable
internal fun OpsAndAnalyticsPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
    onOpenAppearanceSheet: () -> Unit,
    onOpenMachineSheet: () -> Unit,
    onRequestAddMachine: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OpsSubMode.entries.forEach { mode ->
                val icon = when (mode) {
                    OpsSubMode.ANALYTICS -> Icons.Rounded.DataUsage
                    OpsSubMode.LOGS -> Icons.Rounded.Description
                    OpsSubMode.MAINTENANCE -> Icons.Rounded.Build
                }
                HostSubModePill(
                    label = mode.label,
                    selected = uiState.opsSubMode == mode,
                    icon = icon,
                    onClick = { viewModel.selectOpsSubMode(mode) },
                    modifier = Modifier.testTag("${HostControlTestTags.SUBMODE_PREFIX}${mode.name}"),
                )
            }
        }

        when (uiState.opsSubMode) {
            OpsSubMode.ANALYTICS -> AnalyticsSubPane(uiState = uiState, viewModel = viewModel)
            OpsSubMode.LOGS -> LiveLogsSubPane(uiState = uiState, viewModel = viewModel)
            OpsSubMode.MAINTENANCE -> MaintenanceAndControlsSubPane(
                uiState = uiState,
                viewModel = viewModel,
                onOpenAppearanceSheet = onOpenAppearanceSheet,
                onOpenMachineSheet = onOpenMachineSheet,
                onRequestAddMachine = onRequestAddMachine,
            )
        }
    }
}

@Composable
private fun AnalyticsSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
) {
    val usage = uiState.usageAnalytics
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 8.dp,
            end = 16.dp,
            bottom = 8.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "analytics_window") {
            HyloConnectedButtonGroup(
                items = listOf(7, 30, 90),
                selectedItem = uiState.analyticsDays,
                onSelect = viewModel::setAnalyticsDays,
                labelProvider = { "${it}d" },
            )
        }

        if (usage != null) {
            item(key = "analytics_kpis") {
                val totals = usage.totals
                val cost = if (totals.totalActualCost > 0.0) totals.totalActualCost else totals.totalEstimatedCost
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Usage Summary (${usage.periodDays} days)",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AnalyticsMetricTile(
                                label = "Tokens",
                                value = formatCompactTokens(totals.totalInput + totals.totalOutput),
                                modifier = Modifier.weight(1f),
                            )
                            AnalyticsMetricTile(
                                label = "Est. Cost",
                                value = String.format(Locale.US, "$%.2f", cost),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AnalyticsMetricTile(
                                label = "Sessions",
                                value = totals.totalSessions.toString(),
                                modifier = Modifier.weight(1f),
                            )
                            AnalyticsMetricTile(
                                label = "API Calls",
                                value = totals.totalApiCalls.toString(),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            if (usage.byModel.isNotEmpty()) {
                val topModels = usage.byModel.take(10)
                item(key = "analytics_models_header") {
                    Text("By Model", style = MaterialTheme.typography.titleSmallEmphasized)
                }
                itemsIndexed(
                    items = topModels,
                    key = { idx, row -> "${idx}_${row.provider}_${row.model}" },
                ) { idx, row ->
                    HyloGroupedRowContainer(
                        index = idx,
                        count = topModels.size,
                        outerRadius = 20.dp,
                        innerRadius = 6.dp,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = row.model.ifBlank { "unknown" },
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
                                )
                                Text(
                                    text = "${row.sessions} sessions · ${row.apiCalls} calls",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = formatCompactTokens(row.inputTokens + row.outputTokens),
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            if (usage.tools.isNotEmpty()) {
                item(key = "analytics_tools") {
                    var toolsExpanded by remember { mutableStateOf(true) }
                    HyloExpandableSection(
                        title = "Top Tools",
                        itemCount = usage.tools.size,
                        expanded = toolsExpanded,
                        onToggleExpand = { toolsExpanded = !toolsExpanded },
                    ) {
                        usage.tools.take(8).forEach { tool ->
                            HyloSegmentedCardItem {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = tool.tool,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "${tool.count} (${String.format(Locale.US, "%.0f", tool.percentage)}%)",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun AnalyticsMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = value,
                style = MaterialTheme.typography.titleMediumEmphasized.copy(fontFamily = HyloMonoFontFamily),
            )
        }
    }
}

@Composable
private fun LiveLogsSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("agent", "gateway", "errors", "mcp", "update").forEach { file ->
                HostOptionPill(
                    label = file,
                    selected = uiState.selectedLogFile == file,
                    onClick = { viewModel.setLogFilter(file = file) },
                )
            }
        }

        HyloConnectedButtonGroup(
            items = listOf("ALL", "INFO", "WARNING", "ERROR"),
            selectedItem = uiState.selectedLogLevel,
            onSelect = { level -> viewModel.setLogFilter(level = level) },
            labelProvider = { it },
        )

        OutlinedTextField(
            value = uiState.logSearchQuery,
            onValueChange = { viewModel.setLogFilter(search = it) },
            label = { Text("Filter log lines") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag(HostControlTestTags.LOG_LINES_BOX),
        ) {
            if (uiState.logLines.isEmpty()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "No matching log lines in '${uiState.selectedLogFile}'.",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        top = 12.dp,
                        end = 12.dp,
                        bottom = 12.dp + LocalHyloFloatingBarInset.current,
                    ),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(uiState.logLines.size) { index ->
                        Text(
                            text = uiState.logLines[index],
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MaintenanceAndControlsSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
    onOpenAppearanceSheet: () -> Unit,
    onOpenMachineSheet: () -> Unit,
    onRequestAddMachine: () -> Unit,
) {
    val update = uiState.updateCheck
    var showApplyUpdateConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 8.dp,
            end = 16.dp,
            bottom = 8.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Diagnostics & Security Audit Card
        item(key = "ops_diagnostics") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Diagnostics & Security", style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(
                        text = "Run live host checks and security audits with streaming action output.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val haptics = rememberHyloHaptics()
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = {
                                haptics(HyloHapticEvent.TAP)
                                viewModel.runDoctor()
                            },
                            enabled = !uiState.isBusy,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.testTag(HostControlTestTags.OPS_DOCTOR_BUTTON),
                        ) {
                            Icon(Icons.Rounded.HealthAndSafety, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Run Doctor")
                        }
                        FilledTonalButton(
                            onClick = {
                                haptics(HyloHapticEvent.TAP)
                                viewModel.runSecurityAudit()
                            },
                            enabled = !uiState.isBusy,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.testTag(HostControlTestTags.OPS_AUDIT_BUTTON),
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Security Audit")
                        }
                    }
                }
            }
        }

        // Hermes Update Card
        item(key = "ops_update") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Hermes Update", style = MaterialTheme.typography.titleMediumEmphasized)
                    }

                    if (update != null) {
                        Text(
                            text = buildString {
                                append("Version: ${update.currentVersion.ifBlank { "unknown" }}")
                                if (!update.channel.isNullOrBlank()) append(" · channel: ${update.channel}")
                                if (update.updateAvailable) append(" · update available")
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (update.channelSelectable) {
                            HyloConnectedButtonGroup(
                                items = listOf("stable", "canary", "main"),
                                selectedItem = update.channel.orEmpty(),
                                onSelect = viewModel::selectUpdateChannel,
                                labelProvider = { it },
                            )
                        }
                    }

                    val haptics = rememberHyloHaptics()
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                haptics(HyloHapticEvent.TAP)
                                viewModel.forceCheckHermesUpdate()
                            },
                            enabled = !uiState.isBusy,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.testTag(HostControlTestTags.OPS_UPDATE_CHECK_BUTTON),
                        ) { Text("Check for Updates") }

                        if (update?.canApply == true && update.updateAvailable) {
                            Button(
                                onClick = {
                                    haptics(HyloHapticEvent.TAP)
                                    showApplyUpdateConfirm = true
                                },
                                enabled = !uiState.isBusy,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .testTag(HostControlTestTags.OPS_UPDATE_APPLY_BUTTON),
                            ) { Text("Apply Update") }
                        }

                        if (uiState.activeOpsAction?.name == "hermes-update" && uiState.activeOpsAction.running) {
                            OutlinedButton(
                                onClick = viewModel::cancelHermesUpdate,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) { Text("Cancel Update") }
                        }
                    }
                }
            }
        }

        // Live action output tail (Doctor / Audit / Update / Curator)
        uiState.activeOpsAction?.let { action ->
            item(key = "ops_action_output") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "${action.name} · ${if (action.running) "running" else "exit ${action.exitCode ?: 0}"}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = HyloMonoFontFamily),
                                )
                            }
                        }
                        HorizontalDivider()
                        Text(
                            text = action.lines.takeLast(40).joinToString("\n").ifBlank { "(Waiting for output…)" },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                        )
                    }
                }
            }
        }

        // Android 16 System Integration (Live Updates, Approval Alerts & Home Widgets)
        item(key = "ops_android16_system") {
            val context = LocalContext.current
            var notificationsGranted by remember {
                mutableStateOf(HyloLiveUpdateManager.canPostNotifications(context))
            }
            val notifPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { granted ->
                notificationsGranted = granted
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Android 16 System", style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(
                        text = if (notificationsGranted) {
                            "Notifications enabled for Live Updates and background approval alerts."
                        } else {
                            "Enable notifications for Android 16 Live Updates and background approval alerts."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            FilledTonalButton(
                                onClick = { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Enable Notifications")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        HyloLiveUpdateManager.buildPromotedNotificationsSettingsIntent(context),
                                    )
                                }
                            },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Live Updates Settings")
                        }
                        OutlinedButton(
                            onClick = { HyloWidgetUpdater.requestPinQuickWidget(context) },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Icon(Icons.Rounded.Widgets, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pin Home Widget")
                        }
                    }
                }
            }
        }

        // App Appearance & Paired Hosts shortcuts (preserves Wave 1 Host controls)
        item(key = "ops_host_shortcuts") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("App & Paired Hosts", style = MaterialTheme.typography.titleMediumEmphasized)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onOpenAppearanceSheet,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Appearance")
                        }
                        OutlinedButton(
                            onClick = onOpenMachineSheet,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Icon(Icons.Rounded.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Host Diagnostics")
                        }
                        OutlinedButton(
                            onClick = onRequestAddMachine,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Host")
                        }
                    }
                }
            }
        }
    }

    if (showApplyUpdateConfirm) {
        AlertDialog(
            onDismissRequest = { showApplyUpdateConfirm = false },
            title = { Text("Apply Hermes host update?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "This updates Hermes on the remote host and may briefly restart the gateway.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                val haptics = rememberHyloHaptics()
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        showApplyUpdateConfirm = false
                        viewModel.applyHermesUpdate()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Apply Update") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showApplyUpdateConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }
}

private fun formatCompactTokens(tokens: Long): String = when {
    tokens >= 1_000_000 -> String.format(Locale.US, "%.1fM", tokens / 1_000_000.0)
    tokens >= 1_000 -> String.format(Locale.US, "%.1fK", tokens / 1_000.0)
    else -> tokens.toString()
}
