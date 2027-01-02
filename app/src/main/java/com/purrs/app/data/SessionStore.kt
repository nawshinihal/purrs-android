package com.purrs.app.data

import android.content.Context
import android.content.SharedPreferences
import com.purrs.app.crypto.PurrsCrypto
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class SavedCredentials(
    val secretCode: String,
    val sender: String,
    val displayName: String = "",
)

data class UserPreferences(
    val experienceMode: ExperienceMode? = ExperienceMode.CLASSIC,
    val darkMode: Boolean = false,
    val accent: PurrsAccent = PurrsAccent.SLATE,
    val compactMode: Boolean = false,
    val largeText: Boolean = false,
    val autoSaveMedia: Boolean = true,
    val saveVideosWifiOnly: Boolean = true,
) {
    val effectiveMode: ExperienceMode
        get() = experienceMode ?: ExperienceMode.CLASSIC

    val isComfortMode: Boolean
        get() = effectiveMode == ExperienceMode.COMFORT
}

/**
 * Device-local app-private preference store for Experience Mode, theme preferences,
 * active session, and discreetly remembered unlocked rooms on this device only.
 */
class SessionStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getOrCreateDeviceId(): String = try {
        val existing = prefs.getString(KEY_DEVICE_ID, null)?.trim()
        if (!existing.isNullOrEmpty()) {
            existing
        } else {
            val created = "dev-${UUID.randomUUID()}"
            prefs.edit().putString(KEY_DEVICE_ID, created).apply()
            created
        }
    } catch (_: Throwable) {
        "dev-${UUID.randomUUID()}"
    }

    fun saveSession(
        secretCode: String,
        sender: String,
        roomHash: String? = null,
        isGroup: Boolean? = null,
        groupName: String? = null,
        displayName: String? = null,
    ) {
        try {
            val cleanCode = secretCode.trim()
            val cleanSender = sender.trim()
            if (cleanCode.isEmpty() || cleanSender.isEmpty()) return

            val hash = roomHash ?: PurrsCrypto.sha256Hex(cleanCode)
            val existing = loadSavedRooms().firstOrNull { it.roomHash == hash }
            val resolvedDisplayName = displayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: existing?.displayName?.takeIf { it.isNotEmpty() }
                ?: ""

            prefs.edit()
                .putString(KEY_CODE, cleanCode)
                .putString(KEY_SENDER, cleanSender)
                .putString(KEY_DISPLAY_NAME, resolvedDisplayName)
                .apply()

            rememberRoom(
                SavedRoom(
                    secretCode = cleanCode,
                    roomHash = hash,
                    sender = cleanSender,
                    displayName = resolvedDisplayName,
                    partnerLabel = existing?.partnerLabel ?: "",
                    isLegacyRoom = if (isGroup == true) false else (existing?.isLegacyRoom ?: PurrsConstants.isLegacyTwoUserSender(cleanSender)),
                    isGroup = isGroup ?: (existing?.isGroup ?: false),
                    groupName = groupName?.takeIf { it.isNotBlank() } ?: (existing?.groupName ?: ""),
                    lastUsedAt = System.currentTimeMillis(),
                )
            )
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    fun updateRoomPartnerLabel(roomHash: String, partnerLabel: String) {
        try {
            val cleanHash = roomHash.trim()
            val cleanLabel = partnerLabel.trim().take(32)
            if (cleanHash.isEmpty() || cleanLabel.isEmpty()) return
            val rooms = loadSavedRooms()
            var changed = false
            val updated = rooms.map { r ->
                if (r.roomHash == cleanHash && !r.isGroup && r.partnerLabel != cleanLabel) {
                    changed = true
                    r.copy(partnerLabel = cleanLabel)
                } else {
                    r
                }
            }
            if (changed) {
                saveRoomsList(updated)
            }
        } catch (_: Throwable) {
            // Best-effort metadata update
        }
    }

    fun loadSession(): SavedCredentials? = try {
        val code = prefs.getString(KEY_CODE, null)?.trim()
        val sender = prefs.getString(KEY_SENDER, null)?.trim()
        if (code.isNullOrEmpty() || sender.isNullOrEmpty()) {
            null
        } else {
            val displayName = prefs.getString(KEY_DISPLAY_NAME, "")?.trim().orEmpty()
            SavedCredentials(secretCode = code, sender = sender, displayName = displayName)
        }
    } catch (_: Throwable) {
        null
    }

    fun clearSession() {
        try {
            prefs.edit()
                .remove(KEY_CODE)
                .remove(KEY_SENDER)
                .remove(KEY_DISPLAY_NAME)
                .apply()
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    fun rememberRoom(room: SavedRoom) {
        try {
            val existing = loadSavedRooms().toMutableList()
            existing.removeAll { it.roomHash == room.roomHash }
            existing.add(0, room)
            saveRoomsList(existing.take(MAX_SAVED_ROOMS))
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    fun removeSavedRoom(roomHash: String) {
        try {
            val filtered = loadSavedRooms().filterNot { it.roomHash == roomHash }
            saveRoomsList(filtered)
            clearRoomUnreadCount(roomHash)
            removeRoomLastReadTs(roomHash)
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    fun loadSavedRooms(): List<SavedRoom> = try {
        val raw = prefs.getString(KEY_SAVED_ROOMS, null)
        val parsed = mutableListOf<SavedRoom>()
        if (!raw.isNullOrEmpty()) {
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val code = obj.optString("code", "").trim()
                    val hash = obj.optString("hash", "").trim()
                    val sender = obj.optString("sender", "").trim()
                    if (code.isNotEmpty() && hash.isNotEmpty() && sender.isNotEmpty()) {
                        parsed.add(
                            SavedRoom(
                                secretCode = code,
                                roomHash = hash,
                                sender = sender,
                                displayName = obj.optString("displayName", ""),
                                partnerLabel = obj.optString("partnerLabel", ""),
                                isLegacyRoom = obj.optBoolean(
                                    "legacy",
                                    PurrsConstants.isLegacyTwoUserSender(sender),
                                ),
                                isGroup = obj.optBoolean("isGroup", false),
                                groupName = obj.optString("groupName", ""),
                                lastUsedAt = obj.optLong("lastUsedAt", 0L),
                            )
                        )
                    }
                }
            }
        }

        // Migrate any legacy single saved session into savedRooms automatically
        val legacySession = loadSession()
        if (legacySession != null) {
            val hash = PurrsCrypto.sha256Hex(legacySession.secretCode)
            if (parsed.none { it.roomHash == hash }) {
                val migrated = SavedRoom(
                    secretCode = legacySession.secretCode,
                    roomHash = hash,
                    sender = legacySession.sender,
                    displayName = legacySession.displayName,
                    isLegacyRoom = PurrsConstants.isLegacyTwoUserSender(legacySession.sender),
                    lastUsedAt = System.currentTimeMillis(),
                )
                parsed.add(0, migrated)
                saveRoomsList(parsed)
            }
        }

        parsed.sortedByDescending { it.lastUsedAt }
    } catch (_: Throwable) {
        emptyList()
    }

    private fun saveRoomsList(rooms: List<SavedRoom>) {
        try {
            val arr = JSONArray()
            for (room in rooms) {
                arr.put(
                    JSONObject()
                        .put("code", room.secretCode)
                        .put("hash", room.roomHash)
                        .put("sender", room.sender)
                        .put("displayName", room.displayName)
                        .put("partnerLabel", room.partnerLabel)
                        .put("legacy", room.isLegacyRoom)
                        .put("isGroup", room.isGroup)
                        .put("groupName", room.groupName)
                        .put("lastUsedAt", room.lastUsedAt)
                )
            }
            prefs.edit().putString(KEY_SAVED_ROOMS, arr.toString()).apply()
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    /**
     * Synchronously wipes all stored credentials, unlocked rooms, and preferences for instant panic exit.
     */
    fun wipeAllSync() {
        try {
            prefs.edit().clear().commit()
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    fun hasSeenWelcome(): Boolean = try {
        if (prefs.getBoolean(KEY_HAS_SEEN_WELCOME, false)) {
            true
        } else {
            // Returning users upgrading from earlier versions skip the first-launch welcome screen
            val isReturning = loadSession() != null || prefs.contains(KEY_EXPERIENCE_MODE)
            if (isReturning) {
                prefs.edit().putBoolean(KEY_HAS_SEEN_WELCOME, true).apply()
                true
            } else {
                false
            }
        }
    } catch (_: Throwable) {
        true
    }

    fun markWelcomeSeen() {
        try {
            prefs.edit().putBoolean(KEY_HAS_SEEN_WELCOME, true).apply()
        } catch (_: Throwable) {
            // Best-effort persistence
        }
    }

    fun loadPreferences(): UserPreferences = try {
        val modeKey = try {
            prefs.getString(KEY_EXPERIENCE_MODE, null)
        } catch (_: Throwable) {
            null
        }
        val mode = ExperienceMode.entries.firstOrNull { it.key == modeKey } ?: ExperienceMode.CLASSIC

        val dark = try { prefs.getBoolean(KEY_DARK, false) } catch (_: Throwable) { false }
        val accentKey = try { prefs.getString(KEY_ACCENT, PurrsAccent.SLATE.key) } catch (_: Throwable) { PurrsAccent.SLATE.key }
        val accent = PurrsAccent.entries.firstOrNull { it.key == accentKey } ?: PurrsAccent.SLATE
        val compact = try { prefs.getBoolean(KEY_COMPACT, false) } catch (_: Throwable) { false }
        val largeText = try { prefs.getBoolean(KEY_LARGE_TEXT, false) } catch (_: Throwable) { false }
        val autoSaveMedia = try { prefs.getBoolean(KEY_AUTO_SAVE_MEDIA, true) } catch (_: Throwable) { true }
        val saveVideosWifiOnly = try { prefs.getBoolean(KEY_SAVE_VIDEOS_WIFI_ONLY, true) } catch (_: Throwable) { true }
        UserPreferences(
            experienceMode = mode,
            darkMode = dark,
            accent = accent,
            compactMode = compact,
            largeText = largeText,
            autoSaveMedia = autoSaveMedia,
            saveVideosWifiOnly = saveVideosWifiOnly,
        )
    } catch (_: Throwable) {
        UserPreferences()
    }

    fun savePreferences(userPrefs: UserPreferences) {
        try {
            val editor = prefs.edit()
                .putBoolean(KEY_DARK, userPrefs.darkMode)
                .putString(KEY_ACCENT, userPrefs.accent.key)
                .putBoolean(KEY_COMPACT, userPrefs.compactMode)
                .putBoolean(KEY_LARGE_TEXT, userPrefs.largeText)
                .putBoolean(KEY_AUTO_SAVE_MEDIA, userPrefs.autoSaveMedia)
                .putBoolean(KEY_SAVE_VIDEOS_WIFI_ONLY, userPrefs.saveVideosWifiOnly)
            if (userPrefs.experienceMode != null) {
                editor.putString(KEY_EXPERIENCE_MODE, userPrefs.experienceMode.key)
            } else {
                editor.remove(KEY_EXPERIENCE_MODE)
            }
            editor.apply()
        } catch (_: Throwable) {
            // Best-effort persistence
        }
    }

    fun loadSavedMediaPathsSnapshot(): Map<String, String> = try {
        val map = loadAutoSavedMediaMap()
        val out = HashMap<String, String>(map.length())
        val it = map.keys()
        while (it.hasNext()) {
            val key = it.next()
            val path = map.optString(key, "").trim()
            if (key.isNotEmpty() && path.isNotEmpty()) {
                out[key] = path
            }
        }
        out
    } catch (_: Throwable) {
        emptyMap()
    }

    fun isMediaAutoSaved(mediaKey: String): Boolean = try {
        val clean = mediaKey.trim()
        if (clean.isEmpty()) {
            false
        } else {
            val map = loadAutoSavedMediaMap()
            map.has(clean)
        }
    } catch (_: Throwable) {
        false
    }

    fun getSavedLocalMediaPath(mediaKey: String): String? = try {
        val clean = mediaKey.trim()
        if (clean.isEmpty()) {
            null
        } else {
            val path = loadAutoSavedMediaMap().optString(clean, "").trim()
            if (path.isNotEmpty()) {
                val f = File(path)
                if (f.exists() && f.length() > 0L) path else null
            } else {
                null
            }
        }
    } catch (_: Throwable) {
        null
    }

    @Synchronized
    fun markMediaAutoSaved(mediaKey: String, localPath: String) {
        try {
            val cleanKey = mediaKey.trim()
            val cleanPath = localPath.trim()
            if (cleanKey.isEmpty() || cleanPath.isEmpty()) return
            val map = loadAutoSavedMediaMap()
            map.put(cleanKey, cleanPath)
            // Keep index bounded cleanly while preserving most recent entries
            if (map.length() > MAX_SAVED_MEDIA_ENTRIES) {
                val keys = mutableListOf<String>()
                val it = map.keys()
                while (it.hasNext()) keys.add(it.next())
                val dropCount = keys.size - MAX_SAVED_MEDIA_ENTRIES
                for (i in 0 until dropCount) {
                    map.remove(keys[i])
                }
            }
            prefs.edit().putString(KEY_AUTO_SAVED_MEDIA_MAP, map.toString()).apply()
        } catch (_: Throwable) {
            // Best-effort persistence
        }
    }

    private fun loadAutoSavedMediaMap(): JSONObject = try {
        val raw = prefs.getString(KEY_AUTO_SAVED_MEDIA_MAP, null)
        if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw)
    } catch (_: Throwable) {
        JSONObject()
    }

    fun getRoomLastReadTs(roomHash: String): Long = try {
        val clean = roomHash.trim()
        if (clean.isEmpty()) 0L else loadRoomLastReadMap().optLong(clean, 0L)
    } catch (_: Throwable) {
        0L
    }

    @Synchronized
    fun setRoomLastReadTs(roomHash: String, ts: Long) {
        try {
            val clean = roomHash.trim()
            if (clean.isEmpty() || ts <= 0L) return
            val map = loadRoomLastReadMap()
            val prev = map.optLong(clean, 0L)
            if (ts > prev) {
                map.put(clean, ts)
                prefs.edit().putString(KEY_ROOM_LAST_READ_TS, map.toString()).apply()
            }
        } catch (_: Throwable) {
            // Best-effort persistence
        }
    }

    private fun loadRoomLastReadMap(): JSONObject = try {
        val raw = prefs.getString(KEY_ROOM_LAST_READ_TS, null)
        if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw)
    } catch (_: Throwable) {
        JSONObject()
    }

    @Synchronized
    private fun removeRoomLastReadTs(roomHash: String) {
        try {
            val clean = roomHash.trim()
            if (clean.isEmpty()) return
            val map = loadRoomLastReadMap()
            if (map.has(clean)) {
                map.remove(clean)
                prefs.edit().putString(KEY_ROOM_LAST_READ_TS, map.toString()).apply()
            }
        } catch (_: Throwable) {
            // Best-effort cleanup
        }
    }

    fun loadRoomUnreadCounts(): Map<String, Int> = try {
        val map = loadRoomUnreadCountsJson()
        val result = LinkedHashMap<String, Int>(map.length())
        val it = map.keys()
        while (it.hasNext()) {
            val key = it.next().trim()
            val count = map.optInt(key, 0)
            if (key.isNotEmpty() && count > 0) {
                result[key] = count
            }
        }
        result
    } catch (_: Throwable) {
        emptyMap()
    }

    @Synchronized
    fun saveRoomUnreadCounts(counts: Map<String, Int>) {
        try {
            val obj = JSONObject()
            for ((rawKey, count) in counts) {
                val key = rawKey.trim()
                if (key.isNotEmpty() && count > 0) {
                    obj.put(key, count.coerceAtMost(MAX_PERSISTED_UNREAD_COUNT))
                }
            }
            prefs.edit().putString(KEY_ROOM_UNREAD_COUNTS, obj.toString()).apply()
        } catch (_: Throwable) {
            // Best-effort persistence
        }
    }

    @Synchronized
    fun incrementRoomUnreadCount(roomHash: String, delta: Int = 1): Int {
        return try {
            val clean = roomHash.trim()
            if (clean.isEmpty() || delta <= 0) return 0
            val map = loadRoomUnreadCountsJson()
            val next = (map.optInt(clean, 0).coerceAtLeast(0) + delta)
                .coerceAtMost(MAX_PERSISTED_UNREAD_COUNT)
            map.put(clean, next)
            prefs.edit().putString(KEY_ROOM_UNREAD_COUNTS, map.toString()).apply()
            next
        } catch (_: Throwable) {
            0
        }
    }

    @Synchronized
    fun clearRoomUnreadCount(roomHash: String) {
        try {
            val clean = roomHash.trim()
            if (clean.isEmpty()) return
            val map = loadRoomUnreadCountsJson()
            if (map.has(clean)) {
                map.remove(clean)
                prefs.edit().putString(KEY_ROOM_UNREAD_COUNTS, map.toString()).apply()
            }
        } catch (_: Throwable) {
            // Best-effort persistence
        }
    }

    private fun loadRoomUnreadCountsJson(): JSONObject = try {
        val raw = prefs.getString(KEY_ROOM_UNREAD_COUNTS, null)
        if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw)
    } catch (_: Throwable) {
        JSONObject()
    }

    // ---------- Feed Profile Auth (@handle + 6-digit PIN) Persistence ----------

    fun saveFeedToken(token: String?) {
        try {
            val clean = token?.trim().orEmpty()
            if (clean.isEmpty()) {
                prefs.edit().remove(KEY_FEED_TOKEN).apply()
            } else {
                prefs.edit().putString(KEY_FEED_TOKEN, clean).apply()
            }
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    fun loadFeedToken(): String? = try {
        prefs.getString(KEY_FEED_TOKEN, null)?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: Throwable) {
        null
    }

    fun saveFeedUser(user: FeedUser?) {
        try {
            if (user == null || user.id.isBlank() || user.handle.isBlank()) {
                prefs.edit().remove(KEY_FEED_USER).apply()
                return
            }
            val json = JSONObject()
                .put("id", user.id.trim())
                .put("handle", user.handle.trim())
                .put("displayName", user.displayName.trim().ifEmpty { user.handle.trim() })
                .put("hasRecoveryPhone", user.hasRecoveryPhone)
            val avatar = user.avatarUrl?.trim()?.takeIf { it.isNotEmpty() }
            if (avatar != null) {
                json.put("avatarUrl", avatar)
            }
            prefs.edit().putString(KEY_FEED_USER, json.toString()).apply()
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    fun loadFeedUser(): FeedUser? = try {
        val raw = prefs.getString(KEY_FEED_USER, null)?.trim()
        if (raw.isNullOrEmpty()) {
            null
        } else {
            val json = JSONObject(raw)
            val id = json.optString("id", "").trim()
            val handle = json.optString("handle", "").trim()
            if (id.isEmpty() || handle.isEmpty()) {
                null
            } else {
                val displayName = json.optString("displayName", handle).trim().ifEmpty { handle }
                val avatarUrl = if (json.has("avatarUrl") && !json.isNull("avatarUrl")) {
                    json.optString("avatarUrl", "").trim().takeIf { it.isNotEmpty() }
                } else {
                    null
                }
                FeedUser(
                    id = id,
                    handle = handle,
                    displayName = displayName,
                    avatarUrl = avatarUrl,
                    hasRecoveryPhone = json.optBoolean("hasRecoveryPhone", false),
                )
            }
        }
    } catch (_: Throwable) {
        null
    }

    fun saveFeedSession(token: String, user: FeedUser) {
        saveFeedToken(token)
        saveFeedUser(user)
    }

    fun clearFeedSession() {
        try {
            prefs.edit()
                .remove(KEY_FEED_TOKEN)
                .remove(KEY_FEED_USER)
                .apply()
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    fun loadBlockedUsers(): List<BlockedEntry> = try {
        val raw = prefs.getString(KEY_BLOCKED_USERS, null)?.trim()
        if (raw.isNullOrEmpty()) {
            emptyList()
        } else {
            val arr = JSONArray(raw)
            val out = ArrayList<BlockedEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val label = obj.optString("label", "").trim()
                if (id.isEmpty() || label.isEmpty()) continue
                out.add(
                    BlockedEntry(
                        id = id,
                        label = label,
                        roomCode = obj.optString("roomCode", "").trim(),
                        blockedAt = obj.optLong("blockedAt", 0L),
                    )
                )
            }
            out.sortedByDescending { it.blockedAt }
        }
    } catch (_: Throwable) {
        emptyList()
    }

    private fun saveBlockedUsers(list: List<BlockedEntry>) {
        try {
            val arr = JSONArray()
            list.take(MAX_BLOCKED_USERS).forEach { entry ->
                arr.put(
                    JSONObject()
                        .put("id", entry.id)
                        .put("label", entry.label)
                        .put("roomCode", entry.roomCode)
                        .put("blockedAt", entry.blockedAt)
                )
            }
            prefs.edit().putString(KEY_BLOCKED_USERS, arr.toString()).apply()
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    fun addBlockedUser(entry: BlockedEntry): List<BlockedEntry> {
        val cleanId = entry.id.trim()
        if (cleanId.isEmpty()) return loadBlockedUsers()
        val current = loadBlockedUsers().filterNot { it.id.equals(cleanId, ignoreCase = true) }
        val updated = listOf(entry.copy(id = cleanId)) + current
        saveBlockedUsers(updated)
        return updated
    }

    fun removeBlockedUser(id: String): List<BlockedEntry> {
        val cleanId = id.trim()
        val updated = loadBlockedUsers().filterNot { it.id.equals(cleanId, ignoreCase = true) }
        saveBlockedUsers(updated)
        return updated
    }

    fun recordLocalReport(
        targetId: String,
        targetLabel: String,
        targetType: String,
        reason: String,
    ) {
        try {
            val raw = prefs.getString(KEY_SUBMITTED_REPORTS, null)?.trim()
            val arr = if (!raw.isNullOrEmpty()) runCatching { JSONArray(raw) }.getOrDefault(JSONArray()) else JSONArray()
            val next = JSONArray()
            next.put(
                JSONObject()
                    .put("targetId", targetId.trim())
                    .put("targetLabel", targetLabel.trim().take(80))
                    .put("targetType", targetType.trim())
                    .put("reason", reason.trim().take(240))
                    .put("createdAt", System.currentTimeMillis())
            )
            val keep = minOf(arr.length(), MAX_LOCAL_REPORTS - 1)
            for (i in 0 until keep) {
                arr.optJSONObject(i)?.let { next.put(it) }
            }
            prefs.edit().putString(KEY_SUBMITTED_REPORTS, next.toString()).apply()
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    companion object {
        private const val PREFS_NAME = "purrs_native_prefs"
        private const val KEY_CODE = "saved_secret_code"
        private const val KEY_SENDER = "saved_sender"
        private const val KEY_DISPLAY_NAME = "saved_display_name"
        private const val KEY_DEVICE_ID = "purrs_device_id"
        private const val KEY_SAVED_ROOMS = "saved_rooms_v1"
        private const val KEY_HAS_SEEN_WELCOME = "has_seen_welcome_v1"
        private const val KEY_EXPERIENCE_MODE = "pref_experience_mode"
        private const val KEY_DARK = "pref_dark_mode"
        private const val KEY_ACCENT = "pref_accent"
        private const val KEY_COMPACT = "pref_compact_mode"
        private const val KEY_LARGE_TEXT = "pref_large_text"
        private const val KEY_AUTO_SAVE_MEDIA = "pref_auto_save_media"
        private const val KEY_SAVE_VIDEOS_WIFI_ONLY = "pref_save_videos_wifi_only"
        private const val KEY_AUTO_SAVED_MEDIA_MAP = "auto_saved_media_map_v1"
        private const val KEY_ROOM_LAST_READ_TS = "room_last_read_ts_v1"
        private const val KEY_ROOM_UNREAD_COUNTS = "room_unread_counts_v1"
        private const val KEY_FEED_TOKEN = "feed_auth_token_v1"
        private const val KEY_FEED_USER = "feed_auth_user_v1"
        private const val KEY_BLOCKED_USERS = "blocked_users_v1"
        private const val KEY_SUBMITTED_REPORTS = "submitted_reports_v1"
        private const val MAX_SAVED_ROOMS = 20
        private const val MAX_SAVED_MEDIA_ENTRIES = 600
        private const val MAX_PERSISTED_UNREAD_COUNT = 999
        private const val MAX_BLOCKED_USERS = 200
        private const val MAX_LOCAL_REPORTS = 100
    }
}
