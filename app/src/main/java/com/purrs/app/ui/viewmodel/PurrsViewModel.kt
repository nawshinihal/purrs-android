package com.purrs.app.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.purrs.app.PurrsApplication
import com.purrs.app.crypto.PurrsCrypto
import com.purrs.app.data.ActiveSession
import com.purrs.app.data.ChatMessage
import com.purrs.app.data.PurrsAccent
import com.purrs.app.data.PurrsApiClient
import com.purrs.app.data.PurrsConstants
import com.purrs.app.data.PurrsSocketEvent
import com.purrs.app.data.ReplySnapshot
import com.purrs.app.data.SavedSticker
import com.purrs.app.data.UserPreferences
import com.purrs.app.media.ImageProcessor
import com.purrs.app.media.VoicePlaybackState
import com.purrs.app.media.VoicePlayerManager
import com.purrs.app.media.VoiceRecorderManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.crypto.SecretKey

enum class GateStep { CODE, INITIAL }

data class LightboxMedia(
    val mediaKey: String?,
    val iv: String,
    val mimeType: String?,
    val localMediaPath: String?,
)

data class PurrsUiState(
    val isAuthenticated: Boolean = false,
    // Gate state
    val gateStep: GateStep = GateStep.CODE,
    val secretCodeInput: String = "",
    val initialInput: String = "",
    val stayLoggedIn: Boolean = false,
    val isUnlocking: Boolean = false,
    val gateError: String? = null,
    val gateShakeNonce: Int = 0,
    // Chat state
    val activeSender: String = "me",
    val isConnected: Boolean = false,
    val isLoadingRoom: Boolean = false,
    val roomError: String? = null,
    val otherOnline: Boolean = false,
    val otherPresenceLastSeen: Long = 0L,
    val otherReadTs: Long = 0L,
    val otherIsTyping: Boolean = false,
    val messages: List<ChatMessage> = emptyList(),
    val savedStickers: List<SavedSticker> = emptyList(),
    // Composer & overlays
    val draftText: String = "",
    val replyTarget: ReplySnapshot? = null,
    val editTarget: ChatMessage? = null,
    val pendingImageUri: Uri? = null,
    val isProcessingImage: Boolean = false,
    val isRecordingVoice: Boolean = false,
    val recordingElapsedSec: Int = 0,
    val lightboxMedia: LightboxMedia? = null,
    val toastMessage: String? = null,
    val purrShakeNonce: Int = 0,
    val preferences: UserPreferences = UserPreferences(),
)

class PurrsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PurrsApplication
    private val apiClient = app.apiClient
    private val socketClient = app.socketClient
    private val mediaRepository = app.mediaRepository
    private val sessionStore = app.sessionStore

    private val voiceRecorder = VoiceRecorderManager(application)
    private val voicePlayer = VoicePlayerManager(application, mediaRepository, viewModelScope)

    val voicePlayback: StateFlow<VoicePlaybackState> = voicePlayer.state

    private val _uiState = MutableStateFlow(
        PurrsUiState(preferences = sessionStore.loadPreferences())
    )
    val uiState: StateFlow<PurrsUiState> = _uiState.asStateFlow()

    // Pending secret code/key between GateStep.CODE and GateStep.INITIAL
    private var pendingCode: String? = null
    private var pendingHash: String? = null
    private var pendingKey: SecretKey? = null

    private var activeSession: ActiveSession? = null
    private var isAppForeground: Boolean = true
    private var isTypingLocal: Boolean = false
    private var typingDebounceJob: Job? = null
    private var typingStopJob: Job? = null
    private var recordingTimerJob: Job? = null
    private var toastJob: Job? = null

    init {
        observeSocketEvents()
        tryAutoResumeSession()
    }

    private fun tryAutoResumeSession() {
        val saved = sessionStore.loadSession() ?: return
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
                )
                enterRoom(session)
            } catch (_: Throwable) {
                _uiState.update { it.copy(isUnlocking = false) }
            }
        }
    }

    // ---------- Gate Actions ----------

    fun onSecretCodeChanged(value: String) {
        _uiState.update { it.copy(secretCodeInput = value, gateError = null) }
    }

    fun submitSecretCode() {
        val code = _uiState.value.secretCodeInput.trim()
        if (code.isEmpty()) {
            _uiState.update { it.copy(gateError = "Please enter a secret code.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isUnlocking = true, gateError = null) }
            try {
                val (hash, key) = withContext(Dispatchers.Default) {
                    val h = PurrsCrypto.sha256Hex(code)
                    val k = PurrsCrypto.deriveEncryptionKey(code, h)
                    h to k
                }
                pendingCode = code
                pendingHash = hash
                pendingKey = key
                _uiState.update {
                    it.copy(
                        isUnlocking = false,
                        secretCodeInput = "",
                        initialInput = "",
                        gateStep = GateStep.INITIAL,
                        gateError = null,
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isUnlocking = false,
                        gateError = t.message ?: "Unable to derive encryption key.",
                    )
                }
            }
        }
    }

    fun onInitialChanged(value: String) {
        val filtered = value.trim().take(1).uppercase()
        _uiState.update { it.copy(initialInput = filtered, gateError = null) }
    }

    fun onStayLoggedInChanged(checked: Boolean) {
        _uiState.update { it.copy(stayLoggedIn = checked) }
    }

    fun backToCodeStep() {
        pendingCode = null
        pendingHash = null
        pendingKey = null
        _uiState.update {
            it.copy(
                gateStep = GateStep.CODE,
                initialInput = "",
                gateError = null,
            )
        }
    }

    fun submitInitial() {
        val choice = _uiState.value.initialInput.trim().uppercase()
        val sender = when (choice) {
            "T" -> "me"
            "H" -> "him"
            else -> {
                _uiState.update {
                    it.copy(
                        initialInput = "",
                        gateShakeNonce = it.gateShakeNonce + 1,
                        gateError = "Enter T or H",
                    )
                }
                return
            }
        }

        val code = pendingCode
        val hash = pendingHash
        val key = pendingKey
        if (code == null || hash == null || key == null) {
            backToCodeStep()
            return
        }

        if (_uiState.value.stayLoggedIn) {
            sessionStore.saveSession(code, sender)
        } else {
            sessionStore.clearSession()
        }

        pendingCode = null
        pendingHash = null
        pendingKey = null

        val session = ActiveSession(
            secretCode = code,
            roomHash = hash,
            encryptionKey = key,
            activeSender = sender,
        )
        enterRoom(session)
    }

    // ---------- Room Lifecycle ----------

    private fun enterRoom(session: ActiveSession) {
        socketClient.disconnect()
        voicePlayer.stop()
        voiceRecorder.cancel()
        activeSession = session
        mediaRepository.setSession(session)

        _uiState.update {
            it.copy(
                isAuthenticated = true,
                isUnlocking = false,
                activeSender = session.activeSender,
                isLoadingRoom = true,
                roomError = null,
                isConnected = false,
                otherOnline = false,
                otherPresenceLastSeen = 0L,
                otherReadTs = 0L,
                otherIsTyping = false,
                messages = emptyList(),
                savedStickers = emptyList(),
                draftText = "",
                replyTarget = null,
                editTarget = null,
                pendingImageUri = null,
                isRecordingVoice = false,
                recordingElapsedSec = 0,
                lightboxMedia = null,
            )
        }

        viewModelScope.launch {
            try {
                val snapshot = apiClient.openRoom(
                    codeHash = session.roomHash,
                    encryptionKey = session.encryptionKey,
                    activeSender = session.activeSender,
                )
                if (activeSession?.roomHash != session.roomHash) return@launch

                _uiState.update {
                    it.copy(
                        isLoadingRoom = false,
                        roomError = null,
                        otherReadTs = snapshot.otherLastSeen,
                        otherOnline = snapshot.otherOnline,
                        otherPresenceLastSeen = snapshot.otherPresenceLastSeen,
                        messages = snapshot.messages.sortedBy { m -> m.ts },
                        savedStickers = snapshot.stickers,
                    )
                }
                socketClient.connect(session.roomHash, session.activeSender)
            } catch (t: Throwable) {
                if (activeSession?.roomHash != session.roomHash) return@launch
                _uiState.update {
                    it.copy(
                        isLoadingRoom = false,
                        roomError = t.message ?: "Unable to connect to Purrs.",
                    )
                }
            }
        }
    }

    fun retryOpenRoom() {
        val session = activeSession ?: return
        enterRoom(session)
    }

    fun logout() {
        setLocalTyping(false)
        cancelVoiceRecording()
        voicePlayer.stop()
        socketClient.disconnect()
        mediaRepository.clearCache()
        sessionStore.clearSession()
        activeSession = null
        pendingCode = null
        pendingHash = null
        pendingKey = null

        _uiState.update {
            PurrsUiState(preferences = it.preferences)
        }
    }

    fun onAppForegroundChanged(foreground: Boolean) {
        isAppForeground = foreground
        if (foreground) {
            markRoomAsSeen()
        } else {
            setLocalTyping(false)
        }
    }

    // ---------- Socket.IO Event Handling ----------

    private fun observeSocketEvents() {
        viewModelScope.launch {
            socketClient.events.collect { event ->
                val session = activeSession ?: return@collect
                val other = PurrsConstants.otherSender(session.activeSender)

                when (event) {
                    PurrsSocketEvent.Connected -> {
                        _uiState.update { it.copy(isConnected = true) }
                    }

                    PurrsSocketEvent.Disconnected -> {
                        _uiState.update { it.copy(isConnected = false, otherIsTyping = false) }
                    }

                    is PurrsSocketEvent.JoinedRoom -> {
                        _uiState.update { state ->
                            state.copy(
                                otherOnline = event.online[other] ?: state.otherOnline,
                                otherPresenceLastSeen = event.lastSeen[other] ?: state.otherPresenceLastSeen,
                            )
                        }
                        markRoomAsSeen()
                    }

                    is PurrsSocketEvent.PresenceUpdate -> {
                        _uiState.update { state ->
                            state.copy(
                                otherOnline = event.online[other] ?: state.otherOnline,
                                otherPresenceLastSeen = event.lastSeen[other] ?: state.otherPresenceLastSeen,
                            )
                        }
                    }

                    is PurrsSocketEvent.Typing -> {
                        if (event.sender == other) {
                            _uiState.update { it.copy(otherIsTyping = event.isTyping) }
                        }
                    }

                    is PurrsSocketEvent.Seen -> {
                        if (event.sender == other && event.ts > 0L) {
                            _uiState.update { state ->
                                state.copy(otherReadTs = maxOf(state.otherReadTs, event.ts))
                            }
                        }
                    }

                    is PurrsSocketEvent.PurrShake -> {
                        if (event.by != session.activeSender) {
                            _uiState.update { it.copy(purrShakeNonce = it.purrShakeNonce + 1) }
                        }
                    }

                    is PurrsSocketEvent.MessageReceived -> {
                        val decoded = withContext(Dispatchers.Default) {
                            PurrsApiClient.decodeServerMessage(event.raw, session.encryptionKey)
                        }
                        if (activeSession?.roomHash != session.roomHash) return@collect

                        _uiState.update { state ->
                            val updated = state.messages.toMutableList()
                            // 1. Replace by exact server id if already present
                            var idx = updated.indexOfFirst { it.id == decoded.id }
                            // 2. Reconcile optimistic media message by mediaKey
                            if (idx == -1 && decoded.mediaKey != null && decoded.sender == session.activeSender) {
                                idx = updated.indexOfFirst { it.isOptimistic && it.mediaKey == decoded.mediaKey }
                            }
                            // 3. Reconcile optimistic text/emoji-sticker message
                            if (idx == -1 && decoded.mediaKey == null && decoded.sender == session.activeSender) {
                                idx = updated.indexOfFirst {
                                    it.isOptimistic && it.type == decoded.type && it.text == decoded.text
                                }
                            }

                            if (idx != -1) {
                                val existingLocalPath = updated[idx].localMediaPath
                                updated[idx] = decoded.copy(
                                    localMediaPath = existingLocalPath ?: decoded.localMediaPath,
                                    isOptimistic = false,
                                )
                            } else {
                                updated.add(decoded)
                            }
                            updated.sortBy { it.ts }

                            val nextOtherLastSeen = if (decoded.sender == other) {
                                maxOf(state.otherPresenceLastSeen, decoded.ts)
                            } else {
                                state.otherPresenceLastSeen
                            }
                            state.copy(
                                messages = updated,
                                otherPresenceLastSeen = nextOtherLastSeen,
                            )
                        }
                        markRoomAsSeen()
                    }

                    is PurrsSocketEvent.MessageEdited -> {
                        val decoded = withContext(Dispatchers.Default) {
                            PurrsApiClient.decodeServerMessage(event.raw, session.encryptionKey)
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

                    PurrsSocketEvent.RoomCleared -> {
                        voicePlayer.stop()
                        _uiState.update {
                            it.copy(
                                messages = emptyList(),
                                replyTarget = null,
                                editTarget = null,
                                otherIsTyping = false,
                            )
                        }
                    }
                }
            }
        }
    }

    // ---------- Composer, Optimistic Messaging, Reactions, Edits, Unsend ----------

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
        if (!socketClient.isConnected || activeSession == null) {
            isTypingLocal = false
            return
        }
        if (typing) {
            if (!isTypingLocal) {
                typingDebounceJob = viewModelScope.launch {
                    delay(220L)
                    if (!isTypingLocal && socketClient.isConnected) {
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

        setLocalTyping(false)

        // Handle editing an existing text message
        val editMsg = state.editTarget
        if (editMsg != null) {
            _uiState.update {
                it.copy(
                    draftText = "",
                    editTarget = null,
                    messages = it.messages.map { m ->
                        if (m.id == editMsg.id) m.copy(text = trimmed, edited = true) else m
                    },
                )
            }
            viewModelScope.launch {
                try {
                    val enc = withContext(Dispatchers.Default) {
                        PurrsCrypto.encryptStringParts(
                            PurrsCrypto.encodePlainPayload(trimmed, editMsg.replyTo),
                            session.encryptionKey,
                        )
                    }
                    socketClient.emitEditMessage(editMsg.id, enc.ciphertext, enc.iv) { err ->
                        viewModelScope.launch { showToast(err) }
                    }
                } catch (_: Throwable) {
                    showToast("Unable to save edit")
                }
            }
            return
        }

        // Optimistic UI: append immediately on tap
        val replySnapshot = state.replyTarget
        val tempId = "opt-${UUID.randomUUID()}"
        val optimisticMsg = ChatMessage(
            id = tempId,
            sender = session.activeSender,
            type = "text",
            text = trimmed,
            replyTo = replySnapshot,
            ts = System.currentTimeMillis(),
            isOptimistic = true,
        )

        _uiState.update {
            it.copy(
                draftText = "",
                replyTarget = null,
                messages = it.messages + optimisticMsg,
            )
        }

        viewModelScope.launch {
            try {
                val enc = withContext(Dispatchers.Default) {
                    PurrsCrypto.encryptStringParts(
                        PurrsCrypto.encodePlainPayload(trimmed, replySnapshot),
                        session.encryptionKey,
                    )
                }
                socketClient.emitTextMessage("text", enc.ciphertext, enc.iv) { err ->
                    viewModelScope.launch {
                        rollbackOptimisticMessage(tempId)
                        showToast(err)
                    }
                }
            } catch (_: Throwable) {
                rollbackOptimisticMessage(tempId)
                showToast("Unable to send message")
            }
        }
    }

    fun sendEmojiSticker(emoji: String) {
        val session = activeSession ?: return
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
                socketClient.emitTextMessage("sticker", enc.ciphertext, enc.iv) { err ->
                    viewModelScope.launch {
                        rollbackOptimisticMessage(tempId)
                        showToast(err)
                    }
                }
            } catch (_: Throwable) {
                rollbackOptimisticMessage(tempId)
                showToast("Unable to send sticker")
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
                val type = if (item.label == "gif") "image" else "sticker"
                sendBinaryMediaOptimistically(
                    type = type,
                    plainBytes = bytes,
                    mimeType = item.mimeType,
                    extension = if (item.mimeType.contains("gif")) "gif" else "webp",
                )
            } catch (_: Throwable) {
                showToast("Unable to send saved sticker")
            }
        }
    }

    fun deleteSavedSticker(item: SavedSticker) {
        val session = activeSession ?: return
        viewModelScope.launch {
            runCatching {
                apiClient.deleteCustomSticker(session.roomHash, item.id)
            }
        }
    }

    // ---------- Image / Sticker Picking (512x512 WebP BEFORE Encrypt/Upload) ----------

    fun onImagePicked(uri: Uri?) {
        if (uri == null) return
        _uiState.update { it.copy(pendingImageUri = uri) }
    }

    fun clearPendingImage() {
        _uiState.update { it.copy(pendingImageUri = null) }
    }

    fun sendPendingImage(asSticker: Boolean, saveToStickers: Boolean = false) {
        val session = activeSession ?: return
        val uri = _uiState.value.pendingImageUri ?: return
        _uiState.update { it.copy(pendingImageUri = null, isProcessingImage = true) }

        viewModelScope.launch {
            try {
                // Resize to max 512x512 WebP BEFORE encrypting & uploading to R2
                val processed = ImageProcessor.resizeToWebp(
                    context = app,
                    uri = uri,
                    maxDimension = PurrsConstants.MAX_IMAGE_DIM,
                )
                _uiState.update { it.copy(isProcessingImage = false) }

                if (saveToStickers) {
                    saveWebpAsCustomSticker(session, processed.bytes, processed.mimeType)
                } else {
                    sendBinaryMediaOptimistically(
                        type = if (asSticker) "sticker" else "image",
                        plainBytes = processed.bytes,
                        mimeType = processed.mimeType,
                        extension = "webp",
                    )
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(isProcessingImage = false) }
                showToast(t.message ?: "Unable to process image")
            }
        }
    }

    private suspend fun saveWebpAsCustomSticker(
        session: ActiveSession,
        plainBytes: ByteArray,
        mimeType: String,
    ) {
        val tempId = "opt-sticker-${UUID.randomUUID()}"
        val localFile = mediaRepository.writeOptimisticFile(tempId, plainBytes, "webp")
        val optimisticTile = SavedSticker(
            id = tempId,
            mediaKey = tempId,
            iv = "",
            mimeType = mimeType,
            label = "sticker",
            createdAt = System.currentTimeMillis(),
            isOptimistic = true,
            localMediaPath = localFile.absolutePath,
        )
        _uiState.update { it.copy(savedStickers = listOf(optimisticTile) + it.savedStickers) }

        try {
            val enc = withContext(Dispatchers.Default) {
                PurrsCrypto.encryptBinaryBytes(plainBytes, session.encryptionKey)
            }
            val mediaKey = apiClient.uploadEncryptedMedia(enc.encryptedBytes, session.roomHash)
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
                label = "sticker",
            )
            showToast("Saved to Stickers")
        } catch (t: Throwable) {
            _uiState.update { state ->
                state.copy(savedStickers = state.savedStickers.filterNot { it.id == tempId })
            }
            showToast(t.message ?: "Unable to save sticker")
        }
    }

    private fun sendBinaryMediaOptimistically(
        type: String,
        plainBytes: ByteArray,
        mimeType: String,
        extension: String,
        durationSec: Int? = null,
    ) {
        val session = activeSession ?: return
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
                val mediaKey = apiClient.uploadEncryptedMedia(enc.encryptedBytes, session.roomHash)
                val cachedFile = mediaRepository.cachePlainBytes(mediaKey, plainBytes)

                // Link optimistic bubble to confirmed media_key so reconciliation has zero flicker
                _uiState.update { state ->
                    state.copy(
                        messages = state.messages.map { m ->
                            if (m.id == tempId) {
                                m.copy(
                                    mediaKey = mediaKey,
                                    iv = enc.iv,
                                    localMediaPath = cachedFile.absolutePath,
                                )
                            } else {
                                m
                            }
                        }
                    )
                }

                val metaCiphertext = withContext(Dispatchers.Default) {
                    PurrsCrypto.encodeMediaReplyMetadata(replySnapshot, session.encryptionKey)
                }

                socketClient.emitMediaMessage(
                    type = type,
                    ciphertext = metaCiphertext,
                    iv = enc.iv,
                    mediaKey = mediaKey,
                    mimeType = mimeType,
                    durationSec = durationSec,
                ) { err ->
                    viewModelScope.launch {
                        rollbackOptimisticMessage(tempId)
                        showToast(err)
                    }
                }
            } catch (t: Throwable) {
                rollbackOptimisticMessage(tempId)
                showToast(t.message ?: "Unable to upload media")
            }
        }
    }

    // ---------- Voice Note Recording & Playback ----------

    fun startVoiceRecording() {
        if (activeSession == null || _uiState.value.isRecordingVoice) return
        voicePlayer.stop()
        try {
            voiceRecorder.start(useOpus = false) // AAC in MPEG-4 container (audio/mp4) for universal playback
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
            showToast("Microphone unavailable")
        }
    }

    fun cancelVoiceRecording() {
        recordingTimerJob?.cancel()
        recordingTimerJob = null
        voiceRecorder.cancel()
        _uiState.update { it.copy(isRecordingVoice = false, recordingElapsedSec = 0) }
    }

    fun sendVoiceRecording() {
        recordingTimerJob?.cancel()
        recordingTimerJob = null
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
        voicePlayer.toggleOrPlay(message) { err -> showToast(err) }
    }

    fun seekVoicePlayback(message: ChatMessage, fraction: Float) {
        voicePlayer.seekTo(message, fraction) { err -> showToast(err) }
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

        // Optimistic reaction update
        _uiState.update { state ->
            state.copy(
                messages = state.messages.map { m ->
                    if (m.id == messageId) {
                        val nextMap = m.reactions.toMutableMap()
                        if (nextReaction == null) {
                            nextMap.remove(session.activeSender)
                        } else {
                            nextMap[session.activeSender] = nextReaction
                        }
                        m.copy(reactions = nextMap)
                    } else {
                        m
                    }
                }
            )
        }
        socketClient.emitReactionUpdate(messageId, nextReaction)
    }

    fun unsendMessage(messageId: String) {
        if (_uiState.value.editTarget?.id == messageId) cancelEditMessage()
        if (_uiState.value.replyTarget?.id == messageId) clearReplyTarget()

        socketClient.emitUnsendMessage(messageId) { err ->
            viewModelScope.launch {
                if (err != null) {
                    showToast("Unable to unsend")
                } else {
                    showToast("Message unsent")
                }
            }
        }
    }

    fun sendPurrNudge() {
        val session = activeSession ?: return
        _uiState.update { it.copy(purrShakeNonce = it.purrShakeNonce + 1) }
        if (socketClient.isConnected) {
            socketClient.emitPurrShake(session.activeSender)
        }
        showToast("Purr sent")
    }

    fun openLightbox(message: ChatMessage) {
        _uiState.update {
            it.copy(
                lightboxMedia = LightboxMedia(
                    mediaKey = message.mediaKey,
                    iv = message.iv,
                    mimeType = message.mimeType,
                    localMediaPath = message.localMediaPath,
                )
            )
        }
    }

    fun closeLightbox() {
        _uiState.update { it.copy(lightboxMedia = null) }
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

    // ---------- Internal Helpers ----------

    private fun markRoomAsSeen() {
        if (!isAppForeground || !socketClient.isConnected || activeSession == null) return
        val latestTs = _uiState.value.messages
            .filterNot { it.isOptimistic }
            .maxOfOrNull { it.ts } ?: return
        if (latestTs > 0L) {
            socketClient.emitSeen(latestTs)
        }
    }

    private fun rollbackOptimisticMessage(tempId: String) {
        _uiState.update { state ->
            state.copy(messages = state.messages.filterNot { it.id == tempId })
        }
    }

    fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message) }
        toastJob = viewModelScope.launch {
            delay(1800L)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        recordingTimerJob?.cancel()
        voiceRecorder.cancel()
        voicePlayer.release()
        socketClient.disconnect()
    }
}
