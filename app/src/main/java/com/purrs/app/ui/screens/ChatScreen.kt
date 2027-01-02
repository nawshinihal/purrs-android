package com.purrs.app.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.purrs.app.data.AppearanceActions
import com.purrs.app.data.ChatMessage
import com.purrs.app.data.ExperienceMode
import com.purrs.app.data.GroupMember
import com.purrs.app.data.PinnedItem
import com.purrs.app.data.PurrsAccent
import com.purrs.app.data.PurrsConstants
import com.purrs.app.data.RoomSwitcherActions
import com.purrs.app.data.SavedRoom
import com.purrs.app.data.SavedSticker
import com.purrs.app.data.StorageMediaActions
import com.purrs.app.media.PurrSoundPlayer
import com.purrs.app.media.VoicePlaybackState
import com.purrs.app.ui.components.AttachmentSheet
import com.purrs.app.ui.components.ComposerBar
import com.purrs.app.ui.components.DaySeparator
import com.purrs.app.ui.components.ExpandableMoodBar
import com.purrs.app.ui.components.FlatChipButton
import com.purrs.app.ui.components.FullscreenVideoDialog
import com.purrs.app.ui.components.GamesSheet
import com.purrs.app.ui.components.GifStudioDialog
import com.purrs.app.ui.components.ImageLightbox
import com.purrs.app.ui.components.MessageRow
import com.purrs.app.ui.components.PinnedMessagesBar
import com.purrs.app.ui.components.PurrParticleOverlay
import com.purrs.app.ui.components.RoomSwitcherDrawer
import com.purrs.app.ui.components.SettingsDrawer
import com.purrs.app.ui.components.StickerEmojiSheet
import com.purrs.app.ui.components.StickerStudioDialog
import com.purrs.app.ui.components.UpdateBanner
import com.purrs.app.ui.theme.PurrsThemeTokens
import com.purrs.app.ui.viewmodel.LightboxMedia
import com.purrs.app.ui.viewmodel.PurrsUiState
import com.purrs.app.update.UpdateState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.system.exitProcess

private sealed interface ChatListItem {
    val stableKey: String
    val itemType: String

    data class DayHeader(val dayKey: String, val label: String) : ChatListItem {
        override val stableKey: String = "day_$dayKey"
        override val itemType: String = "day_header"
    }

