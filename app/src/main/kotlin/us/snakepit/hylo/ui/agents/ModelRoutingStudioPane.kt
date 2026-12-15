@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package us.snakepit.hylo.ui.agents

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import us.snakepit.hylo.core.designsystem.component.HyloBottomSheet
import us.snakepit.hylo.core.designsystem.component.HyloLoadingIndicator
import us.snakepit.hylo.core.designsystem.component.HyloQuotaRing
import us.snakepit.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import us.snakepit.hylo.core.designsystem.motion.HyloHapticEvent
import us.snakepit.hylo.core.designsystem.motion.HyloMotion
import us.snakepit.hylo.core.designsystem.motion.rememberHyloHaptics
import us.snakepit.hylo.core.designsystem.shape.HyloShapeTokens
import us.snakepit.hylo.core.designsystem.type.HyloMonoFontFamily
import us.snakepit.hylo.core.protocol.MoaModelSlot
import us.snakepit.hylo.core.protocol.ModelOptionProvider

@Composable
fun ModelRoutingStudioPane(
    uiState: AgentsStudioUiState,
    viewModel: AgentsStudioViewModel,
    modifier: Modifier = Modifier,
) {
    var pickerTargetScope by remember { mutableStateOf<Pair<String, String>?>(null) } // (scope, task)
    var showAddCredentialDialog by remember { mutableStateOf(false) }
    var pendingDeleteCredential by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var showAddFallbackDialog by remember { mutableStateOf(false) }

    val moa = uiState.moaConfig
    var moaEnabled by remember(moa) { mutableStateOf(moa?.enabled ?: false) }
    var moaAggProvider by remember(moa) { mutableStateOf(moa?.aggregator?.provider.orEmpty()) }
    var moaAggModel by remember(moa) { mutableStateOf(moa?.aggregator?.model.orEmpty()) }
    var moaDegradedPolicy by remember(moa) { mutableStateOf(moa?.degradedReferencePolicy ?: "loud") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 12.dp,
            end = 16.dp,
            bottom = 12.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header + Refresh
        item(key = "models_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Routing Studio · @${uiState.activeProfileName}",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Profile defaults, quotas, MoA, fallbacks & key pools",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = { viewModel.refreshModelRouting(forceModelRefresh = true) },
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                ) {
                    if (uiState.isLoadingModels) {
                        HyloLoadingIndicator(modifier = Modifier.size(20.dp), contentDescription = "Refreshing models")
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh models and quotas",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // Fitbit-inspired Live Quota Rings Card
        item(key = "quota_rings_hero") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(AgentsStudioTestTags.QUOTA_RINGS_CARD),
                shape = HyloShapeTokens.ExtraLargeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Live Account Quotas",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                        )
                        val spendable = uiState.usageBars?.totalSpendableDisplay
                        if (!spendable.isNullOrBlank()) {
                            Text(
                                text = spendable,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    if (uiState.quotaRings.isEmpty()) {
                        Text(
                            text = "No metered quota windows reported for the active providers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            uiState.quotaRings.forEach { ring ->
                                HyloQuotaRing(
                                    progress = ring.progress,
                                    valueLabel = ring.valueLabel,
                                    caption = ring.label,
                                    activeColor = if (ring.isWarning) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.testTag("${AgentsStudioTestTags.QUOTA_RING_PREFIX}${ring.id}"),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Profile Default Model & Capabilities Card
        item(key = "main_model_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = HyloShapeTokens.LargeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Default Profile Model", style = MaterialTheme.typography.titleSmallEmphasized)
                            Text(
                                text = "${uiState.activeProviderSlug.ifBlank { "auto" }} / ${uiState.activeModelId.ifBlank { "unconfigured" }}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        FilledTonalButton(
                            onClick = { pickerTargetScope = "main" to "" },
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(AgentsStudioTestTags.MODELS_MAIN_PICKER_BUTTON),
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Change", style = MaterialTheme.typography.labelLargeEmphasized)
                        }
                    }

                    val info = uiState.modelInfo
                    if (info != null && info.effectiveContextLength > 0L) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CapabilityPill("ctx ${info.effectiveContextLength / 1000}k")
                            if (info.capabilities.supportsTools == true) CapabilityPill("tools")
                            if (info.capabilities.supportsVision == true) CapabilityPill("vision")
                            if (info.capabilities.supportsReasoning == true) CapabilityPill("reasoning")
                        }
                    }
                }
            }
        }

        // Auxiliary Model Slots Card
        item(key = "auxiliary_models_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = HyloShapeTokens.LargeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Auxiliary Task Models", style = MaterialTheme.typography.titleSmallEmphasized)
                    if (uiState.auxiliaryTasks.isEmpty()) {
                        Text(
                            text = "All auxiliary tasks inherit the main profile model.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        uiState.auxiliaryTasks.forEachIndexed { idx, slot ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = slot.label?.ifBlank { slot.task } ?: slot.task,
                                        style = MaterialTheme.typography.bodyMediumEmphasized,
                                    )
                                    val resolvedModel = slot.model.ifBlank { slot.effective?.model ?: "auto" }
                                    val resolvedProvider = slot.provider.ifBlank { slot.effective?.provider ?: "auto" }
                                    Text(
                                        text = "$resolvedProvider / $resolvedModel",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                TextButton(
                                    onClick = { pickerTargetScope = "auxiliary" to slot.task },
                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                ) {
                                    Text("Set")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Mixture of Agents (MoA) Card
        item(key = "moa_routing_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = HyloShapeTokens.LargeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Mixture of Agents (MoA)", style = MaterialTheme.typography.titleSmallEmphasized)
                            Text(
                                text = "Fan out to reference models & synthesize via aggregator",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = moaEnabled,
                            onCheckedChange = { moaEnabled = it },
                            modifier = Modifier.testTag(AgentsStudioTestTags.MODELS_MOA_TOGGLE),
                        )
                    }

                    OutlinedTextField(
                        value = moaAggProvider,
                        onValueChange = { moaAggProvider = it },
                        label = { Text("Aggregator provider") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = moaAggModel,
                        onValueChange = { moaAggModel = it },
                        label = { Text("Aggregator model") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Degraded policy:", style = MaterialTheme.typography.labelMedium)
                        listOf("loud", "silent").forEach { policy ->
                            FilterChip(
                                selected = moaDegradedPolicy == policy,
                                onClick = { moaDegradedPolicy = policy },
                                label = { Text(policy) },
                            )
                        }
                    }

                    val refCount = moa?.referenceModels?.size ?: 0
                    Text(
                        text = "$refCount configured reference model(s)",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Button(
                        onClick = {
                            viewModel.saveMoaConfig(
                                enabled = moaEnabled,
                                referenceModels = moa?.referenceModels.orEmpty(),
                                aggregator = MoaModelSlot(
                                    provider = moaAggProvider.trim(),
                                    model = moaAggModel.trim(),
                                    enabled = true,
                                ),
                                degradedPolicy = moaDegradedPolicy,
                            )
                        },
                        enabled = !uiState.isSavingModels,
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(AgentsStudioTestTags.MODELS_MOA_SAVE_BUTTON),
                    ) {
                        Text("Save MoA config", style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                }
            }
        }

        // Fallback Routing Chain Card
        item(key = "fallback_chain_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = HyloShapeTokens.LargeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Fallback Providers", style = MaterialTheme.typography.titleSmallEmphasized)
                        TextButton(onClick = { showAddFallbackDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add")
                        }
                    }
                    if (uiState.fallbackProviders.isEmpty()) {
                        Text(
                            text = "No fallback chain configured in config.yaml.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        var fallbackPendingRemoval by remember { mutableStateOf<Pair<Int, String>?>(null) }
                        uiState.fallbackProviders.forEachIndexed { idx, entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "${idx + 1}. ${entry.provider} / ${entry.model}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = {
                                        fallbackPendingRemoval = idx to "${entry.provider} / ${entry.model}"
                                    },
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    ),
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove fallback")
                                }
                            }
                        }
                        fallbackPendingRemoval?.let { (removeIdx, label) ->
                            AlertDialog(
                                onDismissRequest = { fallbackPendingRemoval = null },
                                title = { Text("Remove fallback provider?") },
                                text = { Text("Remove $label from the fallback routing chain?") },
                                confirmButton = {
                                    TextButton(
                                        onClick = {
                                            fallbackPendingRemoval = null
                                            val next = uiState.fallbackProviders.filterIndexed { i, _ -> i != removeIdx }
                                            viewModel.saveFallbackProviders(next)
                                        },
                                    ) {
                                        Text(
                                            text = "Remove",
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { fallbackPendingRemoval = null }) {
                                        Text("Cancel")
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        // Credential Pool Status Card
        item(key = "credential_pool_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = HyloShapeTokens.LargeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Credential Pool", style = MaterialTheme.typography.titleSmallEmphasized)
                        }
                        FilledTonalButton(
                            onClick = { showAddCredentialDialog = true },
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(AgentsStudioTestTags.MODELS_CRED_POOL_ADD_BUTTON),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add key")
                        }
                    }

                    if (uiState.credentialPool.isEmpty()) {
                        Text(
                            text = "No pooled credentials configured yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        uiState.credentialPool.forEach { poolProvider ->
                            Text(
                                text = poolProvider.provider,
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            poolProvider.entries.forEach { entry ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "#${entry.index} ${entry.label.ifBlank { entry.tokenPreview }}",
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                                        )
                                        Text(
                                            text = "${entry.lastStatus.ifBlank { "ready" }} · ${entry.requestCount} reqs",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(
                                        onClick = { pendingDeleteCredential = poolProvider.provider to entry.index },
                                        modifier = Modifier.defaultMinSize(
                                            minWidth = HyloMotion.MinimumTouchTarget,
                                            minHeight = HyloMotion.MinimumTouchTarget,
                                        ),
                                    ) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Remove pooled key")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val target = pickerTargetScope
    if (target != null) {
        RoutingModelPickerSheet(
            title = if (target.first == "main") "Profile Default Model" else "Auxiliary: ${target.second}",
            providers = uiState.modelProviders,
            onSelect = { provider, model ->
                pickerTargetScope = null
                viewModel.assignModel(
                    scope = target.first,
                    provider = provider,
                    model = model,
                    task = target.second,
                )
            },
            onDismiss = { pickerTargetScope = null },
        )
    }

    if (showAddCredentialDialog) {
        AddCredentialPoolDialog(
            onConfirm = { provider, key, label ->
                showAddCredentialDialog = false
                viewModel.addCredentialPoolKey(provider, key, label)
            },
            onDismiss = { showAddCredentialDialog = false },
        )
    }

    if (showAddFallbackDialog) {
        AddFallbackDialog(
            onConfirm = { provider, model ->
                showAddFallbackDialog = false
                viewModel.saveFallbackProviders(
                    uiState.fallbackProviders + FallbackProviderEntry(provider, model),
                )
            },
            onDismiss = { showAddFallbackDialog = false },
        )
    }

    val credToDelete = pendingDeleteCredential
    if (credToDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteCredential = null },
            title = { Text("Remove pooled API key?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Remove key #${credToDelete.second} from ${credToDelete.first}?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteCredential = null
                        viewModel.deleteCredentialPoolKey(credToDelete.first, credToDelete.second)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteCredential = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    val pendingConfirm = uiState.pendingModelConfirm
    if (pendingConfirm != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissPendingModelAssignment,
            title = { Text("Confirm model change", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = { Text(pendingConfirm.message) },
            confirmButton = {
                Button(onClick = viewModel::confirmPendingModelAssignment) {
                    Text("Switch model")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissPendingModelAssignment) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun CapabilityPill(label: String) {
    Surface(
        shape = HyloShapeTokens.ExtraSmall,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun RoutingModelPickerSheet(
    title: String,
    providers: List<ModelOptionProvider>,
    onSelect: (provider: String, model: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val haptics = rememberHyloHaptics()
    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Filter models or providers...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            val needle = query.trim().lowercase()
            providers.forEach { provider ->
                val allModels = (provider.featuredModels.orEmpty() + provider.models).distinct()
                    .filter { needle.isEmpty() || it.lowercase().contains(needle) || provider.name.lowercase().contains(needle) }
                if (allModels.isNotEmpty()) {
                    Text(
                        text = provider.name.ifBlank { provider.slug },
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    allModels.take(12).forEach { modelId ->
                        OutlinedButton(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                onSelect(provider.slug, modelId)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag("routing_model_opt_${provider.slug}_$modelId"),
                        ) {
                            Text(
                                text = modelId,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddCredentialPoolDialog(
    onConfirm: (provider: String, apiKey: String, label: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var provider by remember { mutableStateOf("openrouter") }
    var apiKey by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    val haptics = rememberHyloHaptics()

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        secure = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Add pooled API key",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = provider,
                onValueChange = { provider = it },
                label = { Text("Provider slug") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API key") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false,
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Label (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        onConfirm(provider, apiKey, label.trim().takeIf { it.isNotEmpty() })
                    },
                    enabled = provider.trim().isNotEmpty() && apiKey.trim().isNotEmpty(),
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Add key", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
        }
    }
}

@Composable
private fun AddFallbackDialog(
    onConfirm: (provider: String, model: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var provider by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add fallback model", style = MaterialTheme.typography.titleLargeEmphasized) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = provider,
                    onValueChange = { provider = it },
                    label = { Text("Provider slug") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(provider, model) },
                enabled = provider.trim().isNotEmpty() && model.trim().isNotEmpty(),
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
