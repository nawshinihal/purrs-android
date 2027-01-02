package com.purrs.app.data

import io.socket.client.Ack
import io.socket.client.IO
import io.socket.client.Socket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.min

sealed interface PurrsSocketEvent {
    data object TransportConnected : PurrsSocketEvent
    data class Disconnected(val reason: String) : PurrsSocketEvent
    data class ConnectError(val message: String) : PurrsSocketEvent
    data class JoinedRoom(
        val roomId: String,
        val online: Map<String, Boolean>,
        val onlineMembers: List<String>,
        val lastSeen: Map<String, Long>,
        val isGroup: Boolean = false,
        val groupName: String = "",
        val creatorId: String = "",
        val adminId: String = "",
        val isAdmin: Boolean? = null,
        val members: List<GroupMember> = emptyList(),
    ) : PurrsSocketEvent
    data class JoinFailed(
        val message: String,
        val attempt: Int = 1,
        val silent: Boolean = false,
    ) : PurrsSocketEvent
    data class ProtocolError(val message: String) : PurrsSocketEvent
    data class PresenceUpdate(
        val online: Map<String, Boolean>,
        val onlineMembers: List<String>,
        val lastSeen: Map<String, Long>,
    ) : PurrsSocketEvent
    data class Typing(val sender: String, val isTyping: Boolean) : PurrsSocketEvent
    data class Seen(val sender: String, val ts: Long) : PurrsSocketEvent
    data class PurrShake(val by: String) : PurrsSocketEvent
    data class MessageReceived(val raw: JSONObject) : PurrsSocketEvent
    data class MessageEdited(val raw: JSONObject) : PurrsSocketEvent
    data class MessageUnsent(val id: String) : PurrsSocketEvent
    data class ReactionUpdated(val id: String, val reactions: Map<String, String>) : PurrsSocketEvent
    data class GameUpdated(val id: String, val gameState: JSONObject?) : PurrsSocketEvent
    data class StickerCreated(val raw: JSONObject) : PurrsSocketEvent
    data class StickerDeleted(val id: String) : PurrsSocketEvent
    data class MoodUpdated(val moods: JSONObject?) : PurrsSocketEvent
    data class NicknameUpdated(val nicknames: JSONObject?) : PurrsSocketEvent
    data class NoteCreated(val raw: JSONObject) : PurrsSocketEvent
    data class NoteDeleted(val id: String) : PurrsSocketEvent
    data class GroupUpdated(
        val roomId: String = "",
        val isGroup: Boolean,
        val groupName: String,
        val creatorId: String,
        val adminId: String = "",
        val adminIds: List<String> = emptyList(),
        val isAdmin: Boolean? = null,
        val members: List<GroupMember>,
    ) : PurrsSocketEvent
    data class GroupMemberAdded(
        val roomId: String = "",
        val memberId: String,
        val memberName: String,
        val adminId: String = "",
        val members: List<GroupMember>,
    ) : PurrsSocketEvent
    data class GroupMemberRemoved(
        val roomId: String = "",
        val memberId: String,
        val memberName: String,
        val adminId: String = "",
        val members: List<GroupMember>,
    ) : PurrsSocketEvent
    data class GroupMemberLeft(
        val roomId: String = "",
        val memberId: String,
        val memberName: String,
        val adminId: String = "",
        val members: List<GroupMember>,
    ) : PurrsSocketEvent
    data class GroupRemoved(
        val roomId: String = "",
        val groupName: String,
        val reason: String,
    ) : PurrsSocketEvent
    data class GroupDeleted(
        val roomId: String = "",
        val groupName: String,
        val reason: String,
    ) : PurrsSocketEvent
    data object RoomCleared : PurrsSocketEvent
}

