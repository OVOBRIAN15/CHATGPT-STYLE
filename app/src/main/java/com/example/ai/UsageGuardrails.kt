package com.example.ai

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

interface UsageStore {
  fun getDailyCount(dateKey: String, scope: String): Int
  fun incrementDailyCount(dateKey: String, scope: String): Int
}

class InMemoryUsageStore : UsageStore {
  private val counters = mutableMapOf<String, Int>()

  @Synchronized
  override fun getDailyCount(dateKey: String, scope: String): Int =
    counters["$dateKey:$scope"] ?: 0

  @Synchronized
  override fun incrementDailyCount(dateKey: String, scope: String): Int {
    val key = "$dateKey:$scope"
    val next = (counters[key] ?: 0) + 1
    counters[key] = next
    return next
  }
}

sealed interface GuardrailCheckResult {
  data object Allowed : GuardrailCheckResult
  data class Rejected(val error: AiError) : GuardrailCheckResult
}

/**
 * Enforces configurable free-access safeguards without exposing provider costs.
 */
class UsageGuardrails(
  val config: UsageLimitsConfig = UsageLimitsConfig(),
  private val store: UsageStore = InMemoryUsageStore(),
  private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
  private val recentTimestamps = ArrayDeque<Long>()
  private val activeCount = AtomicInteger(0)
  private val lock = Any()

  private fun todayKey(): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    return sdf.format(Date(clockMs()))
  }

  private fun pruneMinuteWindow(nowMs: Long) {
    val cutoff = nowMs - 60_000L
    while (recentTimestamps.isNotEmpty() && recentTimestamps.first() < cutoff) {
      recentTimestamps.removeFirst()
    }
  }

  fun validateAndReserve(prompt: String, model: ModelRecord): GuardrailCheckResult {
    val trimmed = prompt.trim()
    if (trimmed.isEmpty()) {
      return GuardrailCheckResult.Rejected(
        AiError(
          code = AiErrorCode.INVALID_INPUT,
          providerId = model.providerId,
          modelId = model.modelId,
          userMessage = "Please enter a message before sending.",
          canRetry = false,
        )
      )
    }

    if (trimmed.length > config.maxInputCharacters) {
      return GuardrailCheckResult.Rejected(
        AiError(
          code = AiErrorCode.INVALID_INPUT,
          providerId = model.providerId,
          modelId = model.modelId,
          userMessage =
            "Your message is too long (${trimmed.length} characters). " +
              "Please keep prompts under ${config.maxInputCharacters} characters.",
          canRetry = false,
        )
      )
    }

    val currentActive = activeCount.get()
    if (currentActive >= config.maxConcurrentRequests) {
      return GuardrailCheckResult.Rejected(
        AiError(
          code = AiErrorCode.CONCURRENCY_LIMIT,
          providerId = model.providerId,
          modelId = model.modelId,
          userMessage =
            "Another response is still generating. Stop the current reply or wait for it to finish.",
          canRetry = true,
        )
      )
    }

    val now = clockMs()
    val dateKey = todayKey()

    synchronized(lock) {
      pruneMinuteWindow(now)
      if (recentTimestamps.size >= config.maxRequestsPerMinute) {
        return GuardrailCheckResult.Rejected(
          AiError(
            code = AiErrorCode.RATE_LIMITED,
            providerId = model.providerId,
            modelId = model.modelId,
            userMessage =
              "You've reached the temporary per-minute request limit (${config.maxRequestsPerMinute}/min). " +
                "Please pause briefly and try again.",
            canRetry = true,
          )
        )
      }

      val dailyTotal = store.getDailyCount(dateKey, TOTAL_SCOPE)
      if (dailyTotal >= config.maxDailyRequests) {
        return GuardrailCheckResult.Rejected(
          AiError(
            code = AiErrorCode.DAILY_LIMIT_REACHED,
            providerId = model.providerId,
            modelId = model.modelId,
            userMessage =
              "You've reached today's free-access limit (${config.maxDailyRequests} messages). " +
                "Please come back tomorrow.",
            canRetry = false,
          )
        )
      }

      val providerQuota = config.providerDailyQuotas[model.providerId]
      if (providerQuota != null) {
        val providerTotal = store.getDailyCount(dateKey, model.providerId.id)
        if (providerTotal >= providerQuota) {
          return GuardrailCheckResult.Rejected(
            AiError(
              code = AiErrorCode.DAILY_LIMIT_REACHED,
              providerId = model.providerId,
              modelId = model.modelId,
              userMessage =
                "Daily limit reached for ${model.providerId.displayName} ($providerQuota messages). " +
                  "You can try another available provider.",
              canRetry = false,
            )
          )
        }
      }

      recentTimestamps.addLast(now)
      store.incrementDailyCount(dateKey, TOTAL_SCOPE)
      store.incrementDailyCount(dateKey, model.providerId.id)
      activeCount.incrementAndGet()
    }

    return GuardrailCheckResult.Allowed
  }

  fun releaseSlot() {
    val value = activeCount.decrementAndGet()
    if (value < 0) activeCount.set(0)
  }

  fun snapshot(): UsageSnapshot {
    val now = clockMs()
    val dateKey = todayKey()
    synchronized(lock) {
      pruneMinuteWindow(now)
      val providerCounts =
        AiProviderId.entries.associateWith { store.getDailyCount(dateKey, it.id) }
      return UsageSnapshot(
        requestsLastMinute = recentTimestamps.size,
        maxRequestsPerMinute = config.maxRequestsPerMinute,
        requestsToday = store.getDailyCount(dateKey, TOTAL_SCOPE),
        maxDailyRequests = config.maxDailyRequests,
        activeRequests = activeCount.get(),
        maxConcurrentRequests = config.maxConcurrentRequests,
        maxInputCharacters = config.maxInputCharacters,
        providerUsageToday = providerCounts,
      )
    }
  }

  companion object {
    private const val TOTAL_SCOPE = "all_providers"
  }
}
