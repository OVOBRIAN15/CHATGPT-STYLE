package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.ThemeMode

class ThemePreferences(context: Context) {
  private val prefs: SharedPreferences =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun loadThemeMode(): ThemeMode {
    val saved = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
    return ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.SYSTEM
  }

  fun saveThemeMode(mode: ThemeMode) {
    prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
  }

  fun loadCompactMessages(): Boolean = prefs.getBoolean(KEY_COMPACT_MESSAGES, false)

  fun saveCompactMessages(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_COMPACT_MESSAGES, enabled).apply()
  }

  fun loadEnterToSend(): Boolean = prefs.getBoolean(KEY_ENTER_TO_SEND, true)

  fun saveEnterToSend(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_ENTER_TO_SEND, enabled).apply()
  }

  companion object {
    private const val PREFS_NAME = "ovobrian_ai_phase1_prefs"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_COMPACT_MESSAGES = "compact_messages"
    private const val KEY_ENTER_TO_SEND = "enter_to_send"
  }
}