    data class MessageEntry(
        val message: ChatMessage,
        val isGroupedWithPrev: Boolean,
        val showMeta: Boolean,
    ) : ChatListItem {
        override val stableKey: String = "msg_${message.id}"
        override val itemType: String = "msg_${message.type}"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: PurrsUiState,
    voicePlayback: VoicePlaybackState,
    onDraftChanged: (String) -> Unit,
    onSendText: () -> Unit,
    onRetryFailedMessage: (ChatMessage) -> Unit,
    onAppendEmoji: (String) -> Unit,
    onSendEmojiSticker: (String) -> Unit,
    onSendSavedSticker: (SavedSticker) -> Unit,
    onDeleteSavedSticker: (SavedSticker) -> Unit,
    onImagePicked: (Uri?) -> Unit,
    onVideoPicked: (Uri?) -> Unit,
    onDocumentPicked: (Uri?) -> Unit,
    onClearPendingImage: () -> Unit,
    onSendPendingPhoto: () -> Unit,
    onOpenStickerStudio: () -> Unit,
    onCloseStickerStudio: () -> Unit,
    onSendCustomStickerBytes: (ByteArray, String) -> Unit,
    onSaveCustomMediaSticker: (ByteArray, String, String) -> Unit,
    onOpenGifStudio: () -> Unit,
    onCloseGifStudio: () -> Unit,
    onSendEncodedGifBytes: (ByteArray) -> Unit,
    onSendDoodleBytes: (ByteArray) -> Unit,
    onResolveMediaFile: suspend (ChatMessage) -> File,
    onPrepareDocumentForViewing: suspend (ChatMessage) -> Pair<File, String>,
    onSaveVideoToGallery: (ChatMessage) -> Unit,
    onSaveDocumentToDownloads: (ChatMessage) -> Unit,
    onStartVoiceRecord: () -> Unit,
    onCancelVoiceRecord: () -> Unit,
    onSendVoiceRecord: () -> Unit,
    onToggleVoicePlayback: (ChatMessage) -> Unit,
    onSeekVoicePlayback: (ChatMessage, Float) -> Unit,
    onReplyTo: (ChatMessage) -> Unit,
    onClearReply: () -> Unit,
    onEditMessage: (ChatMessage) -> Unit,
    onCancelEdit: () -> Unit,
    onUnsendMessage: (String) -> Unit,
    onToggleReaction: (String, String) -> Unit,
    onTogglePinMessage: (ChatMessage) -> Unit,
    onUnpinNote: (String) -> Unit,
    onUpdateMood: (String) -> Unit,
    onUpdateNickname: (String, String, (Boolean) -> Unit) -> Unit,
    onSendPurr: () -> Unit,
    onLaunchGame: (String) -> Unit,
    onPlayTttCell: (ChatMessage, Int) -> Unit,
    onResetTtt: (ChatMessage) -> Unit,
    onPlayRpsChoice: (ChatMessage, String) -> Unit,
    onResetRps: (ChatMessage) -> Unit,
    onPlayC4Column: (ChatMessage, Int) -> Unit,
    onResetC4: (ChatMessage) -> Unit,
    onSubmitGmaAnswer: (ChatMessage, String) -> Unit,
    onNextGmaPrompt: (ChatMessage) -> Unit,
    onQueensSolved: (ChatMessage, Long) -> Unit,
    onNewQueensBoard: (ChatMessage) -> Unit,
    onSetHangmanWord: (ChatMessage, String, String) -> Unit,
    onGuessHangmanLetter: (ChatMessage, Char) -> Unit,
    onNextHangmanRound: (ChatMessage) -> Unit,
    onTangoSolved: (ChatMessage, Long) -> Unit,
    onNewTangoBoard: (ChatMessage) -> Unit,
    onOpenLightbox: (ChatMessage) -> Unit,
    onCloseLightbox: () -> Unit,
    onSaveLightboxImage: (LightboxMedia) -> Unit,
    onRetryLoad: () -> Unit,
    onReconnectAndSync: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    appearanceActions: AppearanceActions,
    storageActions: StorageMediaActions,
    roomActions: RoomSwitcherActions,
    onRemoveGroupMember: (GroupMember) -> Unit,
    onDeleteGroup: () -> Unit,
    onExitGroup: () -> Unit,
    onSignOut: () -> Unit = {},
    onLogout: () -> Unit,
    onPanicExit: () -> Unit,
    onShowToast: (String) -> Unit,
    onShowErrorToast: (String) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val context = LocalContext.current
    val appContext = context.applicationContext
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val purrSoundPlayer = remember(appContext) { PurrSoundPlayer(appContext) }
    DisposableEffect(purrSoundPlayer) {
        onDispose { purrSoundPlayer.release() }
    }

    var showEmojiSheet by remember { mutableStateOf(false) }
    var emojiSheetInitialTab by remember { mutableIntStateOf(0) }
    var doodleBaseBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showAttachmentSheet by remember { mutableStateOf(false) }
    var showGamesSheet by remember { mutableStateOf(false) }
    var showRoomSwitcher by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var actionTargetMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var fullscreenVideoMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var openingDocumentId by remember { mutableStateOf<String?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var highlightedMessageId by remember { mutableStateOf<String?>(null) }
    var highlightJob by remember { mutableStateOf<Job?>(null) }

    val performPanicExit: () -> Unit = {
        purrSoundPlayer.release()
        onPanicExit()
        context.findActivity()?.finishAndRemoveTask()
        exitProcess(0)
    }

    // Purr shake animation + multi-pulse waveform vibration matching Purrs web
    val shakeOffset = remember { Animatable(0f) }
    LaunchedEffect(state.purrShakeNonce) {
        try {
            if (state.purrShakeNonce > 0) {
                triggerPurrVibration(context)
                val pattern = listOf(-4f, 4.5f, -4f, 4f, -3f, 3f, -2f, 2f, -1f, 0f)
                for (dx in pattern) {
                    shakeOffset.animateTo(dx, animationSpec = tween(95))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Non-fatal shake effect
        }
    }

    // Native Android Photo Picker (no legacy storage permissions needed)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        onImagePicked(uri)
    }

    // Native Android Video Picker
    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        onVideoPicked(uri)
    }

    // Native Android Document Picker
    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        onDocumentPicked(uri)
    }

    // Native Android Camera Capture (saves to FileProvider cache/camera/)
    val cameraCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val captured = pendingCameraUri
        pendingCameraUri = null
        if (success && captured != null) {
            onImagePicked(captured)
        }
    }

