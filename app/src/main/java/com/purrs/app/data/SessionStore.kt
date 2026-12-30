package com.purrs.app.data

import android.content.Context
import android.content.SharedPreferences
import com.purrs.app.crypto.PurrsCrypto
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class SavedCredentials(
    val secretCode: String,
    val sender: String,
)

data class UserPreferences(
    val experienceMode: ExperienceMode? = null, // null on first launch until user picks Classic or Comfort
    val darkMode: Boolean = false,
    val accent: PurrsAccent = PurrsAccent.SLATE,
    val compactMode: Boolean = false,
    val largeText: Boolean = false,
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

    fun getOrCreateDeviceId(): String {
        val existing = runCatching { prefs.getString(KEY_DEVICE_ID, null)?.trim() }.getOrNull()
        if (!existing.isNullOrEmpty()) return existing
        val created = "dev-${UUID.randomUUID()}"
        runCatching { prefs.edit().putString(KEY_DEVICE_ID, created).apply() }
        return created
    }

    fun saveSession(
        secretCode: String,
        sender: String,
        roomHash: String? = null,
        isGroup: Boolean? = null,
        groupName: String? = null,
    ) {
        val cleanCode = secretCode.trim()
        val cleanSender = sender.trim()
        if (cleanCode.isEmpty() || cleanSender.isEmpty()) return

        prefs.edit()
            .putString(KEY_CODE, cleanCode)
            .putString(KEY_SENDER, cleanSender)
            .apply()

        val hash = roomHash ?: PurrsCrypto.sha256Hex(cleanCode)
        val existing = loadSavedRooms().firstOrNull { it.roomHash == hash }
        rememberRoom(
            SavedRoom(
                secretCode = cleanCode,
                roomHash = hash,
                sender = cleanSender,
                isLegacyRoom = if (isGroup == true) false else (existing?.isLegacyRoom ?: PurrsConstants.isLegacyTwoUserSender(cleanSender)),
                isGroup = isGroup ?: (existing?.isGroup ?: false),
                groupName = groupName?.takeIf { it.isNotBlank() } ?: (existing?.groupName ?: ""),
                lastUsedAt = System.currentTimeMillis(),
            )
        )
    }

    fun loadSession(): SavedCredentials? {
        return runCatching {
            val code = prefs.getString(KEY_CODE, null)?.trim()
            val sender = prefs.getString(KEY_SENDER, null)?.trim()
            if (code.isNullOrEmpty() || sender.isNullOrEmpty()) null
            else SavedCredentials(secretCode = code, sender = sender)
        }.getOrNull()
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_CODE)
            .remove(KEY_SENDER)
            .apply()
    }

    fun rememberRoom(room: SavedRoom) {
        val existing = loadSavedRooms().toMutableList()
        existing.removeAll { it.roomHash == room.roomHash }
        existing.add(0, room)
        saveRoomsList(existing.take(MAX_SAVED_ROOMS))
    }

    fun removeSavedRoom(roomHash: String) {
        val filtered = loadSavedRooms().filterNot { it.roomHash == roomHash }
        saveRoomsList(filtered)
    }

    fun loadSavedRooms(): List<SavedRoom> {
        val raw = runCatching { prefs.getString(KEY_SAVED_ROOMS, null) }.getOrNull()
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
        runCatching {
            val legacySession = loadSession()
            if (legacySession != null) {
                val hash = PurrsCrypto.sha256Hex(legacySession.secretCode)
                if (parsed.none { it.roomHash == hash }) {
                    val migrated = SavedRoom(
                        secretCode = legacySession.secretCode,
                        roomHash = hash,
                        sender = legacySession.sender,
                        isLegacyRoom = PurrsConstants.isLegacyTwoUserSender(legacySession.sender),
                        lastUsedAt = System.currentTimeMillis(),
                    )
                    parsed.add(0, migrated)
                    saveRoomsList(parsed)
                }
            }
        }

        return parsed.sortedByDescending { it.lastUsedAt }
    }

    private fun saveRoomsList(rooms: List<SavedRoom>) {
        val arr = JSONArray()
        for (room in rooms) {
            arr.put(
                JSONObject()
                    .put("code", room.secretCode)
                    .put("hash", room.roomHash)
                    .put("sender", room.sender)
                    .put("legacy", room.isLegacyRoom)
                    .put("isGroup", room.isGroup)
                    .put("groupName", room.groupName)
                    .put("lastUsedAt", room.lastUsedAt)
            )
        }
        prefs.edit().putString(KEY_SAVED_ROOMS, arr.toString()).apply()
    }

    /**
     * Synchronously wipes all stored credentials, unlocked rooms, and preferences for instant panic exit.
     */
    fun wipeAllSync() {
        prefs.edit().clear().commit()
    }

    fun loadPreferences(): UserPreferences {
        return runCatching {
            val modeKey = runCatching { prefs.getString(KEY_EXPERIENCE_MODE, null) }.getOrNull()
            var mode = ExperienceMode.entries.firstOrNull { it.key == modeKey }

            // Existing Room 1 users upgrading from earlier versions skip first-launch mode onboarding
            if (mode == null && loadSession() != null) {
                mode = ExperienceMode.CLASSIC
                runCatching { prefs.edit().putString(KEY_EXPERIENCE_MODE, mode.key).apply() }
            }

            val dark = runCatching { prefs.getBoolean(KEY_DARK, false) }.getOrDefault(false)
            val accentKey = runCatching { prefs.getString(KEY_ACCENT, PurrsAccent.SLATE.key) }.getOrNull()
            val accent = PurrsAccent.entries.firstOrNull { it.key == accentKey } ?: PurrsAccent.SLATE
            val compact = runCatching { prefs.getBoolean(KEY_COMPACT, false) }.getOrDefault(false)
            val largeText = runCatching { prefs.getBoolean(KEY_LARGE_TEXT, false) }.getOrDefault(false)
            UserPreferences(
                experienceMode = mode,
                darkMode = dark,
                accent = accent,
                compactMode = compact,
                largeText = largeText,
            )
        }.getOrElse { UserPreferences() }
    }

    fun savePreferences(userPrefs: UserPreferences) {
        val editor = prefs.edit()
            .putBoolean(KEY_DARK, userPrefs.darkMode)
            .putString(KEY_ACCENT, userPrefs.accent.key)
            .putBoolean(KEY_COMPACT, userPrefs.compactMode)
            .putBoolean(KEY_LARGE_TEXT, userPrefs.largeText)
        if (userPrefs.experienceMode != null) {
            editor.putString(KEY_EXPERIENCE_MODE, userPrefs.experienceMode.key)
        } else {
            editor.remove(KEY_EXPERIENCE_MODE)
        }
        editor.apply()
    }

    companion object {
        private const val PREFS_NAME = "purrs_native_prefs"
        private const val KEY_CODE = "saved_secret_code"
        private const val KEY_SENDER = "saved_sender"
        private const val KEY_DEVICE_ID = "purrs_device_id"
        private const val KEY_SAVED_ROOMS = "saved_rooms_v1"
        private const val KEY_EXPERIENCE_MODE = "pref_experience_mode"
        private const val KEY_DARK = "pref_dark_mode"
        private const val KEY_ACCENT = "pref_accent"
        private const val KEY_COMPACT = "pref_compact_mode"
        private const val KEY_LARGE_TEXT = "pref_large_text"
        private const val MAX_SAVED_ROOMS = 20
    }
}
