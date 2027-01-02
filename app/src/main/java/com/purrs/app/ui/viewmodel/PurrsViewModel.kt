package com.purrs.app.ui.viewmodel

import android.Manifest
import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import com.purrs.app.BuildConfig
import com.purrs.app.PurrsApplication
import com.purrs.app.crypto.PurrsCrypto
import com.purrs.app.data.ActiveSession
import com.purrs.app.data.BlockedEntry
import com.purrs.app.data.ChatMessage
import com.purrs.app.data.CloudStorageUsage
import com.purrs.app.data.ExperienceMode
import com.purrs.app.data.FeedPost
import com.purrs.app.data.FeedUser
import com.purrs.app.data.GameStateData
import com.purrs.app.data.GroupMember
import com.purrs.app.data.MediaExpiredException
import com.purrs.app.data.MyRoomSummary
import com.purrs.app.data.PinnedItem
import com.purrs.app.data.PurrsAccent
import com.purrs.app.data.PurrsApiClient
import com.purrs.app.data.PurrsConstants
import com.purrs.app.data.PurrsSocketEvent
import com.purrs.app.data.QueensEngine
import com.purrs.app.data.ReplySnapshot
import com.purrs.app.data.RoomBannedException
import com.purrs.app.data.RoomCodeConflictException
import com.purrs.app.data.RoomNotFoundException
import com.purrs.app.data.RoomSnapshot
import com.purrs.app.data.SavedRoom
import com.purrs.app.data.SavedSticker
import com.purrs.app.data.StorageFullException
import com.purrs.app.data.TangoEngine
import com.purrs.app.data.UserPreferences
import com.purrs.app.data.isMediaExpiredError
import com.purrs.app.data.local.LocalChatStore
import com.purrs.app.data.local.MessageEntity
import com.purrs.app.data.local.RoomEntity
import com.purrs.app.data.local.SyncStatus
import com.purrs.app.media.HumanCheckResult
import com.purrs.app.media.HumanContentChecker
import com.purrs.app.media.ImageProcessor
import com.purrs.app.media.VoicePlaybackState
import com.purrs.app.media.VoicePlayerManager
import com.purrs.app.media.VoiceRecorderManager
import com.purrs.app.update.InstallLaunchResult
import com.purrs.app.update.UpdateState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.SecretKey

data class LightboxMedia(
    val messageId: String = "",
    val mediaKey: String?,
    val iv: String,
    val mimeType: String?,
    val localMediaPath: String?,
)

sealed interface MediaSaveState {
    data object Idle : MediaSaveState
    data object Saving : MediaSaveState
    data object Saved : MediaSaveState
    data class Failed(val message: String) : MediaSaveState
}

data class PurrsUiState(
    val isAuthenticated: Boolean = false,
    val showWelcome: Boolean = false,
    // Feed profile auth state (@handle + 6-digit PIN)
    val isFeedSignedIn: Boolean = false,
    val feedUser: FeedUser? = null,
    val isAuthLoading: Boolean = false,
    val authError: String? = null,
    val authSuccessMessage: String? = null,
    val authResetSuccessNonce: Int = 0,
    // Synced Rooms List state (GET /api/rooms/mine)
    val showGateScreen: Boolean = false,
    val myRooms: List<MyRoomSummary> = emptyList(),
    val isLoadingMyRooms: Boolean = false,
    val myRoomsError: String? = null,
    val isUnlockingMyRoom: Boolean = false,
    val unlockMyRoomError: String? = null,
    val unlockMyRoomSuccessNonce: Int = 0,
    val blockedUsers: List<BlockedEntry> = emptyList(),
    // Non-humans-only Pet Feed state (/feed)
    val showPetFeedScreen: Boolean = false,
    val feedPosts: List<FeedPost> = emptyList(),
    val isLoadingFeed: Boolean = false,
    val feedError: String? = null,
    val isPostingFeed: Boolean = false,
    val feedPostStatus: String? = null,
    val feedPostError: String? = null,
    val feedPostSuccessNonce: Int = 0,
    // Gate state
    val secretCodeInput: String = "",
    val displayNameInput: String = "",
    val stayLoggedIn: Boolean = true,
    val isJoiningAnotherRoom: Boolean = false,
    val isUnlocking: Boolean = false,
    val gateError: String? = null,
    val gateShakeNonce: Int = 0,
    val isGroupActionLoading: Boolean = false,
    val groupActionError: String? = null,
    val groupActionSuccessNonce: Int = 0,
    // Chat state
    val deviceUserId: String = "",
    val activeSender: String = "me",
    val activeDisplayName: String = "",
    val activeRoomHash: String = "",
    val activeSecretCode: String = "",
    val serverRoomId: String = "",
    val roomHashPrefix: String = "",
    val codeLength: Int = 0,
    val savedRooms: List<SavedRoom> = emptyList(),
    val unreadRoomCounts: Map<String, Int> = emptyMap(),
    val isCurrentRoomGroup: Boolean = false,
    val currentGroupName: String = "",
    val currentGroupCreatorId: String = "",
    val currentGroupAdminId: String = "",
    val currentGroupIsAdmin: Boolean? = null,
    val currentGroupMembers: List<GroupMember> = emptyList(),
    val groupCoAdminIds: Set<String> = emptySet(),
    val isConnected: Boolean = false, // True ONLY when Socket.IO connected AND join_room ACKed ok:true
    val connectionStatus: String = "Disconnected",
    val connectionNotice: String? = null, // Quiet non-inline status/retry notice shown only after grace window
    val lastSyncSummary: String = "Not synced yet",
    val lastSyncError: String? = null,
    val isLoadingRoom: Boolean = false,
    val roomError: String? = null,
    val otherOnline: Boolean = false,
    val otherPresenceLastSeen: Long = 0L,
    val otherReadTs: Long = 0L,
    val otherIsTyping: Boolean = false,
    val typingMembers: Set<String> = emptySet(),
    val onlineMembers: List<String> = emptyList(),
    val memberLastSeen: Map<String, Long> = emptyMap(),
    val messages: List<ChatMessage> = emptyList(),
    val savedStickers: List<SavedSticker> = emptyList(),
    val myMood: String = "",
    val otherMood: String = "",
    val allMoods: Map<String, String> = emptyMap(),
    val nicknames: Map<String, String> = emptyMap(),
    val pinnedItems: List<PinnedItem> = emptyList(),
    // Composer & overlays
    val draftText: String = "",
    val replyTarget: ReplySnapshot? = null,
    val editTarget: ChatMessage? = null,
    val pendingImageUri: Uri? = null,
    val stickerStudioUri: Uri? = null,
    val gifStudioUri: Uri? = null,
    val isProcessingImage: Boolean = false,
    val processingAttachmentLabel: String? = null,
    val isRecordingVoice: Boolean = false,
    val recordingElapsedSec: Int = 0,
    val lightboxItems: List<LightboxMedia> = emptyList(),
    val lightboxInitialIndex: Int = 0,
    val mediaSaveStates: Map<String, MediaSaveState> = emptyMap(),
    val toastMessage: String? = null,
    val toastIsError: Boolean = false,
    val purrShakeNonce: Int = 0,
    val preferences: UserPreferences = UserPreferences(),
    val storageUsage: CloudStorageUsage? = null,
    val updateState: UpdateState = UpdateState.Idle,
    val showUpdateDialog: Boolean = false,
) {
    val knownMembers: Set<String>
        get() {
            val set = LinkedHashSet<String>()
            if (activeSender.isNotEmpty()) set.add(activeSender)
            messages.forEach { if (it.sender.isNotEmpty()) set.add(it.sender) }
            onlineMembers.forEach { if (it.isNotEmpty()) set.add(it) }
            currentGroupMembers.forEach { if (it.name.isNotEmpty()) set.add(it.name) }
            return set
        }

    val isGroupRoom: Boolean
        get() = isCurrentRoomGroup || knownMembers.size >= 3

    val effectiveGroupAdminId: String
        get() = currentGroupAdminId.ifEmpty { currentGroupCreatorId }

    val isAdmin: Boolean
        get() {
            if (!isCurrentRoomGroup) return false
            if (currentGroupIsAdmin != null) return currentGroupIsAdmin
            val admin = effectiveGroupAdminId.trim()
            if (admin.isNotEmpty() &&
                (admin.equals(deviceUserId, ignoreCase = true) ||
                    admin.equals(activeSender, ignoreCase = true) ||
                    admin.equals(feedUser?.id.orEmpty(), ignoreCase = true))
            ) {
                return true
            }
            if (groupCoAdminIds.isEmpty()) return false
            val myIds = listOf(deviceUserId, activeSender, feedUser?.id.orEmpty())
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
            return myIds.any { it in groupCoAdminIds }
        }

    val totalUnreadOtherRooms: Int
        get() = unreadRoomCounts.entries.sumOf { (hash, count) ->
            if (hash != activeRoomHash && count > 0) count else 0
        }

    val isCurrentUserGroupCreator: Boolean
        get() = isAdmin

    /**
     * Effective display labels for mood row & mini-games:
     * honors partner-set nicknames first, falling back to the user's entered
     * display name for activeSender when no nickname has been set for them.
     */
    val effectiveDisplayNames: Map<String, String>
        get() {
            val myNick = nicknames[activeSender]?.trim()
            val myDisplay = activeDisplayName.trim()
            return if (myNick.isNullOrEmpty() && myDisplay.isNotEmpty() && activeSender.isNotEmpty()) {
                nicknames + (activeSender to myDisplay)
            } else {
                nicknames
            }
        }
}

class PurrsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PurrsApplication
    private val apiClient = app.apiClient
    private val socketClient = app.socketClient
    private val mediaRepository = app.mediaRepository
    private val sessionStore = app.sessionStore
    private val localChatStore = LocalChatStore(application)
    private val appUpdater = app.appUpdater
    private val notificationManager = app.notificationManager

    private val voiceRecorder = VoiceRecorderManager(application)
    private val voicePlayer = VoicePlayerManager(application, mediaRepository, viewModelScope)

    val voicePlayback: StateFlow<VoicePlaybackState> = voicePlayer.state

    private val initialPrefs = try { sessionStore.loadPreferences() } catch (_: Throwable) { UserPreferences() }
    private val initialSavedRooms = try { sessionStore.loadSavedRooms() } catch (_: Throwable) { emptyList() }
    private val initialUnreadCounts = try { sessionStore.loadRoomUnreadCounts() } catch (_: Throwable) { emptyMap() }
    private val initialBlockedUsers = try { sessionStore.loadBlockedUsers() } catch (_: Throwable) { emptyList() }
    private val initialFeedToken = try { sessionStore.loadFeedToken() } catch (_: Throwable) { null }
    private val initialFeedUser = try { sessionStore.loadFeedUser() } catch (_: Throwable) { null }
    private val initialFeedSignedIn = !initialFeedToken.isNullOrBlank() && initialFeedUser != null
    private val initialShowWelcome = try {
        !sessionStore.hasSeenWelcome() && sessionStore.loadSession() == null && !initialFeedSignedIn
    } catch (_: Throwable) {
        false
    }

    private val deviceId: String = try {
        sessionStore.getOrCreateDeviceId()
    } catch (_: Throwable) {
        "dev-${UUID.randomUUID()}"
    }

    private val _uiState = MutableStateFlow(
        PurrsUiState(
            showWelcome = initialShowWelcome,
            isFeedSignedIn = initialFeedSignedIn,
            feedUser = if (initialFeedSignedIn) initialFeedUser else null,
            deviceUserId = deviceId,
            preferences = initialPrefs,
            savedRooms = initialSavedRooms,
            unreadRoomCounts = initialUnreadCounts,
            blockedUsers = initialBlockedUsers,
        )
    )
    val uiState: StateFlow<PurrsUiState> = _uiState.asStateFlow()

    private var activeSession: ActiveSession? = null
    @Volatile
    private var isAwaitingCandidateJoin: Boolean = false
    @Volatile
    private var evictingRoomHash: String? = null
    private var recentAdminActionKey: String? = null
    private var recentAdminActionAtMs: Long = 0L
    private var hasCompletedInitialJoin: Boolean = false
    private var isAppForeground: Boolean = true
    private var unreadCount: Int = 0
    private val unreadMessageIds = LinkedHashSet<String>()
    private val inFlightAutoSave = ConcurrentHashMap<String, Boolean>()
    private val autoSaveSemaphore = Semaphore(1)
    private val pinnedNoteToMessageId = mutableMapOf<String, String>()
    private data class PendingOutgoingText(
        val tempId: String,
        val roomHash: String,
        val text: String,
        val replyTo: ReplySnapshot?,
    )
    private val pendingTextQueue = ArrayDeque<PendingOutgoingText>()
    private var isFlushingTextQueue: Boolean = false
    private var isTypingLocal: Boolean = false
    private var typingDebounceJob: Job? = null
    private var typingStopJob: Job? = null
    private var recordingTimerJob: Job? = null
    private var toastJob: Job? = null
    private var syncJob: Job? = null
    private var updateJob: Job? = null
    private var pendingConnectErrorJob: Job? = null
    private var outboxRetryJob: Job? = null
    private var localRoomsObserverJob: Job? = null
    private var otherRoomsUnreadPollJob: Job? = null
    private var otherRoomsUnreadRefreshJob: Job? = null
    private val isRefreshingOtherRoomsUnread = AtomicBoolean(false)
    @Volatile
    private var lastOtherRoomsUnreadCheckAtMs: Long = 0L

    init {
        try {
            observeCachedRooms()
        } catch (_: Throwable) {
            // Safe startup guard
        }
        if (initialFeedSignedIn) {
            try {
                apiClient.setAuthToken(initialFeedToken)
                socketClient.setAuthToken(initialFeedToken)
            } catch (_: Throwable) {
                // Safe startup guard
            }
        }
        try {
            observeSocketEvents()
        } catch (_: Throwable) {
            // Safe startup guard
        }
        try {
            observeCachedRooms()
        } catch (_: Throwable) {
            // Safe startup guard
        }
        if (initialFeedSignedIn) {
            try {
                fetchMyRooms()
                fetchBlockedUsers()
            } catch (_: Throwable) {
                // Safe startup guard
            }
            try {
                tryAutoResumeSession()
            } catch (_: Throwable) {
                // Safe startup guard
            }
        }
        try {
            checkForUpdates(manual = false)
        } catch (_: Throwable) {
            // Safe startup guard
        }
    }

    // ---------- Feed Profile Auth (@handle + 6-digit PIN) ----------

    fun clearAuthFeedback() {
        _uiState.update { it.copy(authError = null, authSuccessMessage = null) }
    }

    suspend fun checkFeedHandleAvailable(handle: String): Boolean? = try {
        apiClient.checkHandleAvailable(handle)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }

    suspend fun checkFeedHandleExists(handle: String): Boolean? {
        val clean = handle.trim().removePrefix("@")
        if (clean.isEmpty()) return false
        return when (checkFeedHandleAvailable(clean)) {
            false -> true
            true -> false
            null -> null
        }
    }

    fun loginFeedUser(handle: String, pin: String) {
        val cleanHandle = handle.trim().removePrefix("@")
        val cleanPin = pin.trim()
        if (cleanHandle.isEmpty() || cleanPin.length != 6) {
            _uiState.update { it.copy(authError = "Enter a valid @handle and 6-digit PIN.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthLoading = true, authError = null, authSuccessMessage = null) }
            try {
                val result = apiClient.loginFeedUser(cleanHandle, cleanPin)
                sessionStore.saveFeedSession(result.token, result.user)
                apiClient.setAuthToken(result.token)
                socketClient.setAuthToken(result.token)
                _uiState.update { state ->
                    state.copy(
                        isAuthLoading = false,
                        isFeedSignedIn = true,
                        feedUser = result.user,
                        showGateScreen = false,
                        isJoiningAnotherRoom = false,
                        authError = null,
                        authSuccessMessage = null,
                        displayNameInput = state.displayNameInput.ifBlank { result.user.displayName },
                    )
                }
                fetchMyRooms()
                fetchBlockedUsers()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isAuthLoading = false,
                        authError = t.message ?: "Unable to sign in.",
                    )
                }
            }
        }
    }

    fun registerFeedUser(
        handle: String,
        displayName: String,
        pin: String,
        recoveryPhone: String,
    ) {
        val cleanHandle = handle.trim().removePrefix("@")
        val cleanName = displayName.trim()
        val cleanPin = pin.trim()
        val cleanPhone = recoveryPhone.trim()
        if (cleanHandle.isEmpty() || cleanName.isEmpty() || cleanPin.length != 6 || cleanPhone.isEmpty()) {
            _uiState.update { it.copy(authError = "Please complete all required fields.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthLoading = true, authError = null, authSuccessMessage = null) }
            try {
                val result = apiClient.registerFeedUser(
                    handle = cleanHandle,
                    displayName = cleanName,
                    pin = cleanPin,
                    recoveryPhone = cleanPhone,
                )
                sessionStore.saveFeedSession(result.token, result.user)
                apiClient.setAuthToken(result.token)
                socketClient.setAuthToken(result.token)
                _uiState.update { state ->
                    state.copy(
                        isAuthLoading = false,
                        isFeedSignedIn = true,
                        feedUser = result.user,
                        showGateScreen = false,
                        isJoiningAnotherRoom = false,
                        authError = null,
                        authSuccessMessage = null,
                        displayNameInput = state.displayNameInput.ifBlank { result.user.displayName },
                    )
                }
                fetchMyRooms()
                fetchBlockedUsers()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isAuthLoading = false,
                        authError = t.message ?: "Unable to create account.",
                    )
                }
            }
        }
    }

    fun resetFeedPin(
        handle: String,
        recoveryPhone: String,
        newPin: String,
    ) {
        val cleanHandle = handle.trim().removePrefix("@")
        val cleanPhone = recoveryPhone.trim()
        val cleanPin = newPin.trim()
        if (cleanHandle.isEmpty() || cleanPhone.isEmpty() || cleanPin.length != 6) {
            _uiState.update { it.copy(authError = "Enter @handle, recovery phone, and new 6-digit PIN.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthLoading = true, authError = null, authSuccessMessage = null) }
            try {
                apiClient.resetFeedPin(
                    handle = cleanHandle,
                    recoveryPhone = cleanPhone,
                    newPin = cleanPin,
                )
                _uiState.update {
                    it.copy(
                        isAuthLoading = false,
                        authError = null,
                        authSuccessMessage = "PIN updated. You can sign in now.",
                        authResetSuccessNonce = it.authResetSuccessNonce + 1,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isAuthLoading = false,
                        authError = t.message ?: "Unable to reset PIN.",
                    )
                }
            }
        }
    }

    fun fetchMyRooms() {
        val token = try { sessionStore.loadFeedToken() } catch (_: Throwable) { null }
        if (token.isNullOrBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMyRooms = true, myRoomsError = null) }
            try {
                val rooms = apiClient.getMyRooms(token)
                val saved = runCatching { sessionStore.loadSavedRooms() }.getOrDefault(emptyList())
                runCatching {
                    localChatStore.upsertRooms(
                        rooms.map { r ->
                            RoomEntity(
                                roomCode = r.codeHash.ifBlank { r.roomCode },
                                title = r.groupName.ifBlank { "Room #${r.codeHash.take(6)}" },
                                isGroup = r.isGroup,
                                updatedAt = r.joinedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                                isBlocked = false,
                            )
                        }
                    )
                }
                _uiState.update {
                    it.copy(
                        myRooms = rooms,
                        savedRooms = saved,
                        isLoadingMyRooms = false,
                        myRoomsError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingMyRooms = false,
                        myRoomsError = t.message ?: "Unable to load rooms.",
                    )
                }
            }
        }
    }

    fun openGateScreenFromRooms() {
        _uiState.update { state ->
            state.copy(
                showGateScreen = true,
                isJoiningAnotherRoom = true,
                secretCodeInput = "",
                displayNameInput = state.displayNameInput.ifBlank {
                    state.feedUser?.displayName?.ifBlank { state.feedUser.handle }.orEmpty()
                },
                gateError = null,
            )
        }
    }

    fun backToRoomsList() {
        syncJob?.cancel()
        setLocalTyping(false)
        cancelVoiceRecording()
        voicePlayer.stop()
        socketClient.disconnect()
        pendingConnectErrorJob?.cancel()
        pendingTextQueue.clear()
        isFlushingTextQueue = false
        isAwaitingCandidateJoin = false
        evictingRoomHash = null
        activeSession = null
        hasCompletedInitialJoin = false
        pinnedNoteToMessageId.clear()

        _uiState.update { state ->
            state.copy(
                isAuthenticated = false,
                showGateScreen = false,
                isJoiningAnotherRoom = false,
                isUnlocking = false,
                gateError = null,
                activeRoomHash = "",
                activeSecretCode = "",
                serverRoomId = "",
                messages = emptyList(),
                pinnedItems = emptyList(),
                draftText = "",
                replyTarget = null,
                editTarget = null,
                isConnected = false,
                connectionStatus = "Disconnected",
                connectionNotice = null,
                savedRooms = runCatching { sessionStore.loadSavedRooms() }.getOrDefault(state.savedRooms),
            )
        }
        fetchMyRooms()
    }

    fun clearUnlockMyRoomError() {
        _uiState.update { it.copy(unlockMyRoomError = null) }
    }

    fun fetchBlockedUsers() {
        val token = try { sessionStore.loadFeedToken() } catch (_: Throwable) { null }
        if (token.isNullOrBlank()) return
        viewModelScope.launch {
            try {
                val remote = apiClient.getBlockedUsers(token)
                _uiState.update { state ->
                    val merged = (remote + state.blockedUsers)
                        .distinctBy { it.id.lowercase() }
                    state.copy(blockedUsers = merged)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Keep local blocked list on network error
            }
        }
    }

    fun reportSyncedRoom(room: MyRoomSummary, label: String, reason: String) {
        val cleanReason = reason.trim().ifEmpty { "Reported by user" }
        val targetId = room.codeHash.ifBlank { room.roomCode.ifBlank { room.roomId } }
        val targetType = if (room.isGroup) "group" else "room"
        runCatching {
            sessionStore.recordLocalReport(
                targetId = targetId,
                targetLabel = label,
                targetType = targetType,
                reason = cleanReason,
            )
        }
        val token = try { sessionStore.loadFeedToken() } catch (_: Throwable) { null }
        if (!token.isNullOrBlank() && targetId.isNotBlank()) {
            viewModelScope.launch {
                try {
                    apiClient.submitReport(token, targetType, targetId, label, cleanReason)
                    showToast("Report submitted. Thank you.")
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    showErrorToast(t.message ?: "Unable to submit report")
                }
            }
        } else {
            showToast("Report submitted. Thank you.")
        }
    }

    fun reportCurrentRoom(targetLabel: String, reason: String) {
        val state = _uiState.value
        val cleanReason = reason.trim().ifEmpty { "Reported by user" }
        val targetId = activeSession?.roomHash ?: state.activeRoomHash
        val targetType = if (state.isCurrentRoomGroup) "group" else "room"
        runCatching {
            sessionStore.recordLocalReport(
                targetId = targetId,
                targetLabel = targetLabel,
                targetType = targetType,
                reason = cleanReason,
            )
        }
        val token = try { sessionStore.loadFeedToken() } catch (_: Throwable) { null }
        if (!token.isNullOrBlank() && targetId.isNotBlank()) {
            viewModelScope.launch {
                try {
                    apiClient.submitReport(token, targetType, targetId, targetLabel, cleanReason)
                    showToast("Report submitted. Thank you.")
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    showErrorToast(t.message ?: "Unable to submit report")
                }
            }
        } else {
            showToast("Report submitted. Thank you.")
        }
    }

    fun blockSyncedRoom(room: MyRoomSummary, label: String) {
        val targetId = room.codeHash.ifBlank { room.roomCode.ifBlank { room.roomId } }.trim()
        if (targetId.isEmpty()) return
        val cleanLabel = label.trim().ifEmpty { "Room #${targetId.take(6)}" }
        val roomCode = room.roomCode.ifBlank { room.codeHash }
        val updated = runCatching {
            sessionStore.addBlockedUser(
                BlockedEntry(
                    id = targetId,
                    label = cleanLabel,
                    roomCode = roomCode,
                )
            )
        }.getOrDefault(_uiState.value.blockedUsers)
        _uiState.update { it.copy(blockedUsers = updated) }
        val token = try { sessionStore.loadFeedToken() } catch (_: Throwable) { null }
        viewModelScope.launch {
            if (!token.isNullOrBlank()) {
                try {
                    apiClient.blockUser(token, targetId, cleanLabel, roomCode)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    showErrorToast(t.message ?: "Blocked locally; server sync failed")
                }
            }
            leaveMyRoom(room)
            showToast("Blocked $cleanLabel")
        }
    }

    fun unblockUser(entry: BlockedEntry) {
        val updated = runCatching {
            sessionStore.removeBlockedUser(entry.id)
        }.getOrDefault(_uiState.value.blockedUsers.filterNot { it.id == entry.id })
        _uiState.update { it.copy(blockedUsers = updated) }
        val token = try { sessionStore.loadFeedToken() } catch (_: Throwable) { null }
        viewModelScope.launch {
            if (!token.isNullOrBlank()) {
                try {
                    apiClient.unblockUser(token, entry.id)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    showErrorToast(t.message ?: "Unable to sync unblock with server")
                }
            }
            fetchMyRooms()
            showToast("Unblocked ${entry.label}")
        }
    }

    // ---------- Non-Humans-Only Pet Feed ----------

    fun openPetFeed() {
        _uiState.update {
            it.copy(
                showPetFeedScreen = true,
                showGateScreen = false,
                feedError = null,
            )
        }
        fetchFeedPosts()
    }

    fun closePetFeed() {
        _uiState.update {
            it.copy(
                showPetFeedScreen = false,
                feedPostError = null,
                feedPostStatus = null,
            )
        }
    }

    fun clearFeedPostFeedback() {
        _uiState.update { it.copy(feedPostError = null, feedPostStatus = null) }
    }

    fun fetchFeedPosts() {
        val token = try { sessionStore.loadFeedToken() } catch (_: Throwable) { null }
        if (token.isNullOrBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingFeed = true, feedError = null) }
            try {
                val posts = apiClient.getFeedPosts(token)
                _uiState.update {
                    it.copy(
                        feedPosts = posts,
                        isLoadingFeed = false,
                        feedError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingFeed = false,
                        feedError = t.message ?: "Unable to load Feed.",
                    )
                }
            }
        }
    }

    fun submitPetFeedPost(imageUri: Uri, caption: String) {
        val token = try { sessionStore.loadFeedToken() } catch (_: Throwable) { null }
        if (token.isNullOrBlank()) {
            _uiState.update { it.copy(feedPostError = "Please sign in again.") }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPostingFeed = true,
                    feedPostError = null,
                    feedPostStatus = "Checking image on-device…",
                )
            }
            try {
                // Step 1: On-device ML Kit Face & Pose gate (fail-closed)
                when (val check = HumanContentChecker.checkImage(app, imageUri)) {
                    is HumanCheckResult.HumanDetected -> {
                        _uiState.update {
                            it.copy(
                                isPostingFeed = false,
                                feedPostStatus = null,
                                feedPostError = check.reason,
                            )
                        }
                        return@launch
                    }

                    is HumanCheckResult.Error -> {
                        _uiState.update {
                            it.copy(
                                isPostingFeed = false,
                                feedPostStatus = null,
                                feedPostError = check.message,
                            )
                        }
                        return@launch
                    }

                    HumanCheckResult.SafeNonHuman -> Unit
                }

                // Step 2: Compress photo to JPEG (max 1280px) on IO dispatcher
                _uiState.update { it.copy(feedPostStatus = "Preparing photo…") }
                val jpegBytes = withContext(Dispatchers.IO) {
                    encodeFeedPhotoJpeg(imageUri)
                }

                // Step 3: Upload to R2 & create post
                _uiState.update { it.copy(feedPostStatus = "Uploading photo…") }
                val mediaUrl = apiClient.uploadFeedPhotoBytes(jpegBytes)
                val created = apiClient.createFeedPost(
                    token = token,
                    caption = caption.trim(),
                    mediaUrl = mediaUrl,
                    mediaType = "image",
                )

                _uiState.update { state ->
                    state.copy(
                        feedPosts = listOf(created) + state.feedPosts.filterNot { it.id == created.id },
                        isPostingFeed = false,
                        feedPostStatus = null,
                        feedPostError = null,
                        feedPostSuccessNonce = state.feedPostSuccessNonce + 1,
                    )
                }
                showToast("Posted to Feed")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isPostingFeed = false,
                        feedPostStatus = null,
                        feedPostError = t.message ?: "Unable to publish post.",
                    )
                }
            }
        }
    }

    private fun encodeFeedPhotoJpeg(imageUri: Uri): ByteArray {
        val rawBitmap = app.contentResolver.openInputStream(imageUri)?.use { input ->
            android.graphics.BitmapFactory.decodeStream(input)
        } ?: throw IllegalStateException("Unable to decode selected photo.")
        val maxDim = 1280
        val w = rawBitmap.width
        val h = rawBitmap.height
        val scaled = if (w > maxDim || h > maxDim) {
            val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
            android.graphics.Bitmap.createScaledBitmap(
                rawBitmap,
                (w * ratio).toInt().coerceAtLeast(1),
                (h * ratio).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            rawBitmap
        }
        val out = java.io.ByteArrayOutputStream()
        scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
        if (scaled !== rawBitmap) scaled.recycle()
        rawBitmap.recycle()
        return out.toByteArray()
    }

    fun reactToFeedPost(postId: String, reactionType: String) {
        val token = try { sessionStore.loadFeedToken() } catch (_: Throwable) { null }
        if (token.isNullOrBlank()) return
        viewModelScope.launch {
            try {
                val (counts, myReaction) = apiClient.reactToFeedPost(token, postId, reactionType)
                _uiState.update { state ->
                    state.copy(
                        feedPosts = state.feedPosts.map { post ->
                            if (post.id == postId) {
                                post.copy(
                                    reactionCounts = counts,
                                    myReaction = myReaction,
                                )
                            } else {
                                post
                            }
                        }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showErrorToast(t.message ?: "Unable to update reaction")
            }
        }
    }

    fun reportFeedPost(postId: String) {
        val token = try { sessionStore.loadFeedToken() } catch (_: Throwable) { null }
        if (token.isNullOrBlank()) return
        viewModelScope.launch {
            try {
                apiClient.reportFeedPost(token, postId)
                showToast("Post reported. Thank you.")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showErrorToast(t.message ?: "Unable to report post")
            }
        }
    }

    fun deleteFeedPost(postId: String) {
        val token = try { sessionStore.loadFeedToken() } catch (_: Throwable) { null }
        if (token.isNullOrBlank()) return
        viewModelScope.launch {
            try {
                apiClient.deleteFeedPost(token, postId)
                _uiState.update { state ->
                    state.copy(feedPosts = state.feedPosts.filterNot { it.id == postId })
                }
                showToast("Post deleted")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showErrorToast(t.message ?: "Unable to delete post")
            }
        }
    }

    fun leaveMyRoom(room: MyRoomSummary) {
        val token = try { sessionStore.loadFeedToken() } catch (_: Throwable) { null }
        if (token.isNullOrBlank()) {
            _uiState.update { it.copy(myRoomsError = "Please sign in again.") }
            return
        }
        val targetCode = room.roomCode.ifBlank { room.codeHash }.trim()
        if (targetCode.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMyRooms = true, myRoomsError = null) }
            try {
                apiClient.leaveRoom(token, targetCode)
                withContext(Dispatchers.IO) {
                    if (room.codeHash.isNotBlank()) {
                        runCatching { sessionStore.removeSavedRoom(room.codeHash) }
                    }
                    if (room.roomCode.isNotBlank() && !room.roomCode.equals(room.codeHash, ignoreCase = true)) {
                        runCatching { sessionStore.removeSavedRoom(room.roomCode) }
                    }
                    val currentSaved = runCatching { sessionStore.loadSession() }.getOrNull()
                    if (currentSaved != null) {
                        val savedHash = runCatching { PurrsCrypto.sha256Hex(currentSaved.secretCode) }.getOrNull()
                        if ((!savedHash.isNullOrBlank() &&
                                (savedHash.equals(room.codeHash, ignoreCase = true) ||
                                    savedHash.equals(room.roomCode, ignoreCase = true))) ||
                            currentSaved.secretCode.equals(room.roomCode, ignoreCase = true)
                        ) {
                            runCatching { sessionStore.clearSession() }
                        }
                    }
                }
                if (room.codeHash.isNotBlank()) {
                    clearRoomUnread(room.codeHash)
                }
                val refreshedSaved = runCatching { sessionStore.loadSavedRooms() }.getOrDefault(emptyList())
                _uiState.update { state ->
                    state.copy(
                        myRooms = state.myRooms.filterNot {
                            it.codeHash.equals(room.codeHash, ignoreCase = true) ||
                                (it.roomCode.isNotBlank() && it.roomCode.equals(targetCode, ignoreCase = true))
                        },
                        savedRooms = refreshedSaved,
                        unreadRoomCounts = state.unreadRoomCounts - room.codeHash,
                        isLoadingMyRooms = false,
                        myRoomsError = null,
                    )
                }
                fetchMyRooms()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingMyRooms = false,
                        myRoomsError = t.message ?: if (room.isGroup) {
                            "Unable to leave group."
                        } else {
                            "Unable to remove chat."
                        },
                    )
                }
            }
        }
    }

    fun unlockMyRoom(room: MyRoomSummary, secretCode: String) {
        val cleanCode = secretCode.trim()
        if (cleanCode.isEmpty()) {
            _uiState.update { it.copy(unlockMyRoomError = "Please enter the secret code.") }
            return
        }

        val previousSession = activeSession
        viewModelScope.launch {
            _uiState.update { it.copy(isUnlockingMyRoom = true, unlockMyRoomError = null) }
            try {
                val (hash, key) = withContext(Dispatchers.Default) {
                    val h = PurrsCrypto.sha256Hex(cleanCode)
                    val k = PurrsCrypto.deriveEncryptionKey(cleanCode, h)
                    h to k
                }

                val expectedHash = room.codeHash.trim()
                if (expectedHash.length == 64 && !hash.equals(expectedHash, ignoreCase = true)) {
                    _uiState.update {
                        it.copy(
                            isUnlockingMyRoom = false,
                            unlockMyRoomError = "That secret code doesn't match this room.",
                        )
                    }
                    return@launch
                }

                val rawName = _uiState.value.feedUser?.displayName?.trim().orEmpty()
                    .ifEmpty { _uiState.value.feedUser?.handle?.trim().orEmpty() }
                    .take(32)
                val cleanDisplayName = if (rawName.isNotEmpty() && VALID_DISPLAY_NAME_REGEX.matches(rawName)) {
                    rawName
                } else {
                    val fallbackHandle = _uiState.value.feedUser?.handle?.trim().orEmpty().take(32)
                    if (fallbackHandle.isNotEmpty() && VALID_DISPLAY_NAME_REGEX.matches(fallbackHandle)) {
                        fallbackHandle
                    } else {
                        "User"
                    }
                }

                val resolvedSender = if (room.isGroup) {
                    cleanDisplayName
                } else {
                    val probe = apiClient.openRoom(
                        codeHash = hash,
                        encryptionKey = key,
                        activeSender = "me",
                        userId = deviceId,
                        requireExisting = true,
                        isGroup = false,
                    )
                    val isLegacyRoom1 = !probe.isGroup &&
                        probe.messages.any { PurrsConstants.isLegacyTwoUserSender(it.sender) }
                    if (isLegacyRoom1) {
                        if (cleanDisplayName.equals("him", ignoreCase = true) ||
                            cleanDisplayName.startsWith("h", ignoreCase = true)
                        ) {
                            "him"
                        } else {
                            "me"
                        }
                    } else {
                        cleanDisplayName
                    }
                }

                val snapshot = apiClient.openRoom(
                    codeHash = hash,
                    encryptionKey = key,
                    activeSender = resolvedSender,
                    userId = deviceId,
                    requireExisting = true,
                    isGroup = room.isGroup,
                )

                isAwaitingCandidateJoin = true
                val joinOutcome = try {
                    connectAndAwaitRoomJoin(hash, resolvedSender, deviceId)
                } catch (e: CancellationException) {
                    runCatching { socketClient.disconnect() }
                    isAwaitingCandidateJoin = false
                    if (previousSession != null) {
                        runCatching {
                            socketClient.connect(previousSession.roomHash, previousSession.activeSender, deviceId)
                        }
                    }
                    throw e
                }

                when (joinOutcome) {
                    is SocketJoinOutcome.Failed -> {
                        runCatching { socketClient.disconnect() }
                        isAwaitingCandidateJoin = false
                        if (previousSession != null) {
                            runCatching {
                                socketClient.connect(previousSession.roomHash, previousSession.activeSender, deviceId)
                            }
                        }
                        _uiState.update {
                            it.copy(
                                isUnlockingMyRoom = false,
                                unlockMyRoomError = joinOutcome.message,
                            )
                        }
                    }

                    is SocketJoinOutcome.Joined -> {
                        sessionStore.saveSession(
                            secretCode = cleanCode,
                            sender = resolvedSender,
                            roomHash = hash,
                            isGroup = snapshot.isGroup || room.isGroup,
                            groupName = snapshot.groupName.ifBlank { room.groupName },
                            displayName = cleanDisplayName,
                        )
                        val session = ActiveSession(
                            secretCode = cleanCode,
                            roomHash = hash,
                            encryptionKey = key,
                            activeSender = resolvedSender,
                            displayName = cleanDisplayName,
                        )
                        commitHydratedRoom(session, snapshot, joinOutcome.event)
                        isAwaitingCandidateJoin = false
                        _uiState.update {
                            it.copy(
                                isUnlockingMyRoom = false,
                                unlockMyRoomError = null,
                                unlockMyRoomSuccessNonce = it.unlockMyRoomSuccessNonce + 1,
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                isAwaitingCandidateJoin = false
                throw e
            } catch (t: Throwable) {
                isAwaitingCandidateJoin = false
                _uiState.update {
                    it.copy(
                        isUnlockingMyRoom = false,
                        unlockMyRoomError = t.message ?: "Unable to unlock room.",
                    )
                }
            }
        }
    }

    /**
     * Clears the Feed @handle session and returns to AuthScreen WITHOUT deleting saved room codes.
     */
    fun signOutFeedAccount() {
        syncJob?.cancel()
        otherRoomsUnreadPollJob?.cancel()
        otherRoomsUnreadRefreshJob?.cancel()
        setLocalTyping(false)
        cancelVoiceRecording()
        voicePlayer.stop()
        socketClient.disconnect()
        clearUnreadNotifications()

        sessionStore.clearFeedSession()
        apiClient.setAuthToken(null)
        socketClient.setAuthToken(null)

        isAwaitingCandidateJoin = false
        evictingRoomHash = null
        activeSession = null
        hasCompletedInitialJoin = false
        pinnedNoteToMessageId.clear()
        pendingConnectErrorJob?.cancel()
        pendingTextQueue.clear()
        isFlushingTextQueue = false

        _uiState.update {
            PurrsUiState(
                showWelcome = false,
                isFeedSignedIn = false,
                feedUser = null,
                deviceUserId = deviceId,
                preferences = it.preferences,
                savedRooms = runCatching { sessionStore.loadSavedRooms() }.getOrDefault(emptyList()),
                unreadRoomCounts = runCatching { sessionStore.loadRoomUnreadCounts() }.getOrDefault(emptyMap()),
                blockedUsers = runCatching { sessionStore.loadBlockedUsers() }.getOrDefault(emptyList()),
                updateState = it.updateState,
                showUpdateDialog = it.showUpdateDialog,
            )
        }
    }

    private fun tryAutoResumeSession() {
        val saved = try { sessionStore.loadSession() } catch (_: Throwable) { null } ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isUnlocking = true, gateError = null) }
            try {
                val (hash, key) = withContext(Dispatchers.Default) {
                    val h = PurrsCrypto.sha256Hex(saved.secretCode)
                    val k = PurrsCrypto.deriveEncryptionKey(saved.secretCode, h)
                    h to k
                }
                val session = ActiveSession(
                    secretCode = saved.secretCode,
                    roomHash = hash,
                    encryptionKey = key,
                    activeSender = saved.sender,
                    displayName = saved.displayName,
                )
                enterRoom(session)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _uiState.update { it.copy(isUnlocking = false) }
            }
        }
    }

    // ---------- Welcome, Gate, Mode Selection & Multi-Room Switching ----------

    fun completeWelcome() {
        try {
            sessionStore.markWelcomeSeen()
        } catch (_: Throwable) {
            // Proceed to GateScreen even if SharedPreferences write fails
        }
        _uiState.update { state ->
            state.copy(showWelcome = false)
        }
    }

    fun selectExperienceMode(mode: ExperienceMode) {
        val current = _uiState.value.preferences
        val updated = if (mode == ExperienceMode.COMFORT) {
            current.copy(
                experienceMode = ExperienceMode.COMFORT,
                darkMode = false,
                compactMode = false,
            )
        } else {
            current.copy(experienceMode = ExperienceMode.CLASSIC)
        }
        sessionStore.savePreferences(updated)
        _uiState.update { state ->
            state.copy(preferences = updated)
        }
    }

    fun onSecretCodeChanged(value: String) {
        _uiState.update { it.copy(secretCodeInput = value, gateError = null) }
    }

    fun onDisplayNameChanged(value: String) {
        _uiState.update { it.copy(displayNameInput = value.take(32), gateError = null) }
    }

    fun onStayLoggedInChanged(checked: Boolean) {
        _uiState.update { it.copy(stayLoggedIn = checked) }
    }

    private sealed interface SocketJoinOutcome {
        data class Joined(val event: PurrsSocketEvent.JoinedRoom) : SocketJoinOutcome
        data class Failed(val message: String) : SocketJoinOutcome
    }

    private fun validateDisplayName(raw: String): String? {
        val clean = raw.trim()
        if (clean.isEmpty()) return "Please enter your display name."
        if (clean.length > 32 || !VALID_DISPLAY_NAME_REGEX.matches(clean)) {
            return "Display name: use letters, numbers, spaces, '.', '_', or '-' only."
        }
        return null
    }

    private suspend fun connectAndAwaitRoomJoin(
        codeHash: String,
        sender: String,
        userId: String,
        timeoutMs: Long = 12_000L,
    ): SocketJoinOutcome {
        val waitDeferred = viewModelScope.async(start = CoroutineStart.UNDISPATCHED) {
            withTimeoutOrNull(timeoutMs) {
                socketClient.events
                    .mapNotNull { ev ->
                        when (ev) {
                            is PurrsSocketEvent.JoinedRoom -> SocketJoinOutcome.Joined(ev)
                            is PurrsSocketEvent.GroupRemoved -> SocketJoinOutcome.Failed(
                                ev.reason.ifBlank { "You have been removed from this group." }
                            )
                            is PurrsSocketEvent.GroupDeleted -> SocketJoinOutcome.Failed(
                                ev.reason.ifBlank { "This group does not exist or has been deleted." }
                            )
                            is PurrsSocketEvent.JoinFailed -> {
                                if (!ev.silent ||
                                    ev.message.contains("Invalid room join", ignoreCase = true) ||
                                    ev.message.contains("removed", ignoreCase = true) ||
                                    ev.message.contains("deleted", ignoreCase = true)
                                ) {
                                    SocketJoinOutcome.Failed(ev.message.ifBlank { "Unable to join room." })
                                } else {
                                    null
                                }
                            }
                            else -> null
                        }
                    }
                    .first()
            } ?: SocketJoinOutcome.Failed("Timed out waiting for room connection. Please try again.")
        }

        socketClient.connect(codeHash, sender, userId)
        return waitDeferred.await()
    }

    fun submitGate() {
        val code = _uiState.value.secretCodeInput.trim()
        val cleanName = _uiState.value.displayNameInput.trim()

        if (code.isEmpty()) {
            _uiState.update {
                it.copy(
                    gateShakeNonce = it.gateShakeNonce + 1,
                    gateError = "Please enter a secret code.",
                )
            }
            return
        }
        val nameError = validateDisplayName(cleanName)
        if (nameError != null) {
            _uiState.update {
                it.copy(
                    gateShakeNonce = it.gateShakeNonce + 1,
                    gateError = nameError,
                )
            }
            return
        }

        val previousSession = activeSession
        viewModelScope.launch {
            _uiState.update { it.copy(isUnlocking = true, gateError = null) }
            try {
                val (hash, key) = withContext(Dispatchers.Default) {
                    val h = PurrsCrypto.sha256Hex(code)
                    val k = PurrsCrypto.deriveEncryptionKey(code, h)
                    h to k
                }

                // Preserve existing stored role key if this room was unlocked on this device before
                val existingSaved = sessionStore.loadSavedRooms().firstOrNull { it.roomHash == hash }
                val resolvedSender = if (existingSaved != null) {
                    existingSaved.sender
                } else {
                    // Probe existing room strictly with requireExisting = true so checking a code
                    // NEVER creates a phantom 1-on-1 room that would later cause 409 on Create Group.
                    val existingProbe: RoomSnapshot = try {
                        apiClient.openRoom(
                            codeHash = hash,
                            encryptionKey = key,
                            activeSender = "me",
                            userId = deviceId,
                            requireExisting = true,
                            isGroup = false,
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (banned: RoomBannedException) {
                        throw banned
                    } catch (_: RoomNotFoundException) {
                        _uiState.update {
                            it.copy(
                                isUnlocking = false,
                                gateShakeNonce = it.gateShakeNonce + 1,
                                gateError = "Room not found. Check the code.",
                            )
                        }
                        return@launch
                    }

                    val isLegacyRoom1 = !existingProbe.isGroup &&
                        existingProbe.messages.any { PurrsConstants.isLegacyTwoUserSender(it.sender) }

                    if (isLegacyRoom1) {
                        if (cleanName.equals("him", ignoreCase = true) ||
                            cleanName.startsWith("h", ignoreCase = true)
                        ) {
                            "him"
                        } else {
                            "me"
                        }
                    } else {
                        cleanName
                    }
                }

                // Open existing room via REST first before committing to ChatScreen
                val snapshot = apiClient.openRoom(
                    codeHash = hash,
                    encryptionKey = key,
                    activeSender = resolvedSender,
                    userId = deviceId,
                    requireExisting = true,
                    isGroup = false,
                )

                // Wait for Socket.IO join_room ack before leaving GateScreen
                isAwaitingCandidateJoin = true
                val joinOutcome = try {
                    connectAndAwaitRoomJoin(hash, resolvedSender, deviceId)
                } catch (e: CancellationException) {
                    runCatching { socketClient.disconnect() }
                    isAwaitingCandidateJoin = false
                    if (previousSession != null) {
                        runCatching {
                            socketClient.connect(previousSession.roomHash, previousSession.activeSender, deviceId)
                        }
                    }
                    throw e
                }

                when (joinOutcome) {
                    is SocketJoinOutcome.Failed -> {
                        runCatching { socketClient.disconnect() }
                        isAwaitingCandidateJoin = false
                        if (previousSession != null) {
                            runCatching {
                                socketClient.connect(previousSession.roomHash, previousSession.activeSender, deviceId)
                            }
                        }
                        _uiState.update {
                            it.copy(
                                isUnlocking = false,
                                gateShakeNonce = it.gateShakeNonce + 1,
                                gateError = joinOutcome.message,
                            )
                        }
                        return@launch
                    }

                    is SocketJoinOutcome.Joined -> {
                        if (_uiState.value.stayLoggedIn) {
                            sessionStore.saveSession(
                                secretCode = code,
                                sender = resolvedSender,
                                roomHash = hash,
                                isGroup = snapshot.isGroup,
                                groupName = snapshot.groupName,
                                displayName = cleanName,
                            )
                        } else {
                            sessionStore.rememberRoom(
                                SavedRoom(
                                    secretCode = code,
                                    roomHash = hash,
                                    sender = resolvedSender,
                                    displayName = cleanName,
                                    isLegacyRoom = if (snapshot.isGroup) false else (existingSaved?.isLegacyRoom
                                        ?: PurrsConstants.isLegacyTwoUserSender(resolvedSender)),
                                    isGroup = snapshot.isGroup,
                                    groupName = snapshot.groupName,
                                    lastUsedAt = System.currentTimeMillis(),
                                )
                            )
                            sessionStore.clearSession()
                        }

                        val session = ActiveSession(
                            secretCode = code,
                            roomHash = hash,
                            encryptionKey = key,
                            activeSender = resolvedSender,
                            displayName = cleanName,
                        )
                        commitHydratedRoom(session, snapshot, joinOutcome.event)
                        isAwaitingCandidateJoin = false
                    }
                }
            } catch (e: CancellationException) {
                isAwaitingCandidateJoin = false
                throw e
            } catch (t: Throwable) {
                isAwaitingCandidateJoin = false
                _uiState.update {
                    it.copy(
                        isUnlocking = false,
                        gateShakeNonce = it.gateShakeNonce + 1,
                        gateError = t.message ?: "Unable to open room.",
                    )
                }
            }
        }
    }

    fun switchToSavedRoom(room: SavedRoom) {
        if (room.roomHash.isBlank() || room.secretCode.isBlank()) return
        if (activeSession?.roomHash == room.roomHash && _uiState.value.isAuthenticated) {
            return
        }
        viewModelScope.launch {
            try {
                val key = withContext(Dispatchers.Default) {
                    PurrsCrypto.deriveEncryptionKey(room.secretCode, room.roomHash)
                }
                sessionStore.saveSession(
                    secretCode = room.secretCode,
                    sender = room.sender,
                    roomHash = room.roomHash,
                    displayName = room.displayName,
                )
                val session = ActiveSession(
                    secretCode = room.secretCode,
                    roomHash = room.roomHash,
                    encryptionKey = key,
                    activeSender = room.sender,
                    displayName = room.displayName,
                )
                clearRoomUnread(room.roomHash)
                _uiState.update {
                    it.copy(
                        showGateScreen = false,
                        isJoiningAnotherRoom = false,
                        savedRooms = sessionStore.loadSavedRooms(),
                        unreadRoomCounts = it.unreadRoomCounts - room.roomHash,
                    )
                }
                enterRoom(session)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showErrorToast(t.message ?: "Unable to switch room")
            }
        }
    }

    fun openJoinAnotherRoom() {
        _uiState.update {
            it.copy(
                isAuthenticated = false,
                showGateScreen = true,
                isJoiningAnotherRoom = true,
                secretCodeInput = "",
                displayNameInput = it.activeDisplayName.ifBlank {
                    it.feedUser?.displayName?.ifBlank { it.feedUser.handle }.orEmpty()
                },
                gateError = null,
            )
        }
    }

    fun cancelJoinAnotherRoom() {
        if (activeSession == null) {
            _uiState.update {
                it.copy(
                    showGateScreen = false,
                    isJoiningAnotherRoom = false,
                    gateError = null,
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isAuthenticated = true,
                showGateScreen = false,
                isJoiningAnotherRoom = false,
                gateError = null,
            )
        }
    }

    suspend fun checkRoomCodeAvailable(secretCode: String): Boolean? = try {
        apiClient.checkRoomCodeAvailable(secretCode)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }

    fun createGroupRoom(
        groupName: String,
        secretCode: String,
        displayName: String,
    ) {
        val cleanGroupName = groupName.trim().take(64)
        val cleanCode = secretCode.trim()
        val cleanDisplayName = displayName.trim().take(32)
        if (cleanGroupName.isEmpty()) {
            _uiState.update { it.copy(isGroupActionLoading = false, groupActionError = "Please enter a group name.") }
            return
        }
        if (cleanCode.isEmpty()) {
            _uiState.update { it.copy(isGroupActionLoading = false, groupActionError = "Please enter a group secret code.") }
            return
        }
        val nameError = validateDisplayName(cleanDisplayName)
        if (nameError != null) {
            _uiState.update { it.copy(isGroupActionLoading = false, groupActionError = nameError) }
            return
        }

        val previousSession = activeSession
        viewModelScope.launch {
            _uiState.update { it.copy(isGroupActionLoading = true, groupActionError = null) }
            try {
                val (hash, key) = withContext(Dispatchers.Default) {
                    val h = PurrsCrypto.sha256Hex(cleanCode)
                    val k = PurrsCrypto.deriveEncryptionKey(cleanCode, h)
                    h to k
                }
                apiClient.createGroup(
                    codeHash = hash,
                    groupName = cleanGroupName,
                    creatorId = deviceId,
                    creatorName = cleanDisplayName,
                )
                val snapshot = apiClient.openRoom(
                    codeHash = hash,
                    encryptionKey = key,
                    activeSender = cleanDisplayName,
                    userId = deviceId,
                    requireExisting = true,
                    isGroup = true,
                )

                isAwaitingCandidateJoin = true
                val joinOutcome = try {
                    connectAndAwaitRoomJoin(hash, cleanDisplayName, deviceId)
                } catch (e: CancellationException) {
                    runCatching { socketClient.disconnect() }
                    isAwaitingCandidateJoin = false
                    if (previousSession != null) {
                        runCatching {
                            socketClient.connect(previousSession.roomHash, previousSession.activeSender, deviceId)
                        }
                    }
                    throw e
                }

                when (joinOutcome) {
                    is SocketJoinOutcome.Failed -> {
                        runCatching { socketClient.disconnect() }
                        isAwaitingCandidateJoin = false
                        if (previousSession != null) {
                            runCatching {
                                socketClient.connect(previousSession.roomHash, previousSession.activeSender, deviceId)
                            }
                        }
                        _uiState.update {
                            it.copy(
                                isGroupActionLoading = false,
                                groupActionError = joinOutcome.message,
                            )
                        }
                    }

                    is SocketJoinOutcome.Joined -> {
                        sessionStore.saveSession(
                            secretCode = cleanCode,
                            sender = cleanDisplayName,
                            roomHash = hash,
                            isGroup = true,
                            groupName = cleanGroupName,
                            displayName = cleanDisplayName,
                        )
                        val session = ActiveSession(
                            secretCode = cleanCode,
                            roomHash = hash,
                            encryptionKey = key,
                            activeSender = cleanDisplayName,
                            displayName = cleanDisplayName,
                        )
                        commitHydratedRoom(session, snapshot, joinOutcome.event)
                        isAwaitingCandidateJoin = false
                        _uiState.update {
                            it.copy(
                                isGroupActionLoading = false,
                                groupActionError = null,
                                groupActionSuccessNonce = it.groupActionSuccessNonce + 1,
                            )
                        }
                        showToast("Created \"$cleanGroupName\"")
                    }
                }
            } catch (e: CancellationException) {
                isAwaitingCandidateJoin = false
                throw e
            } catch (conflict: RoomCodeConflictException) {
                isAwaitingCandidateJoin = false
                val msg = conflict.message ?: "That secret code is already in use. Please choose another."
                _uiState.update { it.copy(isGroupActionLoading = false, groupActionError = msg) }
            } catch (t: Throwable) {
                isAwaitingCandidateJoin = false
                val msg = t.message ?: "Unable to create group."
                _uiState.update { it.copy(isGroupActionLoading = false, groupActionError = msg) }
            }
        }
    }

    fun joinGroupRoom(
        secretCode: String,
        displayName: String,
    ) {
        val cleanCode = secretCode.trim()
        val cleanDisplayName = displayName.trim().take(32)
        if (cleanCode.isEmpty()) {
            _uiState.update { it.copy(isGroupActionLoading = false, groupActionError = "Please enter the group secret code.") }
            return
        }
        val nameError = validateDisplayName(cleanDisplayName)
        if (nameError != null) {
            _uiState.update { it.copy(isGroupActionLoading = false, groupActionError = nameError) }
            return
        }

        val previousSession = activeSession
        viewModelScope.launch {
            _uiState.update { it.copy(isGroupActionLoading = true, groupActionError = null) }
            try {
                val (hash, key) = withContext(Dispatchers.Default) {
                    val h = PurrsCrypto.sha256Hex(cleanCode)
                    val k = PurrsCrypto.deriveEncryptionKey(cleanCode, h)
                    h to k
                }
                // Verify the group exists and that this user is not banned before switching rooms
                val snapshot = apiClient.openRoom(
                    codeHash = hash,
                    encryptionKey = key,
                    activeSender = cleanDisplayName,
                    userId = deviceId,
                    requireExisting = true,
                    isGroup = true,
                )
                if (!snapshot.isGroup) {
                    _uiState.update {
                        it.copy(
                            isGroupActionLoading = false,
                            groupActionError = "That code belongs to a 1-on-1 room, not a group.",
                        )
                    }
                    return@launch
                }

                isAwaitingCandidateJoin = true
                val joinOutcome = try {
                    connectAndAwaitRoomJoin(hash, cleanDisplayName, deviceId)
                } catch (e: CancellationException) {
                    runCatching { socketClient.disconnect() }
                    isAwaitingCandidateJoin = false
                    if (previousSession != null) {
                        runCatching {
                            socketClient.connect(previousSession.roomHash, previousSession.activeSender, deviceId)
                        }
                    }
                    throw e
                }

                when (joinOutcome) {
                    is SocketJoinOutcome.Failed -> {
                        runCatching { socketClient.disconnect() }
                        isAwaitingCandidateJoin = false
                        if (previousSession != null) {
                            runCatching {
                                socketClient.connect(previousSession.roomHash, previousSession.activeSender, deviceId)
                            }
                        }
                        _uiState.update {
                            it.copy(
                                isGroupActionLoading = false,
                                groupActionError = joinOutcome.message,
                            )
                        }
                    }

                    is SocketJoinOutcome.Joined -> {
                        sessionStore.saveSession(
                            secretCode = cleanCode,
                            sender = cleanDisplayName,
                            roomHash = hash,
                            isGroup = true,
                            groupName = snapshot.groupName,
                            displayName = cleanDisplayName,
                        )
                        val session = ActiveSession(
                            secretCode = cleanCode,
                            roomHash = hash,
                            encryptionKey = key,
                            activeSender = cleanDisplayName,
                            displayName = cleanDisplayName,
                        )
                        commitHydratedRoom(session, snapshot, joinOutcome.event)
                        isAwaitingCandidateJoin = false
                        _uiState.update {
                            it.copy(
                                isGroupActionLoading = false,
                                groupActionError = null,
                                groupActionSuccessNonce = it.groupActionSuccessNonce + 1,
                            )
                        }
                        val label = snapshot.groupName.ifEmpty { "group" }
                        showToast("Joined \"$label\"")
                    }
                }
            } catch (e: CancellationException) {
                isAwaitingCandidateJoin = false
                throw e
            } catch (notFound: RoomNotFoundException) {
                isAwaitingCandidateJoin = false
                _uiState.update {
                    it.copy(
                        isGroupActionLoading = false,
                        groupActionError = notFound.message ?: "Group not found. Check the secret code.",
                    )
                }
            } catch (banned: RoomBannedException) {
                isAwaitingCandidateJoin = false
                _uiState.update {
                    it.copy(
                        isGroupActionLoading = false,
                        groupActionError = banned.message ?: "You have been removed from this group.",
                    )
                }
            } catch (t: Throwable) {
                isAwaitingCandidateJoin = false
                _uiState.update {
                    it.copy(
                        isGroupActionLoading = false,
                        groupActionError = t.message ?: "Unable to join group.",
                    )
                }
            }
        }
    }

    fun addGroupMember(memberName: String, memberId: String = "") {
        val session = activeSession ?: return
        val normalizedHandle = memberName.trim().removePrefix("@").trim().take(30)
        val cleanId = memberId.trim().removePrefix("@").trim().take(80).ifEmpty { normalizedHandle }
        if (normalizedHandle.isEmpty() && cleanId.isEmpty()) {
            showErrorToast("Please enter a valid @handle")
            return
        }
        val displayLabel = if (normalizedHandle.isNotEmpty()) "@$normalizedHandle" else cleanId
        viewModelScope.launch {
            try {
                recentAdminActionKey = "add:${displayLabel.lowercase()}"
                recentAdminActionAtMs = System.currentTimeMillis()
                val updatedMembers = apiClient.addGroupMember(
                    codeHash = session.roomHash,
                    adminId = deviceId,
                    sender = session.activeSender,
                    targetId = cleanId,
                    targetName = displayLabel,
                    targetHandle = normalizedHandle,
                )
                if (activeSession?.roomHash == session.roomHash) {
                    _uiState.update { it.copy(currentGroupMembers = updatedMembers) }
                }
                showToast("Added $displayLabel")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                recentAdminActionKey = null
                showErrorToast(t.message ?: "Unable to add member")
            }
        }
    }

    fun promoteGroupMember(member: GroupMember) {
        val session = activeSession ?: return
        viewModelScope.launch {
            try {
                val updatedAdmins = apiClient.promoteGroupAdmin(
                    codeHash = session.roomHash,
                    adminId = deviceId,
                    sender = session.activeSender,
                    targetId = member.id,
                    targetName = member.name,
                )
                if (activeSession?.roomHash == session.roomHash) {
                    _uiState.update { state ->
                        state.copy(groupCoAdminIds = updatedAdmins.map { it.lowercase() }.toSet())
                    }
                }
                showToast("Promoted ${member.name} to Admin")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showErrorToast(t.message ?: "Unable to promote admin")
            }
        }
    }

    fun demoteGroupMember(member: GroupMember) {
        val session = activeSession ?: return
        viewModelScope.launch {
            try {
                val updatedAdmins = apiClient.demoteGroupAdmin(
                    codeHash = session.roomHash,
                    adminId = deviceId,
                    sender = session.activeSender,
                    targetId = member.id,
                    targetName = member.name,
                )
                if (activeSession?.roomHash == session.roomHash) {
                    _uiState.update { state ->
                        state.copy(groupCoAdminIds = updatedAdmins.map { it.lowercase() }.toSet())
                    }
                }
                showToast("Demoted ${member.name} from Admin")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showErrorToast(t.message ?: "Unable to demote admin")
            }
        }
    }

    fun removeGroupMember(member: GroupMember) {
        val session = activeSession ?: return
        viewModelScope.launch {
            try {
                recentAdminActionKey = "remove:${member.id.lowercase()}|${member.name.lowercase()}"
                recentAdminActionAtMs = System.currentTimeMillis()
                val updatedMembers = apiClient.removeGroupMember(
                    codeHash = session.roomHash,
                    creatorId = deviceId,
                    sender = session.activeSender,
                    targetId = member.id,
                    targetName = member.name,
                )
                if (activeSession?.roomHash == session.roomHash) {
                    _uiState.update { it.copy(currentGroupMembers = updatedMembers) }
                }
                showToast("Removed ${member.name}")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                recentAdminActionKey = null
                showErrorToast(t.message ?: "Unable to remove member")
            }
        }
    }

    fun deleteCurrentGroup() {
        val session = activeSession ?: return
        val groupLabel = _uiState.value.currentGroupName.ifEmpty { "Group" }
        viewModelScope.launch {
            try {
                apiClient.deleteGroup(
                    codeHash = session.roomHash,
                    creatorId = deviceId,
                    sender = session.activeSender,
                )
                handleEvictedFromActiveGroup(
                    roomHash = session.roomHash,
                    notice = "\"$groupLabel\" deleted",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showErrorToast(t.message ?: "Unable to delete group")
            }
        }
    }

    fun exitCurrentGroup() {
        val session = activeSession ?: return
        val groupLabel = _uiState.value.currentGroupName.ifEmpty { "group" }
        viewModelScope.launch {
            try {
                val sockResult = socketClient.emitLeaveGroup()
                if (sockResult.isFailure) {
                    apiClient.leaveGroup(
                        codeHash = session.roomHash,
                        userId = deviceId,
                        sender = session.activeSender,
                    )
                }
                handleEvictedFromActiveGroup(
                    roomHash = session.roomHash,
                    notice = "Exited \"$groupLabel\"",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showErrorToast(t.message ?: "Unable to exit group")
            }
        }
    }

    private fun isDuplicateRecentAdminToast(action: String, id: String, name: String): Boolean {
        val key = recentAdminActionKey ?: return false
        if (System.currentTimeMillis() - recentAdminActionAtMs > 4_000L) return false
        return when (action) {
            "add" -> key == "add:${name.lowercase()}" || key == "add:${id.lowercase()}"
            "remove" -> key == "remove:${id.lowercase()}|${name.lowercase()}"
            else -> false
        }
    }

    private fun handleEvictedFromActiveGroup(roomHash: String, notice: String) {
        if (roomHash.isEmpty()) return
        if (evictingRoomHash == roomHash) return
        val currentHash = activeSession?.roomHash
        if (currentHash != null && currentHash != roomHash) {
            // Stale event for a non-active room: just clean up saved room entry quietly
            runCatching { sessionStore.removeSavedRoom(roomHash) }
            val updatedRooms = runCatching { sessionStore.loadSavedRooms() }.getOrElse { _uiState.value.savedRooms.filterNot { it.roomHash == roomHash } }
            _uiState.update {
                it.copy(
                    savedRooms = updatedRooms,
                    unreadRoomCounts = it.unreadRoomCounts - roomHash,
                )
            }
            return
        }

        evictingRoomHash = roomHash
        syncJob?.cancel()
        pendingConnectErrorJob?.cancel()
        runCatching { socketClient.disconnect() }
        runCatching { sessionStore.removeSavedRoom(roomHash) }

        val remaining = runCatching { sessionStore.loadSavedRooms() }
            .getOrElse { _uiState.value.savedRooms.filterNot { it.roomHash == roomHash } }
            .filterNot { it.roomHash == roomHash }

        _uiState.update {
            it.copy(
                savedRooms = remaining,
                unreadRoomCounts = it.unreadRoomCounts - roomHash,
            )
        }

        returnToPreviousRoom(notice = notice, remainingRooms = remaining)
    }

    private fun returnToPreviousRoom(
        notice: String,
        remainingRooms: List<SavedRoom>? = null,
    ) {
        val remaining = remainingRooms ?: runCatching { sessionStore.loadSavedRooms() }.getOrDefault(emptyList())
        // Prefer returning to Room 1 or another 1-on-1 room first, else any other saved room
        val fallback = remaining.firstOrNull { !it.isGroup && it.isLegacyRoom }
            ?: remaining.firstOrNull { !it.isGroup }
            ?: remaining.firstOrNull()

        if (fallback != null && fallback.secretCode.isNotBlank() && fallback.roomHash.isNotBlank()) {
            viewModelScope.launch {
                try {
                    val key = withContext(Dispatchers.Default) {
                        PurrsCrypto.deriveEncryptionKey(fallback.secretCode, fallback.roomHash)
                    }
                    sessionStore.saveSession(
                        secretCode = fallback.secretCode,
                        sender = fallback.sender,
                        roomHash = fallback.roomHash,
                        isGroup = fallback.isGroup,
                        groupName = fallback.groupName,
                    )
                    evictingRoomHash = null
                    enterRoom(
                        ActiveSession(
                            secretCode = fallback.secretCode,
                            roomHash = fallback.roomHash,
                            encryptionKey = key,
                            activeSender = fallback.sender,
                            displayName = fallback.displayName,
                        )
                    )
                    showToast(notice)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    evictingRoomHash = null
                    logout()
                    showToast(notice)
                }
            }
        } else {
            evictingRoomHash = null
            logout()
            showToast(notice)
        }
    }

    // ---------- Room Lifecycle & Sync ----------

    private suspend fun commitHydratedRoom(
        session: ActiveSession,
        snapshot: RoomSnapshot,
        joinedEvent: PurrsSocketEvent.JoinedRoom,
    ) {
        runCatching { syncJob?.cancel() }
        runCatching { pendingConnectErrorJob?.cancel() }
        runCatching { outboxRetryJob?.cancel() }
        pendingTextQueue.clear()
        isFlushingTextQueue = false
        runCatching { voicePlayer.stop() }
        runCatching { voiceRecorder.cancel() }
        evictingRoomHash = null
        activeSession = session
        hasCompletedInitialJoin = true
        runCatching { clearUnreadNotifications() }
        clearRoomUnread(session.roomHash)
        runCatching { mediaRepository.setSession(session) }

        val (sortedMessages, refreshedRooms) = withContext(Dispatchers.IO) {
            val enriched = attachLocalSavedPaths(snapshot.messages.sortedBy { m -> m.ts })
            runCatching {
                localChatStore.upsertMessages(enriched.map { it.toMessageEntity(session.roomHash) })
            }
            try {
                val latestMsgTs = enriched.maxOfOrNull { it.ts } ?: 0L
                if (latestMsgTs > 0L) {
                    sessionStore.setRoomLastReadTs(session.roomHash, latestMsgTs)
                }
                if (!snapshot.isGroup) {
                    val mergedOnline = joinedEvent.onlineMembers.ifEmpty { snapshot.onlineMembers }
                    val realPartner = (
                        enriched.asReversed().map { it.sender } + mergedOnline
                        ).firstOrNull { it.isNotBlank() && !it.equals(session.activeSender, ignoreCase = true) }
                    if (realPartner != null) {
                        val partnerLabel = PurrsConstants.displayName(realPartner, snapshot.nicknames)
                        sessionStore.updateRoomPartnerLabel(session.roomHash, partnerLabel)
                    }
                }
            } catch (_: Throwable) {
                // Non-fatal room metadata update
            }
            val rooms = try { sessionStore.loadSavedRooms() } catch (_: Throwable) { emptyList() }
            enriched to rooms
        }
        val linkedPins = linkPinnedItems(snapshot.pinnedItems, sortedMessages)
        val other = PurrsConstants.otherSender(session.activeSender)
        val resolvedOnlineMembers = joinedEvent.onlineMembers.ifEmpty { snapshot.onlineMembers }
        val resolvedLastSeen = snapshot.memberLastSeen + joinedEvent.lastSeen
        val otherOnlineNow = if (other.isNotEmpty()) {
            joinedEvent.online[other] ?: snapshot.otherOnline
        } else {
            resolvedOnlineMembers.any { it != session.activeSender }
        }
        val otherPresenceLastSeenNow = if (other.isNotEmpty()) {
            joinedEvent.lastSeen[other] ?: snapshot.otherPresenceLastSeen
        } else {
            resolvedLastSeen.filterKeys { it != session.activeSender }.values.maxOrNull()
                ?: snapshot.otherPresenceLastSeen
        }

        _uiState.update {
            it.copy(
                isAuthenticated = true,
                showGateScreen = false,
                isJoiningAnotherRoom = false,
                isUnlocking = false,
                secretCodeInput = "",
                displayNameInput = "",
                gateError = null,
                activeSender = session.activeSender,
                activeDisplayName = session.displayName,
                activeRoomHash = session.roomHash,
                activeSecretCode = session.secretCode,
                serverRoomId = joinedEvent.roomId.ifEmpty { snapshot.roomId },
                roomHashPrefix = session.roomHash.take(16),
                codeLength = session.secretCode.length,
                savedRooms = refreshedRooms,
                unreadRoomCounts = it.unreadRoomCounts - session.roomHash,
                isCurrentRoomGroup = joinedEvent.isGroup || snapshot.isGroup,
                currentGroupName = joinedEvent.groupName.ifEmpty { snapshot.groupName },
                currentGroupCreatorId = joinedEvent.creatorId.ifEmpty { snapshot.creatorId },
                currentGroupAdminId = joinedEvent.adminId.ifEmpty {
                    snapshot.adminId.ifEmpty { snapshot.creatorId }
                },
                currentGroupIsAdmin = joinedEvent.isAdmin ?: snapshot.isAdmin,
                currentGroupMembers = joinedEvent.members.ifEmpty { snapshot.groupMembers },
                groupCoAdminIds = snapshot.adminIds.map { it.lowercase() }.toSet(),
                isLoadingRoom = false,
                roomError = null,
                isConnected = true,
                connectionStatus = "Connected",
                connectionNotice = null,
                lastSyncSummary = "HTTP 200 · ${snapshot.messages.size} msgs",
                lastSyncError = if (snapshot.decryptErrorCount > 0) {
                    "Decrypt failed (${snapshot.decryptErrorCount}): ${snapshot.lastDecryptError ?: "Key mismatch"}"
                } else {
                    null
                },
                otherReadTs = snapshot.otherLastSeen,
                otherOnline = otherOnlineNow,
                otherPresenceLastSeen = otherPresenceLastSeenNow,
                otherIsTyping = false,
                typingMembers = emptySet(),
                onlineMembers = resolvedOnlineMembers,
                memberLastSeen = resolvedLastSeen,
                messages = sortedMessages,
                savedStickers = snapshot.stickers,
                myMood = snapshot.myMood,
                otherMood = snapshot.otherMood,
                allMoods = snapshot.allMoods,
                nicknames = snapshot.nicknames,
                pinnedItems = linkedPins,
                draftText = "",
                replyTarget = null,
                editTarget = null,
                pendingImageUri = null,
                stickerStudioUri = null,
                gifStudioUri = null,
                isRecordingVoice = false,
                recordingElapsedSec = 0,
                lightboxItems = emptyList(),
                lightboxInitialIndex = 0,
            )
        }
        if (snapshot.decryptErrorCount > 0) {
            showErrorToast(
                "Decrypt failed (${snapshot.decryptErrorCount}): ${snapshot.lastDecryptError ?: "Key mismatch"}"
            )
        } else {
            clearErrorBanner()
        }
        markRoomAsSeen()
        startOtherRoomsUnreadPolling()
    }

    private fun enterRoom(session: ActiveSession) {
        runCatching { syncJob?.cancel() }
        runCatching { pendingConnectErrorJob?.cancel() }
        runCatching { outboxRetryJob?.cancel() }
        pendingTextQueue.clear()
        isFlushingTextQueue = false
        runCatching { socketClient.disconnect() }
        runCatching { voicePlayer.stop() }
        runCatching { voiceRecorder.cancel() }
        evictingRoomHash = null
        activeSession = session
        hasCompletedInitialJoin = false
        runCatching { clearUnreadNotifications() }
        clearRoomUnread(session.roomHash)
        runCatching { mediaRepository.setSession(session) }
        val safeRooms = try { sessionStore.loadSavedRooms() } catch (_: Throwable) { emptyList() }

        _uiState.update {
            it.copy(
                isAuthenticated = true,
                showGateScreen = false,
                isJoiningAnotherRoom = false,
                isUnlocking = false,
                activeSender = session.activeSender,
                activeDisplayName = session.displayName,
                activeRoomHash = session.roomHash,
                activeSecretCode = session.secretCode,
                serverRoomId = "",
                roomHashPrefix = session.roomHash.take(16),
                codeLength = session.secretCode.length,
                savedRooms = safeRooms,
                isCurrentRoomGroup = false,
                currentGroupName = "",
                currentGroupCreatorId = "",
                currentGroupAdminId = "",
                currentGroupIsAdmin = null,
                currentGroupMembers = emptyList(),
                isLoadingRoom = true,
                roomError = null,
                isConnected = false,
                connectionStatus = "Connecting…",
                connectionNotice = null,
                lastSyncSummary = "Opening room…",
                lastSyncError = null,
                otherOnline = false,
                otherPresenceLastSeen = 0L,
                otherReadTs = 0L,
                otherIsTyping = false,
                typingMembers = emptySet(),
                onlineMembers = emptyList(),
                memberLastSeen = emptyMap(),
                messages = emptyList(),
                savedStickers = emptyList(),
                myMood = "",
                otherMood = "",
                allMoods = emptyMap(),
                nicknames = emptyMap(),
                pinnedItems = emptyList(),
                draftText = "",
                replyTarget = null,
                editTarget = null,
                pendingImageUri = null,
                stickerStudioUri = null,
                gifStudioUri = null,
                isRecordingVoice = false,
                recordingElapsedSec = 0,
                lightboxItems = emptyList(),
                lightboxInitialIndex = 0,
            )
        }

        // Hydrate cached local messages from Room immediately so chat works offline right away
        viewModelScope.launch {
            try {
                val cached = withContext(Dispatchers.IO) {
                    localChatStore.getMessages(session.roomHash)
                }
                if (cached.isNotEmpty() && activeSession?.roomHash == session.roomHash && _uiState.value.messages.isEmpty()) {
                    val mapped = cached.map { it.toChatMessage() }
                    _uiState.update { s ->
                        if (s.messages.isEmpty()) s.copy(messages = mapped) else s
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Non-fatal offline cache read
            }
        }

        viewModelScope.launch {
            try {
                val snapshot = apiClient.openRoom(
                    codeHash = session.roomHash,
                    encryptionKey = session.encryptionKey,
                    activeSender = session.activeSender,
                    userId = deviceId,
                )
                if (activeSession?.roomHash != session.roomHash) return@launch

                if (snapshot.isGroup) {
                    sessionStore.saveSession(
                        secretCode = session.secretCode,
                        sender = session.activeSender,
                        roomHash = session.roomHash,
                        isGroup = true,
                        groupName = snapshot.groupName,
                    )
                }

                val (sortedMessages, refreshedRooms) = withContext(Dispatchers.IO) {
                    val enriched = attachLocalSavedPaths(snapshot.messages.sortedBy { m -> m.ts })
            runCatching {
                localChatStore.upsertMessages(enriched.map { it.toMessageEntity(session.roomHash) })
            }
                    try {
                        val latestMsgTs = enriched.maxOfOrNull { it.ts } ?: 0L
                        if (latestMsgTs > 0L) {
                            sessionStore.setRoomLastReadTs(session.roomHash, latestMsgTs)
                        }
                        if (!snapshot.isGroup) {
                            val realPartner = (
                                enriched.asReversed().map { it.sender } + snapshot.onlineMembers
                                ).firstOrNull { it.isNotBlank() && !it.equals(session.activeSender, ignoreCase = true) }
                            if (realPartner != null) {
                                val partnerLabel = PurrsConstants.displayName(realPartner, snapshot.nicknames)
                                sessionStore.updateRoomPartnerLabel(session.roomHash, partnerLabel)
                            }
                        }
                    } catch (_: Throwable) {
                        // Non-fatal room metadata update
                    }
                    val rooms = try { sessionStore.loadSavedRooms() } catch (_: Throwable) { emptyList() }
                    enriched to rooms
                }
                val linkedPins = linkPinnedItems(snapshot.pinnedItems, sortedMessages)
                _uiState.update {
                    it.copy(
                        isLoadingRoom = false,
                        roomError = null,
                        serverRoomId = snapshot.roomId,
                        savedRooms = refreshedRooms,
                        unreadRoomCounts = it.unreadRoomCounts - session.roomHash,
                        isCurrentRoomGroup = snapshot.isGroup,
                        currentGroupName = snapshot.groupName,
                        currentGroupCreatorId = snapshot.creatorId,
                        currentGroupAdminId = snapshot.adminId.ifEmpty { snapshot.creatorId },
                        currentGroupIsAdmin = snapshot.isAdmin,
                        currentGroupMembers = snapshot.groupMembers,
                        lastSyncSummary = "HTTP 200 · ${snapshot.messages.size} msgs",
                        lastSyncError = if (snapshot.decryptErrorCount > 0) {
                            "Decrypt failed (${snapshot.decryptErrorCount}): ${snapshot.lastDecryptError ?: "Key mismatch"}"
                        } else {
                            null
                        },
                        otherReadTs = snapshot.otherLastSeen,
                        otherOnline = snapshot.otherOnline,
                        otherPresenceLastSeen = snapshot.otherPresenceLastSeen,
                        onlineMembers = snapshot.onlineMembers,
                        memberLastSeen = snapshot.memberLastSeen,
                        messages = sortedMessages,
                        savedStickers = snapshot.stickers,
                        myMood = snapshot.myMood,
                        otherMood = snapshot.otherMood,
                        allMoods = snapshot.allMoods,
                        nicknames = snapshot.nicknames,
                        pinnedItems = linkedPins,
                    )
                }
                if (snapshot.decryptErrorCount > 0) {
                    showErrorToast(
                        "Decrypt failed (${snapshot.decryptErrorCount}): ${snapshot.lastDecryptError ?: "Key mismatch"}"
                    )
                } else {
                    clearErrorBanner()
                }
                socketClient.connect(session.roomHash, session.activeSender, deviceId)
                startOtherRoomsUnreadPolling()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (activeSession?.roomHash != session.roomHash) return@launch
                val err = t.message ?: "Unable to connect to Purrs."
                if (t is RoomBannedException ||
                    t is RoomNotFoundException ||
                    err.contains("removed from this group", ignoreCase = true) ||
                    err.contains("has been deleted", ignoreCase = true)
                ) {
                    handleEvictedFromActiveGroup(session.roomHash, err)
                    return@launch
                }
                if (!hasCompletedInitialJoin && _uiState.value.messages.isEmpty()) {
                    // Roll back to GateScreen with clear error instead of trapping user in an unjoined ChatScreen
                    runCatching { socketClient.disconnect() }
                    activeSession = null
                    _uiState.update {
                        it.copy(
                            isAuthenticated = false,
                            isLoadingRoom = false,
                            isUnlocking = false,
                            gateError = err,
                            connectionStatus = "Disconnected",
                            lastSyncSummary = "Open failed",
                            lastSyncError = err,
                        )
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        isLoadingRoom = false,
                        roomError = err,
                        connectionStatus = "Error",
                        lastSyncSummary = "Open failed",
                        lastSyncError = err,
                    )
                }
                showErrorToast(err)
            }
        }
    }

    fun retryOpenRoom() {
        val session = activeSession ?: return
        enterRoom(session)
    }

    fun reconnectAndSync() {
        val session = activeSession ?: return
        pendingConnectErrorJob?.cancel()
        _uiState.update {
            it.copy(
                isConnected = socketClient.isReadyForRoom,
                connectionStatus = if (socketClient.isReadyForRoom) "Connected" else "Reconnecting…",
                connectionNotice = null,
            )
        }
        socketClient.connect(session.roomHash, session.activeSender, deviceId)
        scheduleConnectionGraceCheck(session.roomHash, detail = null)
        syncRoomFromServer(showStatusOnSuccess = true)
    }

    private fun syncRoomFromServer(showStatusOnSuccess: Boolean = false) {
        val session = activeSession ?: return
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            try {
                val snapshot = apiClient.openRoom(
                    codeHash = session.roomHash,
                    encryptionKey = session.encryptionKey,
                    activeSender = session.activeSender,
                    userId = deviceId,
                )
                if (activeSession?.roomHash != session.roomHash) return@launch

                val prevIds = _uiState.value.messages.map { it.id }.toHashSet()
                val hadLoadedBefore = prevIds.isNotEmpty()
                val newlySyncedIncoming = if (hadLoadedBefore) {
                    snapshot.messages.filter { m ->
                        m.sender != session.activeSender && m.id !in prevIds
                    }
                } else {
                    emptyList()
                }

                val enrichedSnapshotMessages = withContext(Dispatchers.IO) {
                    attachLocalSavedPaths(snapshot.messages)
                }
                _uiState.update { state ->
                    // Preserve any currently in-flight optimistic messages alongside fresh server history
                    val serverById = enrichedSnapshotMessages.associateBy { it.id }
                    val inFlightOptimistic = state.messages.filter { opt ->
                        opt.isOptimistic && !serverById.containsKey(opt.id) &&
                            enrichedSnapshotMessages.none { srv ->
                                srv.sender == opt.sender && (
                                    (opt.mediaKey != null && srv.mediaKey == opt.mediaKey) ||
                                        (opt.mediaKey == null && srv.type == opt.type && srv.text == opt.text)
                                    )
                            }
                    }
                    val existingLocalPaths = state.messages
                        .mapNotNull { m -> m.localMediaPath?.let { p -> m.id to p } }
                        .toMap()
                    val existingSavedIds = state.messages
                        .filter { it.isSavedOnDevice }
                        .map { it.id }
                        .toHashSet()
                    val existingExpiredIds = state.messages
                        .filter { it.isMediaExpired }
                        .map { it.id }
                        .toHashSet()

                    val merged = (enrichedSnapshotMessages.map { m ->
                        val localPath = m.localMediaPath ?: existingLocalPaths[m.id]
                        val saved = m.isSavedOnDevice || existingSavedIds.contains(m.id)
                        val expired = m.isMediaExpired || existingExpiredIds.contains(m.id)
                        m.copy(
                            localMediaPath = localPath,
                            isSavedOnDevice = saved,
                            isMediaExpired = expired,
                        )
                    } + inFlightOptimistic).sortedBy { it.ts }

                    val linkedPins = linkPinnedItems(snapshot.pinnedItems, merged)
                    state.copy(
                        serverRoomId = snapshot.roomId.ifEmpty { state.serverRoomId },
                        lastSyncSummary = "HTTP 200 · ${snapshot.messages.size} msgs",
                        lastSyncError = if (snapshot.decryptErrorCount > 0) {
                            "Decrypt failed (${snapshot.decryptErrorCount}): ${snapshot.lastDecryptError ?: "Key mismatch"}"
                        } else {
                            null
                        },
                        otherReadTs = maxOf(state.otherReadTs, snapshot.otherLastSeen),
                        otherOnline = snapshot.otherOnline,
                        otherPresenceLastSeen = maxOf(state.otherPresenceLastSeen, snapshot.otherPresenceLastSeen),
                        onlineMembers = snapshot.onlineMembers,
                        memberLastSeen = snapshot.memberLastSeen,
                        messages = merged,
                        savedStickers = snapshot.stickers,
                        myMood = snapshot.myMood,
                        otherMood = snapshot.otherMood,
                        allMoods = snapshot.allMoods,
                        nicknames = snapshot.nicknames,
                        pinnedItems = linkedPins,
                        isCurrentRoomGroup = snapshot.isGroup,
                        currentGroupName = snapshot.groupName.ifEmpty { state.currentGroupName },
                        currentGroupCreatorId = snapshot.creatorId.ifEmpty { state.currentGroupCreatorId },
                        currentGroupAdminId = snapshot.adminId.ifEmpty {
                            snapshot.creatorId.ifEmpty { state.currentGroupAdminId }
                        },
                        currentGroupIsAdmin = snapshot.isAdmin ?: state.currentGroupIsAdmin,
                        currentGroupMembers = snapshot.groupMembers.ifEmpty { state.currentGroupMembers },
                    )
                }
                if (snapshot.decryptErrorCount > 0) {
                    showErrorToast(
                        "Decrypt failed (${snapshot.decryptErrorCount}): ${snapshot.lastDecryptError ?: "Key mismatch"}"
                    )
                } else {
                    clearErrorBanner()
                    if (showStatusOnSuccess) {
                        val roomTag = snapshot.roomId.take(8).ifEmpty { session.roomHash.take(8) }
                        showToast("Synced room #$roomTag · ${snapshot.messages.size} msgs")
                    }
                }
                if (newlySyncedIncoming.isNotEmpty() && (!isAppForeground || notificationManager.isScreenLockedOrOff())) {
                    var added = false
                    newlySyncedIncoming.forEach { msg ->
                        if (unreadMessageIds.add(msg.id)) added = true
                    }
                    if (added) {
                        unreadCount = unreadMessageIds.size
                        notificationManager.postUnreadBadgeNotification(unreadCount)
                    }
                }
                val latestSyncedTs = _uiState.value.messages.maxOfOrNull { it.ts } ?: 0L
                if (latestSyncedTs > 0L) {
                    sessionStore.setRoomLastReadTs(session.roomHash, latestSyncedTs)
                }
                markRoomAsSeen()
                if (newlySyncedIncoming.isNotEmpty()) {
                    triggerAutoSaveForMessages(newlySyncedIncoming, session)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val err = "Fetch failed: ${t.message ?: "Network error"}"
                _uiState.update { it.copy(lastSyncError = err) }
                if (showStatusOnSuccess) {
                    showErrorToast(err)
                } else if (!socketClient.isReadyForRoom) {
                    scheduleConnectionGraceCheck(session.roomHash, detail = err)
                }
            }
        }
    }

    fun logout() {
        syncJob?.cancel()
        otherRoomsUnreadPollJob?.cancel()
        otherRoomsUnreadRefreshJob?.cancel()
        setLocalTyping(false)
        cancelVoiceRecording()
        voicePlayer.stop()
        socketClient.disconnect()
        clearUnreadNotifications()
        mediaRepository.clearCache()
        val prevRoomHash = activeSession?.roomHash
        if (prevRoomHash != null) {
            sessionStore.removeSavedRoom(prevRoomHash)
        }
        sessionStore.clearSession()
        isAwaitingCandidateJoin = false
        evictingRoomHash = null
        activeSession = null
        hasCompletedInitialJoin = false
        pinnedNoteToMessageId.clear()
        pendingConnectErrorJob?.cancel()
        pendingTextQueue.clear()
        isFlushingTextQueue = false

        _uiState.update {
            PurrsUiState(
                showWelcome = false,
                isFeedSignedIn = it.isFeedSignedIn,
                feedUser = it.feedUser,
                myRooms = it.myRooms,
                deviceUserId = deviceId,
                preferences = it.preferences,
                savedRooms = runCatching { sessionStore.loadSavedRooms() }.getOrDefault(emptyList()),
                unreadRoomCounts = runCatching { sessionStore.loadRoomUnreadCounts() }.getOrDefault(emptyMap()),
                blockedUsers = runCatching { sessionStore.loadBlockedUsers() }.getOrDefault(emptyList()),
                updateState = it.updateState,
                showUpdateDialog = it.showUpdateDialog,
            )
        }
        if (_uiState.value.isFeedSignedIn) {
            fetchMyRooms()
        }
    }

    /**
     * Instant Panic Exit: immediately severs Socket.IO, wipes all in-memory keys/messages,
     * clears saved session & preferences synchronously, and deletes cached decrypted media/temp files.
     */
    fun panicExit() {
        syncJob?.cancel()
        otherRoomsUnreadPollJob?.cancel()
        otherRoomsUnreadRefreshJob?.cancel()
        updateJob?.cancel()
        toastJob?.cancel()
        typingDebounceJob?.cancel()
        typingStopJob?.cancel()
        recordingTimerJob?.cancel()
        isTypingLocal = false

        runCatching { voiceRecorder.cancel() }
        runCatching { voicePlayer.stop() }
        runCatching { socketClient.disconnect() }
        runCatching { clearUnreadNotifications() }

        isAwaitingCandidateJoin = false
        evictingRoomHash = null
        activeSession = null
        hasCompletedInitialJoin = false
        pinnedNoteToMessageId.clear()
        pendingConnectErrorJob?.cancel()
        pendingTextQueue.clear()
        isFlushingTextQueue = false

        _uiState.value = PurrsUiState()

        runCatching { sessionStore.wipeAllSync() }
        runCatching { mediaRepository.clearCache() }
        runCatching { mediaRepository.clearAllSavedMedia() }
        runCatching { app.imageLoader.memoryCache?.clear() }
        runCatching {
            app.cacheDir.listFiles()?.forEach { child ->
                runCatching { child.deleteRecursively() }
            }
        }
    }

    fun onAppForegroundChanged(foreground: Boolean) {
        isAppForeground = foreground
        if (foreground && !notificationManager.isScreenLockedOrOff()) {
            clearUnreadNotifications()
        }
        val session = activeSession ?: return
        if (foreground) {
            clearRoomUnread(session.roomHash)
            val readyNow = socketClient.isReadyForRoom
            if (!readyNow) {
                // Immediately reflect real disconnected state on header dot and suppress transient errors
                // during a 5s reconnect grace window while socket re-establishes.
                _uiState.update {
                    it.copy(
                        isConnected = false,
                        connectionStatus = "Reconnecting…",
                        connectionNotice = null,
                    )
                }
                scheduleConnectionGraceCheck(session.roomHash, detail = null)
            }
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            syncRoomFromServer(showStatusOnSuccess = false)
            markRoomAsSeen()
            startOtherRoomsUnreadPolling()
        } else {
            otherRoomsUnreadPollJob?.cancel()
            setLocalTyping(false)
        }
    }

    private fun scheduleConnectionGraceCheck(roomHash: String, detail: String?) {
        pendingConnectErrorJob?.cancel()
        pendingConnectErrorJob = viewModelScope.launch {
            delay(5000L)
            if (activeSession?.roomHash == roomHash && !socketClient.isReadyForRoom) {
                _uiState.update { state ->
                    state.copy(
                        isConnected = false,
                        connectionStatus = "Offline",
                        connectionNotice = "Connection interrupted",
                        lastSyncError = detail ?: state.lastSyncError,
                    )
                }
            }
        }
    }

    private fun clearUnreadNotifications() {
        unreadMessageIds.clear()
        unreadCount = 0
        notificationManager.clearAll()
    }

    // ---------- Socket.IO Event Handling ----------

    private fun observeSocketEvents() {
        viewModelScope.launch {
            socketClient.events.collect { event ->
                if (isAwaitingCandidateJoin) return@collect
                val session = activeSession ?: return@collect
                val other = PurrsConstants.otherSender(session.activeSender)

                try {
                    when (event) {
                        PurrsSocketEvent.TransportConnected -> {
                            // Keep grace timer alive until join_room succeeds, or start a fresh one
                            // Do NOT turn dot green until join_room is ACKed ok:true
                            _uiState.update {
                                it.copy(
                                    isConnected = false,
                                    connectionStatus = "Joining room…",
                                )
                            }
                        }

                        is PurrsSocketEvent.Disconnected -> {
                            _uiState.update {
                                it.copy(
                                    isConnected = false,
                                    connectionStatus = "Reconnecting…",
                                    otherIsTyping = false,
                                    typingMembers = emptySet(),
                                )
                            }
                            scheduleConnectionGraceCheck(session.roomHash, detail = "Disconnected: ${event.reason}")
                        }

                        is PurrsSocketEvent.ConnectError -> {
                            // Never flash an inline red WebSocket error pill inside the chat feed;
                            // record detail for Technical details and only show a quiet non-inline
                            // status/retry notice if still disconnected after the 5s grace window.
                            _uiState.update {
                                it.copy(
                                    isConnected = false,
                                    connectionStatus = "Reconnecting…",
                                    lastSyncError = "Socket error: ${event.message}",
                                )
                            }
                            scheduleConnectionGraceCheck(session.roomHash, detail = "Socket error: ${event.message}")
                        }

                        is PurrsSocketEvent.JoinFailed -> {
                            _uiState.update {
                                it.copy(
                                    isConnected = false,
                                    connectionStatus = if (event.silent) "Joining room…" else "Offline",
                                    connectionNotice = if (event.silent) it.connectionNotice else "Connection interrupted",
                                    lastSyncError = "Room join error: ${event.message}",
                                )
                            }
                            if (event.silent) {
                                scheduleConnectionGraceCheck(session.roomHash, detail = "Room join error: ${event.message}")
                            }
                        }

                        is PurrsSocketEvent.ProtocolError -> {
                            _uiState.update {
                                it.copy(lastSyncError = "Socket error: ${event.message}")
                            }
                        }

                        is PurrsSocketEvent.JoinedRoom -> {
                            pendingConnectErrorJob?.cancel()
                            val isReconnect = hasCompletedInitialJoin
                            hasCompletedInitialJoin = true
                            val prevRoomId = _uiState.value.serverRoomId
                            val hasRoomMismatch = prevRoomId.isNotEmpty() &&
                                event.roomId.isNotEmpty() &&
                                prevRoomId != event.roomId

                            if (!hasRoomMismatch) {
                                clearErrorBanner()
                            }

                            _uiState.update { state ->
                                val otherOnlineNow = if (other.isNotEmpty()) {
                                    event.online[other] ?: state.otherOnline
                                } else {
                                    event.onlineMembers.any { it != session.activeSender }
                                }
                                val otherLastSeenNow = if (other.isNotEmpty()) {
                                    event.lastSeen[other] ?: state.otherPresenceLastSeen
                                } else {
                                    event.lastSeen.filterKeys { it != session.activeSender }.values.maxOrNull()
                                        ?: state.otherPresenceLastSeen
                                }
                                state.copy(
                                    serverRoomId = event.roomId.ifEmpty { state.serverRoomId },
                                    isConnected = true,
                                    connectionStatus = "Connected",
                                    connectionNotice = null,
                                    lastSyncError = if (hasRoomMismatch) state.lastSyncError else null,
                                    otherOnline = otherOnlineNow,
                                    otherPresenceLastSeen = otherLastSeenNow,
                                    onlineMembers = event.onlineMembers,
                                    memberLastSeen = state.memberLastSeen + event.lastSeen,
                                    isCurrentRoomGroup = event.isGroup || state.isCurrentRoomGroup,
                                    currentGroupName = event.groupName.ifEmpty { state.currentGroupName },
                                    currentGroupCreatorId = event.creatorId.ifEmpty { state.currentGroupCreatorId },
                                    currentGroupAdminId = event.adminId.ifEmpty {
                                        event.creatorId.ifEmpty { state.currentGroupAdminId }
                                    },
                                    currentGroupIsAdmin = event.isAdmin ?: state.currentGroupIsAdmin,
                                    currentGroupMembers = event.members.ifEmpty { state.currentGroupMembers },
                                )
                            }
                            if (hasRoomMismatch) {
                                showErrorToast("Room ID mismatch: REST=$prevRoomId vs WS=${event.roomId}")
                            }
                            if (isReconnect) {
                                syncRoomFromServer(showStatusOnSuccess = false)
                            }
                            flushPendingTextQueue(session)
                            scheduleOutboxRetryLoop(session)
                            markRoomAsSeen()
                        }

                        is PurrsSocketEvent.PresenceUpdate -> {
                            _uiState.update { state ->
                                val otherOnlineNow = if (other.isNotEmpty()) {
                                    event.online[other] ?: state.otherOnline
                                } else {
                                    event.onlineMembers.any { it != session.activeSender }
                                }
                                val otherLastSeenNow = if (other.isNotEmpty()) {
                                    event.lastSeen[other] ?: state.otherPresenceLastSeen
                                } else {
                                    event.lastSeen.filterKeys { it != session.activeSender }.values.maxOrNull()
                                        ?: state.otherPresenceLastSeen
                                }
                                state.copy(
                                    otherOnline = otherOnlineNow,
                                    otherPresenceLastSeen = otherLastSeenNow,
                                    onlineMembers = event.onlineMembers,
                                    memberLastSeen = state.memberLastSeen + event.lastSeen,
                                )
                            }
                        }

                        is PurrsSocketEvent.Typing -> {
                            if (event.sender.isNotEmpty() && event.sender != session.activeSender) {
                                _uiState.update { state ->
                                    val nextTyping = if (event.isTyping) {
                                        state.typingMembers + event.sender
                                    } else {
                                        state.typingMembers - event.sender
                                    }
                                    state.copy(
                                        typingMembers = nextTyping,
                                        otherIsTyping = nextTyping.isNotEmpty(),
                                    )
                                }
                            }
                        }

                        is PurrsSocketEvent.Seen -> {
                            if (event.sender != session.activeSender && event.ts > 0L) {
                                _uiState.update { state ->
                                    state.copy(otherReadTs = maxOf(state.otherReadTs, event.ts))
                                }
                            }
                        }

                        is PurrsSocketEvent.PurrShake -> {
                            if (event.by != session.activeSender) {
                                _uiState.update { it.copy(purrShakeNonce = it.purrShakeNonce + 1) }
                                showToast("${PurrsConstants.senderInitial(event.by)} sent a purr 🐾")
                            }
                        }

                        is PurrsSocketEvent.MessageReceived -> {
                            val eventRoomHash = (if (!event.raw.isNull("codeHash")) event.raw.optString("codeHash", "") else "")
                                .ifBlank { if (!event.raw.isNull("roomHash")) event.raw.optString("roomHash", "") else "" }
                                .trim()
                            val eventServerRoomId = (if (!event.raw.isNull("room_id")) event.raw.optString("room_id", "") else "")
                                .ifBlank { if (!event.raw.isNull("roomId")) event.raw.optString("roomId", "") else "" }
                                .trim()
                            val currentServerRoomId = _uiState.value.serverRoomId
                            val isForDifferentRoom = (eventRoomHash.isNotEmpty() && eventRoomHash != session.roomHash) ||
                                (eventServerRoomId.isNotEmpty() && currentServerRoomId.isNotEmpty() && eventServerRoomId != currentServerRoomId)

                            if (isForDifferentRoom) {
                                val rawSender = if (!event.raw.isNull("sender")) event.raw.optString("sender", "").trim() else ""
                                val targetHash = if (eventRoomHash.isNotEmpty()) eventRoomHash else eventServerRoomId
                                val targetRoom = _uiState.value.savedRooms.firstOrNull { it.roomHash == targetHash }
                                val targetSelfSender = targetRoom?.sender ?: session.activeSender
                                if (targetHash.isNotEmpty() && rawSender.isNotEmpty() &&
                                    !rawSender.equals(targetSelfSender, ignoreCase = true)
                                ) {
                                    incrementRoomUnread(targetHash)
                                }
                            } else {
                                val decoded = withContext(Dispatchers.Default) {
                                    PurrsApiClient.decodeServerMessage(event.raw, session.encryptionKey)
                                }
                                if (activeSession?.roomHash != session.roomHash) {
                                    if (!decoded.sender.equals(session.activeSender, ignoreCase = true)) {
                                        incrementRoomUnread(session.roomHash)
                                    }
                                    return@collect
                                }
                                val isNewIncoming = decoded.sender != session.activeSender &&
                                    _uiState.value.messages.none { it.id == decoded.id }
                                if (decoded.decryptError != null) {
                                    showErrorToast("Decrypt failed: ${decoded.decryptError}")
                                }
                                reconcileServerMessage(decoded = decoded, preferredOptimisticId = null)
                                viewModelScope.launch(Dispatchers.IO) {
                                    runCatching {
                                        localChatStore.upsertMessages(listOf(decoded.toMessageEntity(session.roomHash)))
                                    }
                                }
                                if (decoded.sender != session.activeSender) {
                                    triggerAutoSaveForMessages(listOf(decoded), session)
                                }
                                val isActivelyViewing = _uiState.value.isAuthenticated &&
                                    isAppForeground &&
                                    !notificationManager.isScreenLockedOrOff()
                                if (isNewIncoming && !isActivelyViewing) {
                                    if (unreadMessageIds.add(decoded.id)) {
                                        unreadCount = unreadMessageIds.size
                                        notificationManager.postUnreadBadgeNotification(unreadCount)
                                    }
                                    if (!_uiState.value.isAuthenticated) {
                                        incrementRoomUnread(session.roomHash)
                                    }
                                } else {
                                    clearRoomUnread(session.roomHash)
                                    markRoomAsSeen()
                                }
                            }
                        }

                        is PurrsSocketEvent.MessageEdited -> {
                            val decoded = withContext(Dispatchers.Default) {
                                PurrsApiClient.decodeServerMessage(event.raw, session.encryptionKey)
                            }
                            if (decoded.decryptError != null) {
                                showErrorToast("Decrypt failed: ${decoded.decryptError}")
                            }
                            _uiState.update { state ->
                                state.copy(
                                    messages = state.messages.map { m ->
                                        if (m.id == decoded.id) decoded.copy(localMediaPath = m.localMediaPath) else m
                                    }
                                )
                            }
                        }

                        is PurrsSocketEvent.MessageUnsent -> {
                            if (voicePlayback.value.activeMessageId == event.id) {
                                voicePlayer.stop()
                            }
                            if (unreadMessageIds.remove(event.id)) {
                                unreadCount = unreadMessageIds.size
                                if (unreadCount > 0) {
                                    notificationManager.postUnreadBadgeNotification(unreadCount)
                                } else {
                                    notificationManager.clearAll()
                                }
                            }
                            _uiState.update { state ->
                                state.copy(messages = state.messages.filterNot { it.id == event.id })
                            }
                        }

                        is PurrsSocketEvent.ReactionUpdated -> {
                            _uiState.update { state ->
                                state.copy(
                                    messages = state.messages.map { m ->
                                        if (m.id == event.id) m.copy(reactions = event.reactions) else m
                                    }
                                )
                            }
                        }

                        is PurrsSocketEvent.GameUpdated -> {
                            val targetMsg = _uiState.value.messages.firstOrNull { it.id == event.id }
                            if (targetMsg != null) {
                                val nextGameState = withContext(Dispatchers.Default) {
                                    try {
                                        PurrsApiClient.decodeGameState(
                                            gameType = targetMsg.game,
                                            rawState = event.gameState,
                                            key = session.encryptionKey,
                                        )
                                    } catch (_: Throwable) {
                                        null
                                    }
                                } ?: return@collect
                                _uiState.update { state ->
                                    if (targetMsg.game == "gma" || targetMsg.game == "hangman") {
                                        val gameUpdatedAt = if (targetMsg.game == "gma") {
                                            nextGameState.gmaUpdatedAt
                                        } else {
                                            nextGameState.hangmanUpdatedAt
                                        }
                                        val bumpedTs = maxOf(
                                            targetMsg.ts,
                                            gameUpdatedAt,
                                            System.currentTimeMillis(),
                                        )
                                        val updatedMsg = targetMsg.copy(
                                            gameState = nextGameState,
                                            ts = bumpedTs,
                                        )
                                        state.copy(
                                            messages = state.messages.filterNot { it.id == event.id } + updatedMsg,
                                        )
                                    } else {
                                        state.copy(
                                            messages = state.messages.map { m ->
                                                if (m.id == event.id) m.copy(gameState = nextGameState) else m
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        is PurrsSocketEvent.StickerCreated -> {
                            val parsed = PurrsApiClient.parseSavedSticker(event.raw)
                            _uiState.update { state ->
                                val filtered = state.savedStickers.filterNot {
                                    it.id == parsed.id || (it.isOptimistic && it.mediaKey == parsed.mediaKey)
                                }
                                state.copy(savedStickers = listOf(parsed) + filtered)
                            }
                        }

                        is PurrsSocketEvent.StickerDeleted -> {
                            _uiState.update { state ->
                                state.copy(savedStickers = state.savedStickers.filterNot { it.id == event.id })
                            }
                        }

                        is PurrsSocketEvent.MoodUpdated -> {
                            val decodedMoods = withContext(Dispatchers.Default) {
                                PurrsApiClient.decodeMoodsMap(event.moods, session.encryptionKey)
                            }
                            if (activeSession?.roomHash != session.roomHash) return@collect
                            val otherMoodVal = if (other.isNotEmpty()) {
                                decodedMoods[other].orEmpty()
                            } else {
                                decodedMoods.entries.firstOrNull { it.key != session.activeSender }?.value.orEmpty()
                            }
                            _uiState.update { state ->
                                state.copy(
                                    myMood = decodedMoods[session.activeSender].orEmpty(),
                                    otherMood = otherMoodVal,
                                    allMoods = decodedMoods,
                                )
                            }
                        }

                        is PurrsSocketEvent.NicknameUpdated -> {
                            val decodedNicknames = withContext(Dispatchers.Default) {
                                try {
                                    PurrsApiClient.decodeMoodsMap(event.nicknames, session.encryptionKey)
                                } catch (_: Throwable) {
                                    null
                                }
                            } ?: return@collect
                            if (activeSession?.roomHash != session.roomHash) return@collect
                            _uiState.update { state ->
                                state.copy(nicknames = decodedNicknames)
                            }
                        }

                        is PurrsSocketEvent.NoteCreated -> {
                            val decodedPin = withContext(Dispatchers.Default) {
                                PurrsApiClient.decodePinnedNote(event.raw, session.encryptionKey)
                            }
                            if (activeSession?.roomHash != session.roomHash) return@collect
                            _uiState.update { state ->
                                val linked = linkPinnedItem(decodedPin, state.messages)
                                val next = (listOf(linked) + state.pinnedItems.filterNot { it.id == linked.id })
                                    .take(PurrsConstants.MAX_PINNED_MESSAGES)
                                state.copy(pinnedItems = next)
                            }
                        }

                        is PurrsSocketEvent.NoteDeleted -> {
                            pinnedNoteToMessageId.remove(event.id)
                            _uiState.update { state ->
                                state.copy(pinnedItems = state.pinnedItems.filterNot { it.id == event.id })
                            }
                        }

                        is PurrsSocketEvent.GroupUpdated -> {
                            val currentRoomId = _uiState.value.serverRoomId
                            if (event.roomId.isEmpty() || currentRoomId.isEmpty() || event.roomId == currentRoomId) {
                                _uiState.update { state ->
                                    val nextAdminId = event.adminId.ifEmpty {
                                        event.creatorId.ifEmpty { state.currentGroupAdminId }
                                    }
                                    val nextIsAdmin = when {
                                        event.isAdmin != null -> event.isAdmin
                                        nextAdminId.isNotEmpty() && !nextAdminId.equals(state.currentGroupAdminId, ignoreCase = true) -> null
                                        else -> state.currentGroupIsAdmin
                                    }
                                    state.copy(
                                        isCurrentRoomGroup = event.isGroup || state.isCurrentRoomGroup,
                                        currentGroupName = event.groupName.ifEmpty { state.currentGroupName },
                                        currentGroupCreatorId = event.creatorId.ifEmpty { state.currentGroupCreatorId },
                                        currentGroupAdminId = nextAdminId,
                                        currentGroupIsAdmin = nextIsAdmin,
                                        currentGroupMembers = event.members,
                                        groupCoAdminIds = event.adminIds.map { it.lowercase() }.toSet(),
                                    )
                                }
                            }
                        }

                        is PurrsSocketEvent.GroupMemberAdded -> {
                            val currentRoomId = _uiState.value.serverRoomId
                            if (event.roomId.isEmpty() || currentRoomId.isEmpty() || event.roomId == currentRoomId) {
                                _uiState.update { state ->
                                    val nextAdminId = event.adminId.ifEmpty { state.currentGroupAdminId }
                                    state.copy(
                                        currentGroupAdminId = nextAdminId,
                                        currentGroupMembers = event.members,
                                    )
                                }
                                val isSelfTarget = event.memberId.equals(deviceId, ignoreCase = true) ||
                                    event.memberName.equals(session.activeSender, ignoreCase = true)
                                if (event.memberName.isNotEmpty() &&
                                    !isSelfTarget &&
                                    !isDuplicateRecentAdminToast("add", event.memberId, event.memberName)
                                ) {
                                    showToast("${event.memberName} was added to the group")
                                }
                            }
                        }

                        is PurrsSocketEvent.GroupMemberRemoved -> {
                            val currentRoomId = _uiState.value.serverRoomId
                            if (event.roomId.isEmpty() || currentRoomId.isEmpty() || event.roomId == currentRoomId) {
                                _uiState.update { state ->
                                    val nextAdminId = event.adminId.ifEmpty { state.currentGroupAdminId }
                                    state.copy(
                                        currentGroupAdminId = nextAdminId,
                                        currentGroupMembers = event.members,
                                    )
                                }
                                val isSelfTarget = event.memberId.equals(deviceId, ignoreCase = true) ||
                                    event.memberName.equals(session.activeSender, ignoreCase = true)
                                if (event.memberName.isNotEmpty() &&
                                    !isSelfTarget &&
                                    !isDuplicateRecentAdminToast("remove", event.memberId, event.memberName)
                                ) {
                                    showToast("${event.memberName} was removed from the group")
                                }
                            }
                        }

                        is PurrsSocketEvent.GroupMemberLeft -> {
                            val currentRoomId = _uiState.value.serverRoomId
                            if (event.roomId.isEmpty() || currentRoomId.isEmpty() || event.roomId == currentRoomId) {
                                _uiState.update { state ->
                                    val nextAdminId = event.adminId.ifEmpty { state.currentGroupAdminId }
                                    state.copy(
                                        currentGroupAdminId = nextAdminId,
                                        currentGroupMembers = event.members,
                                    )
                                }
                                val isSelfTarget = event.memberId.equals(deviceId, ignoreCase = true) ||
                                    event.memberName.equals(session.activeSender, ignoreCase = true)
                                if (event.memberName.isNotEmpty() && !isSelfTarget) {
                                    showToast("${event.memberName} left the group")
                                }
                            }
                        }

                        is PurrsSocketEvent.GroupRemoved -> {
                            val currentRoomId = _uiState.value.serverRoomId
                            if (event.roomId.isEmpty() || currentRoomId.isEmpty() || event.roomId == currentRoomId) {
                                val notice = if (event.groupName.isNotEmpty()) {
                                    "You were removed from \"${event.groupName}\""
                                } else {
                                    event.reason.ifEmpty { "You were removed from this group" }
                                }
                                handleEvictedFromActiveGroup(
                                    roomHash = session.roomHash,
                                    notice = notice,
                                )
                            }
                        }

                        is PurrsSocketEvent.GroupDeleted -> {
                            val currentRoomId = _uiState.value.serverRoomId
                            if (event.roomId.isEmpty() || currentRoomId.isEmpty() || event.roomId == currentRoomId) {
                                val notice = if (event.groupName.isNotEmpty()) {
                                    "\"${event.groupName}\" was deleted by the admin"
                                } else {
                                    event.reason.ifEmpty { "Group was deleted by the admin" }
                                }
                                handleEvictedFromActiveGroup(
                                    roomHash = session.roomHash,
                                    notice = notice,
                                )
                            }
                        }

                        PurrsSocketEvent.RoomCleared -> {
                            voicePlayer.stop()
                            clearUnreadNotifications()
                            pinnedNoteToMessageId.clear()
                            _uiState.update {
                                it.copy(
                                    messages = emptyList(),
                                    pinnedItems = emptyList(),
                                    replyTarget = null,
                                    editTarget = null,
                                    otherIsTyping = false,
                                )
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    _uiState.update {
                        it.copy(lastSyncError = "Socket handler error: ${t.message ?: t.javaClass.simpleName}")
                    }
                }
            }
        }
    }

    private fun reconcileServerMessage(
        decoded: ChatMessage,
        preferredOptimisticId: String?,
    ) {
        val session = activeSession ?: return
        val other = PurrsConstants.otherSender(session.activeSender)

        _uiState.update { state ->
            val updated = state.messages.toMutableList()
            // 1. Replace by exact server id if already reconciled
            var idx = updated.indexOfFirst { it.id == decoded.id }
            // 2. Replace specific optimistic item from ACK
            if (idx == -1 && preferredOptimisticId != null) {
                idx = updated.indexOfFirst { it.id == preferredOptimisticId }
            }
            // 3. Reconcile optimistic media message by mediaKey
            if (idx == -1 && decoded.mediaKey != null && decoded.sender == session.activeSender) {
                idx = updated.indexOfFirst { it.isOptimistic && it.mediaKey == decoded.mediaKey }
            }
            // 4. Reconcile optimistic text/emoji-sticker message
            if (idx == -1 && decoded.mediaKey == null && decoded.sender == session.activeSender) {
                idx = updated.indexOfFirst {
                    it.isOptimistic && it.type == decoded.type && it.text == decoded.text
                }
            }

            val enrichedDecoded = attachLocalSavedPath(decoded)
            if (idx != -1) {
                val existingLocalPath = updated[idx].localMediaPath
                val existingSaved = updated[idx].isSavedOnDevice
                updated[idx] = enrichedDecoded.copy(
                    localMediaPath = existingLocalPath ?: enrichedDecoded.localMediaPath,
                    isSavedOnDevice = existingSaved || enrichedDecoded.isSavedOnDevice,
                    isOptimistic = false,
                )
            } else {
                updated.add(enrichedDecoded.copy(isOptimistic = false))
            }
            updated.sortBy { it.ts }

            val nextOtherLastSeen = if (decoded.sender != session.activeSender) {
                maxOf(state.otherPresenceLastSeen, decoded.ts)
            } else {
                state.otherPresenceLastSeen
            }
            state.copy(
                messages = updated,
                otherPresenceLastSeen = nextOtherLastSeen,
            )
        }
        if (decoded.ts > 0L) {
            sessionStore.setRoomLastReadTs(session.roomHash, decoded.ts)
        }
    }

    // ---------- Composer, Strict ACK Messaging, Reactions, Edits, Unsend ----------

    fun onDraftTextChanged(newText: String) {
        _uiState.update { it.copy(draftText = newText.take(4000)) }
        setLocalTyping(newText.isNotBlank())
    }

    fun appendEmojiToDraft(emoji: String) {
        _uiState.update { it.copy(draftText = (it.draftText + emoji).take(4000)) }
        setLocalTyping(true)
    }

    private fun setLocalTyping(typing: Boolean) {
        typingDebounceJob?.cancel()
        typingStopJob?.cancel()
        if (!socketClient.isReadyForRoom || activeSession == null) {
            isTypingLocal = false
            return
        }
        if (typing) {
            if (!isTypingLocal) {
                typingDebounceJob = viewModelScope.launch {
                    delay(220L)
                    if (!isTypingLocal && socketClient.isReadyForRoom) {
                        isTypingLocal = true
                        socketClient.emitTyping(true)
                    }
                }
            }
            typingStopJob = viewModelScope.launch {
                delay(PurrsConstants.TYPING_TIMEOUT_MS)
                setLocalTyping(false)
            }
        } else if (isTypingLocal) {
            isTypingLocal = false
            socketClient.emitTyping(false)
        }
    }

    fun sendDraftMessage() {
        val session = activeSession ?: return
        val state = _uiState.value
        val trimmed = state.draftText.trim()
        if (trimmed.isEmpty()) return

        if (trimmed.equals("/purr", ignoreCase = true)) {
            _uiState.update { it.copy(draftText = "") }
            setLocalTyping(false)
            sendPurrNudge()
            return
        }

        // Handle editing an existing text message (only apply after server ACK)
        val editMsg = state.editTarget
        if (editMsg != null) {
            if (!socketClient.isReadyForRoom) {
                socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
                showErrorToast("Reconnecting — please tap save again in a moment")
                return
            }
            setLocalTyping(false)
            if (trimmed == editMsg.text) {
                _uiState.update { it.copy(draftText = "", editTarget = null) }
                return
            }
            _uiState.update { it.copy(draftText = "", editTarget = null) }
            viewModelScope.launch {
                try {
                    val enc = withContext(Dispatchers.Default) {
                        PurrsCrypto.encryptStringParts(
                            PurrsCrypto.encodePlainPayload(trimmed, editMsg.replyTo),
                            session.encryptionKey,
                        )
                    }
                    val result = socketClient.emitEditMessage(editMsg.id, enc.ciphertext, enc.iv)
                    result.fold(
                        onSuccess = {
                            _uiState.update { s ->
                                s.copy(
                                    messages = s.messages.map { m ->
                                        if (m.id == editMsg.id) m.copy(text = trimmed, edited = true) else m
                                    }
                                )
                            }
                            showToast("Message edited")
                        },
                        onFailure = { err ->
                            _uiState.update { s -> s.copy(editTarget = editMsg, draftText = trimmed) }
                            showErrorToast(err.message ?: "Unable to save edit")
                        },
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    _uiState.update { s -> s.copy(editTarget = editMsg, draftText = trimmed) }
                    showErrorToast(t.message ?: "Unable to save edit")
                }
            }
            return
        }

        setLocalTyping(false)

        // Optimistic UI + persistent Room outbox: shows "Sending…" until server ACKs ok:true.
        // Persisted via LocalChatStore so offline/reconnecting sends survive and retry with exponential backoff.
        val replySnapshot = state.replyTarget
        val tempId = UUID.randomUUID().toString()
        val nowMs = System.currentTimeMillis()
        val optimisticMsg = ChatMessage(
            id = tempId,
            sender = session.activeSender,
            type = "text",
            text = trimmed,
            replyTo = replySnapshot,
            ts = nowMs,
            isOptimistic = true,
            sendFailed = false,
        )

        _uiState.update {
            it.copy(
                draftText = "",
                replyTarget = null,
                messages = it.messages + optimisticMsg,
            )
        }

        val pendingItem = PendingOutgoingText(
            tempId = tempId,
            roomHash = session.roomHash,
            text = trimmed,
            replyTo = replySnapshot,
        )

        val payloadJson = buildOutboxPayloadJson(trimmed, replySnapshot)
        val pendingEntity = MessageEntity(
            clientId = tempId,
            serverId = null,
            roomCode = session.roomHash,
            senderId = deviceId,
            senderName = session.activeSender,
            body = trimmed,
            mediaUrl = null,
            mediaType = "text",
            createdAt = nowMs,
            syncStatus = SyncStatus.PENDING,
        )

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { localChatStore.enqueueOutgoingMessage(pendingEntity, payloadJson) }
            }
            if (!socketClient.isReadyForRoom) {
                enqueuePendingText(pendingItem)
                socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
                scheduleOutboxRetryLoop(session)
                return@launch
            }
            val ok = dispatchTextMessage(session, pendingItem, retryCount = 0)
            if (!ok) {
                scheduleOutboxRetryLoop(session)
            }
        }
    }

    fun retryFailedMessage(message: ChatMessage) {
        val session = activeSession ?: return
        if (!message.isOptimistic || message.type != "text") return

        _uiState.update { s ->
            s.copy(
                messages = s.messages.map { m ->
                    if (m.id == message.id) m.copy(sendFailed = false) else m
                }
            )
        }

        val pendingItem = PendingOutgoingText(
            tempId = message.id,
            roomHash = session.roomHash,
            text = message.text,
            replyTo = message.replyTo,
        )

        if (!socketClient.isReadyForRoom) {
            enqueuePendingText(pendingItem)
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            return
        }

        viewModelScope.launch {
            dispatchTextMessage(session, pendingItem)
        }
    }

    private fun enqueuePendingText(item: PendingOutgoingText) {
        if (pendingTextQueue.none { it.tempId == item.tempId }) {
            pendingTextQueue.addLast(item)
        }
    }

    private fun markOptimisticSendFailed(tempId: String) {
        _uiState.update { s ->
            s.copy(
                messages = s.messages.map { m ->
                    if (m.id == tempId) m.copy(sendFailed = true) else m
                }
            )
        }
    }

    private suspend fun dispatchTextMessage(
        session: ActiveSession,
        item: PendingOutgoingText,
        retryCount: Int = 0,
    ): Boolean {
        return try {
            val enc = withContext(Dispatchers.Default) {
                PurrsCrypto.encryptStringParts(
                    PurrsCrypto.encodePlainPayload(item.text, item.replyTo),
                    session.encryptionKey,
                )
            }
            val result = socketClient.emitTextMessage("text", enc.ciphertext, enc.iv)
            result.fold(
                onSuccess = { serverMsgJson ->
                    val decoded = withContext(Dispatchers.Default) {
                        PurrsApiClient.decodeServerMessage(serverMsgJson, session.encryptionKey)
                    }
                    reconcileServerMessage(decoded = decoded, preferredOptimisticId = item.tempId)
                    withContext(Dispatchers.IO) {
                        runCatching { localChatStore.markMessageSent(item.tempId, decoded.id) }
                    }
                    true
                },
                onFailure = { err ->
                    val nextRetry = retryCount + 1
                    val nextRetryAt = System.currentTimeMillis() + computeOutboxBackoffMs(retryCount)
                    withContext(Dispatchers.IO) {
                        runCatching {
                            localChatStore.markMessageFailed(
                                clientId = item.tempId,
                                retryCount = nextRetry,
                                nextRetryAt = nextRetryAt,
                                lastError = err.message,
                            )
                        }
                    }
                    if (!socketClient.isReadyForRoom) {
                        // Connection dropped mid-send — keep queued for automatic retry on reconnect
                        enqueuePendingText(item)
                        socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
                    } else {
                        markOptimisticSendFailed(item.tempId)
                        showErrorToast(err.message ?: "Message failed to send — retrying…")
                    }
                    false
                },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            val nextRetry = retryCount + 1
            val nextRetryAt = System.currentTimeMillis() + computeOutboxBackoffMs(retryCount)
            withContext(Dispatchers.IO) {
                runCatching {
                    localChatStore.markMessageFailed(
                        clientId = item.tempId,
                        retryCount = nextRetry,
                        nextRetryAt = nextRetryAt,
                        lastError = t.message,
                    )
                }
            }
            if (!socketClient.isReadyForRoom) {
                enqueuePendingText(item)
                socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            } else {
                markOptimisticSendFailed(item.tempId)
                showErrorToast(t.message ?: "Unable to send message — retrying…")
            }
            false
        }
    }

    private fun observeCachedRooms() {
        localRoomsObserverJob?.cancel()
        localRoomsObserverJob = viewModelScope.launch {
            try {
                localChatStore.observeVisibleRooms().collect { entities ->
                    if (entities.isEmpty()) return@collect
                    _uiState.update { state ->
                        if (state.myRooms.isNotEmpty()) {
                            state
                        } else {
                            state.copy(
                                myRooms = entities.map { e ->
                                    MyRoomSummary(
                                        roomId = "",
                                        roomCode = e.roomCode,
                                        codeHash = e.roomCode,
                                        status = "active",
                                        joinedAt = e.updatedAt,
                                        isGroup = e.isGroup,
                                        groupName = if (e.isGroup) e.title else "",
                                    )
                                }
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Non-fatal offline cache observer
            }
        }
    }

    private fun computeOutboxBackoffMs(retryCount: Int): Long {
        val shift = retryCount.coerceIn(0, 5)
        return (2_000L shl shift).coerceAtMost(60_000L)
    }

    private fun buildOutboxPayloadJson(text: String, replyTo: ReplySnapshot?): String {
        val obj = JSONObject().put("text", text)
        if (replyTo != null) {
            obj.put(
                "replyTo",
                JSONObject()
                    .put("id", replyTo.id)
                    .put("sender", replyTo.sender)
                    .put("text", replyTo.text)
            )
        }
        return obj.toString()
    }

    private fun parseOutboxPayload(payloadJson: String): Pair<String, ReplySnapshot?> {
        val obj = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return "" to null
        val text = obj.optString("text", "")
        val replyObj = obj.optJSONObject("replyTo")
        val reply = if (replyObj != null) {
            ReplySnapshot(
                id = replyObj.optString("id", ""),
                sender = replyObj.optString("sender", ""),
                text = replyObj.optString("text", ""),
            )
        } else {
            null
        }
        return text to reply
    }

    private fun scheduleOutboxRetryLoop(session: ActiveSession) {
        if (outboxRetryJob?.isActive == true) return
        outboxRetryJob = viewModelScope.launch {
            try {
                while (activeSession?.roomHash == session.roomHash) {
                    val now = System.currentTimeMillis()
                    val due = withContext(Dispatchers.IO) {
                        runCatching { localChatStore.getDueOutboxItems(nowMs = now, limit = 20) }
                            .getOrDefault(emptyList())
                            .filter { it.roomCode == session.roomHash }
                    }
                    if (due.isEmpty()) {
                        val anyRemaining = withContext(Dispatchers.IO) {
                            runCatching { localChatStore.getDueOutboxItems(nowMs = Long.MAX_VALUE, limit = 1) }
                                .getOrDefault(emptyList())
                                .firstOrNull { it.roomCode == session.roomHash }
                        } ?: break
                        val waitMs = (anyRemaining.nextRetryAt - System.currentTimeMillis()).coerceIn(2_000L, 60_000L)
                        delay(waitMs)
                        continue
                    }

                    if (!socketClient.isReadyForRoom) {
                        socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
                        delay(2_000L)
                        continue
                    }

                    for (entry in due) {
                        if (activeSession?.roomHash != session.roomHash || !socketClient.isReadyForRoom) break
                        val (text, reply) = parseOutboxPayload(entry.payloadJson)
                        if (text.isBlank()) {
                            withContext(Dispatchers.IO) {
                                runCatching { localChatStore.markMessageSent(entry.clientId, null) }
                            }
                            continue
                        }
                        val item = PendingOutgoingText(
                            tempId = entry.clientId,
                            roomHash = session.roomHash,
                            text = text,
                            replyTo = reply,
                        )
                        dispatchTextMessage(session, item, retryCount = entry.retryCount)
                    }
                    delay(2_000L)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Non-fatal background retry loop
            }
        }
    }

    private fun ChatMessage.toMessageEntity(roomCode: String): MessageEntity = MessageEntity(
        clientId = id,
        serverId = if (isOptimistic) null else id,
        roomCode = roomCode,
        senderId = sender,
        senderName = sender,
        body = text,
        mediaUrl = mediaKey,
        mediaType = type,
        createdAt = ts,
        syncStatus = when {
            sendFailed -> SyncStatus.FAILED
            isOptimistic -> SyncStatus.PENDING
            else -> SyncStatus.SENT
        },
    )

    private fun MessageEntity.toChatMessage(): ChatMessage = ChatMessage(
        id = serverId ?: clientId,
        sender = senderName,
        type = mediaType ?: "text",
        text = body,
        mediaKey = mediaUrl,
        ts = createdAt,
        isOptimistic = syncStatus != SyncStatus.SENT,
        sendFailed = syncStatus == SyncStatus.FAILED,
    )

    private fun flushPendingTextQueue(session: ActiveSession) {
        if (isFlushingTextQueue || pendingTextQueue.isEmpty()) return
        isFlushingTextQueue = true
        viewModelScope.launch {
            try {
                while (pendingTextQueue.isNotEmpty()) {
                    if (activeSession?.roomHash != session.roomHash || !socketClient.isReadyForRoom) {
                        break
                    }
                    val next = pendingTextQueue.removeFirst()
                    if (next.roomHash != session.roomHash) continue
                    // Skip if message was already reconciled by server sync
                    val stillPending = _uiState.value.messages.any { it.id == next.tempId && it.isOptimistic }
                    if (!stillPending) continue

                    _uiState.update { s ->
                        s.copy(
                            messages = s.messages.map { m ->
                                if (m.id == next.tempId) m.copy(sendFailed = false) else m
                            }
                        )
                    }

                    val ok = dispatchTextMessage(session, next)
                    if (!ok && !socketClient.isReadyForRoom) {
                        break
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                isFlushingTextQueue = false
            }
        }
    }

    fun sendEmojiSticker(emoji: String) {
        val session = activeSession ?: return
        if (!socketClient.isReadyForRoom) {
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room yet — reconnecting…")
            return
        }

        val replySnapshot = _uiState.value.replyTarget
        setLocalTyping(false)

        val tempId = "opt-${UUID.randomUUID()}"
        val optimistic = ChatMessage(
            id = tempId,
            sender = session.activeSender,
            type = "sticker",
            text = emoji,
            replyTo = replySnapshot,
            ts = System.currentTimeMillis(),
            isOptimistic = true,
        )

        _uiState.update {
            it.copy(
                replyTarget = null,
                messages = it.messages + optimistic,
            )
        }

        viewModelScope.launch {
            try {
                val enc = withContext(Dispatchers.Default) {
                    PurrsCrypto.encryptStringParts(
                        PurrsCrypto.encodePlainPayload(emoji, replySnapshot),
                        session.encryptionKey,
                    )
                }
                val result = socketClient.emitTextMessage("sticker", enc.ciphertext, enc.iv)
                result.fold(
                    onSuccess = { serverMsgJson ->
                        val decoded = withContext(Dispatchers.Default) {
                            PurrsApiClient.decodeServerMessage(serverMsgJson, session.encryptionKey)
                        }
                        reconcileServerMessage(decoded = decoded, preferredOptimisticId = tempId)
                    },
                    onFailure = { err ->
                        rollbackOptimisticMessage(tempId)
                        showErrorToast(err.message ?: "Sticker failed to send")
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                rollbackOptimisticMessage(tempId)
                showErrorToast(t.message ?: "Unable to send sticker")
            }
        }
    }

    fun sendSavedSticker(item: SavedSticker) {
        val session = activeSession ?: return
        setLocalTyping(false)

        viewModelScope.launch {
            try {
                val file = if (!item.localMediaPath.isNullOrEmpty() && File(item.localMediaPath).exists()) {
                    File(item.localMediaPath)
                } else {
                    mediaRepository.getOrFetchDecryptedFile(item.mediaKey, item.iv, session)
                }
                val bytes = withContext(Dispatchers.IO) { file.readBytes() }
                val isGif = item.label == "gif" || item.mimeType.contains("gif", ignoreCase = true)
                val type = if (isGif) "image" else "sticker"
                sendBinaryMediaOptimistically(
                    type = type,
                    plainBytes = bytes,
                    mimeType = item.mimeType,
                    extension = when {
                        isGif -> "gif"
                        item.mimeType.contains("png", ignoreCase = true) -> "png"
                        else -> "webp"
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showErrorToast(t.message ?: "Unable to send saved sticker")
            }
        }
    }

    fun deleteSavedSticker(item: SavedSticker) {
        val session = activeSession ?: return
        viewModelScope.launch {
            try {
                apiClient.deleteCustomSticker(session.roomHash, item.id)
            } catch (e: CancellationException) {
                throw e
            } catch (err: Exception) {
                showErrorToast(err.message ?: "Unable to delete sticker")
            }
        }
    }

    // ---------- Image / Sticker Picking (512x512 WebP BEFORE Encrypt/Upload) ----------

    fun onImagePicked(uri: Uri?) {
        if (uri == null) return
        _uiState.update { it.copy(pendingImageUri = uri) }
    }

    fun clearPendingImage() {
        _uiState.update {
            it.copy(
                pendingImageUri = null,
                stickerStudioUri = null,
                gifStudioUri = null,
            )
        }
    }

    fun openStickerStudio() {
        val uri = _uiState.value.pendingImageUri ?: return
        _uiState.update { it.copy(stickerStudioUri = uri) }
    }

    fun closeStickerStudio() {
        _uiState.update { it.copy(stickerStudioUri = null) }
    }

    fun openGifStudio() {
        val uri = _uiState.value.pendingImageUri ?: return
        _uiState.update { it.copy(gifStudioUri = uri) }
    }

    fun closeGifStudio() {
        _uiState.update { it.copy(gifStudioUri = null) }
    }

    fun sendCustomStickerBytes(bytes: ByteArray, mimeType: String) {
        val session = activeSession ?: return
        if (!socketClient.isReadyForRoom) {
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room yet — reconnecting…")
            return
        }
        val optionalCaption = _uiState.value.draftText.trim()
        _uiState.update {
            it.copy(
                stickerStudioUri = null,
                pendingImageUri = null,
                draftText = if (optionalCaption.isNotEmpty()) "" else it.draftText,
            )
        }
        val ext = if (mimeType.contains("png", ignoreCase = true)) "png" else "webp"
        sendBinaryMediaOptimistically(
            type = "sticker",
            plainBytes = bytes,
            mimeType = mimeType,
            extension = ext,
        )
        if (optionalCaption.isNotEmpty()) {
            sendTextCaptionAfterMedia(session, optionalCaption)
        }
    }

    fun saveCustomMediaSticker(bytes: ByteArray, mimeType: String, label: String) {
        val session = activeSession ?: return
        _uiState.update {
            it.copy(
                stickerStudioUri = null,
                gifStudioUri = null,
                pendingImageUri = null,
            )
        }
        viewModelScope.launch {
            saveMediaAsCustomSticker(session, bytes, mimeType, label)
        }
    }

    fun sendEncodedGifBytes(bytes: ByteArray) {
        val session = activeSession ?: return
        if (!socketClient.isReadyForRoom) {
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room yet — reconnecting…")
            return
        }
        val optionalCaption = _uiState.value.draftText.trim()
        _uiState.update {
            it.copy(
                gifStudioUri = null,
                pendingImageUri = null,
                draftText = if (optionalCaption.isNotEmpty()) "" else it.draftText,
            )
        }
        sendBinaryMediaOptimistically(
            type = "image",
            plainBytes = bytes,
            mimeType = "image/gif",
            extension = "gif",
        )
        if (optionalCaption.isNotEmpty()) {
            sendTextCaptionAfterMedia(session, optionalCaption)
        }
    }

    fun sendDoodleBytes(bytes: ByteArray) {
        try {
            val session = activeSession ?: return
            if (bytes.isEmpty()) return
            if (!socketClient.isReadyForRoom) {
                socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
                showErrorToast("Not connected to room yet — reconnecting…")
                return
            }
            sendBinaryMediaOptimistically(
                type = "doodle",
                plainBytes = bytes,
                mimeType = "image/png",
                extension = "png",
            )
        } catch (t: Throwable) {
            showErrorToast(t.message ?: "Unable to send doodle")
        }
    }

    fun sendPendingPhoto() {
        sendPendingImage(asSticker = false, saveToStickers = false)
    }

    fun sendPendingImage(asSticker: Boolean, saveToStickers: Boolean = false) {
        val session = activeSession ?: return
        val uri = _uiState.value.pendingImageUri ?: return
        if (!saveToStickers && !socketClient.isReadyForRoom) {
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room yet — reconnecting…")
            return
        }

        val optionalCaption = if (!saveToStickers) _uiState.value.draftText.trim() else ""
        _uiState.update {
            it.copy(
                pendingImageUri = null,
                draftText = if (!saveToStickers && optionalCaption.isNotEmpty()) "" else it.draftText,
                isProcessingImage = true,
            )
        }

        viewModelScope.launch {
            try {
                if (asSticker || saveToStickers) {
                    // Stickers stay compact transparent WebP (512x512 max)
                    val processed = ImageProcessor.resizeToWebp(
                        context = app,
                        uri = uri,
                        maxDimension = PurrsConstants.MAX_IMAGE_DIM,
                        preserveAlpha = true,
                    )
                    _uiState.update { it.copy(isProcessingImage = false) }

                    if (saveToStickers) {
                        saveMediaAsCustomSticker(session, processed.bytes, processed.mimeType, "sticker")
                    } else {
                        sendBinaryMediaOptimistically(
                            type = "sticker",
                            plainBytes = processed.bytes,
                            mimeType = processed.mimeType,
                            extension = if (processed.mimeType.contains("jpeg")) "jpg" else "webp",
                        )
                        if (optionalCaption.isNotEmpty()) {
                            sendTextCaptionAfterMedia(session, optionalCaption)
                        }
                    }
                } else {
                    // Raw/original quality photo (gallery or camera) up to 25 MB, streamed direct to R2
                    val (plainFile, mimeType, ext, fileName, fileSize) = withContext(Dispatchers.IO) {
                        val info = queryUriMeta(uri)
                        val resolvedMime = (info.mimeType?.takeIf { it.startsWith("image/") } ?: "image/jpeg").take(120)
                        val resolvedExt = MimeTypeMap.getSingleton().getExtensionFromMimeType(resolvedMime)
                            ?.takeIf { it.isNotBlank() }
                            ?: info.displayName?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.length in 1..6 }
                            ?: "jpg"
                        val resolvedName = info.displayName?.takeIf { it.isNotBlank() }
                            ?: "Photo_${System.currentTimeMillis()}.$resolvedExt"
                        val copied = copyUriToTempFileWithLimit(
                            uri = uri,
                            maxBytes = PurrsConstants.MAX_IMAGE_BYTES,
                            label = "Image",
                            extension = resolvedExt,
                        )
                        Quintuple(copied, resolvedMime, resolvedExt, resolvedName, copied.length())
                    }
                    _uiState.update { it.copy(isProcessingImage = false) }

                    sendFileMediaOptimistically(
                        type = "image",
                        plainSourceFile = plainFile,
                        mimeType = mimeType,
                        extension = ext,
                        durationSec = null,
                        fileName = fileName,
                        fileSize = fileSize,
                    )
                    if (optionalCaption.isNotEmpty()) {
                        sendTextCaptionAfterMedia(session, optionalCaption)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isProcessingImage = false,
                        draftText = if (optionalCaption.isNotEmpty() && it.draftText.isEmpty()) optionalCaption else it.draftText,
                    )
                }
                showErrorToast(t.message ?: "Unable to process image")
            }
        }
    }

    private fun sendTextCaptionAfterMedia(session: ActiveSession, caption: String) {
        val tempId = "opt-${UUID.randomUUID()}"
        val optimisticMsg = ChatMessage(
            id = tempId,
            sender = session.activeSender,
            type = "text",
            text = caption,
            ts = System.currentTimeMillis() + 1L,
            isOptimistic = true,
        )
        _uiState.update { it.copy(messages = it.messages + optimisticMsg) }

        viewModelScope.launch {
            try {
                val enc = withContext(Dispatchers.Default) {
                    PurrsCrypto.encryptStringParts(caption, session.encryptionKey)
                }
                val result = socketClient.emitTextMessage("text", enc.ciphertext, enc.iv)
                result.fold(
                    onSuccess = { serverMsgJson ->
                        val decoded = withContext(Dispatchers.Default) {
                            PurrsApiClient.decodeServerMessage(serverMsgJson, session.encryptionKey)
                        }
                        reconcileServerMessage(decoded = decoded, preferredOptimisticId = tempId)
                    },
                    onFailure = { err ->
                        rollbackOptimisticMessage(tempId, restoreDraft = caption)
                        showErrorToast(err.message ?: "Caption failed to send")
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                rollbackOptimisticMessage(tempId, restoreDraft = caption)
                showErrorToast(t.message ?: "Unable to send caption")
            }
        }
    }

    private suspend fun saveMediaAsCustomSticker(
        session: ActiveSession,
        plainBytes: ByteArray,
        mimeType: String,
        label: String,
    ) {
        val tempId = "opt-sticker-${UUID.randomUUID()}"
        val ext = when {
            mimeType.contains("gif", ignoreCase = true) -> "gif"
            mimeType.contains("png", ignoreCase = true) -> "png"
            else -> "webp"
        }
        val localFile = mediaRepository.writeOptimisticFile(tempId, plainBytes, ext)
        val optimisticTile = SavedSticker(
            id = tempId,
            mediaKey = tempId,
            iv = "",
            mimeType = mimeType,
            label = label,
            createdAt = System.currentTimeMillis(),
            isOptimistic = true,
            localMediaPath = localFile.absolutePath,
        )
        _uiState.update { it.copy(savedStickers = listOf(optimisticTile) + it.savedStickers) }

        try {
            val enc = withContext(Dispatchers.Default) {
                PurrsCrypto.encryptBinaryBytes(plainBytes, session.encryptionKey)
            }
            val mediaKey = apiClient.uploadEncryptedMedia(
                encryptedBytes = enc.encryptedBytes,
                codeHash = session.roomHash,
                mediaType = "sticker",
            )
            mediaRepository.cachePlainBytes(mediaKey, plainBytes)

            _uiState.update { state ->
                state.copy(
                    savedStickers = state.savedStickers.map { s ->
                        if (s.id == tempId) s.copy(mediaKey = mediaKey, iv = enc.iv) else s
                    }
                )
            }

            apiClient.saveCustomSticker(
                codeHash = session.roomHash,
                mediaKey = mediaKey,
                iv = enc.iv,
                mimeType = mimeType,
                label = label,
            )
            refreshStorageUsage(forceRefresh = false)
            showToast(if (label == "gif") "Saved GIF to Stickers" else "Saved to Stickers")
        } catch (e: CancellationException) {
            throw e
        } catch (sfe: StorageFullException) {
            _uiState.update { state ->
                state.copy(savedStickers = state.savedStickers.filterNot { it.id == tempId })
            }
            showErrorToast("Storage full — can't send new media right now.")
        } catch (t: Throwable) {
            _uiState.update { state ->
                state.copy(savedStickers = state.savedStickers.filterNot { it.id == tempId })
            }
            showErrorToast(t.message ?: "Unable to save sticker")
        }
    }

    private fun sendBinaryMediaOptimistically(
        type: String,
        plainBytes: ByteArray,
        mimeType: String,
        extension: String,
        durationSec: Int? = null,
        fileName: String? = null,
        fileSize: Long = plainBytes.size.toLong(),
    ) {
        val session = activeSession ?: return
        if (!socketClient.isReadyForRoom) {
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room yet — reconnecting…")
            return
        }

        val replySnapshot = _uiState.value.replyTarget
        setLocalTyping(false)

        val tempId = "opt-${UUID.randomUUID()}"
        viewModelScope.launch {
            val localFile = runCatching {
                mediaRepository.writeOptimisticFile(tempId, plainBytes, extension)
            }.getOrNull()

            val optimistic = ChatMessage(
                id = tempId,
                sender = session.activeSender,
                type = type,
                replyTo = replySnapshot,
                mediaKey = tempId,
                iv = "",
                mimeType = mimeType,
                fileName = fileName,
                fileSize = fileSize,
                durationSec = durationSec ?: 0,
                ts = System.currentTimeMillis(),
                isOptimistic = true,
                localMediaPath = localFile?.absolutePath,
            )

            _uiState.update {
                it.copy(
                    replyTarget = null,
                    messages = it.messages + optimistic,
                )
            }

            try {
                val enc = withContext(Dispatchers.Default) {
                    PurrsCrypto.encryptBinaryBytes(plainBytes, session.encryptionKey)
                }
                val mediaKey = apiClient.uploadEncryptedMedia(
                    encryptedBytes = enc.encryptedBytes,
                    codeHash = session.roomHash,
                    mediaType = type,
                )
                val cachedFile = mediaRepository.cachePlainBytes(mediaKey, plainBytes)
                val persistentFile = if (type == "image" || type == "video") {
                    runCatching {
                        val saved = mediaRepository.savePersistentCopy(mediaKey, cachedFile)
                        sessionStore.markMediaAutoSaved(mediaKey, saved.absolutePath)
                        saved
                    }.getOrNull()
                } else {
                    null
                }

                // Link optimistic bubble to confirmed media_key while still in "Sending…" state
                _uiState.update { state ->
                    state.copy(
                        messages = state.messages.map { m ->
                            if (m.id == tempId) {
                                m.copy(
                                    mediaKey = mediaKey,
                                    iv = enc.iv,
                                    localMediaPath = (persistentFile ?: cachedFile).absolutePath,
                                    isSavedOnDevice = persistentFile != null,
                                )
                            } else {
                                m
                            }
                        }
                    )
                }

                val metaCiphertext = withContext(Dispatchers.Default) {
                    PurrsCrypto.encodeMediaMetadata(
                        replyTo = replySnapshot,
                        fileName = fileName,
                        fileSize = if (type == "file" || type == "video") fileSize else 0L,
                        key = session.encryptionKey,
                    )
                }

                val result = socketClient.emitMediaMessage(
                    type = type,
                    ciphertext = metaCiphertext,
                    iv = enc.iv,
                    mediaKey = mediaKey,
                    mimeType = mimeType,
                    durationSec = durationSec,
                )
                result.fold(
                    onSuccess = { serverMsgJson ->
                        val decoded = withContext(Dispatchers.Default) {
                            PurrsApiClient.decodeServerMessage(serverMsgJson, session.encryptionKey)
                        }
                        reconcileServerMessage(decoded = decoded, preferredOptimisticId = tempId)
                        refreshStorageUsage(forceRefresh = false)
                    },
                    onFailure = { err ->
                        rollbackOptimisticMessage(tempId)
                        showErrorToast(err.message ?: "Media message failed to send")
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (sfe: StorageFullException) {
                rollbackOptimisticMessage(tempId)
                showErrorToast("Storage full — can't send new media right now.")
                refreshStorageUsage(forceRefresh = true)
            } catch (t: Throwable) {
                rollbackOptimisticMessage(tempId)
                showErrorToast(t.message ?: "Unable to upload media")
            }
        }
    }

    /**
     * Streams a raw media file through AES-GCM-256 encryption and directly to Cloudflare R2
     * via a short-lived presigned PUT URL (with fallback to /api/media/upload for files <= 24 MB).
     */
    private fun sendFileMediaOptimistically(
        type: String,
        plainSourceFile: File,
        mimeType: String,
        extension: String,
        durationSec: Int? = null,
        fileName: String? = null,
        fileSize: Long = plainSourceFile.length(),
    ) {
        val session = activeSession ?: run {
            runCatching { plainSourceFile.delete() }
            return
        }
        if (!socketClient.isReadyForRoom) {
            runCatching { plainSourceFile.delete() }
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room yet — reconnecting…")
            return
        }

        val replySnapshot = _uiState.value.replyTarget
        setLocalTyping(false)

        val tempId = "opt-${UUID.randomUUID()}"
        val optimistic = ChatMessage(
            id = tempId,
            sender = session.activeSender,
            type = type,
            replyTo = replySnapshot,
            mediaKey = tempId,
            iv = "",
            mimeType = mimeType,
            fileName = fileName,
            fileSize = fileSize,
            durationSec = durationSec ?: 0,
            ts = System.currentTimeMillis(),
            isOptimistic = true,
            localMediaPath = plainSourceFile.absolutePath,
        )

        _uiState.update {
            it.copy(
                replyTarget = null,
                messages = it.messages + optimistic,
            )
        }

        viewModelScope.launch {
            val encTempFile = mediaRepository.createTempFile("enc_upload", "bin")
            try {
                val iv = withContext(Dispatchers.Default) {
                    PurrsCrypto.encryptFileStreaming(plainSourceFile, encTempFile, session.encryptionKey)
                }
                val mediaKey = apiClient.uploadEncryptedMediaFile(
                    encryptedFile = encTempFile,
                    codeHash = session.roomHash,
                    mediaType = type,
                )
                val cachedFile = mediaRepository.cachePlainFile(mediaKey, plainSourceFile)
                val persistentFile = if (type == "image" || type == "video" || type == "file") {
                    runCatching {
                        val saved = mediaRepository.savePersistentCopy(mediaKey, cachedFile)
                        sessionStore.markMediaAutoSaved(mediaKey, saved.absolutePath)
                        saved
                    }.getOrNull()
                } else {
                    null
                }

                _uiState.update { state ->
                    state.copy(
                        messages = state.messages.map { m ->
                            if (m.id == tempId) {
                                m.copy(
                                    mediaKey = mediaKey,
                                    iv = iv,
                                    localMediaPath = (persistentFile ?: cachedFile).absolutePath,
                                    isSavedOnDevice = persistentFile != null,
                                )
                            } else {
                                m
                            }
                        }
                    )
                }

                val metaCiphertext = withContext(Dispatchers.Default) {
                    PurrsCrypto.encodeMediaMetadata(
                        replyTo = replySnapshot,
                        fileName = fileName,
                        fileSize = if (type == "file" || type == "video") fileSize else 0L,
                        key = session.encryptionKey,
                    )
                }

                val result = socketClient.emitMediaMessage(
                    type = type,
                    ciphertext = metaCiphertext,
                    iv = iv,
                    mediaKey = mediaKey,
                    mimeType = mimeType,
                    durationSec = durationSec,
                )
                result.fold(
                    onSuccess = { serverMsgJson ->
                        val decoded = withContext(Dispatchers.Default) {
                            PurrsApiClient.decodeServerMessage(serverMsgJson, session.encryptionKey)
                        }
                        reconcileServerMessage(decoded = decoded, preferredOptimisticId = tempId)
                        refreshStorageUsage(forceRefresh = false)
                    },
                    onFailure = { err ->
                        rollbackOptimisticMessage(tempId)
                        showErrorToast(err.message ?: "Unable to send media")
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (sfe: StorageFullException) {
                rollbackOptimisticMessage(tempId)
                showErrorToast("Storage full — can't send new media right now.")
                refreshStorageUsage(forceRefresh = true)
            } catch (t: Throwable) {
                rollbackOptimisticMessage(tempId)
                showErrorToast(t.message ?: "Unable to upload media")
            } finally {
                runCatching { encTempFile.delete() }
                runCatching { plainSourceFile.delete() }
            }
        }
    }

    // ---------- Video & Document Attachments ----------

    fun sendVideoAttachment(uri: Uri?) {
        if (uri == null) return
        val session = activeSession ?: return
        if (!socketClient.isReadyForRoom) {
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room yet — reconnecting…")
            return
        }

        val optionalCaption = _uiState.value.draftText.trim()
        _uiState.update {
            it.copy(
                draftText = if (optionalCaption.isNotEmpty()) "" else it.draftText,
                processingAttachmentLabel = "Preparing raw video…",
            )
        }

        viewModelScope.launch {
            try {
                val (fileName, mimeType, tempFile, durationSec) = withContext(Dispatchers.IO) {
                    val info = queryUriMeta(uri)
                    val resolvedMime = (info.mimeType?.takeIf { it.startsWith("video/") } ?: "video/mp4")
                        .take(120)
                    val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(resolvedMime)
                        ?.takeIf { it.isNotBlank() } ?: "mp4"
                    val resolvedName = info.displayName?.takeIf { it.isNotBlank() }
                        ?: "Video_${System.currentTimeMillis()}.$ext"
                    val copied = copyUriToTempFileWithLimit(
                        uri = uri,
                        maxBytes = PurrsConstants.MAX_VIDEO_BYTES,
                        label = "Video",
                        extension = ext,
                    )
                    val durSec = extractVideoDurationSec(uri)
                    Quadruple(resolvedName, resolvedMime, copied, durSec)
                }

                _uiState.update { it.copy(processingAttachmentLabel = null) }

                val ext = fileName.substringAfterLast('.', "").lowercase().takeIf { it.length in 1..6 } ?: "mp4"
                sendFileMediaOptimistically(
                    type = "video",
                    plainSourceFile = tempFile,
                    mimeType = mimeType,
                    extension = ext,
                    durationSec = durationSec,
                    fileName = fileName,
                    fileSize = tempFile.length(),
                )
                if (optionalCaption.isNotEmpty()) {
                    sendTextCaptionAfterMedia(session, optionalCaption)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        processingAttachmentLabel = null,
                        draftText = if (optionalCaption.isNotEmpty() && it.draftText.isEmpty()) optionalCaption else it.draftText,
                    )
                }
                showErrorToast(t.message ?: "Unable to send video")
            }
        }
    }

    fun sendDocumentAttachment(uri: Uri?) {
        if (uri == null) return
        val session = activeSession ?: return
        if (!socketClient.isReadyForRoom) {
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room yet — reconnecting…")
            return
        }

        val optionalCaption = _uiState.value.draftText.trim()
        _uiState.update {
            it.copy(
                draftText = if (optionalCaption.isNotEmpty()) "" else it.draftText,
                processingAttachmentLabel = "Preparing document…",
            )
        }

        viewModelScope.launch {
            try {
                val (fileName, mimeType, tempFile) = withContext(Dispatchers.IO) {
                    val info = queryUriMeta(uri)
                    val resolvedMime = (info.mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream")
                        .take(120)
                    val resolvedName = info.displayName?.takeIf { it.isNotBlank() }
                        ?: "Document_${System.currentTimeMillis()}"
                    val ext = resolvedName.substringAfterLast('.', "").lowercase().takeIf { it.length in 1..8 } ?: "bin"
                    val copied = copyUriToTempFileWithLimit(
                        uri = uri,
                        maxBytes = PurrsConstants.MAX_DOCUMENT_BYTES,
                        label = "Document",
                        extension = ext,
                    )
                    Triple(resolvedName, resolvedMime, copied)
                }

                _uiState.update { it.copy(processingAttachmentLabel = null) }

                val ext = fileName.substringAfterLast('.', "").lowercase().takeIf { it.length in 1..8 } ?: "bin"
                sendFileMediaOptimistically(
                    type = "file",
                    plainSourceFile = tempFile,
                    mimeType = mimeType,
                    extension = ext,
                    durationSec = null,
                    fileName = fileName,
                    fileSize = tempFile.length(),
                )
                if (optionalCaption.isNotEmpty()) {
                    sendTextCaptionAfterMedia(session, optionalCaption)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        processingAttachmentLabel = null,
                        draftText = if (optionalCaption.isNotEmpty() && it.draftText.isEmpty()) optionalCaption else it.draftText,
                    )
                }
                showErrorToast(t.message ?: "Unable to send document")
            }
        }
    }

    suspend fun resolveDecryptedMediaFile(message: ChatMessage): File {
        val local = message.localMediaPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
        if (local != null) return local
        val key = message.mediaKey ?: throw IllegalStateException("Missing media key")
        val session = activeSession ?: throw IllegalStateException("No active session")
        return mediaRepository.getOrFetchDecryptedFile(key, message.iv, session)
    }

    suspend fun prepareDocumentForViewing(message: ChatMessage): Pair<File, String> = withContext(Dispatchers.IO) {
        val decrypted = resolveDecryptedMediaFile(message)
        val mime = message.mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
        val fallbackExt = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
            ?.takeIf { it.isNotBlank() }
        val rawName = message.fileName?.takeIf { it.isNotBlank() }
            ?: if (fallbackExt != null) "document.$fallbackExt" else "document.bin"
        val safeName = rawName.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifEmpty { "document.bin" }
        val shareDir = File(app.cacheDir, "shared_docs").apply { mkdirs() }
        val target = File(shareDir, "${message.id.take(8)}_$safeName")
        if (!target.exists() || target.length() != decrypted.length()) {
            decrypted.copyTo(target, overwrite = true)
        }
        target to mime
    }

    fun saveVideoToGallery(message: ChatMessage) {
        val key = message.id
        if (_uiState.value.mediaSaveStates[key] is MediaSaveState.Saving) return
        _uiState.update { it.copy(mediaSaveStates = it.mediaSaveStates + (key to MediaSaveState.Saving)) }

        viewModelScope.launch {
            try {
                val sourceFile = withContext(Dispatchers.IO) { resolveDecryptedMediaFile(message) }
                val mime = message.mimeType?.takeIf { it.startsWith("video/") } ?: "video/mp4"
                val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                    ?.takeIf { it.isNotBlank() } ?: "mp4"
                val fileName = message.fileName?.takeIf { it.isNotBlank() }
                    ?: "Purrs_${System.currentTimeMillis()}.$ext"

                withContext(Dispatchers.IO) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                            put(MediaStore.Video.Media.MIME_TYPE, mime)
                            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Purrs")
                            put(MediaStore.Video.Media.IS_PENDING, 1)
                        }
                        val resolver = app.contentResolver
                        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                            ?: throw IllegalStateException("Unable to create video gallery entry")
                        resolver.openOutputStream(uri)?.use { out ->
                            sourceFile.inputStream().use { inp -> inp.copyTo(out) }
                        } ?: throw IllegalStateException("Unable to write video file")
                        values.clear()
                        values.put(MediaStore.Video.Media.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                    } else {
                        @Suppress("DEPRECATION")
                        val dir = File(
                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                            "Purrs",
                        ).apply { mkdirs() }
                        val dest = File(dir, fileName)
                        sourceFile.copyTo(dest, overwrite = true)
                        MediaScannerConnection.scanFile(app, arrayOf(dest.absolutePath), arrayOf(mime), null)
                    }
                }
                message.mediaKey?.takeIf { it.isNotBlank() }?.let { mKey ->
                    runCatching {
                        val persistent = mediaRepository.savePersistentCopy(mKey, sourceFile)
                        sessionStore.markMediaAutoSaved(mKey, persistent.absolutePath)
                        markMessageSavedLocally(message.id, persistent.absolutePath)
                    }
                }
                _uiState.update { it.copy(mediaSaveStates = it.mediaSaveStates + (key to MediaSaveState.Saved)) }
                showToast("Video saved to Gallery")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val err = t.message ?: "Unable to save video"
                _uiState.update { it.copy(mediaSaveStates = it.mediaSaveStates + (key to MediaSaveState.Failed(err))) }
                showErrorToast("Save failed: $err")
            }
        }
    }

    fun saveDocumentToDownloads(message: ChatMessage) {
        viewModelScope.launch {
            try {
                val (preparedFile, mime) = prepareDocumentForViewing(message)
                val displayName = message.fileName?.takeIf { it.isNotBlank() } ?: preparedFile.name
                withContext(Dispatchers.IO) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                            put(MediaStore.Downloads.MIME_TYPE, mime)
                            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Purrs")
                            put(MediaStore.Downloads.IS_PENDING, 1)
                        }
                        val resolver = app.contentResolver
                        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                            ?: throw IllegalStateException("Unable to save to Downloads")
                        resolver.openOutputStream(uri)?.use { out ->
                            preparedFile.inputStream().use { inp -> inp.copyTo(out) }
                        } ?: throw IllegalStateException("Unable to write document")
                        values.clear()
                        values.put(MediaStore.Downloads.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                    } else {
                        @Suppress("DEPRECATION")
                        val dir = File(
                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                            "Purrs",
                        ).apply { mkdirs() }
                        val dest = File(dir, displayName)
                        preparedFile.copyTo(dest, overwrite = true)
                        MediaScannerConnection.scanFile(app, arrayOf(dest.absolutePath), arrayOf(mime), null)
                    }
                }
                message.mediaKey?.takeIf { it.isNotBlank() }?.let { mKey ->
                    runCatching {
                        val persistent = mediaRepository.savePersistentCopy(mKey, preparedFile)
                        sessionStore.markMediaAutoSaved(mKey, persistent.absolutePath)
                        markMessageSavedLocally(message.id, persistent.absolutePath)
                    }
                }
                showToast("Saved to Downloads")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showErrorToast("Save failed: ${t.message ?: "Unable to save document"}")
            }
        }
    }

    private data class UriMetaInfo(val displayName: String?, val mimeType: String?, val sizeBytes: Long = -1L)
    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
    private data class Quintuple<A, B, C, D, E>(val first: A, val second: B, val third: C, val fourth: D, val fifth: E)

    private fun queryUriMeta(uri: Uri): UriMetaInfo {
        var displayName: String? = null
        var sizeBytes = -1L
        val mime = runCatching { app.contentResolver.getType(uri) }.getOrNull()
        runCatching {
            app.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) displayName = c.getString(nameIdx)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) sizeBytes = c.getLong(sizeIdx)
                }
            }
        }
        return UriMetaInfo(displayName = displayName, mimeType = mime, sizeBytes = sizeBytes)
    }

    private fun copyUriToTempFileWithLimit(
        uri: Uri,
        maxBytes: Long,
        label: String,
        extension: String,
    ): File {
        val maxMb = maxBytes / (1024L * 1024L)
        val reportedSize = queryUriMeta(uri).sizeBytes
        if (reportedSize > maxBytes) {
            throw IllegalStateException("$label exceeds ${maxMb} MB limit")
        }

        val tempFile = mediaRepository.createTempFile("raw_upload", extension)
        try {
            val input = app.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Unable to read selected $label")
            input.use { stream ->
                tempFile.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = stream.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > maxBytes) {
                            throw IllegalStateException("$label exceeds ${maxMb} MB limit")
                        }
                        out.write(buf, 0, read)
                    }
                    if (total == 0L) throw IllegalStateException("Selected $label is empty")
                }
            }
            return tempFile
        } catch (t: Throwable) {
            runCatching { tempFile.delete() }
            throw t
        }
    }

    private fun readUriBytesWithLimit(uri: Uri, maxBytes: Long): ByteArray {
        val input = app.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Unable to read selected file")
        return input.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    val maxMb = maxBytes / (1024L * 1024L)
                    throw IllegalStateException("File exceeds ${maxMb}MB limit")
                }
                out.write(buf, 0, read)
            }
            if (total == 0L) throw IllegalStateException("Selected file is empty")
            out.toByteArray()
        }
    }

    private fun extractVideoDurationSec(uri: Uri): Int? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(app, uri)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            if (ms != null && ms > 0L) ((ms + 500L) / 1000L).toInt().coerceIn(1, 3600) else null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    // ---------- Voice Note Recording & Playback ----------

    fun startVoiceRecording() {
        if (activeSession == null || _uiState.value.isRecordingVoice) return
        voicePlayer.stop()
        try {
            voiceRecorder.start(useOpus = false)
            _uiState.update { it.copy(isRecordingVoice = true, recordingElapsedSec = 0) }

            recordingTimerJob?.cancel()
            recordingTimerJob = viewModelScope.launch {
                val startMs = System.currentTimeMillis()
                while (isActive && _uiState.value.isRecordingVoice) {
                    val elapsed = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                    _uiState.update {
                        it.copy(recordingElapsedSec = elapsed.coerceAtMost(PurrsConstants.MAX_VOICE_SECONDS))
                    }
                    if (elapsed >= PurrsConstants.MAX_VOICE_SECONDS) {
                        sendVoiceRecording()
                        break
                    }
                    delay(200L)
                }
            }
        } catch (_: Throwable) {
            voiceRecorder.cancel()
            _uiState.update { it.copy(isRecordingVoice = false, recordingElapsedSec = 0) }
            showErrorToast("Microphone unavailable")
        }
    }

    fun cancelVoiceRecording() {
        recordingTimerJob?.cancel()
        recordingTimerJob = null
        voiceRecorder.cancel()
        _uiState.update { it.copy(isRecordingVoice = false, recordingElapsedSec = 0) }
    }

    fun sendVoiceRecording() {
        val job = recordingTimerJob
        recordingTimerJob = null
        job?.cancel()

        val recorded = voiceRecorder.stopAndFinalize()
        _uiState.update { it.copy(isRecordingVoice = false, recordingElapsedSec = 0) }

        if (recorded == null) {
            showToast("Voice note was too short")
            return
        }

        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                val data = recorded.file.readBytes()
                runCatching { recorded.file.delete() }
                data
            }
            sendBinaryMediaOptimistically(
                type = "voice",
                plainBytes = bytes,
                mimeType = recorded.mimeType,
                extension = if (recorded.mimeType.contains("ogg")) "ogg" else "m4a",
                durationSec = recorded.durationSec,
            )
        }
    }

    fun toggleVoicePlayback(message: ChatMessage) {
        voicePlayer.toggleOrPlay(message) { err -> showErrorToast(err) }
    }

    fun seekVoicePlayback(message: ChatMessage, fraction: Float) {
        voicePlayer.seekTo(message, fraction) { err -> showErrorToast(err) }
    }

    // ---------- Message Actions (Reply, Edit, Unsend, Reactions, Purr) ----------

    fun setReplyTarget(message: ChatMessage) {
        _uiState.update {
            it.copy(
                editTarget = null,
                replyTarget = ReplySnapshot(
                    id = message.id,
                    sender = message.sender,
                    text = PurrsConstants.messagePreviewLabel(message),
                ),
            )
        }
    }

    fun clearReplyTarget() {
        _uiState.update { it.copy(replyTarget = null) }
    }

    fun startEditMessage(message: ChatMessage) {
        if (message.sender != _uiState.value.activeSender || message.type != "text" || message.isOptimistic) {
            return
        }
        _uiState.update {
            it.copy(
                replyTarget = null,
                pendingImageUri = null,
                editTarget = message,
                draftText = message.text,
            )
        }
    }

    fun cancelEditMessage() {
        _uiState.update { it.copy(editTarget = null, draftText = "") }
    }

    fun toggleReaction(messageId: String, reactionKey: String) {
        val session = activeSession ?: return
        val currentMsg = _uiState.value.messages.firstOrNull { it.id == messageId } ?: return
        if (currentMsg.isOptimistic) return

        val currentMine = currentMsg.reactions[session.activeSender]
        val nextReaction = if (currentMine == reactionKey) null else reactionKey

        if (!socketClient.emitReactionUpdate(messageId, nextReaction)) {
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room — unable to react")
            return
        }
        // Wait for server reaction_update broadcast to confirm state
    }

    fun unsendMessage(messageId: String) {
        val session = activeSession ?: return
        if (!socketClient.isReadyForRoom) {
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room — unable to unsend")
            return
        }
        if (_uiState.value.editTarget?.id == messageId) cancelEditMessage()
        if (_uiState.value.replyTarget?.id == messageId) clearReplyTarget()

        viewModelScope.launch {
            val result = socketClient.emitUnsendMessage(messageId)
            result.fold(
                onSuccess = { showToast("Message unsent") },
                onFailure = { err -> showErrorToast(err.message ?: "Unable to unsend") },
            )
        }
    }

    fun sendPurrNudge() {
        val session = activeSession ?: return
        if (!socketClient.emitPurrShake(session.activeSender)) {
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room — unable to send purr")
            return
        }
        _uiState.update { it.copy(purrShakeNonce = it.purrShakeNonce + 1) }
        showToast("Purr sent 🐾")
    }

    // ---------- Live Mini Games (Tic-Tac-Toe & Rock Paper Scissors) ----------

    fun launchGame(gameType: String) {
        val session = activeSession ?: return
        if (!socketClient.isReadyForRoom) {
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room yet — reconnecting…")
            return
        }

        val normalizedGame = PurrsConstants.normalizeGameType(gameType).ifEmpty { "ttt" }
        val label = when (normalizedGame) {
            "rps" -> "Rock Paper Scissors"
            "c4" -> "Connect Four"
            "gma" -> "Guess My Answer"
            "queens" -> "Queens"
            "hangman" -> "Hangman"
            "tango" -> "Tango"
            else -> "Tic-Tac-Toe"
        }
        val replySnapshot = _uiState.value.replyTarget
        setLocalTyping(false)

        val initialPromptIdx = if (normalizedGame == "gma") {
            val prompts = PurrsConstants.GMA_PROMPTS
            if (prompts.isNotEmpty()) (0 until prompts.size).random() else 0
        } else {
            0
        }

        val initialQueensSeed = if (normalizedGame == "queens") {
            System.currentTimeMillis() xor UUID.randomUUID().mostSignificantBits
        } else {
            1001L
        }

        val initialTangoSeed = if (normalizedGame == "tango") {
            System.currentTimeMillis() xor UUID.randomUUID().mostSignificantBits
        } else {
            2001L
        }

        val nowMs = System.currentTimeMillis()
        val initialJson = when (normalizedGame) {
            "rps" -> JSONObject().put("round", 1)
            "c4" -> JSONObject()
                .put("board", "__________________________________________")
                .put("turn", session.activeSender)
                .put("p1", session.activeSender)
                .put("winner", "")
            "gma" -> JSONObject()
                .put("promptIdx", initialPromptIdx)
                .put("round", 1)
                .put("updatedAt", nowMs)
                .put("answers", JSONObject())
            "queens" -> JSONObject()
                .put("seed", initialQueensSeed)
                .put("round", 1)
                .put("times", JSONObject())
            "hangman" -> JSONObject()
                .put("round", 1)
                .put("setter", session.activeSender)
                .put("guessed", "")
                .put("maxWrong", 6)
                .put("updatedAt", nowMs)
            "tango" -> JSONObject()
                .put("seed", initialTangoSeed)
                .put("round", 1)
                .put("times", JSONObject())
            else -> JSONObject()
                .put("board", "_________")
                .put("turn", session.activeSender)
                .put("winner", "")
        }

        val initialData = when (normalizedGame) {
            "rps" -> GameStateData(rpsRound = 1, rawStateJson = initialJson.toString())
            "c4" -> GameStateData(
                c4Board = "__________________________________________",
                c4Turn = session.activeSender,
                c4P1 = session.activeSender,
                c4Winner = "",
                rawStateJson = initialJson.toString(),
            )
            "gma" -> GameStateData(
                gmaPromptIdx = initialPromptIdx,
                gmaRound = 1,
                gmaAnswers = emptyMap(),
                gmaUpdatedAt = nowMs,
                rawStateJson = initialJson.toString(),
            )
            "queens" -> GameStateData(
                queensSeed = initialQueensSeed,
                queensRound = 1,
                queensTimes = emptyMap(),
                rawStateJson = initialJson.toString(),
            )
            "hangman" -> GameStateData(
                hangmanRound = 1,
                hangmanSetter = session.activeSender,
                hangmanWord = "",
                hangmanHint = "",
                hangmanGuessed = "",
                hangmanMaxWrong = 6,
                hangmanUpdatedAt = nowMs,
                rawStateJson = initialJson.toString(),
            )
            "tango" -> GameStateData(
                tangoSeed = initialTangoSeed,
                tangoRound = 1,
                tangoTimes = emptyMap(),
                rawStateJson = initialJson.toString(),
            )
            else -> GameStateData(
                tttBoard = "_________",
                tttTurn = session.activeSender,
                tttWinner = "",
                rawStateJson = initialJson.toString(),
            )
        }

        val tempId = "opt-${UUID.randomUUID()}"
        val optimistic = ChatMessage(
            id = tempId,
            sender = session.activeSender,
            type = "game",
            text = label,
            replyTo = replySnapshot,
            game = normalizedGame,
            gameState = initialData,
            ts = System.currentTimeMillis(),
            isOptimistic = true,
        )

        _uiState.update {
            it.copy(
                replyTarget = null,
                messages = it.messages + optimistic,
            )
        }

        viewModelScope.launch {
            try {
                val enc = withContext(Dispatchers.Default) {
                    PurrsCrypto.encryptStringParts(
                        PurrsCrypto.encodePlainPayload(label, replySnapshot),
                        session.encryptionKey,
                    )
                }
                val result = socketClient.emitGameMessage(
                    ciphertext = enc.ciphertext,
                    iv = enc.iv,
                    game = normalizedGame,
                    gameState = initialJson,
                )
                result.fold(
                    onSuccess = { serverMsgJson ->
                        val decoded = withContext(Dispatchers.Default) {
                            PurrsApiClient.decodeServerMessage(serverMsgJson, session.encryptionKey)
                        }
                        reconcileServerMessage(decoded = decoded, preferredOptimisticId = tempId)
                    },
                    onFailure = { err ->
                        rollbackOptimisticMessage(tempId)
                        showErrorToast(err.message ?: "Unable to start game")
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                rollbackOptimisticMessage(tempId)
                showErrorToast(t.message ?: "Unable to start game")
            }
        }
    }

    fun playTttMove(message: ChatMessage, cellIndex: Int) {
        val session = activeSession ?: return
        val st = message.gameState ?: return
        if (cellIndex !in 0..8) return
        val board = if (st.tttBoard.length == 9) st.tttBoard else "_________"
        if (st.tttWinner.isNotEmpty() || st.tttTurn != session.activeSender || board[cellIndex] != '_') {
            return
        }

        val mark = when (session.activeSender) {
            "me" -> 'X'
            "him" -> 'O'
            else -> if (board.count { it != '_' } % 2 == 0) 'X' else 'O'
        }
        val nextBoard = board.substring(0, cellIndex) + mark + board.substring(cellIndex + 1)
        val winLine = PurrsConstants.getTttWinLine(nextBoard)
        val nextWinner = when {
            winLine != null -> session.activeSender
            !nextBoard.contains('_') -> "draw"
            else -> ""
        }
        val nextTurn = PurrsConstants.otherSender(session.activeSender).ifEmpty {
            _uiState.value.knownMembers.firstOrNull { it != session.activeSender } ?: session.activeSender
        }

        val nextState = JSONObject()
            .put("board", nextBoard)
            .put("turn", nextTurn)
            .put("winner", nextWinner)

        if (!socketClient.emitGameUpdate(message.id, nextState)) {
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room — unable to make move")
        }
    }

    fun resetTttGame(message: ChatMessage) {
        val session = activeSession ?: return
        val st = message.gameState
        val other = PurrsConstants.otherSender(session.activeSender).ifEmpty {
            _uiState.value.knownMembers.firstOrNull { it != session.activeSender } ?: session.activeSender
        }
        val nextStarter = if (st?.tttWinner == session.activeSender) other else session.activeSender
        val nextState = JSONObject()
            .put("board", "_________")
            .put("turn", nextStarter)
            .put("winner", "")

        if (!socketClient.emitGameUpdate(message.id, nextState)) {
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room — unable to start rematch")
        }
    }

    fun playRpsChoice(message: ChatMessage, choiceKey: String) {
        val session = activeSession ?: return
        if (!PurrsConstants.RPS_EMOJI_MAP.containsKey(choiceKey)) return
        if (!socketClient.isReadyForRoom) {
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room — unable to lock pick")
            return
        }

        viewModelScope.launch {
            try {
                val enc = withContext(Dispatchers.Default) {
                    PurrsCrypto.encryptStringParts(choiceKey, session.encryptionKey)
                }
                val baseJson = runCatching {
                    message.gameState?.rawStateJson?.let { JSONObject(it) }
                }.getOrNull() ?: JSONObject().put("round", message.gameState?.rpsRound ?: 1)

                baseJson.put(
                    session.activeSender,
                    JSONObject()
                        .put("ciphertext", enc.ciphertext)
                        .put("iv", enc.iv),
                )

                if (!socketClient.emitGameUpdate(message.id, baseJson)) {
                    showErrorToast("Not connected to room — unable to lock pick")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showErrorToast(t.message ?: "Unable to lock pick")
            }
        }
    }

    fun resetRpsGame(message: ChatMessage) {
        val session = activeSession ?: return
        val nextRound = (message.gameState?.rpsRound ?: 1) + 1
        val nextState = JSONObject().put("round", nextRound)
        if (!socketClient.emitGameUpdate(message.id, nextState)) {
            socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
            showErrorToast("Not connected to room — unable to start rematch")
        }
    }

    fun playC4Column(message: ChatMessage, column: Int) {
        try {
            val session = activeSession ?: return
            val st = message.gameState ?: return
            if (column !in 0..6) return
            val board = if (st.c4Board.length == 42) st.c4Board else "__________________________________________"
            if (st.c4Winner.isNotEmpty() || st.c4Turn != session.activeSender) return

            // Find lowest empty row in column (row 5 down to 0)
            var targetRow = -1
            for (r in 5 downTo 0) {
                if (board[r * 7 + column] == '_') {
                    targetRow = r
                    break
                }
            }
            if (targetRow == -1) return

            val disc = if (session.activeSender == st.c4P1) '1' else '2'
            val idx = targetRow * 7 + column
            val nextBoard = board.substring(0, idx) + disc + board.substring(idx + 1)
            val winCells = PurrsConstants.getC4WinCells(nextBoard)
            val nextWinner = when {
                winCells.isNotEmpty() -> session.activeSender
                !nextBoard.contains('_') -> "draw"
                else -> ""
            }

            val other = PurrsConstants.otherSender(session.activeSender).ifEmpty {
                _uiState.value.knownMembers.firstOrNull { it != session.activeSender } ?: session.activeSender
            }

            val nextState = JSONObject()
                .put("board", nextBoard)
                .put("turn", other)
                .put("p1", st.c4P1)
                .put("winner", nextWinner)

            if (!socketClient.emitGameUpdate(message.id, nextState)) {
                socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
                showErrorToast("Not connected to room — move not sent")
            }
        } catch (_: Throwable) {
            showErrorToast("Unable to play Connect Four move")
        }
    }

    fun resetC4Game(message: ChatMessage) {
        try {
            val session = activeSession ?: return
            val st = message.gameState
            val other = PurrsConstants.otherSender(session.activeSender).ifEmpty {
                _uiState.value.knownMembers.firstOrNull { it != session.activeSender } ?: session.activeSender
            }
            val nextStarter = if (st?.c4Winner == session.activeSender) other else session.activeSender
            val nextState = JSONObject()
                .put("board", "__________________________________________")
                .put("turn", nextStarter)
                .put("p1", nextStarter)
                .put("winner", "")

            if (!socketClient.emitGameUpdate(message.id, nextState)) {
                socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
                showErrorToast("Not connected to room — unable to start rematch")
            }
        } catch (_: Throwable) {
            showErrorToast("Unable to reset Connect Four game")
        }
    }

    fun submitGmaAnswer(message: ChatMessage, rawAnswer: String) {
        try {
            val session = activeSession ?: return
            val trimmed = rawAnswer.trim().take(80)
            if (trimmed.isEmpty()) return
            if (!socketClient.isReadyForRoom) {
                socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
                showErrorToast("Not connected to room — unable to lock answer")
                return
            }

            viewModelScope.launch {
                try {
                    val enc = withContext(Dispatchers.Default) {
                        PurrsCrypto.encryptStringParts(trimmed, session.encryptionKey)
                    }
                    val baseJson = runCatching {
                        message.gameState?.rawStateJson?.let { JSONObject(it) }
                    }.getOrNull() ?: JSONObject()
                        .put("promptIdx", message.gameState?.gmaPromptIdx ?: 0)
                        .put("round", message.gameState?.gmaRound ?: 1)

                    val answersObj = baseJson.optJSONObject("answers") ?: JSONObject()
                    answersObj.put(
                        session.activeSender,
                        JSONObject()
                            .put("ciphertext", enc.ciphertext)
                            .put("iv", enc.iv),
                    )
                    baseJson.put("answers", answersObj)
                    baseJson.put("updatedAt", System.currentTimeMillis())

                    if (!socketClient.emitGameUpdate(message.id, baseJson)) {
                        showErrorToast("Not connected to room — unable to lock answer")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    showErrorToast(t.message ?: "Unable to lock answer")
                }
            }
        } catch (_: Throwable) {
            showErrorToast("Unable to lock answer")
        }
    }

    fun nextGmaPrompt(message: ChatMessage) {
        try {
            val session = activeSession ?: return
            val st = message.gameState
            val prompts = PurrsConstants.GMA_PROMPTS
            val nextPromptIdx = if (prompts.isNotEmpty()) {
                ((st?.gmaPromptIdx ?: 0) + 1) % prompts.size
            } else {
                0
            }
            val nextRound = (st?.gmaRound ?: 1) + 1
            val nextState = JSONObject()
                .put("promptIdx", nextPromptIdx)
                .put("round", nextRound)
                .put("updatedAt", System.currentTimeMillis())
                .put("answers", JSONObject())

            if (!socketClient.emitGameUpdate(message.id, nextState)) {
                socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
                showErrorToast("Not connected to room — unable to load next prompt")
            }
        } catch (_: Throwable) {
            showErrorToast("Unable to load next prompt")
        }
    }

    fun recordQueensSolved(message: ChatMessage, elapsedMs: Long) {
        try {
            val session = activeSession ?: return
            val st = message.gameState ?: return
            val safeMs = elapsedMs.coerceAtLeast(1000L)

            val baseJson = runCatching {
                st.rawStateJson?.let { JSONObject(it) }
            }.getOrNull() ?: JSONObject()
                .put("seed", st.queensSeed)
                .put("round", st.queensRound)

            val timesObj = baseJson.optJSONObject("times") ?: JSONObject()
            timesObj.put(session.activeSender, safeMs)
            baseJson.put("times", timesObj)

            socketClient.emitGameUpdate(message.id, baseJson)

            val formatted = QueensEngine.formatSolveTime(safeMs)
            sendTextCaptionAfterMedia(session, "♛ Solved Queens #${st.queensRound} in $formatted!")
        } catch (_: Throwable) {
            showErrorToast("Unable to save Queens score")
        }
    }

    fun newQueensBoard(message: ChatMessage) {
        try {
            val session = activeSession ?: return
            val st = message.gameState
            val nextSeed = System.currentTimeMillis() xor UUID.randomUUID().mostSignificantBits
            val nextRound = (st?.queensRound ?: 1) + 1
            val nextState = JSONObject()
                .put("seed", nextSeed)
                .put("round", nextRound)
                .put("times", JSONObject())

            if (!socketClient.emitGameUpdate(message.id, nextState)) {
                socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
                showErrorToast("Not connected to room — unable to start new board")
            }
        } catch (_: Throwable) {
            showErrorToast("Unable to start new Queens board")
        }
    }

    fun setHangmanWord(message: ChatMessage, rawWord: String, rawHint: String) {
        try {
            val session = activeSession ?: return
            val cleanWord = rawWord.trim().take(28)
            if (cleanWord.count { it.isLetter() } < 2) return
            val cleanHint = rawHint.trim().take(40)
            if (!socketClient.isReadyForRoom) {
                socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
                showErrorToast("Not connected to room — unable to start round")
                return
            }

            viewModelScope.launch {
                try {
                    val encWord = withContext(Dispatchers.Default) {
                        PurrsCrypto.encryptStringParts(cleanWord, session.encryptionKey)
                    }
                    val encHint = if (cleanHint.isNotEmpty()) {
                        withContext(Dispatchers.Default) {
                            PurrsCrypto.encryptStringParts(cleanHint, session.encryptionKey)
                        }
                    } else {
                        null
                    }
                    val st = message.gameState
                    val nextState = JSONObject()
                        .put("round", st?.hangmanRound ?: 1)
                        .put("setter", session.activeSender)
                        .put(
                            "word",
                            JSONObject()
                                .put("ciphertext", encWord.ciphertext)
                                .put("iv", encWord.iv),
                        )
                        .put("guessed", "")
                        .put("maxWrong", st?.hangmanMaxWrong ?: 6)
                        .put("updatedAt", System.currentTimeMillis())

                    if (encHint != null) {
                        nextState.put(
                            "hint",
                            JSONObject()
                                .put("ciphertext", encHint.ciphertext)
                                .put("iv", encHint.iv),
                        )
                    }

                    if (!socketClient.emitGameUpdate(message.id, nextState)) {
                        showErrorToast("Not connected to room — unable to start round")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    showErrorToast(t.message ?: "Unable to set Hangman word")
                }
            }
        } catch (_: Throwable) {
            showErrorToast("Unable to set Hangman word")
        }
    }

    fun guessHangmanLetter(message: ChatMessage, rawLetter: Char) {
        try {
            val session = activeSession ?: return
            val letter = rawLetter.uppercaseChar()
            if (letter !in 'A'..'Z') return
            val st = message.gameState ?: return
            if (st.hangmanSetter == session.activeSender) return
            if (st.hangmanWord.isBlank()) return
            if (letter in st.hangmanGuessed.uppercase()) return

            val baseJson = runCatching {
                st.rawStateJson?.let { JSONObject(it) }
            }.getOrNull() ?: return

            val nextGuessed = (st.hangmanGuessed.uppercase() + letter)
                .filter { it in 'A'..'Z' }
                .toList()
                .distinct()
                .joinToString("")
            baseJson.put("guessed", nextGuessed)
            baseJson.put("updatedAt", System.currentTimeMillis())

            if (!socketClient.emitGameUpdate(message.id, baseJson)) {
                socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
                showErrorToast("Not connected to room — guess not sent")
            }
        } catch (_: Throwable) {
            showErrorToast("Unable to submit Hangman guess")
        }
    }

    fun nextHangmanRound(message: ChatMessage) {
        try {
            val session = activeSession ?: return
            val st = message.gameState
            val currentSetter = st?.hangmanSetter?.ifBlank { session.activeSender } ?: session.activeSender
            val other = PurrsConstants.otherSender(currentSetter).ifEmpty {
                _uiState.value.knownMembers.firstOrNull { it != currentSetter } ?: session.activeSender
            }
            val nextRound = (st?.hangmanRound ?: 1) + 1
            val nextState = JSONObject()
                .put("round", nextRound)
                .put("setter", other)
                .put("guessed", "")
                .put("maxWrong", st?.hangmanMaxWrong ?: 6)
                .put("updatedAt", System.currentTimeMillis())

            if (!socketClient.emitGameUpdate(message.id, nextState)) {
                socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
                showErrorToast("Not connected to room — unable to start next round")
            }
        } catch (_: Throwable) {
            showErrorToast("Unable to start next Hangman round")
        }
    }

    fun recordTangoSolved(message: ChatMessage, elapsedMs: Long) {
        try {
            val session = activeSession ?: return
            val st = message.gameState ?: return
            val safeMs = elapsedMs.coerceAtLeast(1000L)

            val baseJson = runCatching {
                st.rawStateJson?.let { JSONObject(it) }
            }.getOrNull() ?: JSONObject()
                .put("seed", st.tangoSeed)
                .put("round", st.tangoRound)

            val timesObj = baseJson.optJSONObject("times") ?: JSONObject()
            timesObj.put(session.activeSender, safeMs)
            baseJson.put("times", timesObj)

            socketClient.emitGameUpdate(message.id, baseJson)

            val formatted = TangoEngine.formatSolveTime(safeMs)
            sendTextCaptionAfterMedia(session, "☀ Solved Tango #${st.tangoRound} in $formatted!")
        } catch (_: Throwable) {
            showErrorToast("Unable to save Tango score")
        }
    }

    fun newTangoBoard(message: ChatMessage) {
        try {
            val session = activeSession ?: return
            val st = message.gameState
            val nextSeed = System.currentTimeMillis() xor UUID.randomUUID().mostSignificantBits
            val nextRound = (st?.tangoRound ?: 1) + 1
            val nextState = JSONObject()
                .put("seed", nextSeed)
                .put("round", nextRound)
                .put("times", JSONObject())

            if (!socketClient.emitGameUpdate(message.id, nextState)) {
                socketClient.ensureConnected(session.roomHash, session.activeSender, deviceId)
                showErrorToast("Not connected to room — unable to start new board")
            }
        } catch (_: Throwable) {
            showErrorToast("Unable to start new Tango board")
        }
    }

    // ---------- Messenger-Style Nicknames (Strictly No Self-Edit) ----------

    fun updateNickname(
        targetSender: String,
        rawNickname: String,
        onComplete: (Boolean) -> Unit = {},
    ) {
        val session = activeSession ?: run {
            onComplete(false)
            return
        }
        val cleanTarget = targetSender.trim()
        if (cleanTarget.isEmpty()) {
            onComplete(false)
            return
        }
        // Strictly block changing your own nickname
        if (cleanTarget.equals(session.activeSender, ignoreCase = true)) {
            showErrorToast("You cannot edit your own nickname")
            onComplete(false)
            return
        }

        val trimmed = rawNickname.trim().take(28)
        val prevNicknames = _uiState.value.nicknames
        val nextMap = prevNicknames.toMutableMap().apply {
            if (trimmed.isEmpty()) remove(cleanTarget) else put(cleanTarget, trimmed)
        }
        _uiState.update { it.copy(nicknames = nextMap) }

        viewModelScope.launch {
            try {
                if (trimmed.isEmpty()) {
                    apiClient.updateNickname(
                        codeHash = session.roomHash,
                        editor = session.activeSender,
                        target = cleanTarget,
                        ciphertext = null,
                        iv = null,
                    )
                    showToast("Nickname cleared")
                } else {
                    val enc = withContext(Dispatchers.Default) {
                        PurrsCrypto.encryptStringParts(trimmed, session.encryptionKey)
                    }
                    apiClient.updateNickname(
                        codeHash = session.roomHash,
                        editor = session.activeSender,
                        target = cleanTarget,
                        ciphertext = enc.ciphertext,
                        iv = enc.iv,
                    )
                    showToast("Nickname updated")
                }
                onComplete(true)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update { it.copy(nicknames = prevNicknames) }
                showErrorToast(t.message ?: "Unable to update nickname")
                onComplete(false)
            }
        }
    }

    // ---------- Mood Bar & Pinned Messages (Max 10) ----------

    fun updateMyMood(rawMood: String) {
        val session = activeSession ?: return
        val trimmed = rawMood.trim().take(16)
        val previousMood = _uiState.value.myMood
        _uiState.update { it.copy(myMood = trimmed) }

        viewModelScope.launch {
            try {
                if (trimmed.isEmpty()) {
                    apiClient.updateMood(
                        codeHash = session.roomHash,
                        sender = session.activeSender,
                        ciphertext = null,
                        iv = null,
                    )
                } else {
                    val enc = withContext(Dispatchers.Default) {
                        PurrsCrypto.encryptStringParts(trimmed, session.encryptionKey)
                    }
                    apiClient.updateMood(
                        codeHash = session.roomHash,
                        sender = session.activeSender,
                        ciphertext = enc.ciphertext,
                        iv = enc.iv,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update { it.copy(myMood = previousMood) }
                showErrorToast(t.message ?: "Unable to update mood")
            }
        }
    }

    fun togglePinMessage(message: ChatMessage) {
        val session = activeSession ?: return
        if (message.isOptimistic) return

        val existingPin = findPinForMessage(message, _uiState.value.pinnedItems)
        if (existingPin != null) {
            unpinNote(existingPin.id)
            return
        }

        if (_uiState.value.pinnedItems.size >= PurrsConstants.MAX_PINNED_MESSAGES) {
            showToast("Max ${PurrsConstants.MAX_PINNED_MESSAGES} pinned messages reached")
            return
        }

        val pinLabel = formatPinnedLabel(message)
        viewModelScope.launch {
            try {
                val enc = withContext(Dispatchers.Default) {
                    PurrsCrypto.encryptStringParts(pinLabel, session.encryptionKey)
                }
                val created = apiClient.createPinnedNote(
                    codeHash = session.roomHash,
                    ciphertext = enc.ciphertext,
                    iv = enc.iv,
                    by = session.activeSender,
                )
                val noteId = created.optString("id", "")
                if (noteId.isNotEmpty()) {
                    pinnedNoteToMessageId[noteId] = message.id
                    val newItem = PinnedItem(
                        id = noteId,
                        text = pinLabel,
                        by = session.activeSender,
                        createdAt = created.optLong("created_at", System.currentTimeMillis()),
                        messageId = message.id,
                    )
                    _uiState.update { state ->
                        val next = (listOf(newItem) + state.pinnedItems.filterNot { it.id == noteId })
                            .take(PurrsConstants.MAX_PINNED_MESSAGES)
                        state.copy(pinnedItems = next)
                    }
                }
                showToast("Message pinned")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showErrorToast(t.message ?: "Unable to pin message")
            }
        }
    }

    fun unpinNote(noteId: String) {
        val session = activeSession ?: return
        val prevItems = _uiState.value.pinnedItems
        pinnedNoteToMessageId.remove(noteId)
        _uiState.update { state ->
            state.copy(pinnedItems = state.pinnedItems.filterNot { it.id == noteId })
        }

        viewModelScope.launch {
            try {
                apiClient.deletePinnedNote(session.roomHash, noteId)
                showToast("Message unpinned")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update { it.copy(pinnedItems = prevItems) }
                showErrorToast(t.message ?: "Unable to unpin message")
            }
        }
    }

    private fun formatPinnedLabel(message: ChatMessage): String {
        val initial = PurrsConstants.senderInitial(message.sender)
        val preview = PurrsConstants.messagePreviewLabel(message).ifEmpty { "[Message]" }
        return "$initial: $preview"
    }

    private fun findPinForMessage(message: ChatMessage, pins: List<PinnedItem>): PinnedItem? {
        val label = formatPinnedLabel(message)
        return pins.firstOrNull { it.messageId == message.id }
            ?: pins.firstOrNull { it.text == label }
    }

    private fun linkPinnedItem(pin: PinnedItem, messages: List<ChatMessage>): PinnedItem {
        val knownId = pinnedNoteToMessageId[pin.id] ?: pin.messageId
        if (knownId != null && messages.any { it.id == knownId }) {
            return pin.copy(messageId = knownId)
        }
        val matched = messages.lastOrNull { msg ->
            formatPinnedLabel(msg) == pin.text || PurrsConstants.messagePreviewLabel(msg) == pin.text
        }
        if (matched != null) {
            pinnedNoteToMessageId[pin.id] = matched.id
            return pin.copy(messageId = matched.id)
        }
        return pin
    }

    private fun linkPinnedItems(pins: List<PinnedItem>, messages: List<ChatMessage>): List<PinnedItem> {
        return pins
            .take(PurrsConstants.MAX_PINNED_MESSAGES)
            .map { linkPinnedItem(it, messages) }
    }

    // ---------- Gallery Full-Screen Photo Viewer & Save ----------

    fun openLightbox(message: ChatMessage) {
        val isPhoto = message.type == "image" || message.type == "gif-mood" || message.type == "doodle"
        if (isPhoto) {
            val allPhotos = _uiState.value.messages
                .filter {
                    (it.type == "image" || it.type == "gif-mood" || it.type == "doodle") &&
                        (it.mediaKey != null || it.localMediaPath != null)
                }
            val items = allPhotos.map { m ->
                LightboxMedia(
                    messageId = m.id,
                    mediaKey = m.mediaKey,
                    iv = m.iv,
                    mimeType = m.mimeType,
                    localMediaPath = m.localMediaPath,
                )
            }
            val startIdx = allPhotos.indexOfFirst { it.id == message.id }.coerceAtLeast(0)
            if (items.isNotEmpty()) {
                _uiState.update {
                    it.copy(
                        lightboxItems = items,
                        lightboxInitialIndex = startIdx,
                    )
                }
                return
            }
        }
        _uiState.update {
            it.copy(
                lightboxItems = listOf(
                    LightboxMedia(
                        messageId = message.id,
                        mediaKey = message.mediaKey,
                        iv = message.iv,
                        mimeType = message.mimeType,
                        localMediaPath = message.localMediaPath,
                    )
                ),
                lightboxInitialIndex = 0,
            )
        }
    }

    fun closeLightbox() {
        _uiState.update { it.copy(lightboxItems = emptyList(), lightboxInitialIndex = 0) }
    }

    fun saveLightboxImageToGallery(media: LightboxMedia) {
        val session = activeSession ?: return
        val key = media.messageId.ifEmpty { media.mediaKey ?: media.localMediaPath ?: "photo" }
        if (_uiState.value.mediaSaveStates[key] is MediaSaveState.Saving) return
        _uiState.update { it.copy(mediaSaveStates = it.mediaSaveStates + (key to MediaSaveState.Saving)) }

        viewModelScope.launch {
            try {
                val sourceFile = withContext(Dispatchers.IO) {
                    val local = media.localMediaPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
                    local ?: run {
                        val mKey = media.mediaKey ?: throw IllegalStateException("Missing image data")
                        mediaRepository.getOrFetchDecryptedFile(mKey, media.iv, session)
                    }
                }
                val mime = media.mimeType?.takeIf { it.startsWith("image/") } ?: "image/webp"
                val ext = when {
                    mime.contains("gif", ignoreCase = true) -> "gif"
                    mime.contains("png", ignoreCase = true) -> "png"
                    mime.contains("jpeg", ignoreCase = true) || mime.contains("jpg", ignoreCase = true) -> "jpg"
                    else -> "webp"
                }
                val fileName = "Purrs_${System.currentTimeMillis()}.$ext"

                withContext(Dispatchers.IO) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                            put(MediaStore.Images.Media.MIME_TYPE, mime)
                            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Purrs")
                            put(MediaStore.Images.Media.IS_PENDING, 1)
                        }
                        val resolver = app.contentResolver
                        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                            ?: throw IllegalStateException("Unable to create gallery entry")
                        resolver.openOutputStream(uri)?.use { out ->
                            sourceFile.inputStream().use { inp -> inp.copyTo(out) }
                        } ?: throw IllegalStateException("Unable to write gallery file")
                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                    } else {
                        @Suppress("DEPRECATION")
                        val dir = File(
                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                            "Purrs",
                        ).apply { mkdirs() }
                        val dest = File(dir, fileName)
                        sourceFile.copyTo(dest, overwrite = true)
                        MediaScannerConnection.scanFile(app, arrayOf(dest.absolutePath), arrayOf(mime), null)
                    }
                }
                media.mediaKey?.takeIf { it.isNotBlank() }?.let { mKey ->
                    runCatching {
                        val persistent = mediaRepository.savePersistentCopy(mKey, sourceFile)
                        sessionStore.markMediaAutoSaved(mKey, persistent.absolutePath)
                        if (media.messageId.isNotBlank()) {
                            markMessageSavedLocally(media.messageId, persistent.absolutePath)
                        }
                    }
                }
                _uiState.update { it.copy(mediaSaveStates = it.mediaSaveStates + (key to MediaSaveState.Saved)) }
                showToast("Saved to Gallery")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val err = t.message ?: "Unable to save photo"
                _uiState.update { it.copy(mediaSaveStates = it.mediaSaveStates + (key to MediaSaveState.Failed(err))) }
                showErrorToast("Save failed: $err")
            }
        }
    }

    // ---------- In-App OTA Updater ----------

    fun checkForUpdates(manual: Boolean = true) {
        val current = _uiState.value.updateState
        if (current is UpdateState.Checking || current is UpdateState.Downloading) return
        if (manual && (current is UpdateState.Available || current is UpdateState.ReadyToInstall)) {
            _uiState.update { it.copy(showUpdateDialog = true) }
            return
        }

        updateJob?.cancel()
        updateJob = viewModelScope.launch {
            _uiState.update { it.copy(updateState = UpdateState.Checking) }
            val result = appUpdater.checkForUpdate()
            result.fold(
                onSuccess = { info ->
                    if (info != null) {
                        _uiState.update {
                            it.copy(
                                updateState = UpdateState.Available(info),
                                showUpdateDialog = true,
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(updateState = UpdateState.UpToDate(BuildConfig.VERSION_NAME))
                        }
                        if (manual) {
                            showToast("Up to date (v${BuildConfig.VERSION_NAME})")
                        }
                    }
                },
                onFailure = { err ->
                    val msg = err.message ?: "Unable to check for updates"
                    if (manual) {
                        _uiState.update { it.copy(updateState = UpdateState.Error(msg)) }
                        showErrorToast("Update check failed: $msg")
                    } else {
                        _uiState.update { it.copy(updateState = UpdateState.Idle) }
                    }
                },
            )
        }
    }

    fun openUpdateDialog() {
        _uiState.update { it.copy(showUpdateDialog = true) }
    }

    fun dismissUpdateDialog() {
        if (_uiState.value.updateState is UpdateState.Downloading) return
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    fun startUpdateDownload() {
        val info = when (val st = _uiState.value.updateState) {
            is UpdateState.Available -> st.info
            is UpdateState.Error -> st.info
            else -> null
        } ?: return

        updateJob?.cancel()
        updateJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    showUpdateDialog = true,
                    updateState = UpdateState.Downloading(
                        info = info,
                        progress = 0f,
                        downloadedBytes = 0L,
                        totalBytes = -1L,
                    ),
                )
            }

            val result = appUpdater.downloadApk(info) { progress, downloaded, total ->
                _uiState.update {
                    it.copy(
                        updateState = UpdateState.Downloading(
                            info = info,
                            progress = progress,
                            downloadedBytes = downloaded,
                            totalBytes = total,
                        )
                    )
                }
            }

            result.fold(
                onSuccess = { apkFile ->
                    _uiState.update {
                        it.copy(updateState = UpdateState.ReadyToInstall(info, apkFile))
                    }
                    installReadyUpdate()
                },
                onFailure = { err ->
                    val msg = err.message ?: "Download failed"
                    _uiState.update {
                        it.copy(updateState = UpdateState.Error(msg, info))
                    }
                    showErrorToast("Update failed: $msg")
                },
            )
        }
    }

    fun installReadyUpdate() {
        val ready = _uiState.value.updateState as? UpdateState.ReadyToInstall ?: return
        appUpdater.launchInstaller(ready.apkFile).fold(
            onSuccess = { outcome ->
                if (outcome == InstallLaunchResult.NEEDS_PERMISSION_SETTINGS) {
                    showToast("Allow installs from Purrs, then tap Install Now")
                }
            },
            onFailure = { err ->
                val msg = err.message ?: "Unable to launch installer"
                _uiState.update {
                    it.copy(updateState = UpdateState.Error(msg, ready.info))
                }
                showErrorToast(msg)
            },
        )
    }

    // ---------- Preferences ----------

    fun setDarkMode(dark: Boolean) {
        val next = _uiState.value.preferences.copy(darkMode = dark)
        sessionStore.savePreferences(next)
        _uiState.update { it.copy(preferences = next) }
    }

    fun setAccent(accent: PurrsAccent) {
        val next = _uiState.value.preferences.copy(accent = accent)
        sessionStore.savePreferences(next)
        _uiState.update { it.copy(preferences = next) }
    }

    fun setCompactMode(compact: Boolean) {
        val next = _uiState.value.preferences.copy(compactMode = compact)
        sessionStore.savePreferences(next)
        _uiState.update { it.copy(preferences = next) }
    }

    fun setLargeText(large: Boolean) {
        val next = _uiState.value.preferences.copy(largeText = large)
        sessionStore.savePreferences(next)
        _uiState.update { it.copy(preferences = next) }
    }

    fun setAutoSaveMedia(enabled: Boolean) {
        try {
            val next = _uiState.value.preferences.copy(autoSaveMedia = enabled)
            sessionStore.savePreferences(next)
            _uiState.update { it.copy(preferences = next) }
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    fun setSaveVideosWifiOnly(enabled: Boolean) {
        try {
            val next = _uiState.value.preferences.copy(saveVideosWifiOnly = enabled)
            sessionStore.savePreferences(next)
            _uiState.update { it.copy(preferences = next) }
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    private fun incrementRoomUnread(roomHash: String, delta: Int = 1) {
        try {
            val clean = roomHash.trim()
            if (clean.isEmpty() || delta <= 0) return
            val isActiveAndViewing = activeSession?.roomHash == clean &&
                _uiState.value.isAuthenticated &&
                isAppForeground &&
                !notificationManager.isScreenLockedOrOff()
            if (isActiveAndViewing) return
            val nextCount = sessionStore.incrementRoomUnreadCount(clean, delta)
            if (nextCount > 0) {
                _uiState.update { state ->
                    state.copy(unreadRoomCounts = state.unreadRoomCounts + (clean to nextCount))
                }
            }
        } catch (_: Throwable) {
            // Non-fatal unread increment
        }
    }

    private fun clearRoomUnread(roomHash: String) {
        try {
            val clean = roomHash.trim()
            if (clean.isEmpty()) return
            sessionStore.clearRoomUnreadCount(clean)
            _uiState.update { state ->
                if (state.unreadRoomCounts.containsKey(clean)) {
                    state.copy(unreadRoomCounts = state.unreadRoomCounts - clean)
                } else {
                    state
                }
            }
        } catch (_: Throwable) {
            // Non-fatal unread clear
        }
    }

    private fun startOtherRoomsUnreadPolling() {
        try {
            otherRoomsUnreadPollJob?.cancel()
            val savedCount = _uiState.value.savedRooms.size
            if (!isAppForeground || activeSession == null || savedCount <= 1) return

            otherRoomsUnreadPollJob = viewModelScope.launch {
                try {
                    refreshOtherRoomsUnreadInternal(force = false)
                    while (isActive && isAppForeground && activeSession != null) {
                        delay(OTHER_ROOMS_UNREAD_POLL_MS)
                        if (!isAppForeground || activeSession == null) break
                        refreshOtherRoomsUnreadInternal(force = false)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Non-fatal background unread poll
                }
            }
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    fun refreshOtherRoomsUnread() {
        refreshOtherRoomsUnreadInternal(force = true)
    }

    private fun refreshOtherRoomsUnreadInternal(force: Boolean) {
        try {
            val activeHash = activeSession?.roomHash.orEmpty()
            val saved = _uiState.value.savedRooms
            val otherRooms = saved
                .filter { it.roomHash.isNotBlank() && it.roomHash != activeHash }
                .take(8)
            if (otherRooms.isEmpty()) {
                if (activeHash.isNotEmpty()) clearRoomUnread(activeHash)
                return
            }

            val now = System.currentTimeMillis()
            val minIntervalMs = if (force) 2_500L else 18_000L
            if (now - lastOtherRoomsUnreadCheckAtMs < minIntervalMs) return
            if (!isRefreshingOtherRoomsUnread.compareAndSet(false, true)) return
            lastOtherRoomsUnreadCheckAtMs = now

            otherRoomsUnreadRefreshJob = viewModelScope.launch(Dispatchers.IO) {
                try {
                    val fetchedCounts = LinkedHashMap<String, Int>()
                    for (room in otherRooms) {
                        if (activeSession == null) return@launch
                        try {
                            val savedLastRead = sessionStore.getRoomLastReadTs(room.roomHash)
                            val effectiveSinceTs = if (savedLastRead > 0L) savedLastRead else room.lastUsedAt
                            val unread = apiClient.fetchRoomUnreadCount(
                                codeHash = room.roomHash,
                                activeSender = room.sender,
                                sinceTs = effectiveSinceTs,
                                userId = deviceId,
                            )
                            if (unread != null) {
                                fetchedCounts[room.roomHash] = unread.coerceAtLeast(0)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            // Preserve existing persisted unread count on transient network failure
                        }
                    }

                    val currentActiveHash = activeSession?.roomHash ?: return@launch
                    val validHashes = _uiState.value.savedRooms.map { it.roomHash }.toSet()
                    val merged = LinkedHashMap<String, Int>()
                    // Start from current/persisted counts for still-saved inactive rooms
                    for ((hash, prevCount) in _uiState.value.unreadRoomCounts) {
                        if (hash.isNotBlank() && hash != currentActiveHash && hash in validHashes && prevCount > 0) {
                            merged[hash] = prevCount
                        }
                    }
                    // Apply fresh server counts for rooms that responded
                    for ((hash, freshCount) in fetchedCounts) {
                        if (hash == currentActiveHash || hash !in validHashes) {
                            merged.remove(hash)
                        } else if (freshCount > 0) {
                            merged[hash] = freshCount
                        } else {
                            merged.remove(hash)
                        }
                    }
                    if (activeSession == null) return@launch
                    sessionStore.saveRoomUnreadCounts(merged)
                    _uiState.update { state ->
                        val cleaned = merged.filterKeys { it != state.activeRoomHash }
                        state.copy(unreadRoomCounts = cleaned)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Non-fatal unread room refresh
                } finally {
                    isRefreshingOtherRoomsUnread.set(false)
                }
            }
        } catch (_: Throwable) {
            isRefreshingOtherRoomsUnread.set(false)
        }
    }

    fun refreshStorageUsage(forceRefresh: Boolean = false) {
        try {
            val session = activeSession ?: return
            viewModelScope.launch {
                try {
                    val usage = apiClient.fetchStorageUsage(session.roomHash, forceRefresh)
                    if (usage != null && activeSession?.roomHash == session.roomHash) {
                        _uiState.update { it.copy(storageUsage = usage) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Non-fatal storage readout refresh
                }
            }
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    // ---------- Auto-Save Incoming Media (Deduplicated by mediaKey) ----------

    private fun isOnWifi(): Boolean = try {
        val hasNetPerm = ContextCompat.checkSelfPermission(
            app,
            Manifest.permission.ACCESS_NETWORK_STATE,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasNetPerm) {
            false
        } else {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val activeNet = cm?.activeNetwork
            val caps = if (activeNet != null) cm.getNetworkCapabilities(activeNet) else null
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    } catch (_: Throwable) {
        false
    }

    private fun attachLocalSavedPath(
        message: ChatMessage,
        savedMapSnapshot: Map<String, String>? = null,
    ): ChatMessage = try {
        val mKey = message.mediaKey?.takeIf { it.isNotBlank() } ?: return message
        val existingLocal = message.localMediaPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
        val mappedPath = if (savedMapSnapshot != null) {
            savedMapSnapshot[mKey]?.let { p ->
                val f = File(p)
                if (f.exists() && f.length() > 0L) p else null
            }
        } else {
            sessionStore.getSavedLocalMediaPath(mKey)
        }
        val savedPath = existingLocal?.absolutePath
            ?: mappedPath
            ?: mediaRepository.getPersistentSavedFile(mKey)?.absolutePath
        val expired = message.isMediaExpired || mediaRepository.isMarkedExpired(mKey)
        if (savedPath != null) {
            message.copy(
                localMediaPath = savedPath,
                isSavedOnDevice = true,
                isMediaExpired = expired,
            )
        } else if (expired != message.isMediaExpired) {
            message.copy(isMediaExpired = expired)
        } else {
            message
        }
    } catch (_: Throwable) {
        message
    }

    private fun attachLocalSavedPaths(messages: List<ChatMessage>): List<ChatMessage> = try {
        val savedSnapshot = sessionStore.loadSavedMediaPathsSnapshot()
        messages.map { attachLocalSavedPath(it, savedSnapshot) }
    } catch (_: Throwable) {
        messages
    }

    private fun markMessageSavedLocally(messageId: String, localPath: String) {
        _uiState.update { state ->
            state.copy(
                messages = state.messages.map { m ->
                    if (m.id == messageId) {
                        m.copy(localMediaPath = localPath, isSavedOnDevice = true)
                    } else {
                        m
                    }
                }
            )
        }
    }

    private fun triggerAutoSaveForMessages(
        messages: List<ChatMessage>,
        session: ActiveSession,
    ) {
        try {
            val prefs = _uiState.value.preferences
            if (!prefs.autoSaveMedia) return

            val eligible = messages.filter { msg ->
                !msg.isOptimistic &&
                    msg.sender != session.activeSender &&
                    (msg.type == "image" || msg.type == "video" || msg.type == "file") &&
                    !msg.mediaKey.isNullOrBlank() &&
                    msg.iv.isNotBlank() &&
                    !msg.isMediaExpired &&
                    !mediaRepository.isMarkedExpired(msg.mediaKey) &&
                    !sessionStore.isMediaAutoSaved(msg.mediaKey)
            }
            if (eligible.isEmpty()) return

            for (msg in eligible) {
                val mediaKey = msg.mediaKey ?: continue
                if (msg.type == "video" && prefs.saveVideosWifiOnly && !isOnWifi()) {
                    continue
                }
                if (inFlightAutoSave.putIfAbsent(mediaKey, true) != null) continue

                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        autoSaveSemaphore.withPermit {
                            // Re-check deduplication right before download
                            if (sessionStore.isMediaAutoSaved(mediaKey)) return@withPermit
                            val currentPrefs = _uiState.value.preferences
                            if (!currentPrefs.autoSaveMedia) return@withPermit
                            if (msg.type == "video" && currentPrefs.saveVideosWifiOnly && !isOnWifi()) {
                                return@withPermit
                            }

                            val decrypted = mediaRepository.getOrFetchDecryptedFile(mediaKey, msg.iv, session)
                            val persistent = mediaRepository.savePersistentCopy(mediaKey, decrypted)
                            exportMediaToDeviceStorageOnce(msg, persistent, mediaKey)
                            sessionStore.markMediaAutoSaved(mediaKey, persistent.absolutePath)
                            markMessageSavedLocally(msg.id, persistent.absolutePath)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        if (t.isMediaExpiredError()) {
                            mediaRepository.markExpired(mediaKey)
                            _uiState.update { state ->
                                state.copy(
                                    messages = state.messages.map { m ->
                                        if (m.id == msg.id) m.copy(isMediaExpired = true) else m
                                    }
                                )
                            }
                        }
                    } finally {
                        inFlightAutoSave.remove(mediaKey)
                    }
                }
            }
        } catch (_: Throwable) {
            // Never crash chat flow on background auto-save
        }
    }

    private fun exportMediaToDeviceStorageOnce(
        message: ChatMessage,
        sourceFile: File,
        mediaKey: String,
    ) {
        try {
            val shortTag = PurrsCrypto.sha256Hex(mediaKey).take(10)
            when (message.type) {
                "image" -> {
                    val mime = message.mimeType?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
                    val ext = when {
                        mime.contains("gif", ignoreCase = true) -> "gif"
                        mime.contains("png", ignoreCase = true) -> "png"
                        mime.contains("webp", ignoreCase = true) -> "webp"
                        else -> "jpg"
                    }
                    val fileName = "Purrs_$shortTag.$ext"
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                            put(MediaStore.Images.Media.MIME_TYPE, mime)
                            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Purrs")
                            put(MediaStore.Images.Media.IS_PENDING, 1)
                        }
                        val resolver = app.contentResolver
                        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
                        try {
                            resolver.openOutputStream(uri)?.use { out ->
                                sourceFile.inputStream().use { inp -> inp.copyTo(out) }
                            }
                            values.clear()
                            values.put(MediaStore.Images.Media.IS_PENDING, 0)
                            resolver.update(uri, values, null, null)
                        } catch (_: Throwable) {
                            runCatching { resolver.delete(uri, null, null) }
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        val dir = File(
                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                            "Purrs",
                        ).apply { mkdirs() }
                        val dest = File(dir, fileName)
                        if (!dest.exists()) {
                            sourceFile.copyTo(dest, overwrite = true)
                            MediaScannerConnection.scanFile(app, arrayOf(dest.absolutePath), arrayOf(mime), null)
                        }
                    }
                }

                "video" -> {
                    val mime = message.mimeType?.takeIf { it.startsWith("video/") } ?: "video/mp4"
                    val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                        ?.takeIf { it.isNotBlank() } ?: "mp4"
                    val fileName = "Purrs_$shortTag.$ext"
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                            put(MediaStore.Video.Media.MIME_TYPE, mime)
                            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Purrs")
                            put(MediaStore.Video.Media.IS_PENDING, 1)
                        }
                        val resolver = app.contentResolver
                        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return
                        try {
                            resolver.openOutputStream(uri)?.use { out ->
                                sourceFile.inputStream().use { inp -> inp.copyTo(out) }
                            }
                            values.clear()
                            values.put(MediaStore.Video.Media.IS_PENDING, 0)
                            resolver.update(uri, values, null, null)
                        } catch (_: Throwable) {
                            runCatching { resolver.delete(uri, null, null) }
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        val dir = File(
                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                            "Purrs",
                        ).apply { mkdirs() }
                        val dest = File(dir, fileName)
                        if (!dest.exists()) {
                            sourceFile.copyTo(dest, overwrite = true)
                            MediaScannerConnection.scanFile(app, arrayOf(dest.absolutePath), arrayOf(mime), null)
                        }
                    }
                }

                "file" -> {
                    val mime = message.mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
                    val fallbackExt = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                        ?.takeIf { it.isNotBlank() } ?: "bin"
                    val rawName = message.fileName?.takeIf { it.isNotBlank() } ?: "Purrs_$shortTag.$fallbackExt"
                    val safeName = rawName.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifEmpty { "Purrs_$shortTag.$fallbackExt" }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                            put(MediaStore.Downloads.MIME_TYPE, mime)
                            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Purrs")
                            put(MediaStore.Downloads.IS_PENDING, 1)
                        }
                        val resolver = app.contentResolver
                        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
                        try {
                            resolver.openOutputStream(uri)?.use { out ->
                                sourceFile.inputStream().use { inp -> inp.copyTo(out) }
                            }
                            values.clear()
                            values.put(MediaStore.Downloads.IS_PENDING, 0)
                            resolver.update(uri, values, null, null)
                        } catch (_: Throwable) {
                            runCatching { resolver.delete(uri, null, null) }
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        val dir = File(
                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                            "Purrs",
                        ).apply { mkdirs() }
                        val dest = File(dir, safeName)
                        if (!dest.exists()) {
                            sourceFile.copyTo(dest, overwrite = true)
                            MediaScannerConnection.scanFile(app, arrayOf(dest.absolutePath), arrayOf(mime), null)
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            // Best-effort public storage export; persistent local copy already exists
        }
    }

    // ---------- Internal Helpers ----------

    private fun markRoomAsSeen() {
        if (!isAppForeground || notificationManager.isScreenLockedOrOff() || !socketClient.isReadyForRoom || activeSession == null) return
        val latestTs = _uiState.value.messages
            .filterNot { it.isOptimistic }
            .maxOfOrNull { it.ts } ?: return
        if (latestTs > 0L) {
            socketClient.emitSeen(latestTs)
        }
    }

    private fun rollbackOptimisticMessage(
        tempId: String,
        restoreDraft: String? = null,
        restoreReply: ReplySnapshot? = null,
    ) {
        _uiState.update { state ->
            state.copy(
                messages = state.messages.filterNot { it.id == tempId },
                draftText = if (restoreDraft != null && state.draftText.isEmpty()) restoreDraft else state.draftText,
                replyTarget = if (restoreReply != null && state.replyTarget == null) restoreReply else state.replyTarget,
            )
        }
    }

    fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message, toastIsError = false) }
        toastJob = viewModelScope.launch {
            delay(1800L)
            _uiState.update { it.copy(toastMessage = null, toastIsError = false) }
        }
    }

    private fun clearErrorBanner() {
        if (_uiState.value.toastIsError) {
            toastJob?.cancel()
            toastJob = null
            _uiState.update { it.copy(toastMessage = null, toastIsError = false) }
        }
    }

    fun showErrorToast(message: String) {
        toastJob?.cancel()
        _uiState.update {
            it.copy(
                toastMessage = message,
                toastIsError = true,
                lastSyncError = message,
            )
        }
        toastJob = viewModelScope.launch {
            delay(4000L)
            _uiState.update { it.copy(toastMessage = null, toastIsError = false) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        syncJob?.cancel()
        otherRoomsUnreadPollJob?.cancel()
        otherRoomsUnreadRefreshJob?.cancel()
        updateJob?.cancel()
        recordingTimerJob?.cancel()
        voiceRecorder.cancel()
        voicePlayer.release()
        socketClient.disconnect()
    }

    companion object {
        private const val OTHER_ROOMS_UNREAD_POLL_MS = 25_000L
        private val VALID_DISPLAY_NAME_REGEX = Regex("^[\\p{L}\\p{N}_ .-]{1,32}$")
    }
}