    // Audio file picker for hot-swapping filesDir/purr.mp3 without rebuilding
    val purrAudioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch(Dispatchers.IO) {
            val saved = runCatching {
                val targetFile = PurrSoundPlayer.customFile(appContext)
                val tmpFile = File(appContext.filesDir, "${PurrSoundPlayer.CUSTOM_PURR_FILE_NAME}.tmp")
                val copiedBytes = appContext.contentResolver.openInputStream(uri)?.use { input ->
                    tmpFile.outputStream().use { output -> input.copyTo(output) }
                } ?: 0L
                if (copiedBytes <= 0L) {
                    tmpFile.delete()
                    false
                } else {
                    if (!tmpFile.renameTo(targetFile)) {
                        tmpFile.copyTo(targetFile, overwrite = true)
                        tmpFile.delete()
                    }
                    true
                }
            }.getOrDefault(false)

            if (saved) {
                purrSoundPlayer.reload()
                withContext(Dispatchers.Main) {
                    onShowToast("Custom purr sound updated 🐾")
                }
            } else {
                withContext(Dispatchers.Main) {
                    onShowErrorToast("Could not load selected audio file")
                }
            }
        }
    }

    // Audio recording permission launcher
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onStartVoiceRecord()
        } else {
            onShowToast("Microphone permission required")
        }
    }

    // Android 13+ (API 33+) notification permission for discreet unread badge counts
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    LaunchedEffect(Unit) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Non-fatal permission prompt check
        }
    }

    val launchVoiceRecord = {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            onStartVoiceRecord()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val launchImagePicker = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val launchVideoPicker = {
        videoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
        )
    }

    val launchDocumentPicker = {
        documentPickerLauncher.launch(arrayOf("*/*"))
    }

    val launchCameraCapture = {
        runCatching {
            val cameraDir = File(appContext.cacheDir, "camera").apply { mkdirs() }
            val photoFile = File(cameraDir, "capture_${System.currentTimeMillis()}.jpg")
            val photoUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                photoFile,
            )
            pendingCameraUri = photoUri
            cameraCaptureLauncher.launch(photoUri)
        }.onFailure { err ->
            pendingCameraUri = null
            onShowErrorToast(err.message ?: "Unable to open camera")
        }
        Unit
    }

    val launchDrawOnTopDoodle: (ChatMessage) -> Unit = { msg ->
        coroutineScope.launch {
            try {
                val bmp = withContext(Dispatchers.IO) {
                    val file = onResolveMediaFile(msg)
                    BitmapFactory.decodeFile(file.absolutePath)
                }
                if (bmp != null) {
                    doodleBaseBitmap = bmp
                    emojiSheetInitialTab = 2
                    showEmojiSheet = true
                } else {
                    onShowErrorToast("Unable to open doodle for editing")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                onShowErrorToast(t.message ?: "Unable to load doodle")
            }
        }
    }

    val openDocumentMessage: (ChatMessage) -> Unit = { msg ->
        if (openingDocumentId == null && !msg.isOptimistic) {
            openingDocumentId = msg.id
            coroutineScope.launch {
                try {
                    val (file, mime) = onPrepareDocumentForViewing(msg)
                    val contentUri = FileProvider.getUriForFile(
                        appContext,
                        "${appContext.packageName}.fileprovider",
                        file,
                    )
                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(contentUri, mime)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    try {
                        context.startActivity(viewIntent)
                    } catch (_: ActivityNotFoundException) {
                        onSaveDocumentToDownloads(msg)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    onShowErrorToast(t.message ?: "Unable to open document")
                } finally {
                    openingDocumentId = null
                }
            }
        }
    }

    // Build reverse-ordered list for bottom-anchored LazyColumn(reverseLayout = true)
    val reversedItems = remember(state.messages) {
        try {
            buildReversedChatItems(state.messages)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    val listState = rememberLazyListState()
    val showJumpBottom by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 2 }
    }
    var scrolledUpUnreadCount by remember { mutableIntStateOf(0) }
    var lastObservedLatestId by remember { mutableStateOf<String?>(null) }

    val jumpToMessage: (String?) -> Unit = { targetId ->
        if (targetId.isNullOrEmpty()) {
            onShowToast("Original message not found")
        } else {
            val targetIdx = reversedItems.indexOfFirst { entry ->
                entry is ChatListItem.MessageEntry && entry.message.id == targetId
            }
            if (targetIdx == -1) {
                onShowToast("Original message not found")
            } else {
                highlightJob?.cancel()
                highlightJob = coroutineScope.launch {
                    listState.animateScrollToItem(targetIdx)
                    highlightedMessageId = targetId
                    delay(1400L)
                    if (highlightedMessageId == targetId) {
                        highlightedMessageId = null
                    }
                }
            }
        }
    }

    LaunchedEffect(showJumpBottom) {
        if (!showJumpBottom) {
            scrolledUpUnreadCount = 0
        }
    }

    // Auto-scroll smoothly when new message or bumped Guess My Answer round arrives near bottom
    val latestMsg = state.messages.lastOrNull()
    val latestMsgId = latestMsg?.id
    val latestMsgTs = latestMsg?.ts ?: 0L
    val latestIsMine = latestMsg?.sender == state.activeSender
    val latestIsGma = latestMsg?.type == "game" && latestMsg.game == "gma"
    LaunchedEffect(latestMsgId, latestMsgTs) {
        try {
            if (latestMsgId != null) {
                val prevId = lastObservedLatestId
                lastObservedLatestId = latestMsgId
                if (latestIsMine || latestIsGma || listState.firstVisibleItemIndex <= 2) {
                    scrolledUpUnreadCount = 0
                    listState.animateScrollToItem(0)
                } else if (prevId != null && prevId != latestMsgId) {
                    scrolledUpUnreadCount += 1
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Non-fatal scroll update
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bg)
                .offset { IntOffset(shakeOffset.value.roundToInt(), 0) },
        ) {
            // Flat minimalist header (keep "Purrs" title permanently regardless of nicknames)
            ChatHeader(
                headerTitle = if (state.isCurrentRoomGroup && state.currentGroupName.isNotEmpty()) {
                    state.currentGroupName
                } else {
                    "Purrs"
                },
                activeSender = state.activeSender,
                nicknames = state.nicknames,
                isConnected = state.isConnected,
                otherOnline = state.otherOnline,
                otherPresenceLastSeen = state.otherPresenceLastSeen,
                isGroupRoom = state.isGroupRoom,
                onlineMembers = state.onlineMembers,
                knownMemberCount = maxOf(state.knownMembers.size, state.currentGroupMembers.size),
                isComfortMode = state.preferences.isComfortMode,
                hasUnreadOtherRooms = state.totalUnreadOtherRooms > 0,
                onRoomsClick = { showRoomSwitcher = true },
                onStatusDotClick = onReconnectAndSync,
                onGamesClick = { showGamesSheet = true },
                onPurrClick = {
                    purrSoundPlayer.play()
                    onSendPurr()
                },
                onPurrLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    purrAudioPickerLauncher.launch(arrayOf("audio/*"))
                },
                onSettingsClick = { showSettings = true },
                onPanicExit = performPanicExit,
            )

            // Slim 1-line collapsible pinned message bar (up to 10 pins)
            PinnedMessagesBar(
                pinnedItems = state.pinnedItems,
                onSelectPin = { pin -> jumpToMessage(pin.messageId) },
                onUnpin = { pin -> onUnpinNote(pin.id) },
            )

            // Slim expandable mood bar showing both users' (or group members') current moods
            ExpandableMoodBar(
                activeSender = state.activeSender,
                myMood = state.myMood,
                otherMood = state.otherMood,
                allMoods = state.allMoods,
                knownMembers = state.knownMembers,
                nicknames = state.effectiveDisplayNames,
                isGroupRoom = state.isGroupRoom,
                onSelectMood = onUpdateMood,
            )

            // Non-intrusive update banner if an update is available and dialog was dismissed
            val availableVersion = when (val st = state.updateState) {
                is UpdateState.Available -> st.info.versionName
                is UpdateState.ReadyToInstall -> st.info.versionName
                else -> null
            }
            if (availableVersion != null && !state.showUpdateDialog) {
                UpdateBanner(
                    versionName = availableVersion,
                    onClick = onOpenUpdateDialog,
                )
            }

            // Quiet non-inline connection notice strip (only shown after reconnect grace window)
            val connNotice = state.connectionNotice
            if (connNotice != null && !state.isConnected) {
                ConnectionNoticeBar(
                    message = connNotice,
                    onRetry = onReconnectAndSync,
                )
            }

        // Messages stage
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds(),
        ) {
            when {
                state.isLoadingRoom -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = colors.accent,
                        )
                    }
                }

                state.roomError != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = state.roomError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.error,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        FlatChipButton(
                            label = "Retry",
                            primary = true,
                            onClick = onRetryLoad,
                        )
                    }
                }

                reversedItems.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No purrs yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textMuted,
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(
                            items = reversedItems,
                            key = { it.stableKey },
                            contentType = { it.itemType },
                        ) { entry ->
                            when (entry) {
                                is ChatListItem.DayHeader -> DaySeparator(label = entry.label)
                                is ChatListItem.MessageEntry -> {
                                    val msg = entry.message
                                    val isOutgoing = msg.sender == state.activeSender
                                    val isSeen = isOutgoing && !msg.isOptimistic && msg.ts <= state.otherReadTs
                                    MessageRow(
                                        message = msg,
                                        activeSender = state.activeSender,
                                        nicknames = state.effectiveDisplayNames,
                                        isOutgoing = isOutgoing,
                                        isGroupedWithPrev = entry.isGroupedWithPrev,
                                        showMeta = entry.showMeta,
                                        isSeen = isSeen,
                                        isHighlighted = highlightedMessageId == msg.id,
                                        showSenderName = state.isGroupRoom,
                                        compactMode = state.preferences.compactMode,
                                        mediaExpiryDays = state.storageUsage?.expiryDays ?: 7,
                                        voicePlayback = voicePlayback,
                                        onLongPress = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            actionTargetMessage = msg
                                        },
                                        onDoubleTap = {
                                            if (!msg.isOptimistic) {
                                                onToggleReaction(msg.id, "love")
                                            }
                                        },
                                        onSwipeReply = { onReplyTo(msg) },
                                        onJumpToMessage = { id -> jumpToMessage(id) },
                                        onImageClick = { onOpenLightbox(msg) },
                                        onDrawOnTopDoodle = { launchDrawOnTopDoodle(msg) },
                                        onRetrySend = { onRetryFailedMessage(msg) },
                                        onOpenVideoFullscreen = { fullscreenVideoMessage = msg },
                                        onOpenDocument = { openDocumentMessage(msg) },
                                        openingDocumentId = openingDocumentId,
                                        resolveMediaFile = onResolveMediaFile,
                                        onToggleVoice = { onToggleVoicePlayback(msg) },
                                        onSeekVoice = { frac -> onSeekVoicePlayback(msg, frac) },
                                        onPlayTttCell = { idx -> onPlayTttCell(msg, idx) },
                                        onResetTtt = { onResetTtt(msg) },
                                        onPlayRpsChoice = { pick -> onPlayRpsChoice(msg, pick) },
                                        onResetRps = { onResetRps(msg) },
                                        onPlayC4Column = { col -> onPlayC4Column(msg, col) },
                                        onResetC4 = { onResetC4(msg) },
                                        onSubmitGmaAnswer = { answer -> onSubmitGmaAnswer(msg, answer) },
                                        onNextGmaPrompt = { onNextGmaPrompt(msg) },
                                        onQueensSolved = { ms -> onQueensSolved(msg, ms) },
                                        onNewQueensBoard = { onNewQueensBoard(msg) },
                                        onSetHangmanWord = { word, hint -> onSetHangmanWord(msg, word, hint) },
                                        onGuessHangmanLetter = { ch -> onGuessHangmanLetter(msg, ch) },
                                        onNextHangmanRound = { onNextHangmanRound(msg) },
                                        onTangoSolved = { ms -> onTangoSolved(msg, ms) },
                                        onNewTangoBoard = { onNewTangoBoard(msg) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Jump to latest button with unread count badge
            JumpToLatestButton(
                visible = showJumpBottom,
                unreadCount = scrolledUpUnreadCount,
                onClick = {
                    scrolledUpUnreadCount = 0
                    coroutineScope.launch { listState.animateScrollToItem(0) }
                },
            )

            // Flat toast / error pill
            ToastPillOverlay(
                message = state.toastMessage,
                isError = state.toastIsError,
            )
        }

        // Real-time typing indicator
        AnimatedVisibility(visible = state.otherIsTyping) {
            TypingIndicatorRow(
                typingMembers = state.typingMembers,
                nicknames = state.nicknames,
                isGroupRoom = state.isGroupRoom,
            )
        }

        // Bottom composer bar
        ComposerBar(
            draftText = state.draftText,
            replyTarget = state.replyTarget,
            editTarget = state.editTarget,
            pendingImageUri = state.pendingImageUri,
            isProcessingImage = state.isProcessingImage,
            processingAttachmentLabel = state.processingAttachmentLabel,
            isRecordingVoice = state.isRecordingVoice,
            recordingElapsedSec = state.recordingElapsedSec,
            isComfortMode = state.preferences.isComfortMode,
            onDraftChanged = onDraftChanged,
            onSendText = onSendText,
            onClearReply = onClearReply,
            onCancelEdit = onCancelEdit,
            onOpenAttachmentSheet = { showAttachmentSheet = true },
            onClearPendingImage = onClearPendingImage,
            onSendPendingPhoto = onSendPendingPhoto,
            onOpenStickerStudio = onOpenStickerStudio,
            onOpenGifStudio = onOpenGifStudio,
            onOpenEmojiStickerSheet = {
                doodleBaseBitmap = null
                emojiSheetInitialTab = 0
                showEmojiSheet = true
            },
            onStartVoiceRecord = launchVoiceRecord,
            onCancelVoiceRecord = onCancelVoiceRecord,
            onSendVoiceRecord = onSendVoiceRecord,
        )
        }

        // Floating 🐾 / 💕 purr overlay matching Purrs web
        PurrParticleOverlay(purrNonce = state.purrShakeNonce)

        // Subtle left-edge swipe trigger to open Room Switcher without blocking chat/header taps
        if (!showRoomSwitcher && !showSettings) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(top = 64.dp, bottom = 76.dp)
                    .width(20.dp)
                    .fillMaxHeight()
                    .pointerInput(Unit) {
                        try {
                            var dragAccum = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { dragAccum = 0f },
                                onDragEnd = { dragAccum = 0f },
                                onDragCancel = { dragAccum = 0f },
                                onHorizontalDrag = { _, dragAmount ->
                                    if (dragAmount > 0f) {
                                        dragAccum += dragAmount
                                        if (dragAccum > 36f) {
                                            dragAccum = 0f
                                            showRoomSwitcher = true
                                        }
                                    }
                                },
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            // Non-fatal gesture guard
                        }
                    },
            )
        }

        // Minimal flat Discord-style left Room Switcher drawer (lazy: only mounted when opened)
        if (showRoomSwitcher) {
            RoomSwitcherDrawer(
                activeRoomHash = state.activeRoomHash,
                activeSecretCode = state.activeSecretCode,
                activeSender = state.activeSender,
                activeDisplayName = state.activeDisplayName,
                isActiveRoomGroup = state.isCurrentRoomGroup,
                activeGroupName = state.currentGroupName,
                savedRooms = state.savedRooms,
                unreadRoomCounts = state.unreadRoomCounts,
                roomActions = roomActions,
                isGroupActionLoading = state.isGroupActionLoading,
                groupActionError = state.groupActionError,
                groupActionSuccessNonce = state.groupActionSuccessNonce,
                onShowToast = onShowToast,
                onDismiss = { showRoomSwitcher = false },
            )
        }

        // Plain Messenger-style right-to-left slide-out Settings drawer
        SettingsDrawer(
            visible = showSettings,
            preferences = state.preferences,
            messages = state.messages,
            nicknames = state.nicknames,
            knownMembers = state.knownMembers,
            deviceUserId = state.deviceUserId,
            activeSender = state.activeSender,
            activeRoomHash = state.activeRoomHash,
            activeSecretCode = state.activeSecretCode,
            savedRooms = state.savedRooms,
            isCurrentRoomGroup = state.isCurrentRoomGroup,
            currentGroupName = state.currentGroupName,
            currentGroupAdminId = state.effectiveGroupAdminId,
            isCurrentUserGroupAdmin = state.isAdmin,
            currentGroupMembers = state.currentGroupMembers,
            serverRoomId = state.serverRoomId,
            roomHashPrefix = state.roomHashPrefix,
            codeLength = state.codeLength,
            connectionStatus = state.connectionStatus,
            lastSyncSummary = state.lastSyncSummary,
            lastSyncError = state.lastSyncError,
            updateState = state.updateState,
            resolveMediaFile = onResolveMediaFile,
            onJumpToMessage = { id -> jumpToMessage(id) },
            onOpenImage = onOpenLightbox,
            onOpenVideo = { msg -> fullscreenVideoMessage = msg },
            onOpenDocument = { msg -> openDocumentMessage(msg) },
            onUpdateNickname = onUpdateNickname,
            onDismiss = { showSettings = false },
            appearanceActions = appearanceActions,
            storageActions = storageActions,
            roomActions = roomActions,
            isGroupActionLoading = state.isGroupActionLoading,
            groupActionError = state.groupActionError,
            groupActionSuccessNonce = state.groupActionSuccessNonce,
            onRemoveGroupMember = onRemoveGroupMember,
            onDeleteGroup = onDeleteGroup,
            onExitGroup = onExitGroup,
            feedHandle = state.feedUser?.handle,
            onSignOut = onSignOut,
            onReconnectAndSync = onReconnectAndSync,
            onCheckForUpdates = onCheckForUpdates,
            onShowToast = onShowToast,
            onLogout = onLogout,
            onPanicExit = performPanicExit,
        )
    }

    // WhatsApp-style paperclip attachment sheet (Gallery, Camera, Document, Video)
    if (showAttachmentSheet) {
        AttachmentSheet(
            onDismiss = { showAttachmentSheet = false },
            onSelectGallery = launchImagePicker,
            onSelectCamera = launchCameraCapture,
            onSelectDocument = launchDocumentPicker,
            onSelectVideo = launchVideoPicker,
        )
    }

    // Emoji, Stickers & Doodle Bottom Sheet (Games kept exclusively in top header gamepad button)
    if (showEmojiSheet) {
        StickerEmojiSheet(
            savedStickers = state.savedStickers,
            draftText = state.draftText,
            initialTab = emojiSheetInitialTab,
            doodleBaseBitmap = doodleBaseBitmap,
            onClearDoodleBase = { doodleBaseBitmap = null },
            onDismiss = {
                showEmojiSheet = false
                doodleBaseBitmap = null
            },
            onSelectEmoji = onAppendEmoji,
            onDraftChanged = onDraftChanged,
            onSelectEmojiSticker = onSendEmojiSticker,
            onSelectSavedSticker = onSendSavedSticker,
            onDeleteSavedSticker = onDeleteSavedSticker,
            onPickStickerFromGallery = launchImagePicker,
            onSendDoodleBytes = { bytes ->
                doodleBaseBitmap = null
                onSendDoodleBytes(bytes)
            },
        )
    }

    // Mini Games Bottom Sheet (opened from top header gamepad icon)
    if (showGamesSheet) {
        GamesSheet(
            onDismiss = { showGamesSheet = false },
            onLaunchGame = onLaunchGame,
        )
    }

    // Long-press Message Actions & Quick Reactions Sheet
    actionTargetMessage?.let { target ->
        val isPinned = state.pinnedItems.any { pin ->
            pin.messageId == target.id ||
                pin.text == "${PurrsConstants.senderInitial(target.sender)}: ${PurrsConstants.messagePreviewLabel(target)}"
        }
        MessageActionSheet(
            message = target,
            activeSender = state.activeSender,
            isPinned = isPinned,
            onDismiss = { actionTargetMessage = null },
            onReact = { key ->
                actionTargetMessage = null
                onToggleReaction(target.id, key)
            },
            onReply = {
                actionTargetMessage = null
                onReplyTo(target)
            },
            onCopy = if (target.text.isNotBlank()) {
                {
                    actionTargetMessage = null
                    clipboard.setText(AnnotatedString(target.text))
                    onShowToast("Copied")
                }
            } else {
                null
            },
            onTogglePin = {
                actionTargetMessage = null
                onTogglePinMessage(target)
            },
            onEdit = {
                actionTargetMessage = null
                onEditMessage(target)
            },
            onDrawOnTop = {
                actionTargetMessage = null
                launchDrawOnTopDoodle(target)
            },
            onUnsend = {
                actionTargetMessage = null
                onUnsendMessage(target.id)
            },
        )
    }

    // Full-screen Native Gallery Photo Viewer
    if (state.lightboxItems.isNotEmpty()) {
        ImageLightbox(
            items = state.lightboxItems,
            initialIndex = state.lightboxInitialIndex,
            saveStates = state.mediaSaveStates,
            onDismiss = onCloseLightbox,
            onSaveToGallery = onSaveLightboxImage,
        )
    }

    // Full-screen Native Video Player Dialog
    fullscreenVideoMessage?.let { videoMsg ->
        FullscreenVideoDialog(
            message = videoMsg,
            resolveMediaFile = onResolveMediaFile,
            saveState = state.mediaSaveStates[videoMsg.id] ?: com.purrs.app.ui.viewmodel.MediaSaveState.Idle,
            onSaveToGallery = { onSaveVideoToGallery(videoMsg) },
            onDismiss = { fullscreenVideoMessage = null },
        )
    }

    // Sticker Cutout & Shapes Studio Dialog
    state.stickerStudioUri?.let { uri ->
        StickerStudioDialog(
            uri = uri,
            onDismiss = onCloseStickerStudio,
            onSendSticker = { bytes, mimeType ->
                onSendCustomStickerBytes(bytes, mimeType)
            },
            onSaveSticker = { bytes, mimeType ->
                onSaveCustomMediaSticker(bytes, mimeType, "sticker")
            },
            onError = onShowErrorToast,
        )
    }

    // 12-Expression Animated GIF Maker Studio Dialog
    state.gifStudioUri?.let { uri ->
        GifStudioDialog(
            uri = uri,
            onDismiss = onCloseGifStudio,
            onSendGif = { bytes ->
                onSendEncodedGifBytes(bytes)
            },
            onSaveGif = { bytes ->
                onSaveCustomMediaSticker(bytes, "image/gif", "gif")
            },
            onError = onShowErrorToast,
        )
    }
}

