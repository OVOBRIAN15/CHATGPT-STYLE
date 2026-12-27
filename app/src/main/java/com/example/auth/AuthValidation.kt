package com.example.auth

import java.net.URI

object AuthValidation {
  const val OAUTH_CALLBACK_URI = "ovobrianai://auth/callback"
  private const val MAX_NAME_LENGTH = 120
  private const val MIN_PASSWORD_LENGTH = 8
  private const val MAX_PASSWORD_LENGTH = 128

  private val EMAIL_REGEX =
    Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

  fun validateEmail(raw: String): String? {
    val email = raw.trim()
    if (email.isEmpty()) return "Email address is required."
    if (email.length > 254 || !EMAIL_REGEX.matches(email)) {
      return "Enter a valid email address."
    }
    return null
  }

  fun validatePassword(raw: String, checkStrength: Boolean): String? {
    if (raw.isEmpty()) return "Password is required."
    if (!checkStrength) return null
    if (raw.length < MIN_PASSWORD_LENGTH) {
      return "Password must be at least $MIN_PASSWORD_LENGTH characters."
    }
    if (raw.length > MAX_PASSWORD_LENGTH) {
      return "Password must be under $MAX_PASSWORD_LENGTH characters."
    }
    if (!raw.any { it.isUpperCase() } || !raw.any { it.isLowerCase() } || !raw.any { it.isDigit() }) {
      return "Include uppercase, lowercase, and at least one number."
    }
    return null
  }

  fun validateConfirmPassword(password: String, confirm: String): String? {
    if (confirm.isEmpty()) return "Please confirm your password."
    if (password != confirm) return "Passwords do not match."
    return null
  }

  fun validateFullName(raw: String): String? {
    val name = raw.trim()
    if (name.isEmpty()) return "Full name is required."
    if (name.length < 2) return "Full name must be at least 2 characters."
    if (name.length > MAX_NAME_LENGTH) return "Full name must be $MAX_NAME_LENGTH characters or fewer."
    return null
  }

  fun validateAvatarUrl(raw: String): String? {
    val url = raw.trim()
    if (url.isEmpty()) return null
    val parsed = runCatching { URI(url) }.getOrNull() ?: return "Enter a valid HTTPS image URL."
    if (!parsed.scheme.equals("https", ignoreCase = true) || parsed.host.isNullOrBlank()) {
      return "Profile picture URL must use https://."
    }
    if (url.length > 1024) return "Image URL is too long."
    return null
  }

  /** Strict allowlist validation to prevent open redirects during OAuth & recovery callbacks. */
  fun isAllowedRedirectUri(raw: String): Boolean {
    val parsed = runCatching { URI(raw.trim()) }.getOrNull() ?: return false
    return parsed.scheme.equals("ovobrianai", ignoreCase = true) &&
      parsed.host.equals("auth", ignoreCase = true) &&
      (parsed.path ?: "").startsWith("/callback")
  }

  /** Verifies that a Supabase project URL is HTTPS and not a placeholder value. */
  fun isConfiguredSupabaseUrl(raw: String?): Boolean {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty() || value.startsWith("MY_", ignoreCase = true)) return false
    val parsed = runCatching { URI(value) }.getOrNull() ?: return false
    return parsed.scheme.equals("https", ignoreCase = true) && !parsed.host.isNullOrBlank()
  }

  fun isConfiguredAnonKey(raw: String?): Boolean {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty() || value.startsWith("MY_", ignoreCase = true)) return false
    if (value.contains("PLACEHOLDER", ignoreCase = true)) return false
    return value.length >= 20
  }
}
