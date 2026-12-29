package com.purrs.app.data

import io.socket.client.Ack
import io.socket.client.IO
import io.socket.client.Socket
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import okhttp3.OkHttpClient
import org.json.JSONObject

sealed interface PurrsSocketEvent {
    data object Connected : PurrsSocketEvent
    data object Disconnected : PurrsSocketEvent
    data class JoinedRoom(
        val roomId: String,
        val online: Map<String, Boolean>,
        val lastSeen: Map<String, Long>,
    ) : PurrsSocketEvent
    data class PresenceUpdate(
        val online: Map<String, Boolean>,
        val lastSeen: Map<String, Long>,
    ) : PurrsSocketEvent
    data class Typing(val sender: String, val isTyping: Boolean) : PurrsSocketEvent
    data class Seen(val sender: String, val ts: Long) : PurrsSocketEvent
    data class PurrShake(val by: String) : PurrsSocketEvent
    data class MessageReceived(val raw: JSONObject) : PurrsSocketEvent
    data class MessageEdited(val raw: JSONObject) : PurrsSocketEvent
    data class MessageUnsent(val id: String) : PurrsSocketEvent
    data class ReactionUpdated(val id: String, val reactions: Map<String, String>) : PurrsSocketEvent
    data class StickerCreated(val raw: JSONObject) : PurrsSocketEvent
    data class StickerDeleted(val id: String) : PurrsSocketEvent
    data object RoomCleared : PurrsSocketEvent
}

class PurrsSocketClient(
    private val baseUrl: String,
    private val okHttpClient: OkHttpClient,
) {
    private var socket: Socket? = null
    private var activeCodeHash: String? = null
    private var activeSender: String = "me"

    private val _events = MutableSharedFlow<PurrsSocketEvent>(extraBufferCapacity = 128)
    val events: SharedFlow<PurrsSocketEvent> = _events.asSharedFlow()

    val isConnected: Boolean
        get() = socket?.connected() == true

    fun connect(codeHash: String, sender: String) {
        disconnect()
        activeCodeHash = codeHash
        activeSender = sender

        val options = IO.Options().apply {
            transports = arrayOf("websocket", "polling")
            reconnection = true
            reconnectionAttempts = Int.MAX_VALUE
            reconnectionDelay = 1000L
            reconnectionDelayMax = 5000L
            callFactory = okHttpClient
            webSocketFactory = okHttpClient
        }

        val s = IO.socket(baseUrl, options)
        socket = s

        s.on(Socket.EVENT_CONNECT) {
            _events.tryEmit(PurrsSocketEvent.Connected)
            emitJoinRoom()
        }

        s.on(Socket.EVENT_DISCONNECT) {
            _events.tryEmit(PurrsSocketEvent.Disconnected)
        }

        s.on("presence_update") { args ->
            val obj = args.firstJsonObject() ?: return@on
            _events.tryEmit(
                PurrsSocketEvent.PresenceUpdate(
                    online = parseOnlineMap(obj.optJSONObject("online")),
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
            val by = obj.optString("by", "")
            if (by.isNotEmpty()) {
                _events.tryEmit(PurrsSocketEvent.PurrShake(by))
            }
        }

        s.on("send_message") { args ->
            val obj = args.firstJsonObject() ?: return@on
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

        s.on("room_cleared") {
            _events.tryEmit(PurrsSocketEvent.RoomCleared)
        }

        s.connect()
    }

    private fun emitJoinRoom() {
        val hash = activeCodeHash ?: return
        val payload = JSONObject()
            .put("codeHash", hash)
            .put("sender", activeSender)

        socket?.emit("join_room", payload, Ack { args ->
            val res = args.firstJsonObject() ?: return@Ack
            if (res.has("error") && !res.isNull("error")) return@Ack
            _events.tryEmit(
                PurrsSocketEvent.JoinedRoom(
                    roomId = res.optString("room_id", ""),
                    online = parseOnlineMap(res.optJSONObject("online")),
                    lastSeen = parseLastSeenMap(res.optJSONObject("last_seen")),
                )
            )
        })
    }

    fun emitTextMessage(
        type: String,
        ciphertext: String,
        iv: String,
        onAckError: (String) -> Unit = {},
    ) {
        val payload = JSONObject()
            .put("type", type)
            .put("ciphertext", ciphertext)
            .put("iv", iv)
        socket?.emit("send_message", payload, Ack { args ->
            val res = args.firstJsonObject()
            val err = res?.optString("error", "")
            if (!err.isNullOrEmpty() && !res.isNull("error")) {
                onAckError(err)
            }
        })
    }

    fun emitMediaMessage(
        type: String,
        ciphertext: String,
        iv: String,
        mediaKey: String,
        mimeType: String,
        durationSec: Int? = null,
        onAckError: (String) -> Unit = {},
    ) {
        val payload = JSONObject()
            .put("type", type)
            .put("ciphertext", ciphertext)
            .put("iv", iv)
            .put("media_key", mediaKey)
            .put("mime_type", mimeType)
            .put("duration", durationSec ?: JSONObject.NULL)

        socket?.emit("send_message", payload, Ack { args ->
            val res = args.firstJsonObject()
            val err = res?.optString("error", "")
            if (!err.isNullOrEmpty() && !res.isNull("error")) {
                onAckError(err)
            }
        })
    }

    fun emitEditMessage(
        id: String,
        ciphertext: String,
        iv: String,
        onAckError: (String) -> Unit = {},
    ) {
        val payload = JSONObject()
            .put("id", id)
            .put("ciphertext", ciphertext)
            .put("iv", iv)

        socket?.emit("edit_message", payload, Ack { args ->
            val res = args.firstJsonObject()
            val err = res?.optString("error", "")
            if (!err.isNullOrEmpty() && !res.isNull("error")) {
                onAckError(err)
            }
        })
    }

    fun emitUnsendMessage(id: String, onAck: (error: String?) -> Unit = {}) {
        val payload = JSONObject().put("id", id)
        socket?.emit("unsend_message", payload, Ack { args ->
            val res = args.firstJsonObject()
            val err = res?.optString("error", "")?.takeIf { it.isNotEmpty() && !res.isNull("error") }
            onAck(err)
        })
    }

    fun emitReactionUpdate(id: String, reaction: String?) {
        val payload = JSONObject()
            .put("id", id)
            .put("reaction", reaction ?: JSONObject.NULL)
        socket?.emit("reaction_update", payload)
    }

    fun emitTyping(isTyping: Boolean) {
        socket?.emit("typing", JSONObject().put("isTyping", isTyping))
    }

    fun emitSeen(ts: Long) {
        if (ts <= 0L) return
        socket?.emit("seen", JSONObject().put("ts", ts))
    }

    fun emitPurrShake(sender: String) {
        socket?.emit("purr_shake", JSONObject().put("sender", sender))
    }

    fun disconnect() {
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
}