@Composable
private fun BoxScope.JumpToLatestButton(
    visible: Boolean,
    unreadCount: Int,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(150)),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(14.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .padding(top = 6.dp, end = 4.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.surface)
                    .border(BorderStroke(1.dp, colors.borderStrong), CircleShape)
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = "Scroll to bottom",
                    tint = colors.text,
                    modifier = Modifier.size(19.dp),
                )
            }

            if (unreadCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(CircleShape)
                        .background(colors.accent)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = colors.accentFg,
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxScope.ToastPillOverlay(
    message: String?,
    isError: Boolean,
) {
    val colors = PurrsThemeTokens.colors
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(140)),
        exit = fadeOut(tween(180)),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 12.dp, start = 16.dp, end = 16.dp),
    ) {
        message?.let { text ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isError) colors.error else colors.toastBg)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isError) androidx.compose.ui.graphics.Color.White else colors.toastFg,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatHeader(
    headerTitle: String,
    activeSender: String,
    nicknames: Map<String, String>,
    isConnected: Boolean,
    otherOnline: Boolean,
    otherPresenceLastSeen: Long,
    isGroupRoom: Boolean,
    onlineMembers: List<String>,
    knownMemberCount: Int,
    isComfortMode: Boolean,
    hasUnreadOtherRooms: Boolean,
    onRoomsClick: () -> Unit,
    onStatusDotClick: () -> Unit,
    onGamesClick: () -> Unit,
    onPurrClick: () -> Unit,
    onPurrLongClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onPanicExit: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val otherOnlineMembers = remember(onlineMembers, activeSender, nicknames) {
        onlineMembers.filter { it != activeSender }.map { PurrsConstants.displayName(it, nicknames) }
    }
    val hasOtherOnline = isConnected && (if (isGroupRoom) otherOnlineMembers.isNotEmpty() else otherOnline)
    val presenceText = if (isGroupRoom) {
        when {
            otherOnlineMembers.isEmpty() -> "$knownMemberCount members"
            otherOnlineMembers.size <= 2 -> "${otherOnlineMembers.joinToString(", ")} online"
            else -> "${otherOnlineMembers.take(2).joinToString(", ")} +${otherOnlineMembers.size - 2} online"
        }
    } else {
        val otherKey = PurrsConstants.otherSender(activeSender)
        val otherLabel = if (otherKey.isNotEmpty()) {
            PurrsConstants.displayName(otherKey, nicknames)
        } else {
            otherOnlineMembers.firstOrNull() ?: "Online"
        }
        if (otherOnline) {
            if (otherLabel == "Online") "Online" else "$otherLabel online"
        } else {
            formatRelativeLastSeen(otherPresenceLastSeen, if (otherLabel == "Online") "Last seen" else otherLabel)
        }
    }
    val headerHeight = if (isComfortMode) 60.dp else 54.dp
    val headerIconBtnSize = if (isComfortMode) 42.dp else 34.dp
    val headerIconSize = if (isComfortMode) 22.dp else 18.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(headerHeight)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    IconButton(
                        onClick = onRoomsClick,
                        modifier = Modifier.size(headerIconBtnSize),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Menu,
                            contentDescription = "Rooms",
                            tint = colors.textMuted,
                            modifier = Modifier.size(headerIconSize),
                        )
                    }
                    if (hasUnreadOtherRooms) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 6.dp, end = 6.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colors.accent),
                        )
                    }
                }

                var lastPurrsTapAt by remember { mutableLongStateOf(0L) }
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .then(
                            if (isComfortMode) {
                                // Double-tap panic exit intentionally disabled in Comfort mode
                                Modifier
                            } else {
                                Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    val now = System.currentTimeMillis()
                                    if (now - lastPurrsTapAt < 500L) {
                                        lastPurrsTapAt = 0L
                                        onPanicExit()
                                    } else {
                                        lastPurrsTapAt = now
                                    }
                                }
                            }
                        )
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = headerTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                        maxLines = 1,
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surfaceSubtle)
                        .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (hasOtherOnline) colors.statusOnline else colors.statusOffline),
                    )
                    Text(
                        text = presenceText,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                        maxLines = 1,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(if (isComfortMode) 32.dp else 26.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onStatusDotClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isComfortMode) 10.dp else 8.dp)
                            .clip(CircleShape)
                            .background(if (isConnected) colors.statusOnline else colors.statusOffline),
                    )
                }

                IconButton(
                    onClick = onGamesClick,
                    modifier = Modifier.size(headerIconBtnSize),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SportsEsports,
                        contentDescription = "Mini games",
                        tint = colors.textMuted,
                        modifier = Modifier.size(headerIconSize),
                    )
                }

                Box(
                    modifier = Modifier
                        .size(headerIconBtnSize)
                        .clip(CircleShape)
                        .combinedClickable(
                            onClick = onPurrClick,
                            onLongClick = onPurrLongClick,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Pets,
                        contentDescription = "Send a purr (long-press to change sound)",
                        tint = colors.textMuted,
                        modifier = Modifier.size(headerIconSize),
                    )
                }

                IconButton(
                    onClick = onSettingsClick,
                    modifier = Modifier.size(headerIconBtnSize),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        tint = colors.textMuted,
                        modifier = Modifier.size(headerIconSize),
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = colors.border)
    }
}

