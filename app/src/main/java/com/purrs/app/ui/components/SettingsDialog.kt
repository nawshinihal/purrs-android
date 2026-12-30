package com.purrs.app.ui.components

import android.graphics.Bitmap
import android.graphics.ColorSpace
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.purrs.app.BuildConfig
import com.purrs.app.data.ChatMessage
import com.purrs.app.data.ExperienceMode
import com.purrs.app.data.GroupMember
import com.purrs.app.data.PurrsAccent
import com.purrs.app.data.PurrsConstants
import com.purrs.app.data.SavedRoom
import com.purrs.app.data.UserPreferences
import com.purrs.app.media.EncryptedMediaRequest
import com.purrs.app.ui.theme.PurrsThemeTokens
import com.purrs.app.update.UpdateState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SettingsSubView {
    MAIN,
    SEARCH,
    MEDIA,
}

private enum class MediaFilter(val label: String) {
    ALL("All"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    STICKERS("Stickers"),
    DOCS("Docs"),
}

@Composable
fun SettingsDialog(
    preferences: UserPreferences,
    messages: List<ChatMessage>,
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
    resolveMediaFile: suspend (ChatMessage) -> File,
    onJumpToMessage: (String) -> Unit,
    onOpenImage: (ChatMessage) -> Unit,
    onOpenVideo: (ChatMessage) -> Unit,
    onOpenDocument: (ChatMessage) -> Unit,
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

    var subView by remember { mutableStateOf(SettingsSubView.MAIN) }
    var searchQuery by remember { mutableStateOf("") }
    var mediaFilter by remember { mutableStateOf(MediaFilter.ALL) }

    // Collapsible accordion sections — all collapsed by default
    var roomsExpanded by remember { mutableStateOf(false) }
    var appearanceExpanded by remember { mutableStateOf(false) }
    var diagnosticsExpanded by remember { mutableStateOf(false) }
    var securityExpanded by remember { mutableStateOf(false) }

    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showJoinGroupDialog by remember { mutableStateOf(false) }
    var confirmRemoveMember by remember { mutableStateOf<GroupMember?>(null) }
    var confirmDeleteGroup by remember { mutableStateOf(false) }
    var confirmExitGroup by remember { mutableStateOf(false) }
    var revealGroupCode by remember { mutableStateOf(false) }

    val defaultGroupDisplayName = remember(activeSender) {
        if (PurrsConstants.isLegacyTwoUserSender(activeSender)) "" else activeSender
    }

    val sharedVisualMedia = remember(messages) {
        messages.asReversed().filter { msg ->
            !msg.isOptimistic && (msg.mediaKey != null || msg.localMediaPath != null) && (
                msg.type == "image" ||
                    msg.type == "gif-mood" ||
                    msg.type == "video" ||
                    msg.type == "sticker"
                )
        }
    }
    val sharedDocs = remember(messages) {
        messages.asReversed().filter { msg ->
            !msg.isOptimistic && msg.type == "file" && (msg.mediaKey != null || msg.localMediaPath != null)
        }
    }
    val totalMediaCount = sharedVisualMedia.size + sharedDocs.size

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(14.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (subView) {
                SettingsSubView.MAIN -> {
                    // Flat modal header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Settings",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.text,
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close settings",
                                tint = colors.textMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = colors.border)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // 1. Search Messages — taps directly into search view
                        SettingsNavigationRow(
                            icon = Icons.Rounded.Search,
                            title = "Search Messages",
                            subtitle = "${messages.size} in room",
                            onClick = { subView = SettingsSubView.SEARCH },
                        )

                        // 2. Media Gallery — taps directly into shared photos/videos/stickers grid
                        SettingsNavigationRow(
                            icon = Icons.Rounded.PhotoLibrary,
                            title = "Media Gallery",
                            subtitle = if (totalMediaCount == 0) "Empty" else "$totalMediaCount shared",
                            onClick = { subView = SettingsSubView.MEDIA },
                        )

                        // 3. Rooms & Groups (collapsed by default)
                        val roomsSummary = when {
                            isCurrentRoomGroup -> currentGroupName.ifEmpty { "Group" }
                            savedRooms.size > 1 -> "${savedRooms.size} rooms"
                            else -> "1 room"
                        }
                        SettingsAccordionSection(
                            title = "Rooms & Groups",
                            summary = roomsSummary,
                            expanded = roomsExpanded,
                            onToggle = { roomsExpanded = !roomsExpanded },
                        ) {
                            RoomsSectionContent(
                                deviceUserId = deviceUserId,
                                activeSender = activeSender,
                                activeRoomHash = activeRoomHash,
                                activeSecretCode = activeSecretCode,
                                savedRooms = savedRooms,
                                isCurrentRoomGroup = isCurrentRoomGroup,
                                currentGroupName = currentGroupName,
                                currentGroupCreatorId = currentGroupCreatorId,
                                isCurrentUserGroupCreator = isCurrentUserGroupCreator,
                                currentGroupMembers = currentGroupMembers,
                                revealGroupCode = revealGroupCode,
                                onToggleRevealGroupCode = { revealGroupCode = !revealGroupCode },
                                onCopyGroupCode = {
                                    if (activeSecretCode.isNotEmpty()) {
                                        clipboard.setText(AnnotatedString(activeSecretCode))
                                        onShowToast("Group code copied")
                                    }
                                },
                                onRequestRemoveMember = { confirmRemoveMember = it },
                                onRequestExitGroup = { confirmExitGroup = true },
                                onRequestDeleteGroup = { confirmDeleteGroup = true },
                                onSwitchRoom = { room ->
                                    onDismiss()
                                    onSwitchRoom(room)
                                },
                                onOpenCreateGroup = { showCreateGroupDialog = true },
                                onOpenJoinGroup = { showJoinGroupDialog = true },
                                onJoinAnotherRoom = {
                                    onDismiss()
                                    onJoinAnotherRoom()
                                },
                            )
                        }

                        // 4. Appearance (collapsed by default)
                        val appearanceSummary = buildString {
                            append(if (preferences.darkMode) "Dark" else "Light")
                            append(" · ")
                            append(if (preferences.isComfortMode) "Comfort" else "Classic")
                        }
                        SettingsAccordionSection(
                            title = "Appearance",
                            summary = appearanceSummary,
                            expanded = appearanceExpanded,
                            onToggle = { appearanceExpanded = !appearanceExpanded },
                        ) {
                            AppearanceSectionContent(
                                preferences = preferences,
                                onSelectExperienceMode = onSelectExperienceMode,
                                onSetLargeText = onSetLargeText,
                                onSetDarkMode = onSetDarkMode,
                                onSetAccent = onSetAccent,
                                onSetCompactMode = onSetCompactMode,
                            )
                        }

                        // 5. Diagnostics & App Update (collapsed by default)
                        val hasUpdate = updateState is UpdateState.Available || updateState is UpdateState.ReadyToInstall
                        val diagnosticsSummary = if (hasUpdate) "Update ready" else "v${BuildConfig.VERSION_NAME}"
                        SettingsAccordionSection(
                            title = "Diagnostics & App Update",
                            summary = diagnosticsSummary,
                            highlightSummary = hasUpdate,
                            expanded = diagnosticsExpanded,
                            onToggle = { diagnosticsExpanded = !diagnosticsExpanded },
                        ) {
                            DiagnosticsAndUpdateSectionContent(
                                activeSender = activeSender,
                                serverRoomId = serverRoomId,
                                roomHashPrefix = roomHashPrefix,
                                codeLength = codeLength,
                                connectionStatus = connectionStatus,
                                lastSyncSummary = lastSyncSummary,
                                lastSyncError = lastSyncError,
                                updateState = updateState,
                                onCopyDiagnostics = {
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
                                onReconnectAndSync = {
                                    onDismiss()
                                    onReconnectAndSync()
                                },
                                onCheckForUpdates = {
                                    onDismiss()
                                    onCheckForUpdates()
                                },
                            )
                        }

                        // 6. Security (collapsed by default)
                        SettingsAccordionSection(
                            title = "Security",
                            summary = null,
                            expanded = securityExpanded,
                            onToggle = { securityExpanded = !securityExpanded },
                        ) {
                            SecuritySectionContent(
                                preferences = preferences,
                                onLogout = {
                                    onDismiss()
                                    onLogout()
                                },
                                onPanicExit = {
                                    onDismiss()
                                    onPanicExit()
                                },
                            )
                        }
                    }
                }

                SettingsSubView.SEARCH -> {
                    SettingsSubViewHeader(
                        title = "Search Messages",
                        onBack = { subView = SettingsSubView.MAIN },
                        onClose = onDismiss,
                    )
                    HorizontalDivider(thickness = 1.dp, color = colors.border)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SearchMessagesSubViewContent(
                            messages = messages,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            onSelectResult = { msg ->
                                onDismiss()
                                onJumpToMessage(msg.id)
                            },
                        )
                    }
                }

                SettingsSubView.MEDIA -> {
                    SettingsSubViewHeader(
                        title = "Media Gallery",
                        onBack = { subView = SettingsSubView.MAIN },
                        onClose = onDismiss,
                    )
                    HorizontalDivider(thickness = 1.dp, color = colors.border)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MediaGallerySubViewContent(
                            sharedVisualMedia = sharedVisualMedia,
                            sharedDocs = sharedDocs,
                            mediaFilter = mediaFilter,
                            onSelectMediaFilter = { mediaFilter = it },
                            resolveMediaFile = resolveMediaFile,
                            onOpenImage = { msg ->
                                onDismiss()
                                onOpenImage(msg)
                            },
                            onOpenVideo = { msg ->
                                onDismiss()
                                onOpenVideo(msg)
                            },
                            onOpenDocument = { msg ->
                                onDismiss()
                                onOpenDocument(msg)
                            },
                        )
                    }
                }
            }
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
private fun SettingsSubViewHeader(
    title: String,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(30.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to settings",
                    tint = colors.text,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier.size(30.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Close settings",
                tint = colors.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SettingsNavigationRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceSubtle)
            .border(BorderStroke(1.dp, colors.border), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(19.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
            maxLines = 1,
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SettingsAccordionSection(
    title: String,
    summary: String?,
    expanded: Boolean,
    onToggle: () -> Unit,
    highlightSummary: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceSubtle)
            .border(
                width = 1.dp,
                color = if (expanded) colors.borderStrong else colors.border,
                shape = shape,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!summary.isNullOrEmpty() && !expanded) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (highlightSummary) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (highlightSummary) colors.accent else colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = colors.textMuted,
                modifier = Modifier.size(19.dp),
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.fillMaxWidth(),
            ) {
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surface)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
private fun RoomsSectionContent(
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
    revealGroupCode: Boolean,
    onToggleRevealGroupCode: () -> Unit,
    onCopyGroupCode: () -> Unit,
    onRequestRemoveMember: (GroupMember) -> Unit,
    onRequestExitGroup: () -> Unit,
    onRequestDeleteGroup: () -> Unit,
    onSwitchRoom: (SavedRoom) -> Unit,
    onOpenCreateGroup: () -> Unit,
    onOpenJoinGroup: () -> Unit,
    onJoinAnotherRoom: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors

    if (isCurrentRoomGroup) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = currentGroupName.ifEmpty { "Group Chat" },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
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
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surfaceSubtle)
                .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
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
                        text = if (revealGroupCode) {
                            activeSecretCode.ifEmpty { "—" }
                        } else {
                            "•".repeat(activeSecretCode.length.coerceIn(6, 14))
                        },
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
                        onClick = onToggleRevealGroupCode,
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
                        onClick = onCopyGroupCode,
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colors.border)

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
                                        .clickable { onRequestRemoveMember(member) }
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(8.dp))
                        .clickable(onClick = onRequestExitGroup)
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
                            .clickable(onClick = onRequestDeleteGroup)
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
                        .clickable(enabled = !isActive) { onSwitchRoom(room) }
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
            onClick = onOpenCreateGroup,
            modifier = Modifier.weight(1f),
        )
        FlatChipButton(
            label = "Join Group",
            primary = false,
            onClick = onOpenJoinGroup,
            modifier = Modifier.weight(1f),
        )
    }

    FlatChipButton(
        label = "+ Join Another 1-on-1 Room",
        primary = false,
        onClick = onJoinAnotherRoom,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun AppearanceSectionContent(
    preferences: UserPreferences,
    onSelectExperienceMode: (ExperienceMode) -> Unit,
    onSetLargeText: (Boolean) -> Unit,
    onSetDarkMode: (Boolean) -> Unit,
    onSetAccent: (PurrsAccent) -> Unit,
    onSetCompactMode: (Boolean) -> Unit,
) {
    val colors = PurrsThemeTokens.colors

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
}

@Composable
private fun DiagnosticsAndUpdateSectionContent(
    activeSender: String,
    serverRoomId: String,
    roomHashPrefix: String,
    codeLength: Int,
    connectionStatus: String,
    lastSyncSummary: String,
    lastSyncError: String?,
    updateState: UpdateState,
    onCopyDiagnostics: () -> Unit,
    onReconnectAndSync: () -> Unit,
    onCheckForUpdates: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors

    // Current version + Check for Updates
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
            onClick = onCheckForUpdates,
        )
    }

    HorizontalDivider(thickness = 1.dp, color = colors.border)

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
            onClick = onCopyDiagnostics,
            modifier = Modifier.weight(1f),
        )
        FlatChipButton(
            label = "Sync Now",
            primary = true,
            onClick = onReconnectAndSync,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SecuritySectionContent(
    preferences: UserPreferences,
    onLogout: () -> Unit,
    onPanicExit: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(BorderStroke(1.dp, colors.error.copy(alpha = 0.5f)), RoundedCornerShape(8.dp))
            .clickable(onClick = onLogout)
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
                .clickable(onClick = onPanicExit)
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
}

@Composable
private fun SearchMessagesSubViewContent(
    messages: List<ChatMessage>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSelectResult: (ChatMessage) -> Unit,
) {
    val colors = PurrsThemeTokens.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.bg)
            .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = "Search",
            tint = colors.textMuted,
            modifier = Modifier.size(18.dp),
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (searchQuery.isEmpty()) {
                Text(
                    text = "Search messages, files, senders…",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.placeholder,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.text),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (searchQuery.isNotEmpty()) {
            IconButton(
                onClick = { onSearchQueryChange("") },
                modifier = Modifier.size(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear search",
                    tint = colors.textMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }

    val trimmed = searchQuery.trim()
    val matches = remember(messages, trimmed) {
        if (trimmed.isEmpty()) {
            emptyList()
        } else {
            val needle = trimmed.lowercase(Locale.getDefault())
            messages.asReversed()
                .filter { msg ->
                    !msg.isOptimistic && (
                        msg.text.contains(needle, ignoreCase = true) ||
                            (msg.fileName?.contains(needle, ignoreCase = true) == true) ||
                            (msg.replyTo?.text?.contains(needle, ignoreCase = true) == true) ||
                            PurrsConstants.senderInitial(msg.sender).contains(needle, ignoreCase = true) ||
                            PurrsConstants.messagePreviewLabel(msg).contains(needle, ignoreCase = true)
                        )
                }
                .take(80)
        }
    }

    if (trimmed.isEmpty()) {
        EmptyStateCard("Type a keyword, filename, or sender to search ${messages.size} messages in this room.")
    } else if (matches.isEmpty()) {
        EmptyStateCard("No messages matching \"$trimmed\"")
    } else {
        Text(
            text = if (matches.size == 1) "1 match" else "${matches.size} matches",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            matches.forEach { msg ->
                SearchResultRow(
                    message = msg,
                    onClick = { onSelectResult(msg) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaGallerySubViewContent(
    sharedVisualMedia: List<ChatMessage>,
    sharedDocs: List<ChatMessage>,
    mediaFilter: MediaFilter,
    onSelectMediaFilter: (MediaFilter) -> Unit,
    resolveMediaFile: suspend (ChatMessage) -> File,
    onOpenImage: (ChatMessage) -> Unit,
    onOpenVideo: (ChatMessage) -> Unit,
    onOpenDocument: (ChatMessage) -> Unit,
) {
    val colors = PurrsThemeTokens.colors

    // Wrapped flat filter row — never clips or requires horizontal scrolling
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MediaFilter.entries.forEach { filter ->
            val selected = mediaFilter == filter
            val shape = RoundedCornerShape(8.dp)
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(if (selected) colors.iconActiveBg else colors.surfaceSubtle)
                    .border(
                        width = 1.dp,
                        color = if (selected) colors.accent else colors.border,
                        shape = shape,
                    )
                    .clickable { onSelectMediaFilter(filter) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = filter.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (selected) colors.accent else colors.textMuted,
                )
            }
        }
    }

    if (mediaFilter == MediaFilter.DOCS) {
        if (sharedDocs.isEmpty()) {
            EmptyStateCard("No shared documents in this room yet.")
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sharedDocs.forEach { docMsg ->
                    MemoryDocumentRow(
                        message = docMsg,
                        onClick = { onOpenDocument(docMsg) },
                    )
                }
            }
        }
    } else {
        val filteredVisual = remember(sharedVisualMedia, mediaFilter) {
            when (mediaFilter) {
                MediaFilter.ALL -> sharedVisualMedia
                MediaFilter.PHOTOS -> sharedVisualMedia.filter { it.type == "image" || it.type == "gif-mood" }
                MediaFilter.VIDEOS -> sharedVisualMedia.filter { it.type == "video" }
                MediaFilter.STICKERS -> sharedVisualMedia.filter { it.type == "sticker" }
                MediaFilter.DOCS -> emptyList()
            }
        }

        if (filteredVisual.isEmpty()) {
            EmptyStateCard(
                when (mediaFilter) {
                    MediaFilter.PHOTOS -> "No shared photos in this room yet."
                    MediaFilter.VIDEOS -> "No shared videos in this room yet."
                    MediaFilter.STICKERS -> "No shared stickers in this room yet."
                    else -> "No shared photos, videos, or stickers yet."
                }
            )
        } else {
            val rows = remember(filteredVisual) { filteredVisual.chunked(3) }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rowItems.forEach { item ->
                            if (item.type == "video") {
                                MemoryVideoGridTile(
                                    message = item,
                                    resolveMediaFile = resolveMediaFile,
                                    onClick = { onOpenVideo(item) },
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                MemoryImageGridTile(
                                    message = item,
                                    onClick = { onOpenImage(item) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    message: ChatMessage,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val senderLabel = PurrsConstants.senderInitial(message.sender)
    val timeLabel = remember(message.ts) {
        SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(message.ts))
    }
    val snippet = remember(message) {
        when (message.type) {
            "text" -> message.text
            else -> PurrsConstants.messagePreviewLabel(message)
        }.ifBlank { "[Message]" }
    }
    val typeBadge = remember(message.type) {
        when (message.type) {
            "image", "gif-mood" -> "Photo"
            "video" -> "Video"
            "file" -> "Doc"
            "voice" -> "Voice"
            "sticker" -> "Sticker"
            "game" -> "Game"
            else -> null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surfaceSubtle)
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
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
                Text(
                    text = senderLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.accent,
                )
                if (typeBadge != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(colors.iconActiveBg)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = typeBadge,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = colors.textMuted,
                        )
                    }
                }
            }
            Text(
                text = timeLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = colors.textMuted,
            )
        }
        Text(
            text = snippet,
            style = MaterialTheme.typography.bodySmall,
            color = colors.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MemoryImageGridTile(
    message: ChatMessage,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = PurrsThemeTokens.colors
    val isSticker = message.type == "sticker"
    val isGif = remember(message.mimeType, message.localMediaPath) {
        message.mimeType?.contains("gif", ignoreCase = true) == true ||
            message.localMediaPath?.endsWith(".gif", ignoreCase = true) == true
    }

    val model: Any? = remember(message.localMediaPath, message.mediaKey, message.iv, message.mimeType) {
        val local = message.localMediaPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
        when {
            local != null -> local
            message.mediaKey != null && message.iv.isNotEmpty() -> EncryptedMediaRequest(
                mediaKey = message.mediaKey,
                iv = message.iv,
                mimeType = message.mimeType,
            )
            else -> null
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surfaceSubtle)
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (model != null) {
            val request = remember(model, isGif) {
                ImageRequest.Builder(context)
                    .data(model)
                    .allowHardware(false)
                    .crossfade(false)
                    .apply {
                        if (!isGif) {
                            bitmapConfig(Bitmap.Config.ARGB_8888)
                            colorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                        }
                    }
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = if (isSticker) "Sticker memory" else "Photo memory",
                contentScale = if (isSticker) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isSticker) 6.dp else 0.dp),
            )
        }
    }
}

@Composable
private fun MemoryVideoGridTile(
    message: ChatMessage,
    resolveMediaFile: suspend (ChatMessage) -> File,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PurrsThemeTokens.colors
    val cacheKey = message.mediaKey ?: message.localMediaPath ?: message.id
    var thumb by remember(cacheKey) { mutableStateOf(VideoThumbCache.get(cacheKey)) }

    LaunchedEffect(message.id, cacheKey) {
        if (thumb != null) return@LaunchedEffect
        try {
            val file = withContext(Dispatchers.IO) { resolveMediaFile(message) }
            val frame = withContext(Dispatchers.IO) { extractVideoFrame(file) }
            if (frame != null) {
                VideoThumbCache.put(cacheKey, frame)
                thumb = frame
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Keep placeholder tile with play badge
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF141413))
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = thumb
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Video memory",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.24f)),
            )
        }

        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.62f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Play video",
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }

        if (message.durationSec > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.64f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(
                    text = formatMediaDuration(message.durationSec),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun MemoryDocumentRow(
    message: ChatMessage,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val name = message.fileName?.takeIf { it.isNotBlank() } ?: "Document"
    val sizeText = formatFileSizeLabel(message.fileSize)
    val timeLabel = remember(message.ts) {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(message.ts))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surfaceSubtle)
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.iconActiveBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = "Document",
                tint = colors.accent,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOf(sizeText, timeLabel).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = colors.textMuted,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = "Open document",
            tint = colors.textMuted,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun EmptyStateCard(message: String) {
    val colors = PurrsThemeTokens.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surfaceSubtle)
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
            .padding(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textMuted,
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
