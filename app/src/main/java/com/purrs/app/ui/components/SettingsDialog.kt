package com.purrs.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.purrs.app.BuildConfig
import com.purrs.app.data.ExperienceMode
import com.purrs.app.data.GroupMember
import com.purrs.app.data.PurrsAccent
import com.purrs.app.data.PurrsConstants
import com.purrs.app.data.SavedRoom
import com.purrs.app.data.UserPreferences
import com.purrs.app.ui.theme.PurrsThemeTokens
import com.purrs.app.update.UpdateState

@Composable
fun SettingsDialog(
    preferences: UserPreferences,
    deviceUserId: String,
    activeSender: String,
    activeRoomHash: String,
    activeSecretCode: String,
    savedRooms: List<SavedRoom>,
    isCurrentRoomGroup: Boolean,
    currentGroupName: String,
    currentGroupCreatorId: String,
    isCurrentUserGroupCreator: Boolean,
    currentGroupMembers: List<GroupMember>,
    serverRoomId: String,
    roomHashPrefix: String,
    codeLength: Int,
    connectionStatus: String,
    lastSyncSummary: String,
    lastSyncError: String?,
    updateState: UpdateState,
    onDismiss: () -> Unit,
    onSelectExperienceMode: (ExperienceMode) -> Unit,
    onSetDarkMode: (Boolean) -> Unit,
    onSetAccent: (PurrsAccent) -> Unit,
    onSetCompactMode: (Boolean) -> Unit,
    onSetLargeText: (Boolean) -> Unit,
    onSwitchRoom: (SavedRoom) -> Unit,
    onJoinAnotherRoom: () -> Unit,
    onCreateGroup: (groupName: String, secretCode: String, displayName: String) -> Unit,
    onJoinGroup: (secretCode: String, displayName: String) -> Unit,
    onRemoveGroupMember: (GroupMember) -> Unit,
    onDeleteGroup: () -> Unit,
    onExitGroup: () -> Unit,
    onReconnectAndSync: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onShowToast: (String) -> Unit,
    onLogout: () -> Unit,
    onPanicExit: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val clipboard = LocalClipboardManager.current

    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showJoinGroupDialog by remember { mutableStateOf(false) }
    var confirmRemoveMember by remember { mutableStateOf<GroupMember?>(null) }
    var confirmDeleteGroup by remember { mutableStateOf(false) }
    var confirmExitGroup by remember { mutableStateOf(false) }
    var revealGroupCode by remember { mutableStateOf(false) }

    val defaultGroupDisplayName = remember(activeSender) {
        if (PurrsConstants.isLegacyTwoUserSender(activeSender)) "" else activeSender
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(14.dp))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ---------- Group Info & Controls (only shown when inside a Group) ----------
            if (isCurrentRoomGroup) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Group Info",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textMuted,
                    )
                    if (isCurrentUserGroupCreator) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.iconActiveBg)
                                .border(BorderStroke(1.dp, colors.accent), RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "Creator",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.accent,
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surfaceSubtle)
                        .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = currentGroupName.ifEmpty { "Group Chat" },
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                    )

                    // Group Secret Code + Quick Copy
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Secret Code",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                            )
                            Text(
                                text = if (revealGroupCode) activeSecretCode.ifEmpty { "—" } else "•".repeat(activeSecretCode.length.coerceIn(6, 14)),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            IconButton(
                                onClick = { revealGroupCode = !revealGroupCode },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = if (revealGroupCode) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (revealGroupCode) "Hide code" else "Show code",
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            FlatChipButton(
                                label = "Copy",
                                primary = false,
                                onClick = {
                                    if (activeSecretCode.isNotEmpty()) {
                                        clipboard.setText(AnnotatedString(activeSecretCode))
                                        onShowToast("Group code copied")
                                    }
                                },
                            )
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = colors.border)

                    // Members List
                    Text(
                        text = "Members (${currentGroupMembers.size})",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textMuted,
                    )

                    if (currentGroupMembers.isEmpty()) {
                        Text(
                            text = PurrsConstants.senderInitial(activeSender),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.text,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            currentGroupMembers.forEach { member ->
                                val isSelf = member.id == deviceUserId || member.name == activeSender
                                val isCreatorRow = currentGroupCreatorId.isNotEmpty() && member.id == currentGroupCreatorId
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(
                                            text = member.name,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontWeight = if (isSelf) FontWeight.SemiBold else FontWeight.Normal,
                                            ),
                                            color = colors.text,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (isSelf) {
                                            Text(
                                                text = "(You)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.textMuted,
                                            )
                                        } else if (isCreatorRow) {
                                            Text(
                                                text = "· Admin",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.accent,
                                            )
                                        }
                                    }

                                    if (isCurrentUserGroupCreator && !isSelf && !isCreatorRow) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .border(BorderStroke(1.dp, colors.error.copy(alpha = 0.6f)), RoundedCornerShape(6.dp))
                                                .clickable { confirmRemoveMember = member }
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                        ) {
                                            Text(
                                                text = "Remove",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.error,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = colors.border)

                    // Exit Group (all members) + Delete Group (creator only)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(8.dp))
                                .clickable { confirmExitGroup = true }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Exit Group",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.text,
                            )
                        }

                        if (isCurrentUserGroupCreator) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.error.copy(alpha = 0.12f))
                                    .border(BorderStroke(1.dp, colors.error), RoundedCornerShape(8.dp))
                                    .clickable { confirmDeleteGroup = true }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Delete Group",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.error,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = colors.border)
            }

            // ---------- Rooms & Groups (Gated inside Settings — Device-Local Only) ----------
            Text(
                text = "Rooms & Groups (This Device)",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted,
            )

            if (savedRooms.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    savedRooms.forEach { room ->
                        val isActive = room.roomHash == activeRoomHash
                        val roomLabel = when {
                            room.isGroup -> "👥 ${room.groupName.ifEmpty { "Group" }} · ${PurrsConstants.senderInitial(room.sender)}"
                            room.isLegacyRoom -> "Room 1 · ${PurrsConstants.senderInitial(room.sender)}"
                            else -> "Room #${room.roomHash.take(6)} · ${PurrsConstants.senderInitial(room.sender)}"
                        }
                        val shape = RoundedCornerShape(8.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(if (isActive) colors.iconActiveBg else colors.surfaceSubtle)
                                .border(
                                    width = 1.dp,
                                    color = if (isActive) colors.accent else colors.border,
                                    shape = shape,
                                )
                                .clickable(enabled = !isActive) {
                                    onDismiss()
                                    onSwitchRoom(room)
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = roomLabel,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = if (isActive) "Active" else "Switch",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isActive) colors.accent else colors.textMuted,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlatChipButton(
                    label = "Create Group",
                    primary = true,
                    onClick = { showCreateGroupDialog = true },
                    modifier = Modifier.weight(1f),
                )
                FlatChipButton(
                    label = "Join Group",
                    primary = false,
                    onClick = { showJoinGroupDialog = true },
                    modifier = Modifier.weight(1f),
                )
            }

            FlatChipButton(
                label = "+ Join Another 1-on-1 Room",
                primary = false,
                onClick = {
                    onDismiss()
                    onJoinAnotherRoom()
                },
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider(thickness = 1.dp, color = colors.border)

            // ---------- Experience & Appearance ----------
            Text(
                text = "Experience & Appearance",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = "Mode", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlatChipButton(
                        label = "Classic",
                        primary = !preferences.isComfortMode,
                        onClick = { onSelectExperienceMode(ExperienceMode.CLASSIC) },
                    )
                    FlatChipButton(
                        label = "Comfort",
                        primary = preferences.isComfortMode,
                        onClick = { onSelectExperienceMode(ExperienceMode.COMFORT) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = "Text Size", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlatChipButton(
                        label = "Normal",
                        primary = !preferences.largeText,
                        onClick = { onSetLargeText(false) },
                    )
                    FlatChipButton(
                        label = "Large",
                        primary = preferences.largeText,
                        onClick = { onSetLargeText(true) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = "Theme", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlatChipButton(
                        label = "Light",
                        primary = !preferences.darkMode,
                        onClick = { onSetDarkMode(false) },
                    )
                    FlatChipButton(
                        label = "Dark",
                        primary = preferences.darkMode,
                        onClick = { onSetDarkMode(true) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = "Accent", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccentSwatch(
                        color = Color(0xFF3D3B37),
                        selected = preferences.accent == PurrsAccent.SLATE,
                        onClick = { onSetAccent(PurrsAccent.SLATE) },
                    )
                    AccentSwatch(
                        color = Color(0xFF4D6B57),
                        selected = preferences.accent == PurrsAccent.SAGE,
                        onClick = { onSetAccent(PurrsAccent.SAGE) },
                    )
                    AccentSwatch(
                        color = Color(0xFF7F545D),
                        selected = preferences.accent == PurrsAccent.ROSE,
                        onClick = { onSetAccent(PurrsAccent.ROSE) },
                    )
                    AccentSwatch(
                        color = Color(0xFF61577A),
                        selected = preferences.accent == PurrsAccent.LAVENDER,
                        onClick = { onSetAccent(PurrsAccent.LAVENDER) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = "Spacing", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlatChipButton(
                        label = "Cozy",
                        primary = !preferences.compactMode,
                        onClick = { onSetCompactMode(false) },
                    )
                    FlatChipButton(
                        label = "Compact",
                        primary = preferences.compactMode,
                        onClick = { onSetCompactMode(true) },
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colors.border)

            Text(
                text = "Connection & Diagnostics",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surfaceSubtle)
                    .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                DiagnosticLine(label = "Server", value = BuildConfig.PURRS_BASE_URL)
                DiagnosticLine(
                    label = "Role",
                    value = "${PurrsConstants.senderInitial(activeSender)} ($activeSender) · $connectionStatus",
                )
                DiagnosticLine(
                    label = "room_id",
                    value = serverRoomId.ifEmpty { "—" },
                    mono = true,
                )
                DiagnosticLine(
                    label = "codeHash",
                    value = "${roomHashPrefix.ifEmpty { "—" }}… (code len=$codeLength)",
                    mono = true,
                )
                DiagnosticLine(label = "Last sync", value = lastSyncSummary)
                DiagnosticLine(
                    label = "Last error",
                    value = lastSyncError ?: "None",
                    isError = lastSyncError != null,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlatChipButton(
                    label = "Copy Info",
                    primary = false,
                    onClick = {
                        val summary = buildString {
                            appendLine("server=${BuildConfig.PURRS_BASE_URL}")
                            appendLine("role=${PurrsConstants.senderInitial(activeSender)} ($activeSender)")
                            appendLine("status=$connectionStatus")
                            appendLine("room_id=${serverRoomId.ifEmpty { "none" }}")
                            appendLine("codeHash=${roomHashPrefix}… (len=$codeLength)")
                            appendLine("lastSync=$lastSyncSummary")
                            append("lastError=${lastSyncError ?: "none"}")
                        }
                        clipboard.setText(AnnotatedString(summary))
                        onShowToast("Diagnostics copied")
                    },
                    modifier = Modifier.weight(1f),
                )
                FlatChipButton(
                    label = "Sync Now",
                    primary = true,
                    onClick = {
                        onDismiss()
                        onReconnectAndSync()
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            HorizontalDivider(thickness = 1.dp, color = colors.border)

            Text(
                text = "App Update",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
                val updateLabel = when (updateState) {
                    is UpdateState.Checking -> "Checking…"
                    is UpdateState.Downloading -> "Downloading…"
                    is UpdateState.Available -> "Update v${updateState.info.versionName}"
                    is UpdateState.ReadyToInstall -> "Install v${updateState.info.versionName}"
                    else -> "Check for Updates"
                }
                FlatChipButton(
                    label = updateLabel,
                    primary = updateState is UpdateState.Available || updateState is UpdateState.ReadyToInstall,
                    onClick = {
                        onDismiss()
                        onCheckForUpdates()
                    },
                )
            }

            HorizontalDivider(thickness = 1.dp, color = colors.border)

            Text(
                text = "Security",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .border(BorderStroke(1.dp, colors.error.copy(alpha = 0.5f)), RoundedCornerShape(8.dp))
                    .clickable {
                        onDismiss()
                        onLogout()
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Log Out (Forget Room)",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.error,
                )
            }

            if (preferences.isComfortMode) {
                Text(
                    text = "Double-tap \"Purrs\" panic exit is disabled in Comfort mode to prevent accidental lockouts.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.error.copy(alpha = 0.10f))
                        .border(BorderStroke(1.dp, colors.error), RoundedCornerShape(8.dp))
                        .clickable {
                            onDismiss()
                            onPanicExit()
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Panic Exit (Wipe & Close)",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.error,
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
        }
    }

    // ---------- Create Group Dialog ----------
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

    // ---------- Join Group Dialog ----------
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

    // ---------- Confirmation Dialogs ----------
    confirmRemoveMember?.let { member ->
        AlertDialog(
            onDismissRequest = { confirmRemoveMember = null },
            containerColor = colors.surface,
            title = {
                Text(
                    text = "Remove ${member.name}?",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
            },
            text = {
                Text(
                    text = "${member.name} will be disconnected immediately and blocked from rejoining this group.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRemoveMember = null
                        onRemoveGroupMember(member)
                    },
                ) {
                    Text("Remove", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveMember = null }) {
                    Text("Cancel", color = colors.textMuted)
                }
            },
        )
    }

    if (confirmDeleteGroup) {
        AlertDialog(
            onDismissRequest = { confirmDeleteGroup = false },
            containerColor = colors.surface,
            title = {
                Text(
                    text = "Delete \"${currentGroupName.ifEmpty { "Group" }}\"?",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
            },
            text = {
                Text(
                    text = "This permanently deletes all group messages and pins for everyone and removes all members.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeleteGroup = false
                        onDismiss()
                        onDeleteGroup()
                    },
                ) {
                    Text("Delete", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteGroup = false }) {
                    Text("Cancel", color = colors.textMuted)
                }
            },
        )
    }

    if (confirmExitGroup) {
        AlertDialog(
            onDismissRequest = { confirmExitGroup = false },
            containerColor = colors.surface,
            title = {
                Text(
                    text = "Exit \"${currentGroupName.ifEmpty { "Group" }}\"?",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
            },
            text = {
                Text(
                    text = "You will leave this group, remove it from your device, and return to your previous chat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmExitGroup = false
                        onDismiss()
                        onExitGroup()
                    },
                ) {
                    Text("Exit", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmExitGroup = false }) {
                    Text("Cancel", color = colors.textMuted)
                }
            },
        )
    }
}

@Composable
private fun CreateGroupDialog(
    initialDisplayName: String,
    onDismiss: () -> Unit,
    onConfirm: (groupName: String, secretCode: String, displayName: String) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    var groupName by remember { mutableStateOf("") }
    var secretCode by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf(initialDisplayName) }
    var showCode by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(14.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Create Group",
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )

            SettingsInputField(
                label = "Group Name",
                value = groupName,
                placeholder = "e.g. Family Chat",
                onValueChange = { groupName = it.take(64) },
            )

            SettingsInputField(
                label = "Group Secret Code",
                value = secretCode,
                placeholder = "Choose a private group code",
                onValueChange = { secretCode = it },
                isSecret = !showCode,
                trailing = {
                    IconButton(
                        onClick = { showCode = !showCode },
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = if (showCode) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showCode) "Hide code" else "Show code",
                            tint = colors.textMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                },
            )

            SettingsInputField(
                label = "Your Display Name",
                value = displayName,
                placeholder = "e.g. Nawshin, Mom, Dad",
                onValueChange = { displayName = it.take(32) },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlatChipButton(
                    label = "Cancel",
                    primary = false,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                FlatChipButton(
                    label = "Create",
                    primary = true,
                    onClick = {
                        if (groupName.isNotBlank() && secretCode.isNotBlank() && displayName.isNotBlank()) {
                            onConfirm(groupName, secretCode, displayName)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun JoinGroupDialog(
    initialDisplayName: String,
    onDismiss: () -> Unit,
    onConfirm: (secretCode: String, displayName: String) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    var secretCode by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf(initialDisplayName) }
    var showCode by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(14.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Join Group",
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )

            SettingsInputField(
                label = "Group Secret Code",
                value = secretCode,
                placeholder = "Enter group secret code",
                onValueChange = { secretCode = it },
                isSecret = !showCode,
                trailing = {
                    IconButton(
                        onClick = { showCode = !showCode },
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = if (showCode) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showCode) "Hide code" else "Show code",
                            tint = colors.textMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                },
            )

            SettingsInputField(
                label = "Your Display Name",
                value = displayName,
                placeholder = "e.g. Nawshin, Mom, Dad",
                onValueChange = { displayName = it.take(32) },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlatChipButton(
                    label = "Cancel",
                    primary = false,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                FlatChipButton(
                    label = "Join",
                    primary = true,
                    onClick = {
                        if (secretCode.isNotBlank() && displayName.isNotBlank()) {
                            onConfirm(secretCode, displayName)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SettingsInputField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    isSecret: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = PurrsThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.bg)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(8.dp))
                .padding(start = 12.dp, end = if (trailing != null) 4.dp else 12.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.placeholder,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.text),
                    cursorBrush = SolidColor(colors.accent),
                    visualTransformation = if (isSecret) PasswordVisualTransformation() else VisualTransformation.None,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            trailing?.invoke()
        }
    }
}

@Composable
private fun DiagnosticLine(
    label: String,
    value: String,
    mono: Boolean = false,
    isError: Boolean = false,
) {
    val colors = PurrsThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = colors.textMuted,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 11.5.sp,
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.SansSerif,
            ),
            color = if (isError) colors.error else colors.text,
        )
    }
}

@Composable
private fun AccentSwatch(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) colors.text else colors.borderStrong,
                shape = CircleShape,
            )
            .padding(3.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(onClick = onClick),
    )
}
