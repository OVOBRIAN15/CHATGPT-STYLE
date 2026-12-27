package com.example.data

import com.example.model.ConversationGroup
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * API 24+ safe UTC ISO-8601 conversion and local calendar-day grouping helpers.
 */
object TimestampUtils {
  private val ISO_FORMAT_MS = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"
  private val ISO_FORMAT_SEC = "yyyy-MM-dd'T'HH:mm:ss'Z'"
  private val ISO_WITH_OFFSET_REGEX =
    Regex("^(\\d{4}-\\d{2}-\\d{2})T(\\d{2}:\\d{2}:\\d{2})(?:\\.(\\d+))?(Z|[+-]\\d{2}:?\\d{2})?$")

  fun epochMsToIsoUtc(epochMs: Long): String {
    val formatter =
      SimpleDateFormat(ISO_FORMAT_MS, Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
      }
    return formatter.format(Date(epochMs))
  }

  fun parseIsoToEpochMs(raw: String?, fallbackMs: Long = System.currentTimeMillis()): Long {
    if (raw.isNullOrBlank()) return fallbackMs
    val trimmed = raw.trim()
    val match = ISO_WITH_OFFSET_REGEX.matchEntire(trimmed) ?: return fallbackMs

    val datePart = match.groupValues[1]
    val timePart = match.groupValues[2]
    val fractionRaw = match.groupValues[3]
    val zoneRaw = match.groupValues[4].ifEmpty { "Z" }

    val millisStr =
      when {
        fractionRaw.isEmpty() -> "000"
        fractionRaw.length >= 3 -> fractionRaw.substring(0, 3)
        else -> fractionRaw.padEnd(3, '0')
      }

    val normalizedZone =
      when {
        zoneRaw == "Z" -> "+0000"
        zoneRaw.contains(":") -> zoneRaw.replace(":", "")
        else -> zoneRaw
      }

    return runCatching {
      val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US)
      fmt.parse("${datePart}T${timePart}.${millisStr}${normalizedZone}")?.time ?: fallbackMs
    }.getOrElse {
      runCatching {
        val fmt =
          SimpleDateFormat(ISO_FORMAT_SEC, Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
          }
        fmt.parse(trimmed)?.time ?: fallbackMs
      }.getOrDefault(fallbackMs)
    }
  }

  fun formatMessageTime(epochMs: Long, locale: Locale = Locale.getDefault()): String =
    SimpleDateFormat("h:mm a", locale).format(Date(epochMs))

  /**
   * Assigns a conversation timestamp to Today, Yesterday, Previous 7 Days,
   * Previous 30 Days, or Older using local calendar day boundaries.
   */
  fun groupForTimestamp(
    updatedAtEpochMs: Long,
    nowEpochMs: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
  ): ConversationGroup {
    val startOfToday =
      Calendar.getInstance(timeZone).apply {
        timeInMillis = nowEpochMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
      }

    if (updatedAtEpochMs >= startOfToday.timeInMillis) {
      return ConversationGroup.TODAY
    }

    val startOfYesterday = (startOfToday.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (updatedAtEpochMs >= startOfYesterday.timeInMillis) {
      return ConversationGroup.YESTERDAY
    }

    val startOf7DaysAgo = (startOfToday.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -7) }
    if (updatedAtEpochMs >= startOf7DaysAgo.timeInMillis) {
      return ConversationGroup.PREVIOUS_7_DAYS
    }

    val startOf30DaysAgo = (startOfToday.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -30) }
    if (updatedAtEpochMs >= startOf30DaysAgo.timeInMillis) {
      return ConversationGroup.PREVIOUS_30_DAYS
    }

    return ConversationGroup.OLDER
  }
}
