@file:OptIn(ExperimentalMaterial3Api::class)

package us.snakepit.hylo.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.window.core.layout.WindowSizeClass
import kotlinx.coroutines.launch
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.database.prefs.PaletteSourceMode
import us.snakepit.hylo.core.database.prefs.ThemeMode
import us.snakepit.hylo.core.designsystem.component.AgentPolygonAvatar
import us.snakepit.hylo.core.designsystem.component.HyloLoadingIndicator
import us.snakepit.hylo.core.designsystem.motion.HyloMotion
import us.snakepit.hylo.core.designsystem.shape.full
import us.snakepit.hylo.core.designsystem.type.HyloMonoFontFamily
import us.snakepit.hylo.core.network.ConnectionStatus
import us.snakepit.hylo.ui.navigation.TopLevelDestination

/**
 * Adaptive four-hub Studio Deck shell (`D15`, `D16`, `docs/creative/DIRECTION-wave1-m3e.md` §5.B-§5.D).
 *
 * - Compact widths (`< 600dp`): bottom [ShortNavigationBar] (`studio_short_nav`).
 * - Medium & Expanded widths (`>= 600dp`): left [WideNavigationRail] (`studio_wide_rail`) with
 *   expand/collapse toggle and Appearance shortcut.
 * - Detached 3-slot top bar safe down to `320dp` viewports with `>= 48.dp` accessible touch targets.
 * - Inline non-blocking tonal connection status banner keeping cached hubs interactive.
 */
