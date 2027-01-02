package com.purrs.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.purrs.app.data.AppearanceActions
import com.purrs.app.data.BlockedEntry
import com.purrs.app.data.MyRoomSummary
import com.purrs.app.data.SavedRoom
import com.purrs.app.data.StorageMediaActions
import com.purrs.app.ui.components.AppSettingsDialog
import com.purrs.app.ui.components.CreateGroupDialog
import com.purrs.app.ui.components.JoinGroupDialog
import com.purrs.app.ui.components.ReportReasonDialog
import com.purrs.app.ui.theme.PurrsThemeTokens
import com.purrs.app.ui.viewmodel.PurrsUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun RoomsListScreen(
    state: PurrsUiState,
    onRefreshRooms: () -> Unit,
    onOpenSavedRoom: (SavedRoom) -> Unit,
    onUnlockSyncedRoom: (MyRoomSummary, String) -> Unit,
    onClearUnlockRoomError: () -> Unit,
    onLeaveSyncedRoom: (MyRoomSummary) -> Unit,
    onReportSyncedRoom: (MyRoomSummary, String, String) -> Unit,
    onBlockSyncedRoom: (MyRoomSummary, String) -> Unit,
    onUnblockUser: (BlockedEntry) -> Unit,
    onOpenPetFeed: () -> Unit,
    onOpenByCode: () -> Unit,
    onCreateGroup: (groupName: String, secretCode: String, displayName: String) -> Unit,
    onJoinGroup: (secretCode: String, displayName: String) -> Unit,
    onCheckRoomCodeAvailable: suspend (String) -> Boolean?,
    appearanceActions: AppearanceActions,
    storageActions: StorageMediaActions,
    onCheckForUpdates: () -> Unit,
    onSignOut: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val isComfort = state.preferences.isComfortMode
    val handle = state.feedUser?.handle.orEmpty()
    val defaultDisplayName = state.feedUser?.displayName?.ifBlank { handle }.orEmpty()

    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showJoinGroupDialog by remember { mutableStateOf(false) }
    var showAppSettingsDialog by remember { mutableStateOf(false) }
    var roomToUnlock by remember { mutableStateOf<MyRoomSummary?>(null) }
    var roomToLeave by remember { mutableStateOf<MyRoomSummary?>(null) }
    var roomToReport by remember { mutableStateOf<Pair<MyRoomSummary, String>?>(null) }
    var roomToBlock by remember { mutableStateOf<Pair<MyRoomSummary, String>?>(null) }

    LaunchedEffect(Unit) {
        onRefreshRooms()
    }

    val savedByHash = remember(state.savedRooms) {
        state.savedRooms
            .filter { it.roomHash.isNotBlank() && it.secretCode.isNotBlank() }
            .associateBy { it.roomHash.lowercase() }
    }
    val blockedIds = remember(state.blockedUsers) {
        state.blockedUsers.map { it.id.lowercase() }.toSet()
    }
    val visibleRooms = remember(state.myRooms, blockedIds) {
        state.myRooms.filterNot { room ->
            room.codeHash.lowercase() in blockedIds || room.roomCode.lowercase() in blockedIds
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .systemBarsPadding(),
    ) {
        // Flat, matte top header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Purrs",
                    color = colors.text,
                    fontSize = if (isComfort) 22.sp else 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (handle.isNotBlank()) {
                    Text(
                        text = "@$handle",
                        color = colors.textMuted,
                        fontSize = if (isComfort) 14.sp else 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = onOpenPetFeed,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Pets,
                        contentDescription = "Pet Feed",
                        tint = colors.text,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onRefreshRooms,
                    enabled = !state.isLoadingMyRooms,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh rooms",
                        tint = colors.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = { showAppSettingsDialog = true },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "App settings",
                        tint = colors.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // 1dp hairline divider
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.border),
        )

        // Action buttons row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RoomsActionButton(
                label = "Create Room",
                icon = Icons.Rounded.Add,
                onClick = onOpenByCode,
                modifier = Modifier.weight(1f),
            )
            RoomsActionButton(
                label = "Create Group",
                icon = Icons.Rounded.GroupAdd,
                onClick = { showCreateGroupDialog = true },
                modifier = Modifier.weight(1f),
            )
            RoomsActionButton(
                label = "Join with Code",
                icon = Icons.Rounded.Key,
                onClick = onOpenByCode,
                modifier = Modifier.weight(1f),
            )
        }

        // Section label
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Your Rooms",
                color = colors.textMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            if (visibleRooms.isNotEmpty()) {
                Text(
                    text = "${visibleRooms.size}",
                    color = colors.textMuted,
                    fontSize = 12.sp,
                )
            }
        }

        // Inline fetch error banner (if any)
        val roomsError = state.myRoomsError
        if (!roomsError.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .border(BorderStroke(1.dp, colors.error.copy(alpha = 0.5f)), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = roomsError,
                    color = colors.error,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Retry",
                    color = colors.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onRefreshRooms)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        // Pull-to-refresh synced rooms list
        PullToRefreshBox(
            isRefreshing = state.isLoadingMyRooms,
            onRefresh = onRefreshRooms,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (state.isLoadingMyRooms && visibleRooms.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = colors.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(26.dp),
                    )
                }
            } else if (visibleRooms.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surface)
                            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(12.dp))
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "No rooms yet",
                            color = colors.text,
                            fontSize = if (isComfort) 17.sp else 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Create a room, create a group, or join one with a code above.",
                            color = colors.textMuted,
                            fontSize = if (isComfort) 14.sp else 13.sp,
                            lineHeight = 19.sp,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = visibleRooms,
                        key = { it.codeHash.ifBlank { it.roomId.ifBlank { it.roomCode } } },
                    ) { room ->
                        val hashKey = room.codeHash.lowercase()
                        val codeKey = room.roomCode.lowercase()
                        val savedMatch = savedByHash[hashKey] ?: savedByHash[codeKey]
                        val unread = savedMatch?.roomHash?.let { state.unreadRoomCounts[it] } ?: 0
                        val roomTitle = if (room.isGroup) {
                            room.groupName.ifBlank { savedMatch?.groupName.orEmpty().ifBlank { "Group" } }
                        } else {
                            savedMatch?.partnerLabel?.ifBlank { null }
                                ?: "1-on-1 Room #${room.codeHash.take(6)}"
                        }
                        SyncedRoomCard(
                            room = room,
                            savedMatch = savedMatch,
                            unreadCount = unread,
                            isComfort = isComfort,
                            onClick = {
                                if (savedMatch != null && savedMatch.secretCode.isNotBlank()) {
                                    onOpenSavedRoom(savedMatch)
                                } else {
                                    onClearUnlockRoomError()
                                    roomToUnlock = room
                                }
                            },
                            onRequestReport = {
                                roomToReport = room to roomTitle
                            },
                            onRequestBlock = {
                                roomToBlock = room to roomTitle
                            },
                            onRequestLeave = {
                                roomToLeave = room
                            },
                        )
                    }
                }
            }
        }
    }

    if (showCreateGroupDialog) {
        CreateGroupDialog(
            initialDisplayName = defaultDisplayName,
            onCheckRoomCodeAvailable = onCheckRoomCodeAvailable,
            isSubmitting = state.isGroupActionLoading,
            submitError = state.groupActionError,
            successNonce = state.groupActionSuccessNonce,
            onDismiss = { showCreateGroupDialog = false },
            onSuccess = { showCreateGroupDialog = false },
            onConfirm = { groupName, secretCode, displayName ->
                onCreateGroup(groupName, secretCode, displayName)
            },
        )
    }

    if (showJoinGroupDialog) {
        JoinGroupDialog(
            initialDisplayName = defaultDisplayName,
            isSubmitting = state.isGroupActionLoading,
            submitError = state.groupActionError,
            successNonce = state.groupActionSuccessNonce,
            onDismiss = { showJoinGroupDialog = false },
            onSuccess = { showJoinGroupDialog = false },
            onConfirm = { secretCode, displayName ->
                onJoinGroup(secretCode, displayName)
            },
        )
    }

    val pendingUnlock = roomToUnlock
    if (pendingUnlock != null) {
        UnlockSyncedRoomDialog(
            room = pendingUnlock,
            isSubmitting = state.isUnlockingMyRoom,
            submitError = state.unlockMyRoomError,
            successNonce = state.unlockMyRoomSuccessNonce,
            onDismiss = {
                if (!state.isUnlockingMyRoom) {
                    onClearUnlockRoomError()
                    roomToUnlock = null
                }
            },
            onSuccess = {
                roomToUnlock = null
            },
            onConfirm = { secretCode ->
                onUnlockSyncedRoom(pendingUnlock, secretCode)
            },
        )
    }

    val pendingLeave = roomToLeave
    if (pendingLeave != null) {
        LeaveRoomConfirmDialog(
            room = pendingLeave,
            onDismiss = { roomToLeave = null },
            onConfirm = {
                roomToLeave = null
                onLeaveSyncedRoom(pendingLeave)
            },
        )
    }

    val pendingReport = roomToReport
    if (pendingReport != null) {
        ReportReasonDialog(
            targetLabel = pendingReport.second,
            isGroup = pendingReport.first.isGroup,
            onDismiss = { roomToReport = null },
            onSubmit = { reason ->
                roomToReport = null
                onReportSyncedRoom(pendingReport.first, pendingReport.second, reason)
            },
        )
    }

    val pendingBlock = roomToBlock
    if (pendingBlock != null) {
        BlockUserConfirmDialog(
            label = pendingBlock.second,
            onDismiss = { roomToBlock = null },
            onConfirm = {
                roomToBlock = null
                onBlockSyncedRoom(pendingBlock.first, pendingBlock.second)
            },
        )
    }

    if (showAppSettingsDialog) {
        AppSettingsDialog(
            feedHandle = handle,
            preferences = state.preferences,
            storageActions = storageActions,
            appearanceActions = appearanceActions,
            blockedUsers = state.blockedUsers,
            onUnblockUser = onUnblockUser,
            updateState = state.updateState,
            onCheckForUpdates = {
                showAppSettingsDialog = false
                onCheckForUpdates()
            },
            onSignOut = onSignOut,
            onDismiss = { showAppSettingsDialog = false },
        )
    }
}

