package com.purrs.app.data

import com.purrs.app.crypto.PurrsCrypto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.crypto.SecretKey

private fun JSONObject.optNonNullString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return optString(key, "").takeIf { it.isNotEmpty() }
}

class StorageFullException(
    message: String = "Storage full — can't send new media right now.",
) : IOException(message)

class MediaExpiredException(
    message: String = "Media expired",
) : IOException(message)

class RoomCodeConflictException(
    message: String = "That secret code is already in use. Please choose another.",
) : IOException(message)

class RoomNotFoundException(
    message: String = "Room or group not found.",
) : IOException(message)

class RoomBannedException(
    message: String = "You have been removed from this group.",
) : IOException(message)

fun Throwable.isMediaExpiredError(): Boolean {
    var cur: Throwable? = this
    var depth = 0
    while (cur != null && depth < 6) {
        if (cur is MediaExpiredException) return true
        cur = cur.cause
        depth++
    }
    return false
}

class PurrsApiClient(
    private val baseUrl: String,
    private val httpClient: OkHttpClient,
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val octetMediaType = "application/octet-stream".toMediaType()

    @Volatile
    var feedToken: String? = null

    fun setAuthToken(token: String?) {
        feedToken = token?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun Request.Builder.withOptionalFeedAuth(tokenOverride: String? = null): Request.Builder {
        val tok = (tokenOverride ?: feedToken)?.trim()?.takeIf { it.isNotEmpty() }
        if (tok != null) {
            header("Authorization", "Bearer $tok")
        }
        return this
    }

    suspend fun openRoom(
        codeHash: String,
        encryptionKey: SecretKey,
        activeSender: String,
        userId: String = "",
        requireExisting: Boolean = false,
        isGroup: Boolean = requireExisting,
    ): RoomSnapshot = withContext(Dispatchers.IO) {
        val bodyJson = JSONObject()
            .put("codeHash", codeHash)
            .put("sender", activeSender)
        if (userId.isNotEmpty()) {
            bodyJson.put("userId", userId)
        }
        if (requireExisting) {
            bodyJson.put("requireExisting", true)
        }
        if (isGroup) {
            bodyJson.put("isGroup", true)
        }
        val req = Request.Builder()
            .url("$baseUrl/api/rooms/open")
            .header("x-room-hash", codeHash)
            .header("Cache-Control", "no-store")
            .apply {
                if (userId.isNotEmpty()) header("x-user-id", userId)
            }
            .withOptionalFeedAuth()
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                val code = json.optNonNullString("code")
                when {
                    res.code == 404 || code == "GROUP_NOT_FOUND" -> {
                        throw RoomNotFoundException(
                            serverErr ?: "Group does not exist or has been deleted."
                        )
                    }
                    res.code == 403 || code == "BANNED" -> {
                        throw RoomBannedException(
                            serverErr ?: "You have been removed from this group."
                        )
                    }
                    res.code == 409 || code == "ROOM_EXISTS" -> {
                        throw RoomCodeConflictException(
                            serverErr ?: "That secret code is already in use. Please choose another."
                        )
                    }
                    else -> {
                        val msg = if (serverErr != null) "HTTP ${res.code}: $serverErr" else "HTTP ${res.code}: Unable to open room"
                        throw IOException(msg)
                    }
                }
            }

            val room = json.optJSONObject("room") ?: JSONObject()
            val other = PurrsConstants.otherSender(activeSender)
            val receipts = room.optJSONObject("receipts")
            val online = room.optJSONObject("online")
            val lastSeen = room.optJSONObject("last_seen")
            val onlineMembersArr = room.optJSONArray("online_members")

            val memberLastSeen = mutableMapOf<String, Long>()
            if (lastSeen != null) {
                val it = lastSeen.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    val v = lastSeen.optLong(k, 0L)
                    if (v > 0L) memberLastSeen[k] = v
                }
            }

            val onlineMembers = mutableListOf<String>()
            if (onlineMembersArr != null) {
                for (i in 0 until onlineMembersArr.length()) {
                    val name = onlineMembersArr.optString(i, "").trim()
                    if (name.isNotEmpty() && !onlineMembers.contains(name)) {
                        onlineMembers.add(name)
                    }
                }
            } else if (online != null) {
                val it = online.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    if (online.optBoolean(k, false) && !onlineMembers.contains(k)) {
                        onlineMembers.add(k)
                    }
                }
            }

            var otherLastSeen = if (other.isNotEmpty()) receipts?.optLong(other, 0L) ?: 0L else 0L
            if (otherLastSeen == 0L && receipts != null) {
                val it = receipts.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    if (k != activeSender) {
                        otherLastSeen = maxOf(otherLastSeen, receipts.optLong(k, 0L))
                    }
                }
            }

            val otherOnline = if (other.isNotEmpty()) {
                online?.optBoolean(other, false) ?: false
            } else {
                onlineMembers.any { it != activeSender }
            }

            var otherPresenceLastSeen = if (other.isNotEmpty()) lastSeen?.optLong(other, 0L) ?: 0L else 0L
            if (otherPresenceLastSeen == 0L) {
                otherPresenceLastSeen = memberLastSeen
                    .filterKeys { it != activeSender }
                    .values
                    .maxOrNull() ?: 0L
            }

            val rawMessages = json.optJSONArray("messages")
            val messages = ArrayList<ChatMessage>(rawMessages?.length() ?: 0)
            var decryptErrorCount = 0
            var lastDecryptError: String? = null
            if (rawMessages != null) {
                for (i in 0 until rawMessages.length()) {
                    val item = rawMessages.optJSONObject(i) ?: continue
                    val decoded = decodeServerMessage(item, encryptionKey)
                    if (decoded.decryptError != null) {
                        decryptErrorCount += 1
                        lastDecryptError = decoded.decryptError
                    }
                    messages.add(decoded)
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

            val decodedMoods = decodeMoodsMap(room.optJSONObject("moods"), encryptionKey)
            val decodedNicknames = try {
                decodeMoodsMap(room.optJSONObject("nicknames"), encryptionKey)
            } catch (_: Throwable) {
                emptyMap()
            }
            val rawNotes = json.optJSONArray("notes")
            val pinnedItems = ArrayList<PinnedItem>(rawNotes?.length() ?: 0)
            if (rawNotes != null) {
                for (i in 0 until rawNotes.length()) {
                    val n = rawNotes.optJSONObject(i) ?: continue
                    pinnedItems.add(decodePinnedNote(n, encryptionKey))
                }
            }

            val otherMoodValue = if (other.isNotEmpty()) {
                decodedMoods[other].orEmpty()
            } else {
                decodedMoods.entries.firstOrNull { it.key != activeSender }?.value.orEmpty()
            }

            val isGroup = room.optBoolean("is_group", room.optBoolean("isGroup", false))
            val groupName = room.optNonNullString("group_name") ?: room.optNonNullString("groupName") ?: ""
            val adminId = room.optNonNullString("admin_id")
                ?: room.optNonNullString("adminId")
                ?: room.optNonNullString("creator_id")
                ?: room.optNonNullString("creatorId")
                ?: room.optNonNullString("created_by")
                ?: room.optNonNullString("createdBy")
                ?: ""
            val creatorId = room.optNonNullString("creator_id")
                ?: room.optNonNullString("creatorId")
                ?: room.optNonNullString("created_by")
                ?: room.optNonNullString("createdBy")
                ?: adminId
            val isAdmin: Boolean? = when {
                room.has("is_admin") && !room.isNull("is_admin") -> room.optBoolean("is_admin", false)
                room.has("isAdmin") && !room.isNull("isAdmin") -> room.optBoolean("isAdmin", false)
                else -> null
            }
            val groupMembers = parseGroupMembers(room.optJSONArray("members"))
            val adminIds = parseAdminIds(room.optJSONArray("admin_ids") ?: room.optJSONArray("adminIds"))

            RoomSnapshot(
                roomId = room.optNonNullString("id") ?: "",
                otherLastSeen = otherLastSeen,
                otherOnline = otherOnline,
                otherPresenceLastSeen = otherPresenceLastSeen,
                messages = messages,
                stickers = stickers,
                myMood = decodedMoods[activeSender].orEmpty(),
                otherMood = otherMoodValue,
                allMoods = decodedMoods,
                nicknames = decodedNicknames,
                onlineMembers = onlineMembers,
                memberLastSeen = memberLastSeen,
                pinnedItems = pinnedItems,
                isGroup = isGroup,
                groupName = groupName,
                creatorId = creatorId,
                adminId = adminId,
                adminIds = adminIds,
                isAdmin = isAdmin,
                groupMembers = groupMembers,
                decryptErrorCount = decryptErrorCount,
                lastDecryptError = lastDecryptError,
            )
        }
    }

    private val streamingClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.MINUTES)
            .writeTimeout(10, TimeUnit.MINUTES)
            .retryOnConnectionFailure(true)
            .build()
    }

    data class PresignedUpload(
        val mediaKey: String,
        val uploadUrl: String,
    )

    /**
     * Lightweight check for unread incoming messages in an inactive saved room
     * without decrypting payloads, used for per-room unread badge pills.
     * Returns null when the room could not be checked (network/error) so callers
     * can preserve previously persisted unread counts safely.
     */
    suspend fun fetchRoomUnreadCount(
        codeHash: String,
        activeSender: String,
        sinceTs: Long,
        userId: String = "",
    ): Int? = withContext(Dispatchers.IO) {
        try {
            val bodyJson = JSONObject()
                .put("codeHash", codeHash)
                .put("sender", activeSender)
            if (userId.isNotEmpty()) {
                bodyJson.put("userId", userId)
            }
            val req = Request.Builder()
                .url("$baseUrl/api/rooms/open")
                .header("x-room-hash", codeHash)
                .header("Cache-Control", "no-store")
                .apply {
                    if (userId.isNotEmpty()) header("x-user-id", userId)
                }
                .post(bodyJson.toString().toRequestBody(jsonMediaType))
                .build()

            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val rawBody = res.body?.string().orEmpty()
                if (rawBody.isBlank()) return@withContext null
                val json = JSONObject(rawBody)
                val rawMessages = json.optJSONArray("messages") ?: return@withContext 0
                var unreadCount = 0
                for (i in rawMessages.length() - 1 downTo 0) {
                    val item = rawMessages.optJSONObject(i) ?: continue
                    val sender = item.optString("sender", "").trim()
                    if (sender.isEmpty() || sender.equals(activeSender, ignoreCase = true)) continue
                    val ts = if (item.isNull("ts")) 0L else item.optLong("ts", 0L)
                    if (ts > sinceTs) {
                        unreadCount += 1
                    }
                }
                unreadCount
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun fetchStorageUsage(
        codeHash: String,
        forceRefresh: Boolean = false,
    ): CloudStorageUsage? = withContext(Dispatchers.IO) {
        try {
            val suffix = if (forceRefresh) "?refresh=1" else ""
            val req = Request.Builder()
                .url("$baseUrl/api/storage/usage$suffix")
                .header("x-room-hash", codeHash)
                .header("Cache-Control", "no-store")
                .get()
                .build()

            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val rawBody = res.body?.string().orEmpty()
                if (rawBody.isBlank()) return@withContext null
                val json = JSONObject(rawBody)
                val usedBytes = json.optLong("used_bytes", 0L).coerceAtLeast(0L)
                val maxBytes = json.optLong("max_bytes", 10L * 1024L * 1024L * 1024L).coerceAtLeast(1L)
                val fallbackUsedGb = usedBytes / (1024.0 * 1024.0 * 1024.0)
                val fallbackMaxGb = maxBytes / (1024.0 * 1024.0 * 1024.0)
                val usedGb = json.optDouble("used_gb", fallbackUsedGb)
                    .takeIf { it.isFinite() && it >= 0.0 } ?: fallbackUsedGb
                val maxGb = json.optDouble("max_gb", fallbackMaxGb)
                    .takeIf { it.isFinite() && it > 0.0 } ?: fallbackMaxGb
                val fallbackPct = (usedBytes.toDouble() / maxBytes.toDouble()) * 100.0
                val percent = json.optDouble("percent", fallbackPct)
                    .takeIf { it.isFinite() && it >= 0.0 } ?: fallbackPct
                val expiryDays = json.optInt("expiry_days", 7).coerceAtLeast(1)
                CloudStorageUsage(
                    usedBytes = usedBytes,
                    maxBytes = maxBytes,
                    usedGb = usedGb,
                    maxGb = maxGb,
                    percent = percent,
                    expiryDays = expiryDays,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun requestPresignedUpload(
        codeHash: String,
        encryptedByteLength: Long,
        mediaType: String = "",
    ): PresignedUpload = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("codeHash", codeHash)
            .put("size", encryptedByteLength)
            .apply {
                if (mediaType.isNotBlank()) put("mediaType", mediaType)
            }
            .toString()

        val req = Request.Builder()
            .url("$baseUrl/api/media/presign")
            .header("x-room-hash", codeHash)
            .header("Cache-Control", "no-store")
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            val errCode = json.optNonNullString("code")
            if (res.code == 429 || errCode == "STORAGE_FULL") {
                throw StorageFullException("Storage full — can't send new media right now.")
            }
            val mediaKey = json.optNonNullString("media_key")
            val uploadUrl = json.optNonNullString("upload_url")
            if (!res.isSuccessful || mediaKey.isNullOrBlank() || uploadUrl.isNullOrBlank()) {
                throw IOException("Unable to upload media right now.")
            }
            PresignedUpload(mediaKey = mediaKey, uploadUrl = uploadUrl)
        }
    }

    /**
     * Streams an encrypted file directly to cloud storage via a short-lived upload URL,
     * falling back to /api/media/upload for files <= 24 MB if needed.
     */
    suspend fun uploadEncryptedMediaFile(
        encryptedFile: File,
        codeHash: String,
        mediaType: String = "",
    ): String = withContext(Dispatchers.IO) {
        val fileLen = encryptedFile.length()
        if (!encryptedFile.exists() || fileLen <= 0L) {
            throw IOException("Media file is empty")
        }

        // Primary path: direct streaming upload
        val primaryErr: Throwable? = try {
            val presigned = requestPresignedUpload(codeHash, fileLen, mediaType)
            val putReq = Request.Builder()
                .url(presigned.uploadUrl)
                .put(encryptedFile.asRequestBody(octetMediaType))
                .build()
            streamingClient.newCall(putReq).execute().use { putRes ->
                if (!putRes.isSuccessful) {
                    throw IOException("Unable to upload media right now.")
                }
            }
            return@withContext presigned.mediaKey
        } catch (sfe: StorageFullException) {
            throw sfe
        } catch (t: Throwable) {
            t
        }

        // Fallback path: existing /api/media/upload endpoint (only within 24 MB limit)
        val fallbackLimit = 24L * 1024L * 1024L
        if (fileLen > fallbackLimit) {
            throw IOException(primaryErr?.message ?: "Unable to upload large file right now.")
        }

        val req = Request.Builder()
            .url("$baseUrl/api/media/upload")
            .header("x-room-hash", codeHash)
            .apply {
                if (mediaType.isNotBlank()) header("x-media-type", mediaType)
            }
            .header("Cache-Control", "no-store")
            .post(encryptedFile.asRequestBody(octetMediaType))
            .build()

        streamingClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            val errCode = json.optNonNullString("code")
            if (res.code == 429 || errCode == "STORAGE_FULL") {
                throw StorageFullException("Storage full — can't send new media right now.")
            }
            val mediaKey = json.optNonNullString("media_key")
            if (!res.isSuccessful || mediaKey == null) {
                throw IOException("Unable to upload media right now.")
            }
            mediaKey
        }
    }

    suspend fun uploadEncryptedMedia(
        encryptedBytes: ByteArray,
        codeHash: String,
        mediaType: String = "",
    ): String = withContext(Dispatchers.IO) {
        // Try direct upload first, falling back to /api/media/upload if unavailable
        try {
            val presigned = requestPresignedUpload(codeHash, encryptedBytes.size.toLong(), mediaType)
            val putReq = Request.Builder()
                .url(presigned.uploadUrl)
                .put(encryptedBytes.toRequestBody(octetMediaType))
                .build()
            streamingClient.newCall(putReq).execute().use { putRes ->
                if (!putRes.isSuccessful) {
                    throw IOException("Unable to upload media right now.")
                }
            }
            return@withContext presigned.mediaKey
        } catch (sfe: StorageFullException) {
            throw sfe
        } catch (_: Throwable) {
            // Fall through to legacy /api/media/upload endpoint
        }

        val req = Request.Builder()
            .url("$baseUrl/api/media/upload")
            .header("x-room-hash", codeHash)
            .apply {
                if (mediaType.isNotBlank()) header("x-media-type", mediaType)
            }
            .header("Cache-Control", "no-store")
            .post(encryptedBytes.toRequestBody(octetMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            val errCode = json.optNonNullString("code")
            if (res.code == 429 || errCode == "STORAGE_FULL") {
                throw StorageFullException("Storage full — can't send new media right now.")
            }
            val mediaKey = json.optNonNullString("media_key")
            if (!res.isSuccessful || mediaKey == null) {
                throw IOException("Unable to upload media right now.")
            }
            mediaKey
        }
    }

    suspend fun downloadEncryptedMediaToFile(
        mediaKey: String,
        codeHash: String,
        destFile: File,
    ) = withContext(Dispatchers.IO) {
        val safePath = mediaKey.split("/").joinToString("/") { segment ->
            URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
        val req = Request.Builder()
            .url("$baseUrl/api/media/$safePath")
            .header("x-room-hash", codeHash)
            .get()
            .build()

        streamingClient.newCall(req).execute().use { res ->
            if (res.code == 404) {
                throw MediaExpiredException()
            }
            if (!res.isSuccessful) {
                throw IOException("Unable to load media")
            }
            val stream = res.body?.byteStream() ?: throw IOException("Empty media body")
            stream.use { inp ->
                FileOutputStream(destFile).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val read = inp.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                    }
                }
            }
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
            if (res.code == 404) {
                throw MediaExpiredException()
            }
            if (!res.isSuccessful) {
                throw IOException("Unable to load media")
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
                val serverErr = json?.optNonNullString("error")
                throw IOException(if (serverErr != null) "HTTP ${res.code}: $serverErr" else "HTTP ${res.code}: Unable to save sticker")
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
                throw IOException("HTTP ${res.code}: Unable to delete sticker")
            }
        }
    }

    suspend fun updateMood(
        codeHash: String,
        sender: String,
        ciphertext: String?,
        iv: String?,
    ) = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("codeHash", codeHash)
            .put("sender", sender)
            .put("ciphertext", ciphertext ?: JSONObject.NULL)
            .put("iv", iv ?: JSONObject.NULL)
            .toString()

        val req = Request.Builder()
            .url("$baseUrl/api/rooms/mood")
            .header("x-room-hash", codeHash)
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                throw IOException("HTTP ${res.code}: Unable to update mood")
            }
        }
    }

    suspend fun updateNickname(
        codeHash: String,
        editor: String,
        target: String,
        ciphertext: String?,
        iv: String?,
    ) = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("codeHash", codeHash)
            .put("editor", editor)
            .put("target", target)
            .put("ciphertext", ciphertext ?: JSONObject.NULL)
            .put("iv", iv ?: JSONObject.NULL)
            .toString()

        val req = Request.Builder()
            .url("$baseUrl/api/rooms/nickname")
            .header("x-room-hash", codeHash)
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                val rawBody = res.body?.string().orEmpty()
                val err = runCatching { JSONObject(rawBody).optNonNullString("error") }.getOrNull()
                throw IOException(err ?: "HTTP ${res.code}: Unable to update nickname")
            }
        }
    }

    suspend fun createPinnedNote(
        codeHash: String,
        ciphertext: String,
        iv: String,
        by: String,
    ): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("codeHash", codeHash)
            .put("ciphertext", ciphertext)
            .put("iv", iv)
            .put("by", by)
            .toString()

        val req = Request.Builder()
            .url("$baseUrl/api/notes")
            .header("x-room-hash", codeHash)
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(if (serverErr != null) "HTTP ${res.code}: $serverErr" else "HTTP ${res.code}: Unable to pin message")
            }
            json.optJSONObject("note") ?: json
        }
    }

    suspend fun deletePinnedNote(codeHash: String, noteId: String) = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$baseUrl/api/notes/$noteId")
            .header("x-room-hash", codeHash)
            .delete()
            .build()

        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                throw IOException("HTTP ${res.code}: Unable to unpin message")
            }
        }
    }

    /**
     * Lightweight availability check for Create Room / Create Group secret code input.
     * Hashes the trimmed code client-side (SHA-256) and queries GET /api/rooms/check?code=<hash>.
     * Returns true if available, false if already taken, or null on invalid/offline/error.
     */
    suspend fun checkRoomCodeAvailable(secretCode: String): Boolean? = withContext(Dispatchers.IO) {
        try {
            val clean = secretCode.trim()
            if (clean.length < 3) return@withContext null
            val codeHash = PurrsCrypto.sha256Hex(clean)
            val encoded = URLEncoder.encode(codeHash, "UTF-8")
            val req = Request.Builder()
                .url("$baseUrl/api/rooms/check?code=$encoded")
                .header("Cache-Control", "no-store")
                .get()
                .build()

            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val rawBody = res.body?.string().orEmpty()
                if (rawBody.isBlank()) return@withContext null
                val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: return@withContext null
                if (json.has("available") && !json.isNull("available")) {
                    json.optBoolean("available", true)
                } else {
                    null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun createGroup(
        codeHash: String,
        groupName: String,
        creatorId: String,
        creatorName: String,
    ): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("codeHash", codeHash)
            .put("roomId", codeHash)
            .put("isGroup", true)
            .put("groupName", groupName)
            .put("creatorId", creatorId)
            .put("adminId", creatorId)
            .put("sender", creatorName)
            .toString()

        val req = Request.Builder()
            .url("$baseUrl/api/groups/create")
            .header("x-room-hash", codeHash)
            .header("x-user-id", creatorId)
            .withOptionalFeedAuth()
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                if (res.code == 409) {
                    throw RoomCodeConflictException(
                        serverErr ?: "That secret code is already in use. Please choose another."
                    )
                }
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to create group")
            }
            json
        }
    }

    suspend fun addGroupMember(
        codeHash: String,
        adminId: String,
        sender: String,
        targetId: String,
        targetName: String,
        targetHandle: String = "",
    ): List<GroupMember> = withContext(Dispatchers.IO) {
        val bodyObj = JSONObject()
            .put("codeHash", codeHash)
            .put("adminId", adminId)
            .put("creatorId", adminId)
            .put("sender", sender)
            .put("targetId", targetId.ifEmpty { targetName })
            .put("targetName", targetName)
        val cleanHandle = targetHandle.trim().removePrefix("@")
        if (cleanHandle.isNotEmpty()) {
            bodyObj.put("target_handle", cleanHandle)
        }
        val body = bodyObj.toString()

        val req = Request.Builder()
            .url("$baseUrl/api/groups/add-member")
            .header("x-room-hash", codeHash)
            .apply {
                if (adminId.isNotEmpty()) header("x-user-id", adminId)
            }
            .withOptionalFeedAuth()
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to add member")
            }
            parseGroupMembers(json.optJSONArray("members"))
        }
    }

    suspend fun promoteGroupAdmin(
        codeHash: String,
        adminId: String,
        sender: String,
        targetId: String,
        targetName: String,
    ): List<String> = setGroupAdminRole(
        endpoint = "/api/groups/promote-admin",
        codeHash = codeHash,
        adminId = adminId,
        sender = sender,
        targetId = targetId,
        targetName = targetName,
    )

    suspend fun demoteGroupAdmin(
        codeHash: String,
        adminId: String,
        sender: String,
        targetId: String,
        targetName: String,
    ): List<String> = setGroupAdminRole(
        endpoint = "/api/groups/demote-admin",
        codeHash = codeHash,
        adminId = adminId,
        sender = sender,
        targetId = targetId,
        targetName = targetName,
    )

    private suspend fun setGroupAdminRole(
        endpoint: String,
        codeHash: String,
        adminId: String,
        sender: String,
        targetId: String,
        targetName: String,
    ): List<String> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("codeHash", codeHash)
            .put("adminId", adminId)
            .put("creatorId", adminId)
            .put("sender", sender)
            .put("targetId", targetId.ifEmpty { targetName })
            .put("targetName", targetName)
            .toString()

        val req = Request.Builder()
            .url("$baseUrl$endpoint")
            .header("x-room-hash", codeHash)
            .apply {
                if (adminId.isNotEmpty()) header("x-user-id", adminId)
            }
            .withOptionalFeedAuth()
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to update admin role")
            }
            parseAdminIds(json.optJSONArray("admin_ids") ?: json.optJSONArray("adminIds"))
        }
    }

    suspend fun removeGroupMember(
        codeHash: String,
        creatorId: String,
        sender: String = "",
        targetId: String,
        targetName: String,
    ): List<GroupMember> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("codeHash", codeHash)
            .put("adminId", creatorId)
            .put("creatorId", creatorId)
            .apply {
                if (sender.isNotEmpty()) put("sender", sender)
            }
            .put("targetId", targetId)
            .put("targetName", targetName)
            .toString()

        val req = Request.Builder()
            .url("$baseUrl/api/groups/remove-member")
            .header("x-room-hash", codeHash)
            .apply {
                if (creatorId.isNotEmpty()) header("x-user-id", creatorId)
            }
            .withOptionalFeedAuth()
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to remove member")
            }
            parseGroupMembers(json.optJSONArray("members"))
        }
    }

    suspend fun deleteGroup(
        codeHash: String,
        creatorId: String,
        sender: String = "",
    ) = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("codeHash", codeHash)
            .put("adminId", creatorId)
            .put("creatorId", creatorId)
            .apply {
                if (sender.isNotEmpty()) put("sender", sender)
            }
            .toString()

        val req = Request.Builder()
            .url("$baseUrl/api/groups/delete")
            .header("x-room-hash", codeHash)
            .apply {
                if (creatorId.isNotEmpty()) header("x-user-id", creatorId)
            }
            .withOptionalFeedAuth()
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to delete group")
            }
        }
    }

    suspend fun leaveGroup(
        codeHash: String,
        userId: String,
        sender: String,
    ) = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("codeHash", codeHash)
            .put("userId", userId)
            .put("sender", sender)
            .toString()

        val req = Request.Builder()
            .url("$baseUrl/api/groups/leave")
            .header("x-room-hash", codeHash)
            .withOptionalFeedAuth()
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                val rawBody = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(rawBody) }.getOrNull()
                val serverErr = json?.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to leave group")
            }
        }
    }

    // ---------- Feed Profile Auth (@handle + 6-digit PIN) & user_rooms Sync ----------

    suspend fun checkHandleAvailable(handle: String): Boolean? = withContext(Dispatchers.IO) {
        try {
            val clean = handle.trim().removePrefix("@")
            if (clean.length < 3) return@withContext null
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val req = Request.Builder()
                .url("$baseUrl/feed/users/check?handle=$encoded")
                .header("Cache-Control", "no-store")
                .get()
                .build()

            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val rawBody = res.body?.string().orEmpty()
                if (rawBody.isBlank()) return@withContext null
                val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: return@withContext null
                if (json.has("available") && !json.isNull("available")) {
                    json.optBoolean("available", false)
                } else {
                    null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun registerFeedUser(
        handle: String,
        displayName: String,
        pin: String,
        recoveryPhone: String,
        avatarUrl: String? = null,
    ): FeedAuthResult = withContext(Dispatchers.IO) {
        val bodyJson = JSONObject()
            .put("handle", handle.trim().removePrefix("@"))
            .put("display_name", displayName.trim())
            .put("pin", pin.trim())
            .put("recovery_phone", recoveryPhone.trim())
        val cleanAvatar = avatarUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanAvatar != null) {
            bodyJson.put("avatar_url", cleanAvatar)
        }

        val req = Request.Builder()
            .url("$baseUrl/feed/auth/register")
            .header("Cache-Control", "no-store")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to register account")
            }
            val token = json.optNonNullString("token")
                ?: throw IOException("Server did not return a session token")
            val userObj = json.optJSONObject("user")
                ?: throw IOException("Server did not return user profile")
            FeedAuthResult(token = token, user = parseFeedUser(userObj))
        }
    }

    suspend fun loginFeedUser(
        handle: String,
        pin: String,
    ): FeedAuthResult = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("handle", handle.trim().removePrefix("@"))
            .put("pin", pin.trim())
            .toString()

        val req = Request.Builder()
            .url("$baseUrl/feed/auth/login")
            .header("Cache-Control", "no-store")
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to sign in")
            }
            val token = json.optNonNullString("token")
                ?: throw IOException("Server did not return a session token")
            val userObj = json.optJSONObject("user")
                ?: throw IOException("Server did not return user profile")
            FeedAuthResult(token = token, user = parseFeedUser(userObj))
        }
    }

    suspend fun resetFeedPin(
        handle: String,
        recoveryPhone: String,
        newPin: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("handle", handle.trim().removePrefix("@"))
            .put("recovery_phone", recoveryPhone.trim())
            .put("new_pin", newPin.trim())
            .toString()

        val req = Request.Builder()
            .url("$baseUrl/feed/auth/reset-pin")
            .header("Cache-Control", "no-store")
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to reset PIN")
            }
            json.optBoolean("ok", true)
        }
    }

    suspend fun getFeedMe(token: String): FeedUser = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$baseUrl/feed/me")
            .header("Cache-Control", "no-store")
            .withOptionalFeedAuth(token)
            .get()
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to load profile")
            }
            val userObj = json.optJSONObject("user")
                ?: throw IOException("Server did not return user profile")
            parseFeedUser(userObj)
        }
    }

    suspend fun getMyRooms(token: String): List<MyRoomSummary> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$baseUrl/api/rooms/mine")
            .header("Cache-Control", "no-store")
            .withOptionalFeedAuth(token)
            .get()
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to load rooms")
            }
            val arr = json.optJSONArray("rooms") ?: return@withContext emptyList()
            val out = ArrayList<MyRoomSummary>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val roomCode = obj.optNonNullString("room_code")
                    ?: obj.optNonNullString("roomCode")
                    ?: obj.optNonNullString("code_hash")
                    ?: obj.optNonNullString("codeHash")
                    ?: ""
                val codeHash = obj.optNonNullString("code_hash")
                    ?: obj.optNonNullString("codeHash")
                    ?: roomCode
                if (codeHash.isEmpty()) continue
                out.add(
                    MyRoomSummary(
                        roomId = obj.optNonNullString("id") ?: "",
                        roomCode = roomCode,
                        codeHash = codeHash,
                        status = obj.optNonNullString("status") ?: "active",
                        joinedAt = if (obj.isNull("joinedAt")) 0L else obj.optLong("joinedAt", 0L),
                        isGroup = obj.optBoolean("is_group", obj.optBoolean("isGroup", false)),
                        groupName = obj.optNonNullString("group_name")
                            ?: obj.optNonNullString("groupName")
                            ?: "",
                        creatorId = obj.optNonNullString("creator_id")
                            ?: obj.optNonNullString("creatorId")
                            ?: "",
                        adminId = obj.optNonNullString("admin_id")
                            ?: obj.optNonNullString("adminId")
                            ?: "",
                        isAdmin = obj.optBoolean("is_admin", obj.optBoolean("isAdmin", false)),
                        onlineCount = if (obj.isNull("online_count")) 0 else obj.optInt("online_count", 0),
                        members = parseGroupMembers(obj.optJSONArray("members")),
                    )
                )
            }
            out
        }
    }

    suspend fun leaveRoom(
        token: String,
        roomCode: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("room_code", roomCode.trim())
            .toString()

        val req = Request.Builder()
            .url("$baseUrl/api/rooms/leave")
            .header("Cache-Control", "no-store")
            .withOptionalFeedAuth(token)
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to leave room")
            }
            json.optBoolean("ok", true)
        }
    }

    private fun parseFeedUser(obj: JSONObject): FeedUser {
        val id = obj.optNonNullString("id") ?: ""
        val handle = obj.optNonNullString("handle") ?: ""
        val displayName = obj.optNonNullString("display_name")
            ?: obj.optNonNullString("displayName")
            ?: handle
        val avatarUrl = obj.optNonNullString("avatar_url")
            ?: obj.optNonNullString("avatarUrl")
        return FeedUser(
            id = id,
            handle = handle,
            displayName = displayName,
            avatarUrl = avatarUrl,
            hasRecoveryPhone = obj.optBoolean("has_recovery_phone", obj.optBoolean("hasRecoveryPhone", false)),
        )
    }

    // ---------- Report & Block Endpoints (/api/reports, /api/blocks) ----------

    suspend fun submitReport(
        token: String,
        targetType: String,
        targetId: String,
        targetLabel: String,
        reason: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("target_type", targetType)
            .put("target_id", targetId.trim())
            .put("target_label", targetLabel.trim())
            .put("reason", reason.trim())
            .toString()

        val req = Request.Builder()
            .url("$baseUrl/api/reports")
            .header("Cache-Control", "no-store")
            .withOptionalFeedAuth(token)
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to submit report")
            }
            json.optBoolean("ok", true)
        }
    }

    suspend fun getBlockedUsers(token: String): List<BlockedEntry> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$baseUrl/api/blocks")
            .header("Cache-Control", "no-store")
            .withOptionalFeedAuth(token)
            .get()
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to load blocked users")
            }
            val arr = json.optJSONArray("blocks") ?: return@withContext emptyList()
            val out = ArrayList<BlockedEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val targetId = obj.optNonNullString("target_id") ?: obj.optNonNullString("targetId") ?: continue
                val label = obj.optNonNullString("target_label") ?: obj.optNonNullString("targetLabel") ?: targetId
                val roomCode = obj.optNonNullString("room_code") ?: obj.optNonNullString("roomCode") ?: ""
                val createdAt = if (obj.isNull("createdAt")) 0L else obj.optLong("createdAt", 0L)
                out.add(BlockedEntry(id = targetId, label = label, roomCode = roomCode, blockedAt = createdAt))
            }
            out
        }
    }

    suspend fun blockUser(
        token: String,
        targetId: String,
        targetLabel: String,
        roomCode: String = "",
    ): BlockedEntry = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("target_id", targetId.trim())
            .put("target_label", targetLabel.trim())
            .put("room_code", roomCode.trim())
            .toString()

        val req = Request.Builder()
            .url("$baseUrl/api/blocks")
            .header("Cache-Control", "no-store")
            .withOptionalFeedAuth(token)
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to block user")
            }
            val obj = json.optJSONObject("block")
            BlockedEntry(
                id = obj?.optNonNullString("target_id") ?: targetId.trim(),
                label = obj?.optNonNullString("target_label") ?: targetLabel.trim(),
                roomCode = obj?.optNonNullString("room_code") ?: roomCode.trim(),
            )
        }
    }

    suspend fun unblockUser(
        token: String,
        targetId: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val encoded = java.net.URLEncoder.encode(targetId.trim(), "UTF-8")
        val req = Request.Builder()
            .url("$baseUrl/api/blocks/$encoded")
            .header("Cache-Control", "no-store")
            .withOptionalFeedAuth(token)
            .delete()
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to unblock user")
            }
            json.optBoolean("ok", true)
        }
    }

    // ---------- Non-Humans-Only Global Pet Feed (/feed) ----------

    suspend fun getFeedPosts(
        token: String,
        limit: Int = 30,
        offset: Int = 0,
    ): List<FeedPost> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$baseUrl/feed?limit=$limit&offset=$offset")
            .header("Cache-Control", "no-store")
            .withOptionalFeedAuth(token)
            .get()
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to load feed")
            }
            val arr = json.optJSONArray("posts") ?: return@withContext emptyList()
            val out = ArrayList<FeedPost>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseFeedPost(obj)?.let { out.add(it) }
            }
            out
        }
    }

    suspend fun uploadFeedPhotoBytes(jpegBytes: ByteArray): String = withContext(Dispatchers.IO) {
        val presigned = requestPresignedUpload(FEED_MEDIA_CODE_HASH, jpegBytes.size.toLong(), "image")
        val putReq = Request.Builder()
            .url(presigned.uploadUrl)
            .put(jpegBytes.toRequestBody("image/jpeg".toMediaType()))
            .build()
        httpClient.newCall(putReq).execute().use { res ->
            if (!res.isSuccessful) {
                val body = res.body?.string().orEmpty().take(200)
                throw IOException("HTTP ${res.code}: Photo upload failed ($body)")
            }
        }
        "$baseUrl/api/media/${presigned.mediaKey}"
    }

    suspend fun createFeedPost(
        token: String,
        caption: String,
        mediaUrl: String?,
        mediaType: String?,
    ): FeedPost = withContext(Dispatchers.IO) {
        val bodyObj = JSONObject().put("caption", caption.trim())
        if (!mediaUrl.isNullOrBlank()) {
            bodyObj.put("media_url", mediaUrl)
            bodyObj.put("media_type", mediaType ?: "image")
        }
        val req = Request.Builder()
            .url("$baseUrl/feed")
            .header("Cache-Control", "no-store")
            .withOptionalFeedAuth(token)
            .post(bodyObj.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to create post")
            }
            val postObj = json.optJSONObject("post")
                ?: throw IOException("Server returned no post payload")
            parseFeedPost(postObj) ?: throw IOException("Invalid post payload")
        }
    }

    suspend fun reactToFeedPost(
        token: String,
        postId: String,
        reactionType: String,
    ): Pair<Map<String, Int>, String?> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("reaction_type", reactionType).toString()
        val req = Request.Builder()
            .url("$baseUrl/feed/$postId/react")
            .header("Cache-Control", "no-store")
            .withOptionalFeedAuth(token)
            .post(body.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to update reaction")
            }
            val countsObj = json.optJSONObject("reaction_counts")
                ?: json.optJSONObject("reactionCounts")
                ?: json.optJSONObject("reactions")
            val counts = mutableMapOf<String, Int>()
            if (countsObj != null) {
                val keys = countsObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    counts[k] = countsObj.optInt(k, 0)
                }
            }
            val myReaction = json.optNonNullString("my_reaction")
                ?: json.optNonNullString("myReaction")
            counts to myReaction
        }
    }

    suspend fun reportFeedPost(
        token: String,
        postId: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$baseUrl/feed/$postId/report")
            .header("Cache-Control", "no-store")
            .withOptionalFeedAuth(token)
            .post("{}".toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to report post")
            }
            json.optBoolean("ok", true)
        }
    }

    suspend fun deleteFeedPost(
        token: String,
        postId: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$baseUrl/feed/$postId")
            .header("Cache-Control", "no-store")
            .withOptionalFeedAuth(token)
            .delete()
            .build()

        httpClient.newCall(req).execute().use { res ->
            val rawBody = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (!res.isSuccessful) {
                val serverErr = json.optNonNullString("error")
                throw IOException(serverErr ?: "HTTP ${res.code}: Unable to delete post")
            }
            json.optBoolean("ok", true)
        }
    }

    private fun parseFeedPost(obj: JSONObject): FeedPost? {
        val id = obj.optNonNullString("id") ?: return null
        val authorId = obj.optNonNullString("author_id") ?: obj.optNonNullString("authorId") ?: ""
        val authorName = obj.optNonNullString("author_name") ?: obj.optNonNullString("authorName") ?: ""
        val authorHandle = obj.optNonNullString("author_handle") ?: obj.optNonNullString("authorHandle") ?: ""
        val caption = obj.optNonNullString("caption") ?: ""
        val mediaUrl = obj.optNonNullString("media_url") ?: obj.optNonNullString("mediaUrl")
        val mediaType = obj.optNonNullString("media_type") ?: obj.optNonNullString("mediaType")
        val countsObj = obj.optJSONObject("reaction_counts")
            ?: obj.optJSONObject("reactionCounts")
            ?: obj.optJSONObject("reactions")
        val counts = mutableMapOf<String, Int>()
        if (countsObj != null) {
            val keys = countsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                counts[k] = countsObj.optInt(k, 0)
            }
        }
        val myReaction = obj.optNonNullString("my_reaction") ?: obj.optNonNullString("myReaction")
        val commentCount = obj.optInt("comment_count", obj.optInt("commentCount", 0))
        val createdAt = if (obj.isNull("created_at")) {
            obj.optLong("createdAt", 0L)
        } else {
            obj.optLong("created_at", 0L)
        }
        return FeedPost(
            id = id,
            authorId = authorId,
            authorName = authorName,
            authorHandle = authorHandle,
            caption = caption,
            mediaUrl = mediaUrl,
            mediaType = mediaType,
            reactionCounts = counts,
            myReaction = myReaction,
            commentCount = commentCount,
            createdAt = createdAt,
        )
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
                throw IOException("HTTP ${res.code}: Unable to clear room")
            }
        }
    }

    companion object {
        fun decodeServerMessage(raw: JSONObject, key: SecretKey): ChatMessage {
            val mediaKey = raw.optNonNullString("media_key")
            val ciphertext = raw.optNonNullString("ciphertext") ?: ""
            val iv = raw.optNonNullString("iv") ?: ""

            var text = ""
            var replyTo: ReplySnapshot? = null
            var fileName: String? = null
            var fileSize = 0L
            var decryptError: String? = null

            if (mediaKey != null) {
                val meta = PurrsCrypto.decodeMediaMetadata(ciphertext, key)
                replyTo = meta.replyTo
                fileName = meta.fileName
                fileSize = meta.fileSize
            } else if (ciphertext.isNotEmpty() && iv.isNotEmpty()) {
                val dec = PurrsCrypto.decryptStringPartsWithError(ciphertext, iv, key)
                decryptError = dec.error
                val decoded = PurrsCrypto.decodePlainPayload(dec.plainText)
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

            val msgType = raw.optNonNullString("type") ?: "text"
            val gameType = PurrsConstants.normalizeGameType(raw.optNonNullString("game"))
            val rawGameState = raw.optJSONObject("game_state")
            val parsedGameState = if (msgType == "game") {
                decodeGameState(gameType, rawGameState, key)
            } else {
                null
            }

            val rawTs = if (raw.isNull("ts")) System.currentTimeMillis() else raw.optLong("ts", System.currentTimeMillis())
            val effectiveTs = when {
                msgType == "game" && gameType == "gma" -> maxOf(rawTs, parsedGameState?.gmaUpdatedAt ?: 0L)
                msgType == "game" && gameType == "hangman" -> maxOf(rawTs, parsedGameState?.hangmanUpdatedAt ?: 0L)
                else -> rawTs
            }

            return ChatMessage(
                id = raw.optNonNullString("id") ?: "",
                sender = raw.optNonNullString("sender") ?: "me",
                type = msgType,
                text = text,
                replyTo = replyTo,
                mediaKey = mediaKey,
                iv = iv,
                mimeType = raw.optNonNullString("mime_type"),
                fileName = fileName,
                fileSize = fileSize,
                durationSec = if (raw.isNull("duration")) 0 else raw.optInt("duration", 0),
                game = gameType,
                gameState = parsedGameState,
                reactions = reactions,
                ts = effectiveTs,
                edited = edited,
                isOptimistic = false,
                decryptError = decryptError,
            )
        }

        fun decodeGameState(
            gameType: String,
            rawState: JSONObject?,
            key: SecretKey,
        ): GameStateData {
            if (rawState == null) return GameStateData()
            val normalizedType = PurrsConstants.normalizeGameType(gameType)
            if (normalizedType == "rps") {
                val decodedPicks = mutableMapOf<String, String>()
                for (player in listOf("me", "him")) {
                    val entry = rawState.optJSONObject(player) ?: continue
                    val ct = entry.optNonNullString("ciphertext") ?: continue
                    val iv = entry.optNonNullString("iv") ?: continue
                    val pick = PurrsCrypto.decryptStringParts(ct, iv, key)
                    if (PurrsConstants.RPS_EMOJI_MAP.containsKey(pick)) {
                        decodedPicks[player] = pick
                    }
                }
                return GameStateData(
                    rpsRound = if (rawState.isNull("round")) 1 else rawState.optInt("round", 1).coerceAtLeast(1),
                    rpsDecoded = decodedPicks,
                    rawStateJson = rawState.toString(),
                )
            }

            if (normalizedType == "c4") {
                return try {
                    val boardRaw = rawState.optNonNullString("board")
                    val board = if (boardRaw != null && boardRaw.length == 42) boardRaw else "__________________________________________"
                    val turn = rawState.optNonNullString("turn") ?: "me"
                    val p1 = rawState.optNonNullString("p1") ?: "me"
                    val winner = rawState.optNonNullString("winner") ?: ""
                    GameStateData(
                        c4Board = board,
                        c4Turn = turn,
                        c4P1 = p1,
                        c4Winner = winner,
                        rawStateJson = rawState.toString(),
                    )
                } catch (_: Throwable) {
                    GameStateData()
                }
            }

            if (normalizedType == "gma") {
                return try {
                    val answersObj = rawState.optJSONObject("answers")
                    val decodedAnswers = mutableMapOf<String, String>()
                    if (answersObj != null) {
                        val it = answersObj.keys()
                        while (it.hasNext()) {
                            val sender = it.next()
                            try {
                                val entry = answersObj.optJSONObject(sender) ?: continue
                                val ct = entry.optNonNullString("ciphertext") ?: continue
                                val iv = entry.optNonNullString("iv") ?: continue
                                val plain = PurrsCrypto.decryptStringParts(ct, iv, key)
                                if (plain.isNotEmpty() && plain != PurrsCrypto.UNABLE_TO_DECRYPT) {
                                    decodedAnswers[sender] = plain
                                }
                            } catch (_: Throwable) {
                                // Skip malformed entry safely
                            }
                        }
                    }
                    val promptIdx = if (rawState.isNull("promptIdx")) 0 else rawState.optInt("promptIdx", 0).coerceAtLeast(0)
                    val round = if (rawState.isNull("round")) 1 else rawState.optInt("round", 1).coerceAtLeast(1)
                    val updatedAt = if (rawState.isNull("updatedAt")) 0L else rawState.optLong("updatedAt", 0L).coerceAtLeast(0L)
                    GameStateData(
                        gmaPromptIdx = promptIdx,
                        gmaRound = round,
                        gmaAnswers = decodedAnswers,
                        gmaUpdatedAt = updatedAt,
                        rawStateJson = rawState.toString(),
                    )
                } catch (_: Throwable) {
                    GameStateData()
                }
            }

            if (normalizedType == "queens") {
                return try {
                    val seed = if (rawState.isNull("seed")) 1001L else rawState.optLong("seed", 1001L)
                    val round = if (rawState.isNull("round")) 1 else rawState.optInt("round", 1).coerceAtLeast(1)
                    val timesObj = rawState.optJSONObject("times")
                    val times = mutableMapOf<String, Long>()
                    if (timesObj != null) {
                        val it = timesObj.keys()
                        while (it.hasNext()) {
                            try {
                                val sender = it.next()
                                val ms = timesObj.optLong(sender, 0L)
                                if (ms > 0L) times[sender] = ms
                            } catch (_: Throwable) {
                                // Skip malformed entry safely
                            }
                        }
                    }
                    GameStateData(
                        queensSeed = seed,
                        queensRound = round,
                        queensTimes = times,
                        rawStateJson = rawState.toString(),
                    )
                } catch (_: Throwable) {
                    GameStateData()
                }
            }

            if (normalizedType == "hangman") {
                return try {
                    val round = if (rawState.isNull("round")) 1 else rawState.optInt("round", 1).coerceAtLeast(1)
                    val setter = rawState.optNonNullString("setter")?.ifBlank { "me" } ?: "me"
                    val guessed = rawState.optNonNullString("guessed")
                        ?.uppercase()
                        ?.filter { it in 'A'..'Z' }
                        ?.toList()
                        ?.distinct()
                        ?.joinToString("")
                        .orEmpty()
                    val maxWrong = if (rawState.isNull("maxWrong")) 6 else rawState.optInt("maxWrong", 6).coerceIn(3, 10)
                    val updatedAt = if (rawState.isNull("updatedAt")) 0L else rawState.optLong("updatedAt", 0L).coerceAtLeast(0L)

                    var decodedWord = ""
                    try {
                        val wordObj = rawState.optJSONObject("word")
                        if (wordObj != null) {
                            val ct = wordObj.optNonNullString("ciphertext")
                            val iv = wordObj.optNonNullString("iv")
                            if (!ct.isNullOrEmpty() && !iv.isNullOrEmpty()) {
                                val plain = PurrsCrypto.decryptStringParts(ct, iv, key)
                                if (plain.isNotEmpty() && plain != PurrsCrypto.UNABLE_TO_DECRYPT) {
                                    decodedWord = plain.trim().take(28)
                                }
                            }
                        }
                    } catch (_: Throwable) {
                        decodedWord = ""
                    }

                    var decodedHint = ""
                    try {
                        val hintObj = rawState.optJSONObject("hint")
                        if (hintObj != null) {
                            val ct = hintObj.optNonNullString("ciphertext")
                            val iv = hintObj.optNonNullString("iv")
                            if (!ct.isNullOrEmpty() && !iv.isNullOrEmpty()) {
                                val plain = PurrsCrypto.decryptStringParts(ct, iv, key)
                                if (plain.isNotEmpty() && plain != PurrsCrypto.UNABLE_TO_DECRYPT) {
                                    decodedHint = plain.trim().take(40)
                                }
                            }
                        }
                    } catch (_: Throwable) {
                        decodedHint = ""
                    }

                    GameStateData(
                        hangmanRound = round,
                        hangmanSetter = setter,
                        hangmanWord = decodedWord,
                        hangmanHint = decodedHint,
                        hangmanGuessed = guessed,
                        hangmanMaxWrong = maxWrong,
                        hangmanUpdatedAt = updatedAt,
                        rawStateJson = rawState.toString(),
                    )
                } catch (_: Throwable) {
                    GameStateData()
                }
            }

            if (normalizedType == "tango") {
                return try {
                    val seed = if (rawState.isNull("seed")) 2001L else rawState.optLong("seed", 2001L)
                    val round = if (rawState.isNull("round")) 1 else rawState.optInt("round", 1).coerceAtLeast(1)
                    val timesObj = rawState.optJSONObject("times")
                    val times = mutableMapOf<String, Long>()
                    if (timesObj != null) {
                        val it = timesObj.keys()
                        while (it.hasNext()) {
                            try {
                                val sender = it.next()
                                val ms = timesObj.optLong(sender, 0L)
                                if (ms > 0L) times[sender] = ms
                            } catch (_: Throwable) {
                                // Skip malformed entry safely
                            }
                        }
                    }
                    GameStateData(
                        tangoSeed = seed,
                        tangoRound = round,
                        tangoTimes = times,
                        rawStateJson = rawState.toString(),
                    )
                } catch (_: Throwable) {
                    GameStateData()
                }
            }

            val boardRaw = rawState.optNonNullString("board")
            val board = if (boardRaw != null && boardRaw.length == 9) boardRaw else "_________"
            val turn = rawState.optNonNullString("turn")?.ifBlank { "me" } ?: "me"
            val winner = rawState.optNonNullString("winner") ?: ""
            return GameStateData(
                tttBoard = board,
                tttTurn = turn,
                tttWinner = winner,
                rawStateJson = rawState.toString(),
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

        fun decodeMoodsMap(moodsObj: JSONObject?, key: SecretKey): Map<String, String> {
            if (moodsObj == null) return emptyMap()
            val result = mutableMapOf<String, String>()
            try {
                val it = moodsObj.keys()
                while (it.hasNext()) {
                    try {
                        val sender = it.next() ?: continue
                        if (sender.isBlank()) continue
                        val entry = moodsObj.optJSONObject(sender) ?: continue
                        val ct = entry.optNonNullString("ciphertext") ?: continue
                        val iv = entry.optNonNullString("iv") ?: continue
                        val plain = PurrsCrypto.decryptStringParts(ct, iv, key)
                        if (plain.isNotEmpty() && plain != "[Unable to decrypt]") {
                            result[sender] = plain
                        }
                    } catch (_: Throwable) {
                        // Skip malformed or undecryptable entry safely
                    }
                }
            } catch (_: Throwable) {
                return emptyMap()
            }
            return result
        }

        fun parseGroupMembers(arr: JSONArray?): List<GroupMember> {
            if (arr == null) return emptyList()
            val result = ArrayList<GroupMember>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                if (obj != null) {
                    val id = obj.optNonNullString("id") ?: obj.optNonNullString("name") ?: continue
                    val name = obj.optNonNullString("name") ?: id
                    val joinedAt = if (obj.isNull("joined_at")) 0L else obj.optLong("joined_at", 0L)
                    result.add(GroupMember(id = id, name = name, joinedAt = joinedAt))
                } else {
                    val str = arr.optString(i, "").trim()
                    if (str.isNotEmpty()) {
                        result.add(GroupMember(id = str, name = str, joinedAt = 0L))
                    }
                }
            }
            return result
        }

        fun decodePinnedNote(raw: JSONObject, key: SecretKey): PinnedItem {
            val ct = raw.optNonNullString("ciphertext") ?: ""
            val iv = raw.optNonNullString("iv") ?: ""
            val text = if (ct.isNotEmpty() && iv.isNotEmpty()) {
                PurrsCrypto.decryptStringParts(ct, iv, key)
            } else {
                ""
            }
            return PinnedItem(
                id = raw.optNonNullString("id") ?: "",
                text = text,
                by = raw.optNonNullString("by") ?: "me",
                createdAt = if (raw.isNull("created_at")) System.currentTimeMillis() else raw.optLong("created_at", System.currentTimeMillis()),
            )
        }

        fun parseAdminIds(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            val out = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "").trim()
                if (s.isNotEmpty()) out.add(s)
            }
            return out
        }

        val FEED_MEDIA_CODE_HASH: String by lazy {
            PurrsCrypto.sha256Hex("purrs-global-pet-feed-v1")
        }
    }
}