@Composable
fun StudioDeckShell(
    uiState: StudioDeckUiState,
    onSelectDestination: (TopLevelDestination) -> Unit,
    onSelectAgentProfile: (String) -> Unit,
    onOpenAgentSwitcher: () -> Unit,
    onDismissAgentSwitcher: () -> Unit,
    onOpenAppearanceSheet: () -> Unit,
    onDismissAppearanceSheet: () -> Unit,
    onOpenMachineSheet: () -> Unit,
    onDismissMachineSheet: () -> Unit,
    onSelectPrimaryMachine: (String) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onPaletteSourceChange: (PaletteSourceMode) -> Unit,
    onAmoledDarkChange: (Boolean) -> Unit,
    onCalmerMotionChange: (Boolean) -> Unit,
    onReconnect: () -> Unit,
    onRequestReauth: (MachineEntity?) -> Unit,
    onRequestAddMachine: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val useWideRail = adaptiveInfo.windowSizeClass.isWidthAtLeastBreakpoint(
        WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND,
    )

    if (useWideRail) {
        val railState = rememberWideNavigationRailState()
        val coroutineScope = rememberCoroutineScope()
        val isRailExpanded = railState.targetValue == WideNavigationRailValue.Expanded

        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                WideNavigationRail(
                    modifier = Modifier.testTag(StudioDeckTestTags.WIDE_RAIL),
                    state = railState,
                    colors = WideNavigationRailDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    header = {
                        IconButton(
                            onClick = {
                                coroutineScope.launch {
                                    railState.toggle()
                                }
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag(StudioDeckTestTags.RAIL_TOGGLE_BUTTON),
                        ) {
                            Icon(
                                imageVector = if (isRailExpanded) {
                                    Icons.AutoMirrored.Filled.MenuOpen
                                } else {
                                    Icons.Default.Menu
                                },
                                contentDescription = if (isRailExpanded) {
                                    "Collapse navigation rail"
                                } else {
                                    "Expand navigation rail"
                                },
                            )
                        }
                    },
                ) {
                    TopLevelDestination.entries.forEach { destination ->
                        val selected = uiState.currentDestination == destination
                        WideNavigationRailItem(
                            selected = selected,
                            onClick = { onSelectDestination(destination) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) {
                                        destination.selectedIcon
                                    } else {
                                        destination.unselectedIcon
                                    },
                                    contentDescription = destination.label,
                                )
                            },
                            label = {
                                Text(
                                    text = destination.label,
                                    style = if (selected) {
                                        MaterialTheme.typography.labelLargeEmphasized
                                    } else {
                                        MaterialTheme.typography.labelLarge
                                    },
                                )
                            },
                            railExpanded = isRailExpanded,
                            modifier = Modifier.testTag(
                                "${StudioDeckTestTags.NAV_ITEM_PREFIX}${destination.name}",
                            ),
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    WideNavigationRailItem(
                        selected = false,
                        onClick = onOpenAppearanceSheet,
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Appearance & motion",
                            )
                        },
                        label = {
                            Text(
                                text = "Appearance",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        },
                        railExpanded = isRailExpanded,
                        modifier = Modifier.testTag(StudioDeckTestTags.RAIL_APPEARANCE_BUTTON),
                    )
                }

                StudioMainWorkspace(
                    uiState = uiState,
                    outerHorizontalPadding = 24.dp,
                    centerHubTitleSymmetrically = true,
                    onOpenMachineSheet = onOpenMachineSheet,
                    onOpenAgentSwitcher = onOpenAgentSwitcher,
                    onOpenAppearanceSheet = onOpenAppearanceSheet,
                    onReconnect = onReconnect,
                    onRequestReauth = onRequestReauth,
                    onRequestAddMachine = onRequestAddMachine,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        }
    } else {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.surface,
            bottomBar = {
                ShortNavigationBar(
                    modifier = Modifier.testTag(StudioDeckTestTags.SHORT_NAV),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    TopLevelDestination.entries.forEach { destination ->
                        val selected = uiState.currentDestination == destination
                        ShortNavigationBarItem(
                            selected = selected,
                            onClick = { onSelectDestination(destination) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) {
                                        destination.selectedIcon
                                    } else {
                                        destination.unselectedIcon
                                    },
                                    contentDescription = destination.label,
                                )
                            },
                            label = {
                                Text(
                                    text = destination.label,
                                    style = if (selected) {
                                        MaterialTheme.typography.labelMediumEmphasized
                                    } else {
                                        MaterialTheme.typography.labelMedium
                                    },
                                )
                            },
                            modifier = Modifier.testTag(
                                "${StudioDeckTestTags.NAV_ITEM_PREFIX}${destination.name}",
                            ),
                        )
                    }
                }
            },
        ) { innerPadding ->
            StudioMainWorkspace(
                uiState = uiState,
                outerHorizontalPadding = 16.dp,
                centerHubTitleSymmetrically = false,
                onOpenMachineSheet = onOpenMachineSheet,
                onOpenAgentSwitcher = onOpenAgentSwitcher,
                onOpenAppearanceSheet = onOpenAppearanceSheet,
                onReconnect = onReconnect,
                onRequestReauth = onRequestReauth,
                onRequestAddMachine = onRequestAddMachine,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding()),
            )
        }
    }

    if (uiState.isAgentSwitcherOpen) {
        AgentSwitcherSheet(
            machineId = uiState.primaryMachine?.machineId.orEmpty(),
            activeProfileName = uiState.activeProfileName,
            profiles = uiState.profiles,
            preferences = uiState.preferences,
            onSelectAgentProfile = onSelectAgentProfile,
            onThemeModeChange = onThemeModeChange,
            onPaletteSourceChange = onPaletteSourceChange,
            onAmoledDarkChange = onAmoledDarkChange,
            onCalmerMotionChange = onCalmerMotionChange,
            onDismiss = onDismissAgentSwitcher,
        )
    }

    if (uiState.isAppearanceSheetOpen) {
        AppearanceSheet(
            preferences = uiState.preferences,
            onThemeModeChange = onThemeModeChange,
            onPaletteSourceChange = onPaletteSourceChange,
            onAmoledDarkChange = onAmoledDarkChange,
            onCalmerMotionChange = onCalmerMotionChange,
            onDismiss = onDismissAppearanceSheet,
        )
    }

    if (uiState.isMachineSheetOpen) {
        MachineDiagnosticsSheet(
            machines = uiState.machines,
            primaryMachine = uiState.primaryMachine,
            connectionStatus = uiState.connectionStatus,
            onSelectPrimaryMachine = onSelectPrimaryMachine,
            onReconnect = onReconnect,
            onRequestReauth = onRequestReauth,
            onRequestAddMachine = onRequestAddMachine,
            onDismiss = onDismissMachineSheet,
        )
    }
}