@Composable
private fun RoomsActionButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = PurrsThemeTokens.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surface)
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = colors.text,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            color = colors.text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SyncedRoomCard(
    room: MyRoomSummary,
    savedMatch: SavedRoom?,
    unreadCount: Int,
    isComfort: Boolean,
    onClick: () -> Unit,
    onRequestReport: () -> Unit,
    onRequestBlock: () -> Unit,
    onRequestLeave: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    var menuExpanded by remember { mutableStateOf(false) }
    val title = if (room.isGroup) {
        room.groupName.ifBlank { savedMatch?.groupName.orEmpty().ifBlank { "Group" } }
    } else {
        savedMatch?.partnerLabel?.ifBlank { null }
            ?: "1-on-1 Room #${room.codeHash.take(6)}"
    }
    val initial = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "P"
    val isUnlockedLocally = savedMatch != null && savedMatch.secretCode.isNotBlank()
    val onlineDotColor = colors.statusOnline

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { menuExpanded = true },
            )
            .padding(start = 14.dp, end = 6.dp, top = if (isComfort) 14.dp else 12.dp, bottom = if (isComfort) 14.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(if (isComfort) 44.dp else 40.dp)
                .clip(CircleShape)
                .background(colors.surfaceSubtle)
                .border(BorderStroke(1.dp, colors.border), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initial,
                color = colors.text,
                fontSize = if (isComfort) 17.sp else 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                color = colors.text,
                fontSize = if (isComfort) 16.sp else 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val typeLabel = if (room.isGroup) {
                    val count = room.members.size
                    if (count > 0) "Group · $count" else "Group"
                } else {
                    "1-on-1"
                }
                Text(
                    text = typeLabel,
                    color = colors.textMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
                if (room.onlineCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(onlineDotColor),
                        )
                        Text(
                            text = "${room.onlineCount} online",
                            color = colors.textMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    }
                } else if (!isUnlockedLocally) {
                    Text(
                        text = "Enter code to unlock",
                        color = colors.textMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (unreadCount > 0) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.accent)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (unreadCount > 9) "9+" else unreadCount.toString(),
                    color = colors.accentFg,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        } else if (!isUnlockedLocally) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = "Locked on this device",
                tint = colors.textMuted,
                modifier = Modifier.size(16.dp),
            )
        }

        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Room options",
                    tint = colors.textMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = colors.surface,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                border = BorderStroke(1.dp, colors.borderStrong),
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Report",
                            color = colors.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onRequestReport()
                    },
                )
                if (!room.isGroup) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Block",
                                color = colors.error,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRequestBlock()
                        },
                    )
                }
                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (room.isGroup) "Leave group" else "Remove chat",
                            color = colors.error,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onRequestLeave()
                    },
                )
            }
        }
    }
}

