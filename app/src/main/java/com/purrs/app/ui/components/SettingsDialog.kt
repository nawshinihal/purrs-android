package com.purrs.app.ui.components

import android.graphics.Bitmap
import android.graphics.ColorSpace
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.purrs.app.BuildConfig
import com.purrs.app.data.AppearanceActions
import com.purrs.app.data.ChatMessage
import com.purrs.app.data.CloudStorageUsage
import com.purrs.app.data.ExperienceMode
import com.purrs.app.data.GroupMember
import com.purrs.app.data.PurrsAccent
import com.purrs.app.data.PurrsConstants
import com.purrs.app.data.RoomSwitcherActions
import com.purrs.app.data.SavedRoom
import com.purrs.app.data.StorageMediaActions
import com.purrs.app.data.UserPreferences
import com.purrs.app.media.EncryptedMediaRequest
import com.purrs.app.ui.theme.PurrsThemeTokens
import com.purrs.app.update.UpdateState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SettingsSubView {
    MAIN,
    SEARCH,
    MEDIA,
    NICKNAMES,
}

private enum class MediaFilter(val label: String) {
    ALL("All"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    STICKERS("Stickers"),
    DOCS("Docs"),
}

/**
 * Plain Messenger-style right-to-left slide-out Settings drawer (full height, ~85% width, dimmed scrim).
 * Flat list rows with subtle 1dp hairline dividers and plain section labels—no nested card boxes or accordions.
 */
@Composable
fun SettingsDrawer(
    visible: Boolean,
    preferences: UserPreferences,
    messages: List<ChatMessage>,
    nicknames: Map<String, String>,
    knownMembers: Set<String>,
    deviceUserId: String,
    activeSender: String,
    activeRoomHash: String,
    activeSecretCode: String,
    savedRooms: List<SavedRoom>,
    isCurrentRoomGroup: Boolean,
    currentGroupName: String,
    currentGroupAdminId: String,
    isCurrentUserGroupAdmin: Boolean,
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
    onUpdateNickname: (targetSender: String, nickname: String, onComplete: (Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    appearanceActions: AppearanceActions,
    storageActions: StorageMediaActions,
    roomActions: RoomSwitcherActions,
    isGroupActionLoading: Boolean,
    groupActionError: String?,
    groupActionSuccessNonce: Int,
    onRemoveGroupMember: (GroupMember) -> Unit,
    onDeleteGroup: () -> Unit,
    onExitGroup: () -> Unit,
    onReconnectAndSync: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onShowToast: (String) -> Unit,
    feedHandle: String?,
    onSignOut: () -> Unit,
    onLogout: () -> Unit,
    onPanicExit: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val clipboard = LocalClipboardManager.current

    var subView by remember { mutableStateOf(SettingsSubView.MAIN) }
    var searchQuery by remember { mutableStateOf("") }
    var mediaFilter by remember { mutableStateOf(MediaFilter.ALL) }

    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showJoinGroupDialog by remember { mutableStateOf(false) }
    var showAddMemberDialog by remember { mutableStateOf(false) }
    var confirmRemoveMember by remember { mutableStateOf<GroupMember?>(null) }
    var confirmPromoteMember by remember { mutableStateOf<GroupMember?>(null) }
    var confirmDemoteMember by remember { mutableStateOf<GroupMember?>(null) }
    var confirmDeleteGroup by remember { mutableStateOf(false) }
    var confirmExitGroup by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var revealGroupCode by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (!visible) {
            subView = SettingsSubView.MAIN
        }
    }

    BackHandler(enabled = visible) {
        if (subView != SettingsSubView.MAIN) {
            subView = SettingsSubView.MAIN
        } else {
            onDismiss()
        }
    }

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

    Box(modifier = Modifier.fillMaxSize()) {
        // Dimmed left scrim
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = tween(220)),
            exit = fadeOut(animationSpec = tween(180)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.44f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }

        // Right-to-left full-height slide-out drawer (~85% width)
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(
                initialOffsetX = { it },
                animationSpec = tween(240),
            ),
            exit = slideOutHorizontally(
                targetOffsetX = { it },
                animationSpec = tween(200),
            ),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.85f)
                    .background(colors.surface)
                    // Consume taps on the drawer panel so they don't pass through to scrim
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                // Subtle 1dp left hairline border
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(colors.border),
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    when (subView) {
                        SettingsSubView.MAIN -> {
                            // Top drawer bar
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Settings",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.text,
                                )
                                IconButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Close settings",
                                        tint = colors.textMuted,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 1.dp, color = colors.border)

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                // 1. Search Messages
                                DrawerNavRow(
                                    icon = Icons.Rounded.Search,
                                    title = "Search Messages",
                                    trailingText = "${messages.size}",
                                    onClick = { subView = SettingsSubView.SEARCH },
                                )
                                HairlineDivider()

                                // 2. Media Gallery
                                DrawerNavRow(
                                    icon = Icons.Rounded.PhotoLibrary,
                                    title = "Media Gallery",
                                    trailingText = if (totalMediaCount > 0) "$totalMediaCount" else "Empty",
                                    onClick = { subView = SettingsSubView.MEDIA },
                                )
                                HairlineDivider()

                                // Nicknames (Messenger-style, strictly other real members only)
                                val realOtherMembers = remember(activeSender, knownMembers, currentGroupMembers) {
                                    buildSet {
                                        currentGroupMembers.forEach { m ->
                                            if (m.name.isNotBlank() && !m.name.equals(activeSender, ignoreCase = true)) {
                                                add(m.name)
                                            }
                                        }
                                        knownMembers.forEach { m ->
                                            if (m.isNotBlank() && !m.equals(activeSender, ignoreCase = true)) {
                                                add(m)
                                            }
                                        }
                                    }
                                }
                                val nickSummary = if (realOtherMembers.isEmpty()) {
                                    ""
                                } else {
                                    val otherKey = PurrsConstants.otherSender(activeSender)
                                    if (otherKey.isNotEmpty() && realOtherMembers.any { it.equals(otherKey, ignoreCase = true) }) {
                                        nicknames[otherKey]?.takeIf { it.isNotBlank() } ?: "Set"
                                    } else {
                                        val count = nicknames.entries.count { (k, v) ->
                                            v.isNotBlank() &&
                                                !k.equals(activeSender, ignoreCase = true) &&
                                                realOtherMembers.any { m -> m.equals(k, ignoreCase = true) }
                                        }
                                        if (count > 0) "$count set" else "Set"
                                    }
                                }
                                DrawerNavRow(
                                    icon = Icons.Rounded.Edit,
                                    title = "Nicknames",
                                    trailingText = nickSummary,
                                    onClick = { subView = SettingsSubView.NICKNAMES },
                                )
                                HairlineDivider()

                                // 3. Rooms & Groups (active room info only; switching & create/join live in left Rooms drawer)
                                DrawerSectionLabel("Rooms & Groups")
                                DrawerRoomsSection(
                                    deviceUserId = deviceUserId,
                                    activeSender = activeSender,
                                    activeRoomHash = activeRoomHash,
                                    activeSecretCode = activeSecretCode,
                                    savedRooms = savedRooms,
                                    isCurrentRoomGroup = isCurrentRoomGroup,
                                    currentGroupName = currentGroupName,
                                    currentGroupAdminId = currentGroupAdminId,
                                    promotedAdminIds = roomActions.promotedAdminIds,
                                    isCurrentUserGroupAdmin = isCurrentUserGroupAdmin,
                                    currentGroupMembers = currentGroupMembers,
                                    revealGroupCode = revealGroupCode,
                                    onToggleRevealGroupCode = { revealGroupCode = !revealGroupCode },
                                    onCopyGroupCode = {
                                        if (activeSecretCode.isNotEmpty()) {
                                            clipboard.setText(AnnotatedString(activeSecretCode))
                                            onShowToast(if (isCurrentRoomGroup) "Group code copied" else "Room code copied")
                                        }
                                    },
                                    onRequestAddMember = { showAddMemberDialog = true },
                                    onRequestRemoveMember = { confirmRemoveMember = it },
                                    onRequestPromoteMember = { confirmPromoteMember = it },
                                    onRequestDemoteMember = { confirmDemoteMember = it },
                                    onRequestExitGroup = { confirmExitGroup = true },
                                    onRequestDeleteGroup = { confirmDeleteGroup = true },
                                )
                                HairlineDivider()

                                // 4. Room Sync & Diagnostics (app-wide settings moved to AppSettingsDialog)
                                DrawerSectionLabel("Room Sync & Diagnostics")
                                DrawerDiagnosticsSection(
                                    activeSender = activeSender,
                                    serverRoomId = serverRoomId,
                                    roomHashPrefix = roomHashPrefix,
                                    codeLength = codeLength,
                                    connectionStatus = connectionStatus,
                                    lastSyncSummary = lastSyncSummary,
                                    lastSyncError = lastSyncError,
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
                                )
                                HairlineDivider()

                                // 5. Room Security
                                DrawerSectionLabel("Room Security")
                                DrawerTextActionRow(
                                    label = if (isCurrentRoomGroup) "Report Group" else "Report Room",
                                    tint = colors.text,
                                    onClick = { showReportDialog = true },
                                )
                                DrawerSecuritySection(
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

                        SettingsSubView.SEARCH -> {
                            DrawerSubViewHeader(
                                title = "Search Messages",
                                onBack = { subView = SettingsSubView.MAIN },
                                onClose = onDismiss,
                            )
                            HorizontalDivider(thickness = 1.dp, color = colors.border)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                SearchMessagesSubViewContent(
                                    messages = messages,
                                    nicknames = nicknames,
                                    searchQuery = searchQuery,
                                    onSearchQueryChange = { searchQuery = it },
                                    onSelectResult = { msg ->
                                        onDismiss()
                                        onJumpToMessage(msg.id)
                                    },
                                )
                            }
                        }

                        SettingsSubView.NICKNAMES -> {
                            DrawerSubViewHeader(
                                title = "Nicknames",
                                onBack = { subView = SettingsSubView.MAIN },
                                onClose = onDismiss,
                            )
                            HorizontalDivider(thickness = 1.dp, color = colors.border)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                NicknamesSubViewContent(
                                    activeSender = activeSender,
                                    isGroupRoom = isCurrentRoomGroup,
                                    knownMembers = knownMembers,
                                    groupMembers = currentGroupMembers,
                                    nicknames = nicknames,
                                    onUpdateNickname = onUpdateNickname,
                                    onCloseDrawer = onDismiss,
                                )
                            }
                        }

