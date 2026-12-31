package com.purrs.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purrs.app.data.PurrsConstants
import com.purrs.app.data.SavedRoom
import com.purrs.app.ui.theme.PurrsThemeTokens
import kotlinx.coroutines.CancellationException

/**
 * Minimal, flat Discord-style left slide-out Room Switcher drawer.
 * Displays all joined 1-on-1 rooms and groups with circular initial avatars,
 * active accent rail highlight, subtle unread dots, and pinned quick actions at the bottom.
 */
@Composable
fun RoomSwitcherDrawer(
    visible: Boolean,
    activeRoomHash: String,
    activeSender: String,
    savedRooms: List<SavedRoom>,
    unreadRoomHashes: Set<String>,
    onDismiss: () -> Unit,
    onRefreshUnread: () -> Unit,
    onSwitchRoom: (SavedRoom) -> Unit,
    onCreateGroup: (groupName: String, secretCode: String, displayName: String) -> Unit,
    onJoinGroup: (secretCode: String, displayName: String) -> Unit,
    onJoinAnotherRoom: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showJoinGroupDialog by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (visible) {
            try {
                onRefreshUnread()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Non-fatal unread room refresh
            }
        }
    }

    BackHandler(enabled = visible) {
        onDismiss()
    }

    val defaultGroupDisplayName = remember(activeSender) {
        if (PurrsConstants.isLegacyTwoUserSender(activeSender)) "" else activeSender
    }

    val directRooms = remember(savedRooms) { savedRooms.filterNot { it.isGroup } }
    val groupRooms = remember(savedRooms) { savedRooms.filter { it.isGroup } }

    Box(modifier = Modifier.fillMaxSize()) {
        // Dimmed backdrop scrim
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = tween(200)),
            exit = fadeOut(animationSpec = tween(170)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.40f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }

        // Left-to-right full-height flat slide-out drawer
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(
                initialOffsetX = { -it },
                animationSpec = tween(220),
            ),
            exit = slideOutHorizontally(
                targetOffsetX = { -it },
                animationSpec = tween(180),
            ),
            modifier = Modifier.align(Alignment.CenterStart),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth(0.80f)
                    .widthIn(max = 304.dp)
                    .fillMaxHeight()
                    .background(colors.surface)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    // Drawer top header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Rooms",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.text,
                            )
                            if (savedRooms.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(colors.surfaceSubtle)
                                        .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = "${savedRooms.size}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = colors.textMuted,
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close rooms",
                                tint = colors.textMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = colors.border)

                    // Scrollable vertical room list
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (savedRooms.isEmpty()) {
                            Text(
                                text = "No rooms joined yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            )
                        } else {
                            if (directRooms.isNotEmpty()) {
                                RoomSectionLabel("Direct")
                                directRooms.forEach { room ->
                                    val isActive = room.roomHash == activeRoomHash
                                    val hasUnread = !isActive && unreadRoomHashes.contains(room.roomHash)
                                    RoomRailItem(
                                        room = room,
                                        isActive = isActive,
                                        hasUnread = hasUnread,
                                        onClick = {
                                            onDismiss()
                                            if (!isActive) {
                                                onSwitchRoom(room)
                                            }
                                        },
                                    )
                                }
                            }

                            if (groupRooms.isNotEmpty()) {
                                if (directRooms.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                }
                                RoomSectionLabel("Groups")
                                groupRooms.forEach { room ->
                                    val isActive = room.roomHash == activeRoomHash
                                    val hasUnread = !isActive && unreadRoomHashes.contains(room.roomHash)
                                    RoomRailItem(
                                        room = room,
                                        isActive = isActive,
                                        hasUnread = hasUnread,
                                        onClick = {
                                            onDismiss()
                                            if (!isActive) {
                                                onSwitchRoom(room)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = colors.border)

                    // Bottom quick actions
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                    ) {
                        RoomQuickActionRow(
                            icon = Icons.Rounded.GroupAdd,
                            label = "Create Group",
                            onClick = { showCreateGroupDialog = true },
                        )
                        RoomQuickActionRow(
                            icon = Icons.Rounded.Groups,
                            label = "Join Group",
                            onClick = { showJoinGroupDialog = true },
                        )
                        RoomQuickActionRow(
                            icon = Icons.Rounded.PersonAdd,
                            label = "Join Another 1-on-1 Room",
                            onClick = {
                                onDismiss()
                                onJoinAnotherRoom()
                            },
                        )
                    }
                }

                // Subtle 1dp right hairline border
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(colors.border),
                )
            }
        }
    }

    if (showCreateGroupDialog) {
        CreateGroupDialog(
            initialDisplayName = defaultGroupDisplayName,
            onDismiss = { showCreateGroupDialog = false },
            onConfirm = { groupName, code, displayName ->
                showCreateGroupDialog = false
                onDismiss()
                onCreateGroup(groupName, code, displayName)
            },
        )
    }

    if (showJoinGroupDialog) {
        JoinGroupDialog(
            initialDisplayName = defaultGroupDisplayName,
            onDismiss = { showJoinGroupDialog = false },
            onConfirm = { code, displayName ->
                showJoinGroupDialog = false
                onDismiss()
                onJoinGroup(code, displayName)
            },
        )
    }
}

@Composable
private fun RoomSectionLabel(label: String) {
    val colors = PurrsThemeTokens.colors
    Text(
        text = label.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
        ),
        color = colors.textMuted,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

@Composable
private fun RoomRailItem(
    room: SavedRoom,
    isActive: Boolean,
    hasUnread: Boolean,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val title = remember(room) {
        when {
            room.isGroup -> room.groupName.ifBlank { "Group" }
            room.partnerLabel.isNotBlank() -> room.partnerLabel
            room.isLegacyRoom -> "Room 1"
            else -> "Room #${room.roomHash.take(6)}"
        }
    }
    val subtitle = remember(room) {
        val who = room.displayName.ifBlank { PurrsConstants.senderInitial(room.sender) }
        if (room.isGroup) "Group · $who" else "1-on-1 · $who"
    }
    val avatarInitials = remember(title, room) {
        roomAvatarInitials(title, room)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 10.dp)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Discord-style left active/unread indicator pill
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(if (isActive) 24.dp else if (hasUnread) 10.dp else 0.dp)
                .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
                .background(if (isActive || hasUnread) colors.accent else Color.Transparent),
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (isActive) colors.iconActiveBg else Color.Transparent)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Simple flat circular initial avatar
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (isActive) colors.accent else colors.surfaceSubtle)
                    .border(
                        BorderStroke(1.dp, if (isActive) colors.accent else colors.borderStrong),
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = avatarInitials,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                    ),
                    color = if (isActive) colors.accentFg else colors.text,
                    maxLines = 1,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (isActive || hasUnread) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (hasUnread) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.accent),
                )
            }
        }
    }
}

@Composable
private fun RoomQuickActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun roomAvatarInitials(title: String, room: SavedRoom): String {
    return try {
        val clean = title.trim()
        if (clean.startsWith("Room #")) {
            return room.roomHash.take(2).uppercase().ifEmpty { "#" }
        }
        if (clean.equals("Room 1", ignoreCase = true)) {
            return "R1"
        }
        val words = clean.split(Regex("\\s+")).filter { it.isNotEmpty() }
        when {
            words.size >= 2 -> "${words[0].first().uppercaseChar()}${words[1].first().uppercaseChar()}"
            words.size == 1 -> words[0].take(2).uppercase()
            else -> "#"
        }
    } catch (_: Throwable) {
        "#"
    }
}