@Composable
private fun ConnectionNoticeBar(
    message: String,
    onRetry: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceSubtle),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
                maxLines = 1,
            )
            Text(
                text = "Retry",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.accent,
                modifier = Modifier
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        HorizontalDivider(thickness = 1.dp, color = colors.border)
    }
}

@Composable
private fun TypingIndicatorRow(
    typingMembers: Set<String>,
    nicknames: Map<String, String> = emptyMap(),
    isGroupRoom: Boolean,
) {
    val colors = PurrsThemeTokens.colors
    val typingLabel = remember(typingMembers, nicknames, isGroupRoom) {
        if (typingMembers.isEmpty()) {
            "Typing"
        } else {
            val names = typingMembers.map { PurrsConstants.displayName(it, nicknames) }
            val firstName = names.firstOrNull().orEmpty()
            if (names.size == 1 && firstName.isNotEmpty()) "$firstName is typing"
            else "${names.take(2).joinToString(", ")} are typing"
        }
    }
    val infiniteTransition = rememberInfiniteTransition(label = "typing")
    val dot1 by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse),
        label = "d1",
    )
    val dot2 by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(500, delayMillis = 150), RepeatMode.Reverse),
        label = "d2",
    )
    val dot3 by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(500, delayMillis = 300), RepeatMode.Reverse),
        label = "d3",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = typingLabel,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
        )
        listOf(dot1, dot2, dot3).forEach { alphaVal ->
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .alpha(alphaVal)
                    .clip(CircleShape)
                    .background(colors.textMuted),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MessageActionSheet(
    message: ChatMessage,
    activeSender: String,
    isPinned: Boolean,
    onDismiss: () -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onCopy: (() -> Unit)? = null,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onDrawOnTop: () -> Unit = {},
    onUnsend: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isMine = message.sender == activeSender
    val myCurrentReaction = message.reactions[activeSender]

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        tonalElevation = 0.dp,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Quick Reactions Row
            if (!message.isOptimistic) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    PurrsConstants.REACTIONS.forEach { reaction ->
                        val selected = myCurrentReaction == reaction.key
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(if (selected) colors.iconActiveBg else colors.surfaceSubtle)
                                .border(
                                    width = 1.dp,
                                    color = if (selected) colors.accent else colors.border,
                                    shape = CircleShape,
                                )
                                .clickable { onReact(reaction.key) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(text = reaction.emoji, fontSize = 22.sp)
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = colors.border)
            }

            ActionMenuRow(
                icon = Icons.AutoMirrored.Rounded.Reply,
                label = "Reply",
                tint = colors.text,
                onClick = onReply,
            )

            if (onCopy != null) {
                ActionMenuRow(
                    icon = Icons.Rounded.ContentCopy,
                    label = "Copy",
                    tint = colors.text,
                    onClick = onCopy,
                )
            }

            if (!message.isOptimistic) {
                ActionMenuRow(
                    icon = Icons.Rounded.PushPin,
                    label = if (isPinned) "Unpin" else "Pin",
                    tint = colors.text,
                    onClick = onTogglePin,
                )
            }

            if (isMine && message.type == "text" && !message.isOptimistic) {
                ActionMenuRow(
                    icon = Icons.Rounded.Edit,
                    label = "Edit",
                    tint = colors.text,
                    onClick = onEdit,
                )
            }

            if (message.type == "doodle" && !message.isOptimistic) {
                ActionMenuRow(
                    icon = Icons.Rounded.Brush,
                    label = "Draw on top",
                    tint = colors.text,
                    onClick = onDrawOnTop,
                )
            }

            if (isMine && !message.isOptimistic) {
                ActionMenuRow(
                    icon = Icons.Rounded.DeleteOutline,
                    label = "Unsend",
                    tint = colors.error,
                    onClick = onUnsend,
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ActionMenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(19.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = tint,
        )
    }
}

private fun buildReversedChatItems(messages: List<ChatMessage>): List<ChatListItem> {
    if (messages.isEmpty()) return emptyList()

    val chronological = ArrayList<ChatListItem>(messages.size + 4)
    var lastDayKey = ""

    for (i in messages.indices) {
        val msg = messages[i]
        val prev = messages.getOrNull(i - 1)
        val next = messages.getOrNull(i + 1)

        val dayKey = getDayKey(msg.ts)
        if (dayKey != lastDayKey) {
            chronological.add(ChatListItem.DayHeader(dayKey, formatDayLabel(msg.ts)))
            lastDayKey = dayKey
        }

        val isGroupedWithPrev = prev != null &&
            prev.sender == msg.sender &&
            getDayKey(prev.ts) == dayKey &&
            (msg.ts - prev.ts) in 0L..PurrsConstants.GROUP_WINDOW_MS

        val isLastInGroup = next == null ||
            next.sender != msg.sender ||
            getDayKey(next.ts) != dayKey ||
            (next.ts - msg.ts) > PurrsConstants.GROUP_WINDOW_MS

        chronological.add(
            ChatListItem.MessageEntry(
                message = msg,
                isGroupedWithPrev = isGroupedWithPrev,
                showMeta = isLastInGroup || msg.edited || msg.isOptimistic,
            )
        )
    }

    return chronological.asReversed()
}

private fun getDayKey(timestamp: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
    return "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
}

private fun formatDayLabel(timestamp: Long): String {
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = timestamp }

    val startOfToday = Calendar.getInstance().apply {
        set(now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val startOfTarget = Calendar.getInstance().apply {
        set(target.get(Calendar.YEAR), target.get(Calendar.MONTH), target.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val diffDays = ((startOfToday - startOfTarget) / 86_400_000L).toInt()
    return when (diffDays) {
        0 -> "Today"
        1 -> "Yesterday"
        else -> {
            val pattern = if (target.get(Calendar.YEAR) == now.get(Calendar.YEAR)) "MMM d" else "MMM d, yyyy"
            SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timestamp))
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun triggerPurrVibration(context: Context) {
    runCatching {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return

        // Matches web navigator.vibrate([40, 30, 60, 30, 40, 30, 60])
        val timings = longArrayOf(0L, 40L, 30L, 60L, 30L, 40L, 30L, 60L)
        vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
    }
}

private fun formatRelativeLastSeen(ts: Long, initial: String): String {
    if (ts <= 0L) return "$initial offline"
    val diffMs = (System.currentTimeMillis() - ts).coerceAtLeast(0L)
    val diffMin = (diffMs / 60_000L).toInt()
    if (diffMin < 1) return "$initial active just now"
    if (diffMin < 60) return "$initial active ${diffMin}m ago"
    val diffHr = diffMin / 60
    if (diffHr < 24) return "$initial active ${diffHr}h ago"
    val diffDays = diffHr / 24
    return "$initial active ${diffDays}d ago"
}
