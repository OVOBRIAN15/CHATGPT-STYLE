package com.example.ai

/**
 * Strips credentials, API keys, and auth tokens before logging or surfacing error messages.
 */
object SecretRedactor {
  private val PATTERNS =
    listOf(
      Regex("(?i)sk-ant-[a-zA-Z0-9_\\-]{8,}"),
      Regex("(?i)sk-[a-zA-Z0-9_\\-]{12,}"),
      Regex("(?i)sb_secret_[a-zA-Z0-9_\\-]{8,}"),
      Regex("AIza[0-9A-Za-z_\\-]{16,}"),
      Regex("eyJ[a-zA-Z0-9_\\-]+\\.[a-zA-Z0-9_\\-]+\\.[a-zA-Z0-9_\\-]*"),
      Regex("(?i)Bearer\\s+[a-zA-Z0-9._\\-]{8,}"),
      Regex("(?i)(api[_-]?key|x-api-key|authorization|access[_-]?token|refresh[_-]?token|password)[\"']?\\s*[:=]\\s*[\"']?[^\\s\"',;}]+"),
    )

  fun redact(input: String?): String {
    if (input.isNullOrEmpty()) return ""
    var sanitized = input
    PATTERNS.forEach { regex ->
      sanitized = sanitized!!.replace(regex, "[REDACTED]")
    }
    return sanitized!!
  }

  /** Treats empty values and template placeholders (e.g. MY_OPENAI_API_KEY) as unconfigured. */
  fun isConfiguredApiKey(raw: String?): Boolean {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return false
    if (value.startsWith("MY_", ignoreCase = true)) return false
    if (value.contains("PLACEHOLDER", ignoreCase = true)) return false
    return true
  }
}