@Composable
private fun StudioMainWorkspace(
    uiState: StudioDeckUiState,
    outerHorizontalPadding: Dp,
    centerHubTitleSymmetrically: Boolean,
    onOpenMachineSheet: () -> Unit,
    onOpenAgentSwitcher: () -> Unit,
    onOpenAppearanceSheet: () -> Unit,
    onReconnect: () -> Unit,
    onRequestReauth: (MachineEntity?) -> Unit,
    onRequestAddMachine: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        DetachedStudioTopBar(
            machineName = uiState.primaryMachine?.displayName ?: "No host",
            connectionStatus = uiState.connectionStatus,
            hubTitle = uiState.currentDestination.label,
            activeAgentDisplayName = uiState.activeAgentDisplayName,
            activeAgentShapeId = uiState.activeAgentShapeId,
            centerTitleSymmetrically = centerHubTitleSymmetrically,
            onMachinePillClick = onOpenMachineSheet,
            onAgentAvatarClick = onOpenAgentSwitcher,
            modifier = Modifier.padding(horizontal = outerHorizontalPadding, vertical = 8.dp),
        )

        var lastBannerStatus by remember {
            mutableStateOf<ConnectionStatus>(ConnectionStatus.Disconnected)
        }
        if (uiState.connectionStatus !is ConnectionStatus.Connected) {
            lastBannerStatus = uiState.connectionStatus
        }

        AnimatedVisibility(
            visible = uiState.connectionStatus !is ConnectionStatus.Connected,
            enter = expandVertically(animationSpec = HyloMotion.spatialDefault()) +
                fadeIn(animationSpec = HyloMotion.effectsFast()),
            exit = shrinkVertically(animationSpec = HyloMotion.spatialDefault()) +
                fadeOut(animationSpec = HyloMotion.effectsFast()),
        ) {
            InlineConnectionStatusBanner(
                status = lastBannerStatus,
                onReconnect = onReconnect,
                onSignInAgain = { onRequestReauth(uiState.primaryMachine) },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }

        StudioHubEmptyStage(
            uiState = uiState,
            onOpenAgentSwitcher = onOpenAgentSwitcher,
            onOpenAppearanceSheet = onOpenAppearanceSheet,
            onRequestAddMachine = onRequestAddMachine,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = outerHorizontalPadding),
        )
    }
}

