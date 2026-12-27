package com.example.auth

/**
 * Sliding-window client-side rate limiter for authentication actions
 * (complementing server-side Supabase Auth rate limits).
 */
class AuthRateLimiter(
  private val maxAttempts: Int = 5,
  private val windowMs: Long = 60_000L,
  private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
  private val attemptsByAction = mutableMapOf<String, ArrayDeque<Long>>()

  @Synchronized
  fun tryAcquire(actionKey: String): Boolean {
    val now = clockMs()
    val cutoff = now - windowMs
    val queue = attemptsByAction.getOrPut(actionKey) { ArrayDeque() }
    while (queue.isNotEmpty() && queue.first() < cutoff) {
      queue.removeFirst()
    }
    if (queue.size >= maxAttempts) return false
    queue.addLast(now)
    return true
  }

  @Synchronized
  fun reset(actionKey: String) {
    attemptsByAction.remove(actionKey)
  }
}
