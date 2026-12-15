package us.snakepit.hylo.ui.host

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import us.snakepit.hylo.core.designsystem.motion.HyloMotion

@Composable
fun HostControlScreen(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
    onOpenAppearanceSheet: () -> Unit,
    onOpenMachineSheet: () -> Unit,
    onRequestAddMachine: () -> Unit,
    onLaunchExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(HostControlTestTags.ROOT),
    ) {
        // 4-tab Host Control Plane segmented strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HostControlTab.entries.forEach { tab ->
                val selected = uiState.selectedTab == tab
                Surface(
                    onClick = { viewModel.selectTab(tab) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (selected) {
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("${HostControlTestTags.TAB_PREFIX}${tab.name}"),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tab.label,
                            style = if (selected) {
                                MaterialTheme.typography.labelLargeEmphasized
                            } else {
                                MaterialTheme.typography.labelLarge
                            },
                            color = if (selected) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            IconButton(
                onClick = viewModel::refreshCurrentSection,
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .testTag(HostControlTestTags.REFRESH_BUTTON),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh host control plane")
            }
        }

        // Inline banner / error surface
        val feedback = uiState.errorMessage ?: uiState.bannerMessage
        val isError = uiState.errorMessage != null
        if (!feedback.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(14.dp),
                color = if (isError) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.tertiaryContainer
                },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = feedback,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isError) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        },
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = viewModel::clearBanner,
                        modifier = Modifier.defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        ),
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Dismiss message",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when (uiState.selectedTab) {
                HostControlTab.WORKSPACE -> WorkspaceFilesGitPane(
                    uiState = uiState,
                    viewModel = viewModel,
                    onLaunchExternalUrl = onLaunchExternalUrl,
                )

                HostControlTab.RUNTIME -> RuntimeAndMemoryPane(
                    uiState = uiState,
                    viewModel = viewModel,
                )

                HostControlTab.CONFIG -> ConfigAndEnvPane(
                    uiState = uiState,
                    viewModel = viewModel,
                )

                HostControlTab.OPS -> OpsAndAnalyticsPane(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenAppearanceSheet = onOpenAppearanceSheet,
                    onOpenMachineSheet = onOpenMachineSheet,
                    onRequestAddMachine = onRequestAddMachine,
                )
            }
        }
    }
}