@Composable
private fun DetachedStudioTopBar(
    machineName: String,
    connectionStatus: ConnectionStatus,
    hubTitle: String,
    activeAgentDisplayName: String,
    activeAgentShapeId: us.snakepit.hylo.core.designsystem.component.AgentShapeId,
    centerTitleSymmetrically: Boolean,
    onMachinePillClick: () -> Unit,
    onAgentAvatarClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (centerTitleSymmetrically) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                MachineConnectionPill(
                    machineName = machineName,
                    connectionStatus = connectionStatus,
                    onClick = onMachinePillClick,
                    modifier = Modifier
                        .widthIn(min = HyloMotion.MinimumTouchTarget, max = 160.dp)
                        .testTag(StudioDeckTestTags.MACHINE_CONNECTION_PILL),
                )
            }

            Text(
                text = hubTitle,
                modifier = Modifier.testTag(StudioDeckTestTags.HUB_TITLE),
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterEnd,
            ) {
                AgentPolygonAvatar(
                    shapeId = activeAgentShapeId,
                    contentDescription = "Active agent: $activeAgentDisplayName. Switch agent",
                    modifier = Modifier.testTag(StudioDeckTestTags.TOP_BAR_AVATAR),
                    monogram = activeAgentDisplayName.take(1).uppercase(),
                    active = false,
                    visualSize = 40.dp,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    onClick = onAgentAvatarClick,
                )
            }
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MachineConnectionPill(
                machineName = machineName,
                connectionStatus = connectionStatus,
                onClick = onMachinePillClick,
                modifier = Modifier
                    .widthIn(min = HyloMotion.MinimumTouchTarget, max = 116.dp)
                    .testTag(StudioDeckTestTags.MACHINE_CONNECTION_PILL),
            )

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = hubTitle,
                    modifier = Modifier.testTag(StudioDeckTestTags.HUB_TITLE),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }

            AgentPolygonAvatar(
                shapeId = activeAgentShapeId,
                contentDescription = "Active agent: $activeAgentDisplayName. Switch agent",
                modifier = Modifier.testTag(StudioDeckTestTags.TOP_BAR_AVATAR),
                monogram = activeAgentDisplayName.take(1).uppercase(),
                active = false,
                visualSize = 40.dp,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = onAgentAvatarClick,
            )
        }
    }
}

