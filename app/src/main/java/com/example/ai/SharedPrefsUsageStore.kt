package com.example.ai

import android.content.Context
import android.content.SharedPreferences

class SharedPrefsUsageStore(context: Context) : UsageStore {
  private val prefs: SharedPreferences =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  override fun getDailyCount(dateKey: String, scope: String): Int =
    prefs.getInt(key(dateKey, scope), 0)

  @Synchronized
  override fun incrementDailyCount(dateKey: String, scope: String): Int {
    val k = key(dateKey, scope)
    val next = prefs.getInt(k, 0) + 1
    prefs.edit().putInt(k, next).apply()
    return next
  }

  private fun key(dateKey: String, scope: String): String = "usage_${dateKey}_$scope"

  companion object {
    private const val PREFS_NAME = "ovobrian_usage_limits"
  }
}