@Composable
private fun UnlockSyncedRoomDialog(
    room: MyRoomSummary,
    isSubmitting: Boolean,
    submitError: String?,
    successNonce: Int,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit,
    onConfirm: (secretCode: String) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    var secretCode by remember { mutableStateOf("") }
    var showCode by remember { mutableStateOf(false) }
    var hasSubmitted by remember { mutableStateOf(false) }
    val initialSuccessNonce = remember { successNonce }

    LaunchedEffect(successNonce) {
        if (hasSubmitted && successNonce > initialSuccessNonce) {
            onSuccess()
        }
    }

    val roomTitle = if (room.isGroup) {
        room.groupName.ifBlank { "Group" }
    } else {
        "Room #${room.codeHash.take(6)}"
    }
    val canSubmit = !isSubmitting && secretCode.trim().isNotEmpty()
    val activeError = if (hasSubmitted) submitError else null

    Dialog(onDismissRequest = { if (!isSubmitting) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(14.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Unlock $roomTitle",
                color = colors.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Enter the secret code once on this device to decrypt messages locally.",
                color = colors.textMuted,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceSubtle)
                    .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = secretCode,
                    onValueChange = { secretCode = it },
                    enabled = !isSubmitting,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = colors.text,
                        fontSize = 14.sp,
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    visualTransformation = if (showCode) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (secretCode.isEmpty()) {
                            Text(
                                text = "Secret code",
                                color = colors.textMuted,
                                fontSize = 14.sp,
                            )
                        }
                        inner()
                    },
                )
                IconButton(
                    onClick = { showCode = !showCode },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = if (showCode) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showCode) "Hide code" else "Show code",
                        tint = colors.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (!activeError.isNullOrBlank()) {
                Text(
                    text = activeError,
                    color = colors.error,
                    fontSize = 12.sp,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !isSubmitting, onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "Cancel",
                        color = colors.textMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Button(
                    onClick = {
                        hasSubmitted = true
                        onConfirm(secretCode.trim())
                    },
                    enabled = canSubmit,
                    shape = RoundedCornerShape(10.dp),
                    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.accentFg,
                        disabledContainerColor = colors.surfaceSubtle,
                        disabledContentColor = colors.textMuted,
                    ),
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            color = colors.accentFg,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Text(
                            text = "Unlock",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BlockUserConfirmDialog(
    label: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(14.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Block $label?",
                color = colors.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "This removes the chat from your list and blocks it on this device. You can unblock anytime in App Settings.",
                color = colors.textMuted,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "Cancel",
                        color = colors.textMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Button(
                    onClick = onConfirm,
                    shape = RoundedCornerShape(10.dp),
                    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.error,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(
                        text = "Block",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun LeaveRoomConfirmDialog(
    room: MyRoomSummary,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val title = if (room.isGroup) "Leave this group?" else "Remove this chat from your list?"
    val body = if (room.isGroup) {
        "You will leave this group and remove it from your synced rooms list."
    } else {
        "This removes the chat from your list on this device and your account."
    }
    val actionLabel = if (room.isGroup) "Leave group" else "Remove chat"

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(14.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                color = colors.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = body,
                color = colors.textMuted,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "Cancel",
                        color = colors.textMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Button(
                    onClick = onConfirm,
                    shape = RoundedCornerShape(10.dp),
                    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.error,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(
                        text = actionLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