                        SettingsSubView.MEDIA -> {
                            DrawerSubViewHeader(
                                title = "Media Gallery",
                                onBack = { subView = SettingsSubView.MAIN },
                                onClose = onDismiss,
                            )
                            HorizontalDivider(thickness = 1.dp, color = colors.border)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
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
        }
    }

    // ---------- Create Group Dialog ----------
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

    // ---------- Join Group Dialog ----------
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

    // ---------- Add Group Member Dialog (Admin Only, @handle invite) ----------
    if (showAddMemberDialog && isCurrentRoomGroup && isCurrentUserGroupAdmin) {
        AddGroupMemberDialog(
            groupName = currentGroupName,
            onCheckHandleExists = roomActions.onCheckHandleExists,
            onDismiss = { showAddMemberDialog = false },
            onConfirm = { normalizedHandle ->
                showAddMemberDialog = false
                roomActions.onAddGroupMember(normalizedHandle, normalizedHandle)
            },
        )
    }

    // ---------- Confirmation Dialogs ----------
    confirmPromoteMember?.let { member ->
        Dialog(onDismissRequest = { confirmPromoteMember = null }) {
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
                    text = "Promote ${member.name} to Admin?",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
                Text(
                    text = "${member.name} will be marked as a group admin.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FlatChipButton(
                        label = "Cancel",
                        primary = false,
                        onClick = { confirmPromoteMember = null },
                        modifier = Modifier.weight(1f),
                    )
                    FlatChipButton(
                        label = "Promote",
                        primary = true,
                        onClick = {
                            confirmPromoteMember = null
                            roomActions.onPromoteGroupMember(member)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    confirmDemoteMember?.let { member ->
        Dialog(onDismissRequest = { confirmDemoteMember = null }) {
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
                    text = "Demote ${member.name} from Admin?",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
                Text(
                    text = "${member.name} will return to a regular group member.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FlatChipButton(
                        label = "Cancel",
                        primary = false,
                        onClick = { confirmDemoteMember = null },
                        modifier = Modifier.weight(1f),
                    )
                    FlatChipButton(
                        label = "Demote",
                        primary = true,
                        onClick = {
                            confirmDemoteMember = null
                            roomActions.onDemoteGroupMember(member)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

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
                    text = "This permanently deletes the group, its membership, and all messages & pins for everyone. This cannot be undone.",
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
                    Text("Delete Group", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteGroup = false }) {
                    Text("Cancel", color = colors.textMuted)
                }
            },
        )
    }

    if (showReportDialog) {
        val reportTargetLabel = if (isCurrentRoomGroup && currentGroupName.isNotBlank()) {
            currentGroupName
        } else {
            "Room #${activeRoomHash.take(6)}"
        }
        ReportReasonDialog(
            targetLabel = reportTargetLabel,
            isGroup = isCurrentRoomGroup,
            onDismiss = { showReportDialog = false },
            onSubmit = { reason ->
                showReportDialog = false
                roomActions.onReportRoom(reportTargetLabel, reason)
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
internal fun HairlineDivider() {
    HorizontalDivider(thickness = 1.dp, color = PurrsThemeTokens.colors.border)
}

@Composable
internal fun DrawerSectionLabel(text: String) {
    val colors = PurrsThemeTokens.colors
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = colors.textMuted,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
    )
}

@Composable
private fun DrawerSubViewHeader(
    title: String,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.text,
                    modifier = Modifier.size(19.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier.size(34.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Close settings",
                tint = colors.textMuted,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun DrawerNavRow(
    icon: ImageVector,
    title: String,
    trailingText: String,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(20.dp),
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
            text = trailingText,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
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
private fun DrawerRoomsSection(
    deviceUserId: String,
    activeSender: String,
    activeRoomHash: String,
    activeSecretCode: String,
    savedRooms: List<SavedRoom>,
    isCurrentRoomGroup: Boolean,
    currentGroupName: String,
    currentGroupAdminId: String,
    promotedAdminIds: Set<String>,
    isCurrentUserGroupAdmin: Boolean,
    currentGroupMembers: List<GroupMember>,
    revealGroupCode: Boolean,
    onToggleRevealGroupCode: () -> Unit,
    onCopyGroupCode: () -> Unit,
    onRequestAddMember: () -> Unit,
    onRequestRemoveMember: (GroupMember) -> Unit,
    onRequestPromoteMember: (GroupMember) -> Unit,
    onRequestDemoteMember: (GroupMember) -> Unit,
    onRequestExitGroup: () -> Unit,
    onRequestDeleteGroup: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors

    if (isCurrentRoomGroup) {
        // Group name & admin role
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = currentGroupName.ifEmpty { "Group Chat" },
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (isCurrentUserGroupAdmin) {
                Text(
                    text = "Admin",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.accent,
                )
            }
        }

        // Group secret code
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Group code",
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
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                IconButton(
                    onClick = onToggleRevealGroupCode,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = if (revealGroupCode) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (revealGroupCode) "Hide code" else "Show code",
                        tint = colors.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = "Copy",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.accent,
                    modifier = Modifier
                        .clickable(onClick = onCopyGroupCode)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        }

        // Members header + Admin-only Add Member trigger
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Members (${currentGroupMembers.size})",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
            )
            if (isCurrentUserGroupAdmin) {
                Text(
                    text = "+ Add member",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onRequestAddMember)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }

        if (currentGroupMembers.isEmpty()) {
            Text(
                text = PurrsConstants.senderInitial(activeSender),
                style = MaterialTheme.typography.bodySmall,
                color = colors.text,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        } else {
            currentGroupMembers.forEach { member ->
                val isSelf = member.id.equals(deviceUserId, ignoreCase = true) ||
                    member.name.equals(activeSender, ignoreCase = true)
                val isPrimaryAdmin = currentGroupAdminId.isNotEmpty() && (
                    member.id.equals(currentGroupAdminId, ignoreCase = true) ||
                        member.name.equals(currentGroupAdminId, ignoreCase = true)
                    )
                val isPromotedAdmin = member.id.lowercase() in promotedAdminIds ||
                    member.name.lowercase() in promotedAdminIds
                val isAdminRow = isPrimaryAdmin || isPromotedAdmin
                var memberMenuExpanded by remember(member.id, member.name) { mutableStateOf(false) }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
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
                        }
                        if (isAdminRow) {
                            Text(
                                text = "· Admin",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.accent,
                            )
                        }
                    }

                    if (isCurrentUserGroupAdmin && !isSelf && !isPrimaryAdmin) {
                        Box {
                            IconButton(
                                onClick = { memberMenuExpanded = true },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Member actions",
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = memberMenuExpanded,
                                onDismissRequest = { memberMenuExpanded = false },
                                containerColor = colors.surface,
                                tonalElevation = 0.dp,
                                shadowElevation = 0.dp,
                                border = BorderStroke(1.dp, colors.borderStrong),
                            ) {
                                if (isPromotedAdmin) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Demote Admin",
                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                color = colors.text,
                                            )
                                        },
                                        onClick = {
                                            memberMenuExpanded = false
                                            onRequestDemoteMember(member)
                                        },
                                    )
                                } else {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Promote to Admin",
                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                color = colors.text,
                                            )
                                        },
                                        onClick = {
                                            memberMenuExpanded = false
                                            onRequestPromoteMember(member)
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Remove member",
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                            color = colors.error,
                                        )
                                    },
                                    onClick = {
                                        memberMenuExpanded = false
                                        onRequestRemoveMember(member)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Exit / Delete group flat rows
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Exit Group",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted,
                modifier = Modifier
                    .clickable(onClick = onRequestExitGroup)
                    .padding(vertical = 4.dp),
            )
            if (isCurrentUserGroupAdmin) {
                Text(
                    text = "Delete Group",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.error,
                    modifier = Modifier
                        .clickable(onClick = onRequestDeleteGroup)
                        .padding(vertical = 4.dp),
                )
            }
        }
    } else {
        // Active 1-on-1 room info (room switching & create/join live in the left Rooms drawer)
        val activeRoom = remember(savedRooms, activeRoomHash) {
            savedRooms.firstOrNull { it.roomHash == activeRoomHash }
        }
        val activeRoomLabel = remember(activeRoom, activeRoomHash, activeSender) {
            val who = activeRoom?.displayName?.takeIf { it.isNotBlank() }
                ?: PurrsConstants.senderInitial(activeSender)
            val title = when {
                activeRoom != null && activeRoom.partnerLabel.isNotBlank() -> activeRoom.partnerLabel.trim()
                activeRoom?.isLegacyRoom == true || PurrsConstants.isLegacyTwoUserSender(activeSender) -> "Room 1"
                activeRoomHash.isNotBlank() -> "Room #${activeRoomHash.take(6)}"
                else -> "Current Room"
            }
            "$title · $who"
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = activeRoomLabel,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "Active",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.accent,
            )
        }

        if (activeSecretCode.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 2.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Room code",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                    )
                    Text(
                        text = if (revealGroupCode) {
                            activeSecretCode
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
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    IconButton(
                        onClick = onToggleRevealGroupCode,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = if (revealGroupCode) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (revealGroupCode) "Hide code" else "Show code",
                            tint = colors.textMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = "Copy",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = colors.accent,
                        modifier = Modifier
                            .clickable(onClick = onCopyGroupCode)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerTextActionRow(
    label: String,
    tint: Color? = null,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = tint ?: colors.accent,
        )
    }
}

@Composable
internal fun DrawerAppearanceSection(
    preferences: UserPreferences,
    onSelectExperienceMode: (ExperienceMode) -> Unit,
    onSetLargeText: (Boolean) -> Unit,
    onSetDarkMode: (Boolean) -> Unit,
    onSetAccent: (PurrsAccent) -> Unit,
    onSetCompactMode: (Boolean) -> Unit,
) {
    val colors = PurrsThemeTokens.colors

    DrawerToggleRow(
        label = "Mode",
        leftLabel = "Classic",
        rightLabel = "Comfort",
        rightSelected = preferences.isComfortMode,
        onSelectLeft = { onSelectExperienceMode(ExperienceMode.CLASSIC) },
        onSelectRight = { onSelectExperienceMode(ExperienceMode.COMFORT) },
    )

    DrawerToggleRow(
        label = "Text Size",
        leftLabel = "Normal",
        rightLabel = "Large",
        rightSelected = preferences.largeText,
        onSelectLeft = { onSetLargeText(false) },
        onSelectRight = { onSetLargeText(true) },
    )

    DrawerToggleRow(
        label = "Theme",
        leftLabel = "Light",
        rightLabel = "Dark",
        rightSelected = preferences.darkMode,
        onSelectLeft = { onSetDarkMode(false) },
        onSelectRight = { onSetDarkMode(true) },
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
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

    DrawerToggleRow(
        label = "Spacing",
        leftLabel = "Cozy",
        rightLabel = "Compact",
        rightSelected = preferences.compactMode,
        onSelectLeft = { onSetCompactMode(false) },
        onSelectRight = { onSetCompactMode(true) },
    )
}

@Composable
internal fun DrawerStorageMediaSection(
    preferences: UserPreferences,
    storageUsage: CloudStorageUsage?,
    onSetAutoSaveMedia: (Boolean) -> Unit,
    onSetSaveVideosWifiOnly: (Boolean) -> Unit,
) {
    val colors = PurrsThemeTokens.colors

    DrawerSwitchRow(
        title = "Auto-save media",
        subtitle = "Saves incoming photos, videos, and files to your phone.",
        checked = preferences.autoSaveMedia,
        onToggle = { onSetAutoSaveMedia(!preferences.autoSaveMedia) },
    )

    DrawerSwitchRow(
        title = "Save videos on Wi-Fi only",
        subtitle = "Avoids using mobile data for large videos.",
        checked = preferences.saveVideosWifiOnly,
        dimmed = !preferences.autoSaveMedia,
        onToggle = { onSetSaveVideosWifiOnly(!preferences.saveVideosWifiOnly) },
    )

    // Compact flat Cloud storage readout
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val usageLabel = remember(storageUsage) {
            try {
                if (storageUsage == null) {
                    "Checking…"
                } else {
                    val safeUsed = storageUsage.usedGb.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                    val safeMax = storageUsage.maxGb.takeIf { it.isFinite() && it > 0.0 } ?: 10.0
                    val usedStr = String.format(Locale.US, "%.1f", safeUsed)
                    val maxStr = if (safeMax % 1.0 == 0.0) {
                        safeMax.toInt().toString()
                    } else {
                        String.format(Locale.US, "%.1f", safeMax)
                    }
                    "$usedStr GB of $maxStr GB used"
                }
            } catch (_: Throwable) {
                "—"
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Cloud storage",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.text,
            )
            Text(
                text = usageLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = if (storageUsage?.isNearLimit == true) colors.error else colors.textMuted,
            )
        }

        // Thin flat progress bar (zero gradients)
        val fraction = storageUsage?.fraction ?: 0f
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(colors.surfaceSubtle),
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (storageUsage?.isNearLimit == true) colors.error else colors.accent),
                )
            }
        }

        if (storageUsage?.isNearLimit == true) {
            val days = storageUsage.expiryDays.coerceAtLeast(1)
            Text(
                text = "Running low on space — older photos & videos clear automatically after $days days.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
            )
        }
    }
}

@Composable
private fun DrawerSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    dimmed: Boolean = false,
    onToggle: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val contentAlpha = if (dimmed) 0.55f else 1f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.text.copy(alpha = contentAlpha),
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted.copy(alpha = contentAlpha),
            )
        }

        // Flat minimal pill switch (no elevation, no gradients)
        Box(
            modifier = Modifier
                .width(40.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(
                    if (checked) colors.accent.copy(alpha = contentAlpha) else colors.surfaceSubtle,
                )
                .border(
                    BorderStroke(
                        1.dp,
                        if (checked) colors.accent.copy(alpha = contentAlpha) else colors.borderStrong,
                    ),
                    RoundedCornerShape(11.dp),
                )
                .padding(horizontal = 3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(if (checked) colors.accentFg else colors.textMuted),
            )
        }
    }
}

@Composable
private fun DrawerToggleRow(
    label: String,
    leftLabel: String,
    rightLabel: String,
    rightSelected: Boolean,
    onSelectLeft: () -> Unit,
    onSelectRight: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = colors.text)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FlatChipButton(
                label = leftLabel,
                primary = !rightSelected,
                onClick = onSelectLeft,
            )
            FlatChipButton(
                label = rightLabel,
                primary = rightSelected,
                onClick = onSelectRight,
            )
        }
    }
}

