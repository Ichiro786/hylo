@file:OptIn(ExperimentalMaterial3Api::class)

package us.snakepit.hylo.ui.host

import androidx.activity.BackEventCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import us.snakepit.hylo.core.database.prefs.ChatStyle
import us.snakepit.hylo.core.database.prefs.UserPreferences
import us.snakepit.hylo.core.designsystem.component.HyloSegmentedCardGroup
import us.snakepit.hylo.core.designsystem.component.HyloSegmentedCardItem
import us.snakepit.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import us.snakepit.hylo.core.designsystem.motion.HyloHapticEvent
import us.snakepit.hylo.core.designsystem.motion.HyloMotion
import us.snakepit.hylo.core.designsystem.motion.rememberHyloHaptics
import us.snakepit.hylo.core.designsystem.shape.HyloShapeTokens

@Composable
internal fun ChatSettingsSubScreen(
    preferences: UserPreferences,
    onAction: (ChatSettingsAction) -> Unit,
    onBack: () -> Unit,
    calmerMotion: Boolean,
    categoryBackEdge: Int,
    categoryBackProgress: Float,
) {
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    val detailScale = if (calmerMotion) 1f else 1f - 0.06f * categoryBackProgress
    val detailCornerDp = if (calmerMotion) 0.dp else (24f * categoryBackProgress).dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                if (!calmerMotion && categoryBackProgress > 0f) {
                    val direction = if (categoryBackEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                    translationX = direction * size.width * 0.08f * categoryBackProgress
                    scaleX = detailScale
                    scaleY = detailScale
                    shape = RoundedCornerShape(detailCornerDp)
                    clip = true
                }
            },
    ) {
        Surface(
            color = colorScheme.surface,
            contentColor = colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(HostControlTestTags.CONFIG_CATEGORY_BACK),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to settings categories",
                        tint = colorScheme.onSurface,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(HyloShapeTokens.Medium)
                        .background(colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Forum,
                        contentDescription = null,
                        tint = colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = "Chat",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Style, streaming, display defaults & links",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag(HostControlTestTags.CHAT_SETTINGS_SCREEN),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 8.dp,
                end = 16.dp,
                bottom = 16.dp + LocalHyloFloatingBarInset.current,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "chat_style_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "CHAT STYLE",
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ChatStylePreviewCard(
                            title = "Standard",
                            selected = preferences.chatStyle == ChatStyle.STANDARD,
                            showAssistantBubbles = false,
                            onClick = {
                                haptics(HyloHapticEvent.TOGGLE_ON)
                                onAction(ChatSettingsAction.SetChatStyle(ChatStyle.STANDARD))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag(HostControlTestTags.CHAT_STYLE_STANDARD_CARD),
                        )
                        ChatStylePreviewCard(
                            title = "Bubbles",
                            selected = preferences.chatStyle == ChatStyle.BUBBLES,
                            showAssistantBubbles = true,
                            onClick = {
                                haptics(HyloHapticEvent.TOGGLE_ON)
                                onAction(ChatSettingsAction.SetChatStyle(ChatStyle.BUBBLES))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag(HostControlTestTags.CHAT_STYLE_BUBBLES_CARD),
                        )
                    }
                    Text(
                        text = "Choose how messages appear in all your conversations.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            item(key = "chat_keyboard_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatSectionLabel("KEYBOARD")
                    HyloSegmentedCardGroup {
                        HyloSegmentedCardItem {
                            ChatSettingsSwitchRow(
                                icon = Icons.Rounded.KeyboardHide,
                                title = "Dismiss keyboard after sending",
                                subtitle = "Off keeps the keyboard ready for your next message.",
                                checked = preferences.dismissKeyboardOnSend,
                                onCheckedChange = { next ->
                                    haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                    onAction(ChatSettingsAction.SetDismissKeyboardOnSend(next))
                                },
                                testTag = HostControlTestTags.CHAT_DISMISS_KEYBOARD_SWITCH,
                            )
                        }
                    }
                }
            }

            item(key = "chat_header_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatSectionLabel("HEADER")
                    HyloSegmentedCardGroup {
                        HyloSegmentedCardItem {
                            ChatSettingsSwitchRow(
                                icon = Icons.Rounded.FolderOpen,
                                title = "Workspace location",
                                subtitle = "Shows the folder each chat works in under the agent's name. Off shows the chat's project, when it has one.",
                                checked = preferences.showWorkspaceLocationInHeader,
                                onCheckedChange = { next ->
                                    haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                    onAction(ChatSettingsAction.SetShowWorkspaceLocationInHeader(next))
                                },
                                testTag = HostControlTestTags.CHAT_WORKSPACE_LOCATION_SWITCH,
                            )
                        }
                    }
                }
            }

            item(key = "chat_replies_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatSectionLabel("REPLIES")
                    HyloSegmentedCardGroup {
                        HyloSegmentedCardItem {
                            ChatSettingsSwitchRow(
                                icon = Icons.AutoMirrored.Rounded.Notes,
                                title = "Stream replies",
                                subtitle = "Shows each reply as Hermes writes it. Off shows the whole reply once it's finished.",
                                checked = preferences.streamReplies,
                                onCheckedChange = { next ->
                                    haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                    onAction(ChatSettingsAction.SetStreamReplies(next))
                                },
                                testTag = HostControlTestTags.CHAT_STREAM_REPLIES_SWITCH,
                            )
                        }
                    }
                }
            }

            item(key = "chat_in_new_chats_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatSectionLabel(
                        title = "IN NEW CHATS",
                        icon = Icons.Rounded.Visibility,
                    )
                    HyloSegmentedCardGroup {
                        HyloSegmentedCardItem {
                            ChatSettingsSwitchRow(
                                icon = Icons.Rounded.Build,
                                title = "Tool calls",
                                subtitle = "Shows the tools Hermes uses between messages.",
                                checked = preferences.defaultShowToolCalls,
                                onCheckedChange = { next ->
                                    haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                    onAction(ChatSettingsAction.SetDefaultShowToolCalls(next))
                                },
                                testTag = HostControlTestTags.CHAT_DEFAULT_TOOLS_SWITCH,
                            )
                        }
                        HyloSegmentedCardItem {
                            ChatSettingsSwitchRow(
                                icon = Icons.Rounded.Psychology,
                                title = "Thinking",
                                subtitle = "Shows the model's reasoning before it answers, when provided.",
                                checked = preferences.defaultShowThinking,
                                onCheckedChange = { next ->
                                    haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                    onAction(ChatSettingsAction.SetDefaultShowThinking(next))
                                },
                                testTag = HostControlTestTags.CHAT_DEFAULT_THINKING_SWITCH,
                            )
                        }
                        HyloSegmentedCardItem {
                            ChatSettingsSwitchRow(
                                icon = Icons.Rounded.UnfoldLess,
                                title = "Fold finished turns",
                                subtitle = "Collapses tool calls and thinking into one row once Hermes has answered.",
                                checked = preferences.defaultFoldFinishedTurns,
                                onCheckedChange = { next ->
                                    haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                    onAction(ChatSettingsAction.SetDefaultFoldFinishedTurns(next))
                                },
                                testTag = HostControlTestTags.CHAT_DEFAULT_FOLD_SWITCH,
                            )
                        }
                        HyloSegmentedCardItem {
                            ChatSettingsSwitchRow(
                                icon = Icons.Rounded.Link,
                                title = "Link previews",
                                subtitle = "Shows a preview card for each web page a reply links to.",
                                checked = preferences.linkPreviewsEnabled,
                                onCheckedChange = { next ->
                                    haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                    onAction(ChatSettingsAction.SetDefaultLinkPreviews(next))
                                },
                                testTag = HostControlTestTags.CHAT_DEFAULT_LINKS_SWITCH,
                            )
                        }
                        HyloSegmentedCardItem {
                            ChatSettingsSwitchRow(
                                icon = Icons.Rounded.AutoAwesome,
                                title = "Memory updates",
                                subtitle = "Shows a note when Hermes updates its memory or skills after a turn.",
                                checked = preferences.defaultShowMemoryUpdates,
                                onCheckedChange = { next ->
                                    haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                    onAction(ChatSettingsAction.SetDefaultShowMemoryUpdates(next))
                                },
                                testTag = HostControlTestTags.CHAT_DEFAULT_MEMORY_SWITCH,
                            )
                        }
                    }
                    Text(
                        text = "Each chat can change these in its own settings. Chats you already changed keep their choice.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            item(key = "chat_links_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatSectionLabel("LINKS")
                    HyloSegmentedCardGroup {
                        HyloSegmentedCardItem {
                            ChatSettingsSwitchRow(
                                icon = Icons.Rounded.OpenInBrowser,
                                title = "Open links in Hylo",
                                subtitle = "Off opens web pages in your default browser.",
                                checked = preferences.openLinksInApp,
                                onCheckedChange = { next ->
                                    haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                    onAction(ChatSettingsAction.SetOpenLinksInApp(next))
                                },
                                testTag = HostControlTestTags.CHAT_OPEN_LINKS_IN_APP_SWITCH,
                            )
                        }
                    }
                }
            }

            item(key = "chat_activity_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatSectionLabel("ACTIVITY")
                    HyloSegmentedCardGroup {
                        HyloSegmentedCardItem {
                            ChatSettingsSwitchRow(
                                icon = Icons.Rounded.AutoAwesome,
                                title = "Activity emoji",
                                subtitle = "Show an emoji in a group chat's header for what its agents are doing.",
                                checked = preferences.showRoomActivityEmoji,
                                onCheckedChange = { next ->
                                    haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                    onAction(ChatSettingsAction.SetShowRoomActivityEmoji(next))
                                },
                                testTag = HostControlTestTags.CHAT_ROOM_ACTIVITY_EMOJI_SWITCH,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatSectionLabel(
    title: String,
    icon: ImageVector? = null,
) {
    Row(
        modifier = Modifier.padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun ChatStylePreviewCard(
    title: String,
    selected: Boolean,
    showAssistantBubbles: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val borderColor = if (selected) colorScheme.primary else colorScheme.outlineVariant
    val containerColor = if (selected) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainerLow

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PreviewAssistantMessageLine(
                        text = "Your day is all planned.",
                        asBubble = showAssistantBubbles,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Surface(
                            shape = HyloShapeTokens.Full,
                            color = colorScheme.surfaceContainerHighest,
                        ) {
                            Text(
                                text = "Sounds good!",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                maxLines = 1,
                            )
                        }
                    }
                    PreviewAssistantMessageLine(
                        text = "I'll take care of it.",
                        asBubble = showAssistantBubbles,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = colorScheme.onSurface,
                )
                Icon(
                    imageVector = if (selected) {
                        Icons.Rounded.CheckCircle
                    } else {
                        Icons.Rounded.RadioButtonUnchecked
                    },
                    contentDescription = if (selected) "$title selected" else "$title not selected",
                    tint = if (selected) colorScheme.primary else colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun PreviewAssistantMessageLine(
    text: String,
    asBubble: Boolean,
) {
    val colorScheme = MaterialTheme.colorScheme
    if (asBubble) {
        Surface(
            shape = HyloShapeTokens.Medium,
            color = colorScheme.surfaceContainerLow,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ChatSettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .semantics {
                contentDescription = title
            }
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(HyloShapeTokens.Medium)
                .background(colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
        )
    }
}
