package com.purrs.app.data

import android.content.Context
import android.content.SharedPreferences

data class SavedCredentials(
    val secretCode: String,
    val sender: String,
)

data class UserPreferences(
    val darkMode: Boolean = false,
    val accent: PurrsAccent = PurrsAccent.SLATE,
    val compactMode: Boolean = false,
)

/**
 * Lightweight app-private preference store for optional "Stay logged in" session and theme prefs.
 */
class SessionStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveSession(secretCode: String, sender: String) {
        prefs.edit()
            .putString(KEY_CODE, secretCode)
            .putString(KEY_SENDER, sender)
            .apply()
    }

    fun loadSession(): SavedCredentials? {
        val code = prefs.getString(KEY_CODE, null)?.trim()
        val sender = prefs.getString(KEY_SENDER, null)
        if (code.isNullOrEmpty() || (sender != "me" && sender != "him")) return null
        return SavedCredentials(secretCode = code, sender = sender)
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_CODE)
            .remove(KEY_SENDER)
            .apply()
    }

    /**
     * Synchronously wipes all stored credentials and preferences for instant panic exit.
     */
    fun wipeAllSync() {
        prefs.edit().clear().commit()
    }

    fun loadPreferences(): UserPreferences {
        val dark = prefs.getBoolean(KEY_DARK, false)
        val accentKey = prefs.getString(KEY_ACCENT, PurrsAccent.SLATE.key)
        val accent = PurrsAccent.entries.firstOrNull { it.key == accentKey } ?: PurrsAccent.SLATE
        val compact = prefs.getBoolean(KEY_COMPACT, false)
        return UserPreferences(darkMode = dark, accent = accent, compactMode = compact)
    }

    fun savePreferences(userPrefs: UserPreferences) {
        prefs.edit()
            .putBoolean(KEY_DARK, userPrefs.darkMode)
            .putString(KEY_ACCENT, userPrefs.accent.key)
            .putBoolean(KEY_COMPACT, userPrefs.compactMode)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "purrs_native_prefs"
        private const val KEY_CODE = "saved_secret_code"
        private const val KEY_SENDER = "saved_sender"
        private const val KEY_DARK = "pref_dark_mode"
        private const val KEY_ACCENT = "pref_accent"
        private const val KEY_COMPACT = "pref_compact_mode"
    }
}