@Composable
private fun MachineConnectionPill(
    machineName: String,
    connectionStatus: ConnectionStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val targetDotColor = when (connectionStatus) {
        is ConnectionStatus.Connected -> MaterialTheme.colorScheme.tertiary
        is ConnectionStatus.Connecting,
        is ConnectionStatus.Reconnecting -> MaterialTheme.colorScheme.secondary
        ConnectionStatus.Disconnected,
        is ConnectionStatus.ReauthRequired -> MaterialTheme.colorScheme.error
    }
    val dotColor by animateColorAsState(
        targetValue = targetDotColor,
        animationSpec = HyloMotion.effectsFast(),
        label = "machine_status_dot_color",
    )
    val dotScale by animateFloatAsState(
        targetValue = if (connectionStatus is ConnectionStatus.Connected) 1f else 0.88f,
        animationSpec = HyloMotion.spatialFast(),
        label = "machine_status_dot_scale",
    )
    val statusWord = when (connectionStatus) {
        is ConnectionStatus.Connected -> "connected"
        is ConnectionStatus.Connecting -> "connecting"
        is ConnectionStatus.Reconnecting -> "reconnecting"
        is ConnectionStatus.ReauthRequired -> "re-authentication required"
        ConnectionStatus.Disconnected -> "offline"
    }

    Box(
        modifier = modifier
            .defaultMinSize(
                minWidth = HyloMotion.MinimumTouchTarget,
                minHeight = HyloMotion.MinimumTouchTarget,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = "Gateway host $machineName, $statusWord"
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Surface(
            modifier = Modifier.height(36.dp),
            shape = MaterialTheme.shapes.full,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .graphicsLayer {
                            scaleX = dotScale
                            scaleY = dotScale
                        }
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = machineName,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun InlineConnectionStatusBanner(
    status: ConnectionStatus,
    onReconnect: () -> Unit,
    onSignInAgain: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isReauth = status is ConnectionStatus.ReauthRequired
    val containerColor = when (status) {
        is ConnectionStatus.ReauthRequired -> MaterialTheme.colorScheme.errorContainer
        is ConnectionStatus.Connecting,
        is ConnectionStatus.Reconnecting -> MaterialTheme.colorScheme.secondaryContainer
        ConnectionStatus.Disconnected,
        is ConnectionStatus.Connected -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when (status) {
        is ConnectionStatus.ReauthRequired -> MaterialTheme.colorScheme.onErrorContainer
        is ConnectionStatus.Connecting,
        is ConnectionStatus.Reconnecting -> MaterialTheme.colorScheme.onSecondaryContainer
        ConnectionStatus.Disconnected,
        is ConnectionStatus.Connected -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(StudioDeckTestTags.CONNECTION_BANNER),
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (status is ConnectionStatus.Connecting || status is ConnectionStatus.Reconnecting) {
                HyloLoadingIndicator(
                    modifier = Modifier.size(24.dp),
                    color = contentColor,
                    contentDescription = "Reconnecting gateway",
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                val headline = when (status) {
                    is ConnectionStatus.ReauthRequired -> status.reason.ifBlank {
                        "Session expired. Sign in again."
                    }
                    is ConnectionStatus.Reconnecting -> "Reconnecting (attempt ${status.attempt})"
                    is ConnectionStatus.Connecting -> "Connecting to gateway..."
                    ConnectionStatus.Disconnected -> "Gateway offline"
                    is ConnectionStatus.Connected -> "Connected"
                }
                Text(
                    text = headline,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
                val detail = when (status) {
                    is ConnectionStatus.Reconnecting -> status.lastError
                    ConnectionStatus.Disconnected -> "Cached agents and settings remain available."
                    else -> null
                }
                if (!detail.isNullOrBlank()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            when {
                isReauth -> {
                    Button(
                        onClick = onSignInAgain,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(StudioDeckTestTags.BANNER_REAUTH_BUTTON),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                    ) {
                        Text(
                            text = "Sign in again",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }

                status is ConnectionStatus.Reconnecting || status is ConnectionStatus.Disconnected -> {
                    FilledTonalButton(
                        onClick = onReconnect,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(StudioDeckTestTags.BANNER_RECONNECT_BUTTON),
                    ) {
                        Text(
                            text = "Reconnect",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioHubEmptyStage(
    uiState: StudioDeckUiState,
    onOpenAgentSwitcher: () -> Unit,
    onOpenAppearanceSheet: () -> Unit,
    onRequestAddMachine: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val machineName = uiState.primaryMachine?.displayName ?: "Hermes host"
    val destination = uiState.currentDestination

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
        AgentPolygonAvatar(
            shapeId = destination.emptyHubShape,
            contentDescription = "${destination.label} hub emblem",
            visualSize = 68.dp,
            active = false,
            morphOnActive = false,
            monogram = destination.label.take(1),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )

        when (destination) {
            TopLevelDestination.CHATS -> {
                Text(
                    text = "Ready when you are",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Connected as @${uiState.activeProfileName} on $machineName. Live transcripts arrive in Wave 2.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                FilledTonalButton(
                    onClick = onOpenAgentSwitcher,
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                    shape = MaterialTheme.shapes.full,
                ) {
                    Text(
                        text = "Switch agent",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }

            TopLevelDestination.AGENTS -> {
                val syncedCount = uiState.profiles.size
                Text(
                    text = if (syncedCount == 1) "1 profile synced" else "$syncedCount profiles synced",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Active workspace uses ${uiState.activeAgentDisplayName} (${uiState.activeAgentModelLabel}). Tap to inspect or switch.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                SegmentedListItem(
                    onClick = onOpenAgentSwitcher,
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 64.dp),
                    colors = ListItemDefaults.segmentedColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    leadingContent = {
                        AgentPolygonAvatar(
                            shapeId = uiState.activeAgentShapeId,
                            contentDescription = null,
                            monogram = uiState.activeAgentDisplayName.take(1).uppercase(),
                            active = false,
                            visualSize = 44.dp,
                        )
                    },
                    supportingContent = {
                        Text(
                            text = "@${uiState.activeProfileName} • ${uiState.activeAgentModelLabel}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = HyloMonoFontFamily,
                            ),
                        )
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                        )
                    },
                    content = {
                        Text(
                            text = uiState.activeAgentDisplayName,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                        )
                    },
                )

                FilledTonalButton(
                    onClick = onOpenAgentSwitcher,
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                    shape = MaterialTheme.shapes.full,
                ) {
                    Text(
                        text = "Open switcher",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }

            TopLevelDestination.ROUTINES -> {
                Text(
                    text = "Schedules stand by",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Cron jobs, blueprints, and Kanban pipelines from $machineName unlock in Wave 4.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = "hermes-gateway-v1",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = HyloMonoFontFamily,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            TopLevelDestination.HOST -> {
                Text(
                    text = machineName,
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 18.sp,
                        maxFontSize = 24.sp,
                        stepSize = 2.sp,
                    ),
                )
                Text(
                    text = "Gateway ${uiState.connectionStatusSummary}. Appearance, motion, and host security live here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                val baseUrl = uiState.primaryMachine?.baseUrl
                if (!baseUrl.isNullOrBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.extraSmall,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = baseUrl,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = HyloMonoFontFamily,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    SegmentedListItem(
                        onClick = onOpenAppearanceSheet,
                        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .testTag(StudioDeckTestTags.HOST_APPEARANCE_ROW),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        leadingContent = {
                            Icon(imageVector = Icons.Default.Tune, contentDescription = null)
                        },
                        supportingContent = {
                            Text(
                                text = "Palette source, AMOLED dark plane, and Calmer motion",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                        trailingContent = {
                            Icon(imageVector = Icons.Default.ChevronRight, contentDescription = null)
                        },
                        content = {
                            Text(
                                text = "Appearance & motion",
                                style = MaterialTheme.typography.titleMediumEmphasized,
                            )
                        },
                    )

                    SegmentedListItem(
                        onClick = onRequestAddMachine,
                        shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .testTag(StudioDeckTestTags.HOST_ADD_MACHINE_ROW),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        leadingContent = {
                            Icon(imageVector = Icons.Default.Add, contentDescription = null)
                        },
                        supportingContent = {
                            Text(
                                text = "Pair another Hermes Gateway Webapp host",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                        trailingContent = {
                            Icon(imageVector = Icons.Default.ChevronRight, contentDescription = null)
                        },
                        content = {
                            Text(
                                text = "Add machine",
                                style = MaterialTheme.typography.titleMediumEmphasized,
                            )
                        },
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun MachineDiagnosticsSheet(
    machines: List<MachineEntity>,
    primaryMachine: MachineEntity?,
    connectionStatus: ConnectionStatus,
    onSelectPrimaryMachine: (String) -> Unit,
    onReconnect: () -> Unit,
    onRequestReauth: (MachineEntity?) -> Unit,
    onRequestAddMachine: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Gateway machines",
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                machines.forEachIndexed { index, machine ->
                    val isPrimary = machine.machineId == primaryMachine?.machineId
                    SegmentedListItem(
                        selected = isPrimary,
                        onClick = { onSelectPrimaryMachine(machine.machineId) },
                        shapes = ListItemDefaults.segmentedShapes(
                            index = index,
                            count = machines.size,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 60.dp),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedSupportingContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTrailingContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        supportingContent = {
                            Text(
                                text = machine.baseUrl,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                            )
                        },
                        trailingContent = {
                            if (isPrimary) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Active machine",
                                )
                            }
                        },
                        content = {
                            Text(
                                text = machine.displayName,
                                style = if (isPrimary) {
                                    MaterialTheme.typography.titleMediumEmphasized
                                } else {
                                    MaterialTheme.typography.titleMedium
                                },
                            )
                        },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (connectionStatus is ConnectionStatus.ReauthRequired) {
                    Button(
                        onClick = {
                            onDismiss()
                            onRequestReauth(primaryMachine)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text(
                            text = "Sign in again",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                } else {
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            onReconnect()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text(
                            text = "Reconnect",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }

                FilledTonalButton(
                    onClick = {
                        onDismiss()
                        onRequestAddMachine()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(
                        text = "Add machine",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
