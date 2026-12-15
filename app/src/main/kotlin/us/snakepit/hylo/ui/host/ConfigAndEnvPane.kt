@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package us.snakepit.hylo.ui.host

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import us.snakepit.hylo.core.designsystem.motion.HyloMotion
import us.snakepit.hylo.core.designsystem.type.HyloMonoFontFamily
import us.snakepit.hylo.core.protocol.ConfigSchemaField

@Composable
internal fun ConfigAndEnvPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConfigSubMode.entries.forEach { mode ->
                FilterChip(
                    selected = uiState.configSubMode == mode,
                    onClick = { viewModel.selectConfigSubMode(mode) },
                    label = { Text(mode.label) },
                    modifier = Modifier.testTag("${HostControlTestTags.SUBMODE_PREFIX}${mode.name}"),
                )
            }
        }

        when (uiState.configSubMode) {
            ConfigSubMode.SCHEMA -> SchemaConfigSubPane(uiState = uiState, viewModel = viewModel)
            ConfigSubMode.RAW_YAML -> RawYamlConfigSubPane(uiState = uiState, viewModel = viewModel)
            ConfigSubMode.ENV -> EnvSecretsSubPane(uiState = uiState, viewModel = viewModel)
        }
    }
}

@Composable
private fun SchemaConfigSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
) {
    val activeCategory = uiState.selectedConfigCategory
    val categoryFields = remember(uiState.configSchemaFields, activeCategory) {
        uiState.configSchemaFields.entries
            .filter { activeCategory.isNullOrBlank() || it.value.category == activeCategory }
            .sortedBy { it.key }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (uiState.configIssues.isNotEmpty()) {
            item(key = "config_issues") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Config Issues (${uiState.configIssues.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        uiState.configIssues.take(5).forEach { issue ->
                            Text(
                                text = "• ${issue.message}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }
        }

        if (uiState.configCategoryOrder.isNotEmpty()) {
            item(key = "config_categories") {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    uiState.configCategoryOrder.forEach { category ->
                        FilterChip(
                            selected = category == activeCategory,
                            onClick = { viewModel.selectConfigCategory(category) },
                            label = { Text(category.replace('_', ' ').replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
            }
        }

        items(categoryFields, key = { it.key }) { (dotKey, field) ->
            SchemaFieldCard(
                dotKey = dotKey,
                field = field,
                currentValue = HostControlViewModel.lookupDotPath(uiState.configValues, dotKey),
                isBusy = uiState.isBusy,
                onSave = { newVal -> viewModel.updateSchemaConfigField(dotKey, newVal) },
            )
        }
    }
}

@Composable
private fun SchemaFieldCard(
    dotKey: String,
    field: ConfigSchemaField,
    currentValue: kotlinx.serialization.json.JsonElement?,
    isBusy: Boolean,
    onSave: (kotlinx.serialization.json.JsonElement) -> Unit,
) {
    val primitive = currentValue as? JsonPrimitive
    val stringValue = primitive?.contentOrNull ?: currentValue?.toString().orEmpty()
    var draft by remember(dotKey, stringValue) { mutableStateOf(stringValue) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = dotKey,
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = HyloMonoFontFamily),
            )
            if (field.description.isNotBlank()) {
                Text(
                    text = field.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            when {
                field.type.equals("bool", ignoreCase = true) || field.type.equals("boolean", ignoreCase = true) -> {
                    val checked = primitive?.booleanOrNull ?: stringValue.equals("true", ignoreCase = true)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (checked) "Enabled" else "Disabled",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Switch(
                            checked = checked,
                            enabled = !isBusy,
                            onCheckedChange = { onSave(JsonPrimitive(it)) },
                        )
                    }
                }

                field.options.isNotEmpty() -> {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        field.options.forEach { option ->
                            FilterChip(
                                selected = stringValue == option,
                                onClick = { onSave(JsonPrimitive(option)) },
                                label = { Text(option) },
                            )
                        }
                    }
                }

                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(
                            onClick = { onSave(HostControlViewModel.parseConfigFieldValue(field.type, draft)) },
                            enabled = !isBusy && draft != stringValue,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) { Text("Save") }
                    }
                }
            }
        }
    }
}

@Composable
private fun RawYamlConfigSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
) {
    var yamlDraft by remember(uiState.rawConfigYaml) { mutableStateOf(uiState.rawConfigYaml) }
    var showSaveRawConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = uiState.rawConfigPath.ifBlank { "config.yaml" },
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = { showSaveRawConfirm = true },
                enabled = !uiState.isBusy && yamlDraft.isNotBlank(),
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(HostControlTestTags.CONFIG_RAW_SAVE),
            ) { Text("Save YAML") }
        }

        OutlinedTextField(
            value = yamlDraft,
            onValueChange = { yamlDraft = it },
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag(HostControlTestTags.CONFIG_RAW_INPUT),
        )
    }

    if (showSaveRawConfirm) {
        AlertDialog(
            onDismissRequest = { showSaveRawConfirm = false },
            title = { Text("Overwrite config.yaml?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Writing raw YAML replaces the host configuration file on disk.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSaveRawConfirm = false
                        viewModel.saveRawConfigYaml(yamlDraft)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Save YAML") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSaveRawConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun EnvSecretsSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
) {
    // Enforce Android FLAG_SECURE whenever viewing or editing `.env` secrets.
    val context = LocalContext.current
    DisposableEffect(context) {
        val window = context.findActivity()?.window
        val hadFlagSecure = window?.let {
            (it.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        } ?: false
        if (!hadFlagSecure) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (!hadFlagSecure) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    var editingKey by remember { mutableStateOf<String?>(null) }
    var showAddEnvSheet by remember { mutableStateOf(false) }
    var pendingDeleteEnvKey by remember { mutableStateOf<String?>(null) }

    val query = uiState.envSearchQuery.trim()
    val sortedEntries = remember(uiState.envVars, query) {
        uiState.envVars.entries
            .filter { (key, meta) ->
                query.isBlank() ||
                    key.contains(query, ignoreCase = true) ||
                    meta.description.contains(query, ignoreCase = true) ||
                    meta.providerLabel.contains(query, ignoreCase = true)
            }
            .sortedWith(compareByDescending<Map.Entry<String, us.snakepit.hylo.core.protocol.EnvVarEntry>> { it.value.isSet }.thenBy { it.key })
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "env_security_header") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Protected .env Vault", style = MaterialTheme.typography.titleSmallEmphasized)
                        Text(
                            text = "Screen capture is blocked (FLAG_SECURE) while editing secrets.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = { showAddEnvSheet = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag(HostControlTestTags.ENV_ADD_BUTTON),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add")
                    }
                }
            }
        }

        item(key = "env_search") {
            OutlinedTextField(
                value = uiState.envSearchQuery,
                onValueChange = viewModel::setEnvSearchQuery,
                label = { Text("Search .env keys") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        items(sortedEntries, key = { it.key }) { (key, entry) ->
            val revealed = uiState.revealedEnvValues[key]
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${HostControlTestTags.ENV_ROW_PREFIX}$key"),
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
                        Text(
                            text = key,
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = HyloMonoFontFamily),
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = CircleShape,
                            color = if (entry.isSet) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                        ) {
                            Text(
                                text = if (entry.isSet) "set" else "unset",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }

                    if (entry.description.isNotBlank()) {
                        Text(
                            text = entry.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (entry.isSet) {
                        Text(
                            text = revealed ?: entry.redactedValue ?: "••••••••",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { editingKey = key },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) { Text(if (entry.isSet) "Update" else "Set") }

                        if (entry.isSet) {
                            OutlinedButton(
                                onClick = {
                                    if (revealed != null) {
                                        viewModel.hideRevealedEnvSecret(key)
                                    } else {
                                        viewModel.revealEnvSecret(key)
                                    }
                                },
                                enabled = !uiState.isBusy,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(
                                    if (revealed != null) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (revealed != null) "Hide" else "Reveal")
                            }

                            OutlinedButton(
                                onClick = { pendingDeleteEnvKey = key },
                                enabled = !uiState.isBusy,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Remove")
                            }
                        }
                    }
                }
            }
        }
    }

    val envToDelete = pendingDeleteEnvKey
    if (envToDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteEnvKey = null },
            title = { Text("Remove .env secret?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Remove '$envToDelete' from host environment secrets?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteEnvKey = null
                        viewModel.deleteEnvSecret(envToDelete)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteEnvKey = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }

    if (showAddEnvSheet || editingKey != null) {
        EnvSecretEditorSheet(
            initialKey = editingKey.orEmpty(),
            isKeyEditable = editingKey == null,
            isBusy = uiState.isBusy,
            onDismiss = {
                showAddEnvSheet = false
                editingKey = null
            },
            onSave = { k, v ->
                viewModel.saveEnvSecret(k, v) {
                    showAddEnvSheet = false
                    editingKey = null
                }
            },
        )
    }
}

@Composable
private fun EnvSecretEditorSheet(
    initialKey: String,
    isKeyEditable: Boolean,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (key: String, value: String) -> Unit,
) {
    var keyDraft by remember(initialKey) { mutableStateOf(initialKey) }
    var valueDraft by remember { mutableStateOf("") }
    var showValue by remember { mutableStateOf(false) }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (isKeyEditable) "Add .env Variable" else "Update $initialKey",
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            OutlinedTextField(
                value = keyDraft,
                onValueChange = { keyDraft = it },
                enabled = isKeyEditable,
                label = { Text("Variable Name (e.g. OPENAI_API_KEY)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(HostControlTestTags.ENV_KEY_INPUT),
            )
            OutlinedTextField(
                value = valueDraft,
                onValueChange = { valueDraft = it },
                label = { Text("Secret Value") },
                singleLine = true,
                visualTransformation = if (showValue) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(HostControlTestTags.ENV_VALUE_INPUT),
            )
            OutlinedButton(
                onClick = { showValue = !showValue },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Icon(
                    if (showValue) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (showValue) "Mask input" else "Show input")
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    onClick = { onSave(keyDraft, valueDraft) },
                    enabled = !isBusy && keyDraft.isNotBlank() && valueDraft.isNotBlank(),
                    modifier = Modifier.testTag(HostControlTestTags.ENV_SAVE_BUTTON),
                ) { Text("Save Secret") }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