class PurrsSocketClient(
    private val baseUrl: String,
    private val okHttpClient: OkHttpClient,
) {
    private val scheduler = Executors.newSingleThreadScheduledExecutor()

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var activeCodeHash: String? = null

    @Volatile
    private var activeSender: String = "me"

    @Volatile
    private var activeUserId: String = ""

    @Volatile
    var feedToken: String? = null

    fun setAuthToken(token: String?) {
        feedToken = token?.trim()?.takeIf { it.isNotEmpty() }
    }

    @Volatile
    var isRoomJoined: Boolean = false
        private set

    @Volatile
    private var joinRetryTask: ScheduledFuture<*>? = null

    @Volatile
    private var activeJoinTimeoutTask: ScheduledFuture<*>? = null

    @Volatile
    private var joinAttemptCount: Int = 0

    private val _events = MutableSharedFlow<PurrsSocketEvent>(extraBufferCapacity = 128)
    val events: SharedFlow<PurrsSocketEvent> = _events.asSharedFlow()

    val isConnected: Boolean
        get() = socket?.connected() == true

    val isReadyForRoom: Boolean
        get() = isConnected && isRoomJoined

    fun connect(codeHash: String, sender: String, userId: String = "") {
        disconnect()
        activeCodeHash = codeHash
        activeSender = sender
        activeUserId = userId.ifEmpty { sender }
        isRoomJoined = false
        joinAttemptCount = 0

        val options = IO.Options().apply {
            path = "/socket.io"
            transports = arrayOf("websocket", "polling")
            forceNew = true
            multiplex = false
            reconnection = true
            reconnectionAttempts = Int.MAX_VALUE
            reconnectionDelay = 1000L
            reconnectionDelayMax = 5000L
            timeout = 20_000L
            callFactory = okHttpClient
            webSocketFactory = okHttpClient
            val tok = feedToken?.trim()?.takeIf { it.isNotEmpty() }
            if (tok != null) {
                auth = mapOf("token" to tok)
            }
        }

        val s = IO.socket(baseUrl, options)
        socket = s

        s.on(Socket.EVENT_CONNECT) {
            isRoomJoined = false
            joinAttemptCount = 0
            _events.tryEmit(PurrsSocketEvent.TransportConnected)
            emitJoinRoom(s, attempt = 1)
        }

        s.on(Socket.EVENT_DISCONNECT) { args ->
            isRoomJoined = false
            joinAttemptCount = 0
            cancelJoinTimers()
            val reason = args.firstOrNull()?.toString() ?: "disconnected"
            _events.tryEmit(PurrsSocketEvent.Disconnected(reason))
        }

        s.on(Socket.EVENT_CONNECT_ERROR) { args ->
            isRoomJoined = false
            val err = args.firstOrNull()?.let { arg ->
                when (arg) {
                    is Throwable -> arg.message ?: arg.javaClass.simpleName
                    is JSONObject -> arg.optString("message", arg.toString())
                    else -> arg.toString()
                }
            } ?: "Connection error"
            _events.tryEmit(PurrsSocketEvent.ConnectError(err))
        }

        s.on("presence_update") { args ->
            val obj = args.firstJsonObject() ?: return@on
            val onlineMap = parseOnlineMap(obj.optJSONObject("online"))
            _events.tryEmit(
                PurrsSocketEvent.PresenceUpdate(
                    online = onlineMap,
                    onlineMembers = parseOnlineMembers(obj, onlineMap),
                    lastSeen = parseLastSeenMap(obj.optJSONObject("last_seen")),
                )
            )
        }

        s.on("typing") { args ->
            val obj = args.firstJsonObject() ?: return@on
            _events.tryEmit(
                PurrsSocketEvent.Typing(
                    sender = obj.optString("sender", ""),
                    isTyping = obj.optBoolean("isTyping", false),
                )
            )
        }

        s.on("seen") { args ->
            val obj = args.firstJsonObject() ?: return@on
            _events.tryEmit(
                PurrsSocketEvent.Seen(
                    sender = obj.optString("sender", ""),
                    ts = obj.optLong("ts", 0L),
                )
            )
        }

        s.on("purr_shake") { args ->
            val obj = args.firstJsonObject() ?: return@on
            val by = obj.optString("by", "").ifEmpty { obj.optString("sender", "") }
            if (by.isNotEmpty()) {
                _events.tryEmit(PurrsSocketEvent.PurrShake(by))
            }
        }

        s.on("send_message") { args ->
            val obj = args.firstJsonObject()
            if (obj == null) {
                _events.tryEmit(PurrsSocketEvent.ProtocolError("Malformed send_message event from server"))
                return@on
            }
            _events.tryEmit(PurrsSocketEvent.MessageReceived(obj))
        }

        s.on("edit_message") { args ->
            val obj = args.firstJsonObject() ?: return@on
            _events.tryEmit(PurrsSocketEvent.MessageEdited(obj))
        }

        s.on("unsend_message") { args ->
            val obj = args.firstJsonObject() ?: return@on
            val id = obj.optString("id", "")
            if (id.isNotEmpty()) {
                _events.tryEmit(PurrsSocketEvent.MessageUnsent(id))
            }
        }

        s.on("reaction_update") { args ->
            val obj = args.firstJsonObject() ?: return@on
            val id = obj.optString("id", "")
            if (id.isNotEmpty()) {
                val map = mutableMapOf<String, String>()
                val r = obj.optJSONObject("reactions")
                if (r != null) {
                    val it = r.keys()
                    while (it.hasNext()) {
                        val k = it.next()
                        val v = r.optString(k, "")
                        if (v.isNotEmpty() && !r.isNull(k)) map[k] = v
                    }
                }
                _events.tryEmit(PurrsSocketEvent.ReactionUpdated(id, map))
            }
        }

        s.on("game_update") { args ->
            val obj = args.firstJsonObject() ?: return@on
            val id = obj.optString("id", "")
            if (id.isNotEmpty()) {
                _events.tryEmit(PurrsSocketEvent.GameUpdated(id, obj.optJSONObject("game_state")))
            }
        }

        s.on("sticker_created") { args ->
            val obj = args.firstJsonObject() ?: return@on
            _events.tryEmit(PurrsSocketEvent.StickerCreated(obj))
        }

        s.on("sticker_deleted") { args ->
            val obj = args.firstJsonObject() ?: return@on
            val id = obj.optString("id", "")
            if (id.isNotEmpty()) {
                _events.tryEmit(PurrsSocketEvent.StickerDeleted(id))
            }
        }

        s.on("mood_updated") { args ->
            val obj = args.firstJsonObject()
            _events.tryEmit(PurrsSocketEvent.MoodUpdated(obj?.optJSONObject("moods")))
        }

        s.on("nickname_updated") { args ->
            try {
                val obj = args.firstJsonObject()
                _events.tryEmit(PurrsSocketEvent.NicknameUpdated(obj?.optJSONObject("nicknames")))
            } catch (_: Throwable) {
            }
        }

        s.on("note_created") { args ->
            val obj = args.firstJsonObject() ?: return@on
            _events.tryEmit(PurrsSocketEvent.NoteCreated(obj))
        }

        s.on("note_deleted") { args ->
            val obj = args.firstJsonObject() ?: return@on
            val id = obj.optString("id", "")
            if (id.isNotEmpty()) {
                _events.tryEmit(PurrsSocketEvent.NoteDeleted(id))
            }
        }

        s.on("group_updated") { args ->
            try {
                val obj = args.firstJsonObject() ?: return@on
                val adminId = obj.optSafeString("admin_id", "adminId", "creator_id", "creatorId", "created_by", "createdBy")
                val creatorId = obj.optSafeString("creator_id", "creatorId", "created_by", "createdBy").ifEmpty { adminId }
                _events.tryEmit(
                    PurrsSocketEvent.GroupUpdated(
                        roomId = obj.optSafeString("room_id", "roomId"),
                        isGroup = obj.optBoolean("is_group", obj.optBoolean("isGroup", false)),
                        groupName = obj.optSafeString("group_name", "groupName"),
                        creatorId = creatorId,
                        adminId = adminId,
                        adminIds = PurrsApiClient.parseAdminIds(obj.optJSONArray("admin_ids") ?: obj.optJSONArray("adminIds")),
                        isAdmin = obj.optNullableBoolean("is_admin", "isAdmin"),
                        members = PurrsApiClient.parseGroupMembers(obj.optJSONArray("members")),
                    )
                )
            } catch (_: Throwable) {
                // Ignore malformed group_updated event
            }
        }

        s.on("group_member_added") { args ->
            try {
                val obj = args.firstJsonObject() ?: return@on
                val adminId = obj.optSafeString("admin_id", "adminId", "creator_id", "creatorId")
                _events.tryEmit(
                    PurrsSocketEvent.GroupMemberAdded(
                        roomId = obj.optSafeString("room_id", "roomId"),
                        memberId = obj.optSafeString("memberId", "member_id"),
                        memberName = obj.optSafeString("memberName", "member_name"),
                        adminId = adminId,
                        members = PurrsApiClient.parseGroupMembers(obj.optJSONArray("members")),
                    )
                )
            } catch (_: Throwable) {
                // Ignore malformed group_member_added event
            }
        }

        s.on("group_member_removed") { args ->
            try {
                val obj = args.firstJsonObject() ?: return@on
                val adminId = obj.optSafeString("admin_id", "adminId", "creator_id", "creatorId")
                _events.tryEmit(
                    PurrsSocketEvent.GroupMemberRemoved(
                        roomId = obj.optSafeString("room_id", "roomId"),
                        memberId = obj.optSafeString("memberId", "member_id"),
                        memberName = obj.optSafeString("memberName", "member_name"),
                        adminId = adminId,
                        members = PurrsApiClient.parseGroupMembers(obj.optJSONArray("members")),
                    )
                )
            } catch (_: Throwable) {
                // Ignore malformed group_member_removed event
            }
        }

        s.on("group_member_left") { args ->
            try {
                val obj = args.firstJsonObject() ?: return@on
                val adminId = obj.optSafeString("admin_id", "adminId", "creator_id", "creatorId")
                _events.tryEmit(
                    PurrsSocketEvent.GroupMemberLeft(
                        roomId = obj.optSafeString("room_id", "roomId"),
                        memberId = obj.optSafeString("memberId", "member_id"),
                        memberName = obj.optSafeString("memberName", "member_name"),
                        adminId = adminId,
                        members = PurrsApiClient.parseGroupMembers(obj.optJSONArray("members")),
                    )
                )
            } catch (_: Throwable) {
                // Ignore malformed group_member_left event
            }
        }

        s.on("group_removed") { args ->
            try {
                val obj = args.firstJsonObject()
                isRoomJoined = false
                cancelJoinTimers()
                _events.tryEmit(
                    PurrsSocketEvent.GroupRemoved(
                        roomId = obj?.optSafeString("room_id", "roomId").orEmpty(),
                        groupName = obj?.optSafeString("groupName", "group_name").orEmpty(),
                        reason = obj?.optSafeString("reason").orEmpty()
                            .ifEmpty { "You were removed from this group." },
                    )
                )
            } catch (_: Throwable) {
                // Ignore malformed group_removed event
            }
        }

        s.on("group_deleted") { args ->
            try {
                val obj = args.firstJsonObject()
                isRoomJoined = false
                cancelJoinTimers()
                _events.tryEmit(
                    PurrsSocketEvent.GroupDeleted(
                        roomId = obj?.optSafeString("room_id", "roomId").orEmpty(),
                        groupName = obj?.optSafeString("groupName", "group_name").orEmpty(),
                        reason = obj?.optSafeString("reason").orEmpty()
                            .ifEmpty { "This group was deleted by the admin." },
                    )
                )
            } catch (_: Throwable) {
                // Ignore malformed group_deleted event
            }
        }

        s.on("room_cleared") {
            _events.tryEmit(PurrsSocketEvent.RoomCleared)
        }

        s.connect()
    }

    fun ensureConnected(codeHash: String, sender: String, userId: String = "") {
        val current = socket
        val effectiveUid = userId.ifEmpty { sender }
        if (current == null || activeCodeHash != codeHash || activeSender != sender || activeUserId != effectiveUid) {
            connect(codeHash, sender, effectiveUid)
            return
        }
        if (!current.connected()) {
            isRoomJoined = false
            current.connect()
        } else if (!isRoomJoined && activeJoinTimeoutTask == null && joinRetryTask == null) {
            emitJoinRoom(current, attempt = 1)
        }
    }

    private fun emitJoinRoom(targetSocket: Socket, attempt: Int) {
        cancelJoinTimers()
        val hash = activeCodeHash ?: return
        if (socket !== targetSocket || !targetSocket.connected()) return

        joinAttemptCount = attempt
        val payload = JSONObject()
            .put("codeHash", hash)
            .put("roomId", hash)
            .put("sender", activeSender)
            .put("memberName", activeSender)
            .put("userId", activeUserId.ifEmpty { activeSender })
            .put("requireExisting", true)
            .apply {
                val tok = feedToken?.trim()?.takeIf { it.isNotEmpty() }
                if (tok != null) put("token", tok)
            }

        var handled = false
        val timeoutFuture = scheduler.schedule({
            if (!handled && socket === targetSocket && targetSocket.connected() && !isRoomJoined) {
                handled = true
                activeJoinTimeoutTask = null
                handleJoinFailure(
                    targetSocket = targetSocket,
                    attempt = attempt,
                    reason = "Room join timed out — retrying…",
                )
            }
        }, JOIN_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        activeJoinTimeoutTask = timeoutFuture

        targetSocket.emit("join_room", arrayOf<Any>(payload), Ack { args ->
            if (handled) return@Ack
            handled = true
            timeoutFuture.cancel(false)
            if (activeJoinTimeoutTask === timeoutFuture) {
                activeJoinTimeoutTask = null
            }

            if (socket !== targetSocket) return@Ack
            val res = args.firstJsonObject()
            val err = res?.extractError()
            if (res == null || err != null || (res.has("ok") && !res.optBoolean("ok", false))) {
                isRoomJoined = false
                val code = res?.optString("code", "") ?: ""
                if (code == "BANNED") {
                    cancelJoinTimers()
                    _events.tryEmit(
                        PurrsSocketEvent.GroupRemoved(
                            groupName = "",
                            reason = err ?: "You have been removed from this group.",
                        )
                    )
                    return@Ack
                }
                if (code == "GROUP_NOT_FOUND") {
                    cancelJoinTimers()
                    _events.tryEmit(
                        PurrsSocketEvent.GroupDeleted(
                            groupName = "",
                            reason = err ?: "This group no longer exists.",
                        )
                    )
                    return@Ack
                }
                handleJoinFailure(
                    targetSocket = targetSocket,
                    attempt = attempt,
                    reason = err ?: "Unable to join room",
                )
                return@Ack
            }

            isRoomJoined = true
            joinAttemptCount = 0
            cancelJoinTimers()
            val onlineMap = parseOnlineMap(res.optJSONObject("online"))
            val adminId = res.optSafeString("admin_id", "adminId", "creator_id", "creatorId", "created_by", "createdBy")
            val creatorId = res.optSafeString("creator_id", "creatorId", "created_by", "createdBy").ifEmpty { adminId }
            _events.tryEmit(
                PurrsSocketEvent.JoinedRoom(
                    roomId = res.optSafeString("room_id", "roomId"),
                    online = onlineMap,
                    onlineMembers = parseOnlineMembers(res, onlineMap),
                    lastSeen = parseLastSeenMap(res.optJSONObject("last_seen")),
                    isGroup = res.optBoolean("is_group", res.optBoolean("isGroup", false)),
                    groupName = res.optSafeString("group_name", "groupName"),
                    creatorId = creatorId,
                    adminId = adminId,
                    isAdmin = res.optNullableBoolean("is_admin", "isAdmin"),
                    members = PurrsApiClient.parseGroupMembers(res.optJSONArray("members")),
                )
            )
        })
    }

    private fun handleJoinFailure(targetSocket: Socket, attempt: Int, reason: String) {
        val isSilent = attempt <= SILENT_JOIN_RETRY_ATTEMPTS
        _events.tryEmit(
            PurrsSocketEvent.JoinFailed(
                message = reason,
                attempt = attempt,
                silent = isSilent,
            )
        )
        scheduleJoinRetry(targetSocket, nextAttempt = attempt + 1)
    }

    private fun scheduleJoinRetry(targetSocket: Socket, nextAttempt: Int) {
        cancelJoinTimers()
        val shift = (nextAttempt - 2).coerceIn(0, 4)
        val delayMs = min(JOIN_RETRY_MAX_DELAY_MS, JOIN_RETRY_BASE_DELAY_MS shl shift)
        joinRetryTask = scheduler.schedule({
            joinRetryTask = null
            if (socket === targetSocket && targetSocket.connected() && !isRoomJoined) {
                emitJoinRoom(targetSocket, attempt = nextAttempt)
            }
        }, delayMs, TimeUnit.MILLISECONDS)
    }

    private fun cancelJoinTimers() {
        joinRetryTask?.cancel(false)
        joinRetryTask = null
        activeJoinTimeoutTask?.cancel(false)
        activeJoinTimeoutTask = null
    }

    suspend fun emitTextMessage(
        type: String,
        ciphertext: String,
        iv: String,
    ): Result<JSONObject> {
        val payload = JSONObject()
            .put("type", type)
            .put("ciphertext", ciphertext)
            .put("iv", iv)
        return emitWithAck("send_message", payload).mapCatching { res ->
            res.optJSONObject("message")
                ?: throw IOException("Server did not confirm saved message.")
        }
    }

    suspend fun emitMediaMessage(
        type: String,
        ciphertext: String,
        iv: String,
        mediaKey: String,
        mimeType: String,
        durationSec: Int? = null,
    ): Result<JSONObject> {
        val payload = JSONObject()
            .put("type", type)
            .put("ciphertext", ciphertext)
            .put("iv", iv)
            .put("media_key", mediaKey)
            .put("mime_type", mimeType)
            .put("duration", durationSec ?: JSONObject.NULL)
        return emitWithAck("send_message", payload).mapCatching { res ->
            res.optJSONObject("message")
                ?: throw IOException("Server did not confirm saved media message.")
        }
    }

    suspend fun emitGameMessage(
        ciphertext: String,
        iv: String,
        game: String,
        gameState: JSONObject,
    ): Result<JSONObject> {
        val payload = JSONObject()
            .put("type", "game")
            .put("ciphertext", ciphertext)
            .put("iv", iv)
            .put("game", game)
            .put("game_state", gameState)
        return emitWithAck("send_message", payload).mapCatching { res ->
            res.optJSONObject("message")
                ?: throw IOException("Server did not confirm saved game.")
        }
    }

    fun emitGameUpdate(id: String, state: JSONObject): Boolean {
        val s = socket ?: return false
        if (!s.connected() || !isRoomJoined) return false
        val payload = JSONObject()
            .put("id", id)
            .put("state", state)
        s.emit("game_update", payload)
        return true
    }

    suspend fun emitEditMessage(
        id: String,
        ciphertext: String,
        iv: String,
    ): Result<Unit> {
        val payload = JSONObject()
            .put("id", id)
            .put("ciphertext", ciphertext)
            .put("iv", iv)
        return emitWithAck("edit_message", payload).map { Unit }
    }

    suspend fun emitUnsendMessage(id: String): Result<Unit> {
        val payload = JSONObject().put("id", id)
        return emitWithAck("unsend_message", payload).map { Unit }
    }

    fun emitReactionUpdate(id: String, reaction: String?): Boolean {
        val s = socket ?: return false
        if (!s.connected() || !isRoomJoined) return false
        val payload = JSONObject()
            .put("id", id)
            .put("reaction", reaction ?: JSONObject.NULL)
        s.emit("reaction_update", payload)
        return true
    }

    fun emitTyping(isTyping: Boolean) {
        val s = socket ?: return
        if (!s.connected() || !isRoomJoined) return
        s.emit("typing", JSONObject().put("isTyping", isTyping))
    }

    fun emitSeen(ts: Long) {
        val s = socket ?: return
        if (ts <= 0L || !s.connected() || !isRoomJoined) return
        s.emit("seen", JSONObject().put("ts", ts))
    }

    suspend fun emitLeaveGroup(): Result<Unit> {
        return emitWithAck("leave_group", JSONObject()).map { Unit }
    }

    fun emitPurrShake(sender: String): Boolean {
        val s = socket ?: return false
        if (!s.connected() || !isRoomJoined) return false
        s.emit("purr_shake", JSONObject().put("sender", sender))
        return true
    }

    private suspend fun emitWithAck(
        event: String,
        payload: JSONObject,
        timeoutMs: Long = ACK_TIMEOUT_MS,
    ): Result<JSONObject> {
        val s = socket
            ?: return Result.failure(IOException("Not connected to Purrs server."))
        if (!s.connected()) {
            return Result.failure(IOException("Connection offline — waiting to reconnect."))
        }
        if (!isRoomJoined) {
            return Result.failure(IOException("Not joined to room yet — please wait a moment."))
        }

        return try {
            val res = withTimeout(timeoutMs) {
                suspendCancellableCoroutine<JSONObject> { cont ->
                    s.emit(event, arrayOf<Any>(payload), Ack { args ->
                        if (!cont.isActive) return@Ack
                        val obj = args.firstJsonObject()
                        if (obj == null) {
                            cont.resume(JSONObject().put("error", "Empty server acknowledgment."))
                        } else {
                            cont.resume(obj)
                        }
                    })
                }
            }
            val err = res.extractError()
            if (err != null) {
                Result.failure(IOException(err))
            } else if (res.has("ok") && !res.optBoolean("ok", false)) {
                Result.failure(IOException("Server rejected $event."))
            } else {
                Result.success(res)
            }
        } catch (_: TimeoutCancellationException) {
            Result.failure(IOException("Server did not acknowledge message (timed out)."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IOException(e.message ?: "Socket emit failed."))
        }
    }

    fun disconnect() {
        cancelJoinTimers()
        isRoomJoined = false
        joinAttemptCount = 0
        socket?.let {
            it.off()
            it.disconnect()
            it.close()
        }
        socket = null
        activeCodeHash = null
    }

    private fun Array<out Any?>.firstJsonObject(): JSONObject? {
        val first = firstOrNull() ?: return null
        return when (first) {
            is JSONObject -> first
            is String -> runCatching { JSONObject(first) }.getOrNull()
            else -> null
        }
    }

    private fun JSONObject.extractError(): String? {
        if (!has("error") || isNull("error")) return null
        return optString("error", "").takeIf { it.isNotEmpty() }
    }

    private fun JSONObject.optSafeString(vararg keys: String): String {
        for (key in keys) {
            if (has(key) && !isNull(key)) {
                val value = optString(key, "").trim()
                if (value.isNotEmpty()) return value
            }
        }
        return ""
    }

    private fun JSONObject.optNullableBoolean(vararg keys: String): Boolean? {
        for (key in keys) {
            if (has(key) && !isNull(key)) {
                return optBoolean(key, false)
            }
        }
        return null
    }

    private fun parseOnlineMap(obj: JSONObject?): Map<String, Boolean> {
        if (obj == null) return emptyMap()
        val result = mutableMapOf<String, Boolean>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            result[k] = obj.optBoolean(k, false)
        }
        return result
    }

    private fun parseOnlineMembers(obj: JSONObject, onlineMap: Map<String, Boolean>): List<String> {
        val arr = obj.optJSONArray("online_members")
        if (arr != null) {
            val list = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val name = arr.optString(i, "").trim()
                if (name.isNotEmpty() && !list.contains(name)) list.add(name)
            }
            return list
        }
        return onlineMap.filterValues { it }.keys.toList()
    }

    private fun parseLastSeenMap(obj: JSONObject?): Map<String, Long> {
        if (obj == null) return emptyMap()
        val result = mutableMapOf<String, Long>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            result[k] = obj.optLong(k, 0L)
        }
        return result
    }

    companion object {
        private const val JOIN_TIMEOUT_MS = 15_000L
        private const val ACK_TIMEOUT_MS = 15_000L
        private const val SILENT_JOIN_RETRY_ATTEMPTS = 2
        private const val JOIN_RETRY_BASE_DELAY_MS = 1_500L
        private const val JOIN_RETRY_MAX_DELAY_MS = 15_000L
    }
}
