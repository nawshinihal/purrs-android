package com.purrs.app.data

import com.purrs.app.crypto.PurrsCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import javax.crypto.SecretKey

class PurrsApiClient(
    private val baseUrl: String,
    private val httpClient: OkHttpClient,
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val octetMediaType = "application/octet-stream".toMediaType()

    suspend fun openRoom(
        codeHash: String,
        encryptionKey: SecretKey,
        activeSender: String,
    ): RoomSnapshot = withContext(Dispatchers.IO) {
        val body = JSONObject().put("codeHash", codeHash).toString()
        val req = Request.Builder()
            .url("$baseUrl/api/rooms/open")
            .header("x-room-hash", codeHash)
            .header("Cache-Control", "no-store")
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                throw IOException(json.optString("error", "Unable to open room (${res.code})"))
            }

            val room = json.optJSONObject("room") ?: JSONObject()
            val other = PurrsConstants.otherSender(activeSender)
            val receipts = room.optJSONObject("receipts")
            val online = room.optJSONObject("online")
            val lastSeen = room.optJSONObject("last_seen")

            val rawMessages = json.optJSONArray("messages")
            val messages = ArrayList<ChatMessage>(rawMessages?.length() ?: 0)
            if (rawMessages != null) {
                for (i in 0 until rawMessages.length()) {
                    val item = rawMessages.optJSONObject(i) ?: continue
                    messages.add(decodeServerMessage(item, encryptionKey))
                }
            }

            val rawStickers = json.optJSONArray("stickers")
            val stickers = ArrayList<SavedSticker>(rawStickers?.length() ?: 0)
            if (rawStickers != null) {
                for (i in 0 until rawStickers.length()) {
                    val s = rawStickers.optJSONObject(i) ?: continue
                    stickers.add(parseSavedSticker(s))
                }
            }

            RoomSnapshot(
                roomId = room.optString("id", ""),
                otherLastSeen = receipts?.optLong(other, 0L) ?: 0L,
                otherOnline = online?.optBoolean(other, false) ?: false,
                otherPresenceLastSeen = lastSeen?.optLong(other, 0L) ?: 0L,
                messages = messages,
                stickers = stickers,
            )
        }
    }

    suspend fun uploadEncryptedMedia(
        encryptedBytes: ByteArray,
        codeHash: String,
    ): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$baseUrl/api/media/upload")
            .header("x-room-hash", codeHash)
            .header("Cache-Control", "no-store")
            .post(encryptedBytes.toRequestBody(octetMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            val mediaKey = json.optString("media_key", "")
            if (!res.isSuccessful || mediaKey.isEmpty()) {
                throw IOException(json.optString("error", "Media upload failed (${res.code})"))
            }
            mediaKey
        }
    }

    suspend fun downloadEncryptedMedia(
        mediaKey: String,
        codeHash: String,
    ): ByteArray = withContext(Dispatchers.IO) {
        val safePath = mediaKey.split("/").joinToString("/") { segment ->
            URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
        val req = Request.Builder()
            .url("$baseUrl/api/media/$safePath")
            .header("x-room-hash", codeHash)
            .get()
            .build()

        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                throw IOException("Media fetch failed (${res.code})")
            }
            res.body?.bytes() ?: throw IOException("Empty media body")
        }
    }

    suspend fun saveCustomSticker(
        codeHash: String,
        mediaKey: String,
        iv: String,
        mimeType: String,
        label: String = "sticker",
    ) = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("codeHash", codeHash)
            .put("media_key", mediaKey)
            .put("iv", iv)
            .put("mime_type", mimeType)
            .put("label", label)
            .toString()

        val req = Request.Builder()
            .url("$baseUrl/api/stickers")
            .header("x-room-hash", codeHash)
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                val rawBody = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(rawBody) }.getOrNull()
                throw IOException(json?.optString("error") ?: "Unable to save sticker")
            }
        }
    }

    suspend fun deleteCustomSticker(codeHash: String, stickerId: String) = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$baseUrl/api/stickers/$stickerId")
            .header("x-room-hash", codeHash)
            .delete()
            .build()

        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                throw IOException("Unable to delete sticker (${res.code})")
            }
        }
    }

    suspend fun clearRoom(codeHash: String) = withContext(Dispatchers.IO) {
        val body = JSONObject().put("codeHash", codeHash).toString()
        val req = Request.Builder()
            .url("$baseUrl/api/rooms/clear")
            .header("x-room-hash", codeHash)
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                throw IOException("Unable to clear room (${res.code})")
            }
        }
    }

    companion object {
        private fun JSONObject.optNonNullString(key: String): String? {
            if (!has(key) || isNull(key)) return null
            return optString(key, "").takeIf { it.isNotEmpty() }
        }

        fun decodeServerMessage(raw: JSONObject, key: SecretKey): ChatMessage {
            val mediaKey = raw.optNonNullString("media_key")
            val ciphertext = raw.optNonNullString("ciphertext") ?: ""
            val iv = raw.optNonNullString("iv") ?: ""

            var text = ""
            var replyTo: ReplySnapshot? = null

            if (mediaKey != null) {
                replyTo = PurrsCrypto.decodeMediaReplyMetadata(ciphertext, key)
            } else if (ciphertext.isNotEmpty() && iv.isNotEmpty()) {
                val plain = PurrsCrypto.decryptStringParts(ciphertext, iv, key)
                val decoded = PurrsCrypto.decodePlainPayload(plain)
                text = decoded.text
                replyTo = decoded.replyTo
            }

            val reactionsObj = raw.optJSONObject("reactions")
            val reactions = mutableMapOf<String, String>()
            if (reactionsObj != null) {
                val keys = reactionsObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = reactionsObj.optNonNullString(k)
                    if (v != null) {
                        reactions[k] = v
                    }
                }
            }

            val edited = raw.optBoolean("edited", false) ||
                (!raw.isNull("edited_at") && raw.optLong("edited_at", 0L) > 0L)

            return ChatMessage(
                id = raw.optNonNullString("id") ?: "",
                sender = if (raw.optNonNullString("sender") == "him") "him" else "me",
                type = raw.optNonNullString("type") ?: "text",
                text = text,
                replyTo = replyTo,
                mediaKey = mediaKey,
                iv = iv,
                mimeType = raw.optNonNullString("mime_type"),
                durationSec = if (raw.isNull("duration")) 0 else raw.optInt("duration", 0),
                reactions = reactions,
                ts = if (raw.isNull("ts")) System.currentTimeMillis() else raw.optLong("ts", System.currentTimeMillis()),
                edited = edited,
                isOptimistic = false,
            )
        }

        fun parseSavedSticker(raw: JSONObject): SavedSticker = SavedSticker(
            id = raw.optNonNullString("id") ?: "",
            mediaKey = raw.optNonNullString("media_key") ?: "",
            iv = raw.optNonNullString("iv") ?: "",
            mimeType = raw.optNonNullString("mime_type") ?: "image/webp",
            label = raw.optNonNullString("label") ?: "sticker",
            createdAt = if (raw.isNull("created_at")) 0L else raw.optLong("created_at", 0L),
        )
    }
}