@Composable
private fun DrawerDiagnosticsSection(
    activeSender: String,
    serverRoomId: String,
    roomHashPrefix: String,
    codeLength: Int,
    connectionStatus: String,
    lastSyncSummary: String,
    lastSyncError: String?,
    onCopyDiagnostics: () -> Unit,
    onReconnectAndSync: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    var showTechnicalDetails by remember { mutableStateOf(false) }

    // Directly visible Sync Now action
    DrawerTextActionRow(
        label = "Sync Now",
        tint = colors.accent,
        onClick = onReconnectAndSync,
    )

    // Collapsed-by-default flat Technical details row
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showTechnicalDetails = !showTechnicalDetails }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Technical details",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = colors.textMuted,
        )
        Icon(
            imageVector = if (showTechnicalDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = if (showTechnicalDetails) "Collapse technical details" else "Expand technical details",
            tint = colors.textMuted,
            modifier = Modifier.size(18.dp),
        )
    }

    if (showTechnicalDetails) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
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
            Text(
                text = "Copy Info",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.textMuted,
                modifier = Modifier
                    .clickable(onClick = onCopyDiagnostics)
                    .padding(top = 6.dp, bottom = 4.dp),
            )
        }
    }
}

@Composable
private fun DrawerSecuritySection(
    preferences: UserPreferences,
    onLogout: () -> Unit,
    onPanicExit: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors

    DrawerTextActionRow(
        label = "Log Out (Forget Room)",
        tint = colors.error,
        onClick = onLogout,
    )

    if (preferences.isComfortMode) {
        Text(
            text = "Double-tap \"Purrs\" panic exit is disabled in Comfort mode to prevent accidental lockouts.",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    } else {
        DrawerTextActionRow(
            label = "Panic Exit (Wipe & Close)",
            tint = colors.error,
            onClick = onPanicExit,
        )
    }

    Spacer(modifier = Modifier.size(16.dp))
}

@Composable
private fun NicknamesSubViewContent(
    activeSender: String,
    isGroupRoom: Boolean,
    knownMembers: Set<String>,
    groupMembers: List<GroupMember>,
    nicknames: Map<String, String>,
    onUpdateNickname: (targetSender: String, nickname: String, onComplete: (Boolean) -> Unit) -> Unit,
    onCloseDrawer: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var isSaving by remember { mutableStateOf(false) }

    fun saveAndClose(target: String, rawValue: String) {
        if (isSaving) return
        isSaving = true
        focusManager.clearFocus()
        keyboardController?.hide()
        onUpdateNickname(target, rawValue.trim()) { succeeded ->
            isSaving = false
            if (succeeded) {
                focusManager.clearFocus()
                keyboardController?.hide()
                onCloseDrawer()
            }
        }
    }

    val editableTargets = remember(activeSender, knownMembers, groupMembers) {
        val list = LinkedHashSet<String>()
        groupMembers.forEach { m ->
            if (m.name.isNotBlank() && !m.name.equals(activeSender, ignoreCase = true)) {
                list.add(m.name)
            }
        }
        knownMembers.forEach { m ->
            if (m.isNotBlank() && !m.equals(activeSender, ignoreCase = true)) {
                list.add(m)
            }
        }
        list.toList()
    }

    Text(
        text = "You can set or clear nicknames for others. Your own nickname can only be changed by someone else.",
        style = MaterialTheme.typography.bodySmall,
        color = colors.textMuted,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
    HairlineDivider()

    // Non-editable self status row
    val myCurrentNick = nicknames[activeSender]?.takeIf { it.isNotBlank() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = "${PurrsConstants.senderInitial(activeSender)} (You)",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
        )
        Text(
            text = myCurrentNick ?: "No nickname set by others",
            style = MaterialTheme.typography.bodyMedium,
            color = if (myCurrentNick != null) colors.text else colors.textMuted,
        )
    }
    HairlineDivider()

    if (editableTargets.isEmpty()) {
        Text(
            text = "No one else has joined this room yet.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textMuted,
            modifier = Modifier.padding(16.dp),
        )
    } else {
        editableTargets.forEach { target ->
            val currentNick = nicknames[target].orEmpty()
            var draft by remember(target, currentNick) { mutableStateOf(currentNick) }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = PurrsConstants.senderInitial(target),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.text,
                    )
                    if (currentNick.isNotEmpty()) {
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = colors.error,
                            modifier = Modifier
                                .clickable {
                                    draft = ""
                                    saveAndClose(target, "")
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.bg)
                            .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (draft.isEmpty()) {
                            Text(
                                text = "Set nickname for ${PurrsConstants.senderInitial(target)}…",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.placeholder,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it.take(28) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.text),
                            cursorBrush = SolidColor(colors.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = { saveAndClose(target, draft) },
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    FlatChipButton(
                        label = if (isSaving) "Saving…" else "Save",
                        primary = draft.trim() != currentNick,
                        onClick = { saveAndClose(target, draft) },
                    )
                }
            }
            HairlineDivider()
        }
    }
}

@Composable
private fun SearchMessagesSubViewContent(
    messages: List<ChatMessage>,
    nicknames: Map<String, String>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSelectResult: (ChatMessage) -> Unit,
) {
    val colors = PurrsThemeTokens.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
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
                            PurrsConstants.displayName(msg.sender, nicknames).contains(needle, ignoreCase = true) ||
                            PurrsConstants.messagePreviewLabel(msg).contains(needle, ignoreCase = true)
                        )
                }
                .take(80)
        }
    }

    if (trimmed.isEmpty()) {
        Text(
            text = "Search across ${messages.size} messages in this room. Tap any match to jump straight to it.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textMuted,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    } else if (matches.isEmpty()) {
        Text(
            text = "No messages matching \"$trimmed\"",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textMuted,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    } else {
        Text(
            text = if (matches.size == 1) "1 match" else "${matches.size} matches",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        HairlineDivider()
        matches.forEach { msg ->
            SearchResultRow(
                message = msg,
                nicknames = nicknames,
                onClick = { onSelectResult(msg) },
            )
            HairlineDivider()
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

    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MediaFilter.entries.forEach { filter ->
            val selected = mediaFilter == filter
            Text(
                text = filter.label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (selected) colors.accent else colors.textMuted,
                modifier = Modifier
                    .clickable { onSelectMediaFilter(filter) }
                    .padding(vertical = 2.dp),
            )
        }
    }
    HairlineDivider()

    if (mediaFilter == MediaFilter.DOCS) {
        if (sharedDocs.isEmpty()) {
            Text(
                text = "No shared documents in this room yet.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
                modifier = Modifier.padding(16.dp),
            )
        } else {
            sharedDocs.forEach { docMsg ->
                MemoryDocumentRow(
                    message = docMsg,
                    onClick = { onOpenDocument(docMsg) },
                )
                HairlineDivider()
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
            Text(
                text = when (mediaFilter) {
                    MediaFilter.PHOTOS -> "No shared photos in this room yet."
                    MediaFilter.VIDEOS -> "No shared videos in this room yet."
                    MediaFilter.STICKERS -> "No shared stickers in this room yet."
                    else -> "No shared photos, videos, or stickers yet."
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
                modifier = Modifier.padding(16.dp),
            )
        } else {
            val rows = remember(filteredVisual) { filteredVisual.chunked(3) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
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
    nicknames: Map<String, String>,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val senderLabel = PurrsConstants.displayName(message.sender, nicknames)
    val timeLabel = remember(message.ts) {
        SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(message.ts))
    }
    val snippet = remember(message) {
        when (message.type) {
            "text" -> message.text
            else -> PurrsConstants.messagePreviewLabel(message)
        }.ifBlank { "[Message]" }
    }
    val typeLabel = remember(message.type) {
        when (message.type) {
            "image", "gif-mood" -> " · Photo"
            "video" -> " · Video"
            "file" -> " · Doc"
            "voice" -> " · Voice"
            "sticker" -> " · Sticker"
            "game" -> " · Game"
            else -> ""
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "$senderLabel$typeLabel",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.accent,
            )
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
            .clip(RoundedCornerShape(4.dp))
            .background(colors.surfaceSubtle)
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
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFF141413))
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
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Description,
            contentDescription = "Document",
            tint = colors.accent,
            modifier = Modifier.size(20.dp),
        )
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

private val GROUP_DISPLAY_NAME_REGEX = Regex("^[\\p{L}\\p{N}_ .-]{1,32}$")

private fun validateGroupDisplayName(raw: String): String? {
    val clean = raw.trim()
    if (clean.isEmpty()) return "Please enter your display name."
    if (clean.length > 32 || !GROUP_DISPLAY_NAME_REGEX.matches(clean)) {
        return "Display name: use letters, numbers, spaces, '.', '_', or '-' only."
    }
    return null
}

private sealed interface RoomCodeAvailability {
    data object Idle : RoomCodeAvailability
    data class Checking(val code: String) : RoomCodeAvailability
    data class Available(val code: String) : RoomCodeAvailability
    data class Taken(val code: String) : RoomCodeAvailability
}

@Composable
internal fun CreateGroupDialog(
    initialDisplayName: String,
    onCheckRoomCodeAvailable: suspend (String) -> Boolean? = { null },
    isSubmitting: Boolean = false,
    submitError: String? = null,
    successNonce: Int = 0,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit = onDismiss,
    onConfirm: (groupName: String, secretCode: String, displayName: String) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    var groupName by remember { mutableStateOf("") }
    var secretCode by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf(initialDisplayName) }
    var showCode by remember { mutableStateOf(false) }
    var availability by remember { mutableStateOf<RoomCodeAvailability>(RoomCodeAvailability.Idle) }
    var localError by remember { mutableStateOf<String?>(null) }
    var hasSubmitted by remember { mutableStateOf(false) }
    val initialSuccessNonce = remember { successNonce }

    LaunchedEffect(successNonce) {
        if (hasSubmitted && successNonce > initialSuccessNonce) {
            onSuccess()
        }
    }

    LaunchedEffect(submitError, hasSubmitted) {
        if (hasSubmitted && !submitError.isNullOrBlank()) {
            val trimmed = secretCode.trim()
            if (trimmed.isNotEmpty() &&
                (submitError.contains("already in use", ignoreCase = true) ||
                    submitError.contains("already exists", ignoreCase = true))
            ) {
                availability = RoomCodeAvailability.Taken(trimmed)
            }
        }
    }

    LaunchedEffect(secretCode) {
        val trimmed = secretCode.trim()
        if (trimmed.length < 3) {
            availability = RoomCodeAvailability.Idle
            return@LaunchedEffect
        }
        availability = RoomCodeAvailability.Checking(trimmed)
        delay(400L)
        val available = try {
            onCheckRoomCodeAvailable(trimmed)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        if (secretCode.trim() == trimmed) {
            availability = when (available) {
                true -> RoomCodeAvailability.Available(trimmed)
                false -> RoomCodeAvailability.Taken(trimmed)
                null -> RoomCodeAvailability.Idle
            }
        }
    }

    val isCodeTaken = availability is RoomCodeAvailability.Taken
    val canCreate = !isSubmitting &&
        groupName.trim().isNotEmpty() &&
        secretCode.trim().isNotEmpty() &&
        displayName.trim().isNotEmpty() &&
        !isCodeTaken
    val activeError = localError ?: if (hasSubmitted) submitError else null
    val availableGreen = if (colors.isDark) Color(0xFFA6C4B0) else Color(0xFF4D6B57)

    Dialog(onDismissRequest = { if (!isSubmitting) onDismiss() }) {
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
                enabled = !isSubmitting,
                onValueChange = {
                    groupName = it.take(64)
                    localError = null
                    hasSubmitted = false
                },
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SettingsInputField(
                    label = "Group Secret Code",
                    value = secretCode,
                    placeholder = "Choose a private group code",
                    enabled = !isSubmitting,
                    onValueChange = {
                        secretCode = it
                        localError = null
                        hasSubmitted = false
                    },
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

                when (val status = availability) {
                    is RoomCodeAvailability.Checking -> {
                        Text(
                            text = "Checking...",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 2.dp),
                        )
                    }
                    is RoomCodeAvailability.Available -> {
                        Text(
                            text = "\"${status.code}\" is available",
                            style = MaterialTheme.typography.labelSmall,
                            color = availableGreen,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 2.dp),
                        )
                    }
                    is RoomCodeAvailability.Taken -> {
                        Text(
                            text = "\"${status.code}\" already exists!",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 2.dp),
                        )
                    }
                    RoomCodeAvailability.Idle -> Unit
                }
            }

            SettingsInputField(
                label = "Your Display Name",
                value = displayName,
                placeholder = "e.g. Nawshin, Mom, Dad",
                enabled = !isSubmitting,
                onValueChange = {
                    displayName = it.take(32)
                    localError = null
                    hasSubmitted = false
                },
            )

            if (!activeError.isNullOrBlank()) {
                Text(
                    text = activeError,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlatChipButton(
                    label = "Cancel",
                    primary = false,
                    enabled = !isSubmitting,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                FlatChipButton(
                    label = if (isSubmitting) "Creating..." else "Create",
                    primary = true,
                    enabled = canCreate,
                    onClick = {
                        val cleanGroup = groupName.trim()
                        val cleanCode = secretCode.trim()
                        val cleanName = displayName.trim()
                        val nameErr = validateGroupDisplayName(cleanName)
                        when {
                            cleanGroup.isEmpty() -> localError = "Please enter a group name."
                            cleanCode.isEmpty() -> localError = "Please enter a group secret code."
                            nameErr != null -> localError = nameErr
                            isCodeTaken -> localError = "\"$cleanCode\" already exists!"
                            else -> {
                                localError = null
                                hasSubmitted = true
                                onConfirm(cleanGroup, cleanCode, cleanName)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
internal fun JoinGroupDialog(
    initialDisplayName: String,
    isSubmitting: Boolean = false,
    submitError: String? = null,
    successNonce: Int = 0,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit = onDismiss,
    onConfirm: (secretCode: String, displayName: String) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    var secretCode by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf(initialDisplayName) }
    var showCode by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var hasSubmitted by remember { mutableStateOf(false) }
    val initialSuccessNonce = remember { successNonce }

    LaunchedEffect(successNonce) {
        if (hasSubmitted && successNonce > initialSuccessNonce) {
            onSuccess()
        }
    }

    val canJoin = !isSubmitting &&
        secretCode.trim().isNotEmpty() &&
        displayName.trim().isNotEmpty()
    val activeError = localError ?: if (hasSubmitted) submitError else null

    Dialog(onDismissRequest = { if (!isSubmitting) onDismiss() }) {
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
                enabled = !isSubmitting,
                onValueChange = {
                    secretCode = it
                    localError = null
                    hasSubmitted = false
                },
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
                enabled = !isSubmitting,
                onValueChange = {
                    displayName = it.take(32)
                    localError = null
                    hasSubmitted = false
                },
            )

            if (!activeError.isNullOrBlank()) {
                Text(
                    text = activeError,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlatChipButton(
                    label = "Cancel",
                    primary = false,
                    enabled = !isSubmitting,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                FlatChipButton(
                    label = if (isSubmitting) "Joining..." else "Join",
                    primary = true,
                    enabled = canJoin,
                    onClick = {
                        val cleanCode = secretCode.trim()
                        val cleanName = displayName.trim()
                        val nameErr = validateGroupDisplayName(cleanName)
                        when {
                            cleanCode.isEmpty() -> localError = "Please enter the group secret code."
                            nameErr != null -> localError = nameErr
                            else -> {
                                localError = null
                                hasSubmitted = true
                                onConfirm(cleanCode, cleanName)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private val GROUP_INVITE_HANDLE_REGEX = Regex("^[a-zA-Z0-9_.-]{3,30}$")

@Composable
private fun AddGroupMemberDialog(
    groupName: String,
    onCheckHandleExists: suspend (String) -> Boolean?,
    onDismiss: () -> Unit,
    onConfirm: (normalizedHandle: String) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val scope = rememberCoroutineScope()
    var handleInput by remember { mutableStateOf("") }
    var isChecking by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = { if (!isChecking) onDismiss() }) {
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
                text = "Add Member",
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )

            Text(
                text = "Invite someone to ${groupName.ifEmpty { "this group" }} by their @handle (also restores access if previously removed).",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
            )

            SettingsInputField(
                label = "User @handle",
                value = handleInput,
                placeholder = "@username",
                enabled = !isChecking,
                onValueChange = {
                    handleInput = it.take(32)
                    errorMessage = null
                },
            )

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlatChipButton(
                    label = "Cancel",
                    primary = false,
                    onClick = { if (!isChecking) onDismiss() },
                    modifier = Modifier.weight(1f),
                )
                FlatChipButton(
                    label = if (isChecking) "Checking…" else "Add",
                    primary = true,
                    onClick = {
                        if (isChecking) return@FlatChipButton
                        val clean = handleInput.trim().removePrefix("@").trim()
                        if (clean.isEmpty()) {
                            errorMessage = "Please enter an @handle."
                            return@FlatChipButton
                        }
                        if (!GROUP_INVITE_HANDLE_REGEX.matches(clean)) {
                            errorMessage = "Handle must be 3–30 letters, numbers, '.', '_', or '-'."
                            return@FlatChipButton
                        }
                        isChecking = true
                        errorMessage = null
                        scope.launch {
                            val exists = try {
                                onCheckHandleExists(clean)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Throwable) {
                                null
                            }
                            isChecking = false
                            when (exists) {
                                true -> onConfirm(clean)
                                false -> errorMessage = "User @$clean not found."
                                null -> errorMessage = "Unable to verify @$clean right now. Try again."
                            }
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
    enabled: Boolean = true,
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
                    enabled = enabled,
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
