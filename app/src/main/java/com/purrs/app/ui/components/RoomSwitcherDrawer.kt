package com.purrs.app.ui.components

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purrs.app.data.PurrsConstants
import com.purrs.app.data.RoomSwitcherActions
import com.purrs.app.data.SavedRoom
import com.purrs.app.ui.theme.PurrsThemeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Minimal, flat Discord-style left slide-out Room Switcher drawer.
 * Only composed when opened (zero layout/measurement overhead on initial ChatScreen entry).
 * Gracefully falls back to the single active room if saved room list loading/mapping fails.
 */
@Composable
fun RoomSwitcherDrawer(
    activeRoomHash: String,
    activeSecretCode: String,
    activeSender: String,
    activeDisplayName: String,
    isActiveRoomGroup: Boolean,
    activeGroupName: String,
    savedRooms: List<SavedRoom>,
    unreadRoomCounts: Map<String, Int>,
    roomActions: RoomSwitcherActions,
    isGroupActionLoading: Boolean = false,
    groupActionError: String? = null,
    groupActionSuccessNonce: Int = 0,
    onShowToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val clipboard = LocalClipboardManager.current
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showJoinGroupDialog by remember { mutableStateOf(false) }
    var copiedRoomHash by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(copiedRoomHash) {
        if (copiedRoomHash != null) {
            try {
                delay(1500L)
                copiedRoomHash = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                copiedRoomHash = null
            }
        }
    }

    LaunchedEffect(activeRoomHash) {
        try {
            roomActions.onRefreshRoomUnread()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Non-fatal unread room refresh
        }
    }

    BackHandler(enabled = true) {
        onDismiss()
    }

    val defaultGroupDisplayName = remember(activeSender, activeDisplayName) {
        try {
            when {
                activeDisplayName.isNotBlank() -> activeDisplayName.trim()
                PurrsConstants.isLegacyTwoUserSender(activeSender) -> ""
                else -> activeSender.trim()
            }
        } catch (_: Throwable) {
            ""
        }
    }

    // Safely resolve joined rooms with automatic fallback to the single active room
    val resolvedRooms = remember(
        savedRooms,
        activeRoomHash,
        activeSecretCode,
        activeSender,
        activeDisplayName,
        isActiveRoomGroup,
        activeGroupName,
    ) {
        try {
            val cleaned = savedRooms.filter { it.roomHash.isNotBlank() }
            if (cleaned.any { it.roomHash == activeRoomHash } || activeRoomHash.isBlank()) {
                cleaned
            } else {
                val fallbackActive = SavedRoom(
                    secretCode = activeSecretCode,
                    roomHash = activeRoomHash,
                    sender = activeSender.ifBlank { "me" },
                    displayName = activeDisplayName,
                    isLegacyRoom = !isActiveRoomGroup && PurrsConstants.isLegacyTwoUserSender(activeSender),
                    isGroup = isActiveRoomGroup,
                    groupName = activeGroupName,
                )
                listOf(fallbackActive) + cleaned
            }
        } catch (_: Throwable) {
            if (activeRoomHash.isNotBlank()) {
                listOf(
                    SavedRoom(
                        secretCode = activeSecretCode,
                        roomHash = activeRoomHash,
                        sender = activeSender.ifBlank { "me" },
                        displayName = activeDisplayName,
                        isLegacyRoom = !isActiveRoomGroup && PurrsConstants.isLegacyTwoUserSender(activeSender),
                        isGroup = isActiveRoomGroup,
                        groupName = activeGroupName,
                    )
                )
            } else {
                emptyList()
            }
        }
    }

    val directRooms = remember(resolvedRooms) {
        try {
            resolvedRooms.filterNot { it.isGroup }
        } catch (_: Throwable) {
            emptyList()
        }
    }
    val groupRooms = remember(resolvedRooms) {
        try {
            resolvedRooms.filter { it.isGroup }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Dimmed backdrop scrim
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

        // Flat constraint-safe left drawer panel
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(0.80f)
                .widthIn(min = 240.dp, max = 304.dp)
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
                        if (resolvedRooms.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.surfaceSubtle)
                                    .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = "${resolvedRooms.size}",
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
                    if (resolvedRooms.isEmpty()) {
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
                                val unreadCount = if (isActive) 0 else (unreadRoomCounts[room.roomHash] ?: 0).coerceAtLeast(0)
                                RoomRailItem(
                                    room = room,
                                    isActive = isActive,
                                    unreadCount = unreadCount,
                                    isCopied = copiedRoomHash == room.roomHash,
                                    onCopyRoomCode = {
                                        try {
                                            val codeToCopy = room.secretCode.trim()
                                                .ifEmpty { if (isActive) activeSecretCode.trim() else "" }
                                                .ifEmpty { "#${room.roomHash.take(6)}" }
                                            if (codeToCopy.isNotEmpty()) {
                                                clipboard.setText(AnnotatedString(codeToCopy))
                                                copiedRoomHash = room.roomHash
                                                onShowToast("Room code copied")
                                            }
                                        } catch (_: Throwable) {
                                            // Safe guard
                                        }
                                    },
                                    onClick = {
                                        // Safe no-op when tapping the already-active room: just close drawer cleanly
                                        if (isActive) {
                                            onDismiss()
                                        } else {
                                            onDismiss()
                                            if (room.secretCode.isNotBlank()) {
                                                roomActions.onSwitchRoom(room)
                                            }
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
                                val unreadCount = if (isActive) 0 else (unreadRoomCounts[room.roomHash] ?: 0).coerceAtLeast(0)
                                RoomRailItem(
                                    room = room,
                                    isActive = isActive,
                                    unreadCount = unreadCount,
                                    isCopied = copiedRoomHash == room.roomHash,
                                    onCopyRoomCode = {
                                        try {
                                            val codeToCopy = room.secretCode.trim()
                                                .ifEmpty { if (isActive) activeSecretCode.trim() else "" }
                                                .ifEmpty { "#${room.roomHash.take(6)}" }
                                            if (codeToCopy.isNotEmpty()) {
                                                clipboard.setText(AnnotatedString(codeToCopy))
                                                copiedRoomHash = room.roomHash
                                                onShowToast("Group code copied")
                                            }
                                        } catch (_: Throwable) {
                                            // Safe guard
                                        }
                                    },
                                    onClick = {
                                        // Safe no-op when tapping the already-active room: just close drawer cleanly
                                        if (isActive) {
                                            onDismiss()
                                        } else {
                                            onDismiss()
                                            if (room.secretCode.isNotBlank()) {
                                                roomActions.onSwitchRoom(room)
                                            }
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
                            roomActions.onJoinAnotherRoom()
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

    if (showCreateGroupDialog) {
        CreateGroupDialog(
            initialDisplayName = defaultGroupDisplayName,
            onCheckRoomCodeAvailable = roomActions.onCheckRoomCodeAvailable,
            isSubmitting = isGroupActionLoading,
            submitError = groupActionError,
            successNonce = groupActionSuccessNonce,
            onDismiss = { showCreateGroupDialog = false },
            onSuccess = {
                showCreateGroupDialog = false
                onDismiss()
            },
            onConfirm = { groupName, code, displayName ->
                roomActions.onCreateGroup(groupName, code, displayName)
            },
        )
    }

    if (showJoinGroupDialog) {
        JoinGroupDialog(
            initialDisplayName = defaultGroupDisplayName,
            isSubmitting = isGroupActionLoading,
            submitError = groupActionError,
            successNonce = groupActionSuccessNonce,
            onDismiss = { showJoinGroupDialog = false },
            onSuccess = {
                showJoinGroupDialog = false
                onDismiss()
            },
            onConfirm = { code, displayName ->
                roomActions.onJoinGroup(code, displayName)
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
    unreadCount: Int,
    isCopied: Boolean,
    onCopyRoomCode: () -> Unit,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val hasUnread = !isActive && unreadCount > 0
    val shortCodeTag = remember(room.roomHash) {
        val short = room.roomHash.take(6)
        if (short.isNotEmpty()) "#$short" else ""
    }
    val title = remember(room, shortCodeTag) {
        try {
            when {
                room.isGroup -> room.groupName.trim().ifEmpty { "Group" }
                room.partnerLabel.isNotBlank() -> room.partnerLabel.trim()
                room.isLegacyRoom -> "Room 1"
                shortCodeTag.isNotEmpty() -> "Room $shortCodeTag"
                else -> "Room"
            }
        } catch (_: Throwable) {
            "Room"
        }
    }
    val subtitle = remember(room, shortCodeTag, title) {
        try {
            val who = room.displayName.trim().ifEmpty { PurrsConstants.senderInitial(room.sender) }
            val kind = if (room.isGroup) "Group" else "1-on-1"
            if (shortCodeTag.isNotEmpty() && !title.contains(shortCodeTag)) {
                "$kind · $shortCodeTag"
            } else {
                "$kind · $who"
            }
        } catch (_: Throwable) {
            if (room.isGroup) "Group" else "1-on-1"
        }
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
                .height(if (isActive) 24.dp else if (hasUnread) 10.dp else 1.dp)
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
                val badgeText = if (unreadCount > 9) "9+" else "$unreadCount"
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 20.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.accent)
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.accentFg,
                        maxLines = 1,
                    )
                }
            }

            if (room.roomHash.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .clickable(onClick = onCopyRoomCode),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = "Copy room code",
                        tint = if (isCopied) colors.accent else colors.textMuted,
                        modifier = Modifier.size(14.dp),
                    )
                }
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
        if (clean.isEmpty()) return "#"
        if (clean.startsWith("Room #")) {
            return room.roomHash.take(2).uppercase().ifEmpty { "#" }
        }
        if (clean.equals("Room 1", ignoreCase = true)) {
            return "R1"
        }
        val words = clean.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val firstWord = words.getOrNull(0).orEmpty()
        val secondWord = words.getOrNull(1).orEmpty()
        val c1 = firstWord.firstOrNull()?.uppercaseChar()
        val c2 = secondWord.firstOrNull()?.uppercaseChar()
        when {
            c1 != null && c2 != null -> "$c1$c2"
            firstWord.isNotEmpty() -> firstWord.take(2).uppercase()
            else -> "#"
        }
    } catch (_: Throwable) {
        "#"
    }
}
