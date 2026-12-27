package com.example.auth

import android.net.Uri
import com.example.ai.SecretRedactor
import com.example.model.ThemeMode
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Real Supabase Auth (GoTrue), PostgREST (`profiles` with RLS), and Edge Function client.
 *
 * Uses strictly client-safe configuration (SUPABASE_URL + SUPABASE_ANON_KEY).
 * Never uses or expects SUPABASE_SERVICE_ROLE_KEY on the client.
 * Never simulates authentication when Supabase is unconfigured or unreachable.
 */
class SupabaseAuthClient(
  private val supabaseUrlProvider: () -> String,
  private val anonKeyProvider: () -> String,
  private val client: OkHttpClient = defaultHttpClient(),
) {
  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

  fun isConfigured(): Boolean =
    AuthValidation.isConfiguredSupabaseUrl(supabaseUrlProvider()) &&
      AuthValidation.isConfiguredAnonKey(anonKeyProvider())

  private fun baseUrl(): String = supabaseUrlProvider().trim().trimEnd('/')
  private fun anonKey(): String = anonKeyProvider().trim()

  private fun notConfiguredError(): AuthError =
    AuthError(
      code = AuthErrorCode.NOT_CONFIGURED,
      message =
        "Supabase authentication is not configured yet. Add SUPABASE_URL and SUPABASE_ANON_KEY in AI Studio Secrets.",
    )

  /** Builds the real Supabase Google OAuth browser authorization URI with strict callback allowlist. */
  fun buildGoogleOAuthUri(redirectTo: String = AuthValidation.OAUTH_CALLBACK_URI): AuthResult<String> {
    if (!isConfigured()) return AuthResult.Failure(notConfiguredError())
    if (!AuthValidation.isAllowedRedirectUri(redirectTo)) {
      return AuthResult.Failure(
        AuthError(AuthErrorCode.INVALID_REDIRECT, "Invalid OAuth redirect destination.")
      )
    }
    val encodedRedirect = URLEncoder.encode(redirectTo, "UTF-8")
    val url = "${baseUrl()}/auth/v1/authorize?provider=google&redirect_to=$encodedRedirect"
    return AuthResult.Success(url)
  }

  suspend fun signUpWithEmail(
    fullName: String,
    email: String,
    password: String,
    redirectTo: String = AuthValidation.OAUTH_CALLBACK_URI,
  ): AuthResult<SignUpOutcome> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext AuthResult.Failure(notConfiguredError())
    if (!AuthValidation.isAllowedRedirectUri(redirectTo)) {
      return@withContext AuthResult.Failure(
        AuthError(AuthErrorCode.INVALID_REDIRECT, "Invalid verification redirect URL.")
      )
    }

    val payload =
      JSONObject()
        .put("email", email.trim())
        .put("password", password)
        .put("data", JSONObject().put("full_name", fullName.trim()))
        .toString()

    val encodedRedirect = URLEncoder.encode(redirectTo, "UTF-8")
    val request =
      Request.Builder()
        .url("${baseUrl()}/auth/v1/signup?redirect_to=$encodedRedirect")
        .header("apikey", anonKey())
        .header("Content-Type", "application/json")
        .post(payload.toRequestBody(jsonMediaType))
        .build()

    executeAuthCall(request) { body ->
      val json = JSONObject(body)
      val session = parseSessionFromJson(json, fallbackEmail = email.trim(), rememberSession = true)
      if (session != null) {
        SignUpOutcome.SignedIn(session)
      } else {
        SignUpOutcome.NeedsEmailVerification(email.trim())
      }
    }
  }

  suspend fun signInWithEmail(
    email: String,
    password: String,
    rememberSession: Boolean,
  ): AuthResult<AuthSession> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext AuthResult.Failure(notConfiguredError())

    val payload =
      JSONObject()
        .put("email", email.trim())
        .put("password", password)
        .toString()

    val request =
      Request.Builder()
        .url("${baseUrl()}/auth/v1/token?grant_type=password")
        .header("apikey", anonKey())
        .header("Content-Type", "application/json")
        .post(payload.toRequestBody(jsonMediaType))
        .build()

    executeAuthCall(request) { body ->
      val session =
        parseSessionFromJson(
          JSONObject(body),
          fallbackEmail = email.trim(),
          rememberSession = rememberSession,
        ) ?: throw IOException("Missing session fields in auth response.")
      session
    }
  }

  suspend fun refreshSession(
    refreshToken: String,
    rememberSession: Boolean,
  ): AuthResult<AuthSession> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext AuthResult.Failure(notConfiguredError())

    val payload = JSONObject().put("refresh_token", refreshToken).toString()
    val request =
      Request.Builder()
        .url("${baseUrl()}/auth/v1/token?grant_type=refresh_token")
        .header("apikey", anonKey())
        .header("Content-Type", "application/json")
        .post(payload.toRequestBody(jsonMediaType))
        .build()

    executeAuthCall(request) { body ->
      parseSessionFromJson(
        JSONObject(body),
        fallbackEmail = "",
        rememberSession = rememberSession,
      ) ?: throw IOException("Invalid refresh session response.")
    }
  }

  suspend fun fetchAuthenticatedUser(accessToken: String): AuthResult<UserProfile> =
    withContext(Dispatchers.IO) {
      if (!isConfigured()) return@withContext AuthResult.Failure(notConfiguredError())
      val request =
        Request.Builder()
          .url("${baseUrl()}/auth/v1/user")
          .header("apikey", anonKey())
          .header("Authorization", "Bearer $accessToken")
          .get()
          .build()

      executeAuthCall(request) { body ->
        parseUserProfileFromAuthUser(JSONObject(body))
      }
    }

  suspend fun sendPasswordResetEmail(
    email: String,
    redirectTo: String = AuthValidation.OAUTH_CALLBACK_URI,
  ): AuthResult<Unit> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext AuthResult.Failure(notConfiguredError())
    if (!AuthValidation.isAllowedRedirectUri(redirectTo)) {
      return@withContext AuthResult.Failure(
        AuthError(AuthErrorCode.INVALID_REDIRECT, "Invalid recovery redirect URL.")
      )
    }

    val payload = JSONObject().put("email", email.trim()).toString()
    val encodedRedirect = URLEncoder.encode(redirectTo, "UTF-8")
    val request =
      Request.Builder()
        .url("${baseUrl()}/auth/v1/recover?redirect_to=$encodedRedirect")
        .header("apikey", anonKey())
        .header("Content-Type", "application/json")
        .post(payload.toRequestBody(jsonMediaType))
        .build()

    // Account enumeration protection: treat 404/user-not-found silently as neutral success.
    try {
      client.newCall(request).execute().use { res ->
        if (res.isSuccessful || res.code == 400 || res.code == 404) {
          AuthResult.Success(Unit)
        } else {
          AuthResult.Failure(mapHttpError(res.code, SecretRedactor.redact(res.body?.string())))
        }
      }
    } catch (_: IOException) {
      AuthResult.Failure(
        AuthError(AuthErrorCode.NETWORK_ERROR, "Network error. Please check your connection.")
      )
    }
  }

  suspend fun resendVerificationEmail(
    email: String,
    redirectTo: String = AuthValidation.OAUTH_CALLBACK_URI,
  ): AuthResult<Unit> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext AuthResult.Failure(notConfiguredError())
    val payload =
      JSONObject()
        .put("type", "signup")
        .put("email", email.trim())
        .toString()
    val encodedRedirect = URLEncoder.encode(redirectTo, "UTF-8")
    val request =
      Request.Builder()
        .url("${baseUrl()}/auth/v1/resend?redirect_to=$encodedRedirect")
        .header("apikey", anonKey())
        .header("Content-Type", "application/json")
        .post(payload.toRequestBody(jsonMediaType))
        .build()

    executeAuthCall(request) { Unit }
  }

  suspend fun updatePassword(accessToken: String, newPassword: String): AuthResult<Unit> =
    withContext(Dispatchers.IO) {
      if (!isConfigured()) return@withContext AuthResult.Failure(notConfiguredError())
      val payload = JSONObject().put("password", newPassword).toString()
      val request =
        Request.Builder()
          .url("${baseUrl()}/auth/v1/user")
          .header("apikey", anonKey())
          .header("Authorization", "Bearer $accessToken")
          .header("Content-Type", "application/json")
          .put(payload.toRequestBody(jsonMediaType))
          .build()

      executeAuthCall(request) { Unit }
    }

  suspend fun signOut(accessToken: String): AuthResult<Unit> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext AuthResult.Success(Unit)
    val request =
      Request.Builder()
        .url("${baseUrl()}/auth/v1/logout")
        .header("apikey", anonKey())
        .header("Authorization", "Bearer $accessToken")
        .post("{}".toRequestBody(jsonMediaType))
        .build()

    try {
      client.newCall(request).execute().use { res ->
        if (res.isSuccessful || res.code == 401) AuthResult.Success(Unit)
        else AuthResult.Failure(mapHttpError(res.code, SecretRedactor.redact(res.body?.string())))
      }
    } catch (_: IOException) {
      AuthResult.Success(Unit)
    }
  }

  suspend fun fetchProfile(session: AuthSession): AuthResult<UserProfile> =
    withContext(Dispatchers.IO) {
      if (!isConfigured()) return@withContext AuthResult.Failure(notConfiguredError())
      val encodedId = URLEncoder.encode(session.userId, "UTF-8")
      val request =
        Request.Builder()
          .url(
            "${baseUrl()}/rest/v1/profiles?id=eq.$encodedId&select=id,full_name,avatar_url,preferred_theme,account_status,created_at,updated_at"
          )
          .header("apikey", anonKey())
          .header("Authorization", "Bearer ${session.accessToken}")
          .get()
          .build()

      executeAuthCall(request) { body ->
        val arr = JSONArray(body)
        if (arr.length() == 0) {
          UserProfile(
            id = session.userId,
            email = session.email,
            fullName = "",
            avatarUrl = "",
            emailVerified = session.emailVerified,
          )
        } else {
          parseProfileRow(arr.getJSONObject(0), session.email, session.emailVerified)
        }
      }
    }

  suspend fun updateProfile(
    session: AuthSession,
    fullName: String,
    avatarUrl: String,
    preferredTheme: ThemeMode,
  ): AuthResult<UserProfile> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext AuthResult.Failure(notConfiguredError())
    val encodedId = URLEncoder.encode(session.userId, "UTF-8")
    // Only sends allowed user-editable columns (never account_status or role!).
    val payload =
      JSONObject()
        .put("full_name", fullName.trim())
        .put("avatar_url", avatarUrl.trim())
        .put("preferred_theme", preferredTheme.name.lowercase())
        .toString()

    val request =
      Request.Builder()
        .url("${baseUrl()}/rest/v1/profiles?id=eq.$encodedId")
        .header("apikey", anonKey())
        .header("Authorization", "Bearer ${session.accessToken}")
        .header("Content-Type", "application/json")
        .header("Prefer", "return=representation")
        .patch(payload.toRequestBody(jsonMediaType))
        .build()

    executeAuthCall(request) { body ->
      val arr = JSONArray(body)
      if (arr.length() == 0) {
        throw IOException("Profile update was rejected by row-level security.")
      }
      parseProfileRow(arr.getJSONObject(0), session.email, session.emailVerified)
    }
  }

  /**
   * Calls the authenticated server-side Supabase Edge Function (`delete-account`).
   * The service-role key stays strictly on the server; client passes only its Bearer JWT.
   */
  suspend fun deleteAccount(session: AuthSession): AuthResult<Unit> =
    withContext(Dispatchers.IO) {
      if (!isConfigured()) return@withContext AuthResult.Failure(notConfiguredError())
      val request =
        Request.Builder()
          .url("${baseUrl()}/functions/v1/delete-account")
          .header("apikey", anonKey())
          .header("Authorization", "Bearer ${session.accessToken}")
          .header("Content-Type", "application/json")
          .post("{}".toRequestBody(jsonMediaType))
          .build()

      executeAuthCall(request) { Unit }
    }

  private fun <T> executeAuthCall(request: Request, parser: (String) -> T): AuthResult<T> {
    return try {
      client.newCall(request).execute().use { res ->
        val body = res.body?.string().orEmpty()
        if (!res.isSuccessful) {
          return AuthResult.Failure(mapHttpError(res.code, SecretRedactor.redact(body)))
        }
        AuthResult.Success(parser(body))
      }
    } catch (_: IOException) {
      AuthResult.Failure(
        AuthError(AuthErrorCode.NETWORK_ERROR, "Network error while contacting authentication server.")
      )
    } catch (e: Exception) {
      AuthResult.Failure(
        AuthError(
          AuthErrorCode.SERVER_ERROR,
          SecretRedactor.redact(e.message).ifBlank { "Authentication request failed." },
        )
      )
    }
  }

  internal fun mapHttpError(statusCode: Int, safeBody: String): AuthError {
    val lower = safeBody.lowercase()
    return when {
      "email not confirmed" in lower ->
        AuthError(
          AuthErrorCode.EMAIL_NOT_VERIFIED,
          "Please verify your email address before signing in.",
        )
      statusCode == 429 || "rate limit" in lower ->
        AuthError(
          AuthErrorCode.RATE_LIMITED,
          "Too many authentication attempts. Please wait a moment and try again.",
        )
      statusCode == 401 ->
        AuthError(
          AuthErrorCode.SESSION_EXPIRED,
          "Your session has expired. Please sign in again.",
        )
      statusCode == 403 ->
        AuthError(
          AuthErrorCode.UNAUTHORIZED,
          "You do not have permission to perform this action.",
        )
      "invalid login credentials" in lower || "invalid_grant" in lower ->
        AuthError(
          AuthErrorCode.INVALID_CREDENTIALS,
          "Invalid email or password.",
        )
      statusCode == 422 || "already registered" in lower ->
        AuthError(
          AuthErrorCode.INVALID_INPUT,
          "Unable to complete request. Check your details and try again.",
        )
      else ->
        AuthError(
          AuthErrorCode.SERVER_ERROR,
          "Authentication server returned HTTP $statusCode.",
        )
    }
  }

  companion object {
    sealed interface SignUpOutcome {
      data class SignedIn(val session: AuthSession) : SignUpOutcome
      data class NeedsEmailVerification(val email: String) : SignUpOutcome
    }

    internal fun parseSessionFromJson(
      json: JSONObject,
      fallbackEmail: String,
      rememberSession: Boolean,
      nowEpochSec: Long = System.currentTimeMillis() / 1000L,
    ): AuthSession? {
      val accessToken = json.optString("access_token", "")
      val refreshToken = json.optString("refresh_token", "")
      val userObj = json.optJSONObject("user") ?: return null
      val userId = userObj.optString("id", "")
      if (accessToken.isBlank() || refreshToken.isBlank() || userId.isBlank()) return null

      val expiresAt =
        if (json.has("expires_at")) {
          json.optLong("expires_at", nowEpochSec + 3600L)
        } else {
          nowEpochSec + json.optLong("expires_in", 3600L)
        }
      val email = userObj.optString("email", fallbackEmail)
      val verified = userObj.optString("email_confirmed_at", "").isNotBlank()
      return AuthSession(
        accessToken = accessToken,
        refreshToken = refreshToken,
        expiresAtEpochSec = expiresAt,
        userId = userId,
        email = email,
        emailVerified = verified,
        rememberSession = rememberSession,
      )
    }

    internal fun parseUserProfileFromAuthUser(json: JSONObject): UserProfile {
      val meta = json.optJSONObject("user_metadata")
      return UserProfile(
        id = json.optString("id", ""),
        email = json.optString("email", ""),
        fullName = meta?.optString("full_name")?.ifBlank { meta.optString("name", "") } ?: "",
        avatarUrl = meta?.optString("avatar_url", "") ?: "",
        emailVerified = json.optString("email_confirmed_at", "").isNotBlank(),
        createdAtIso = json.optString("created_at", ""),
        updatedAtIso = json.optString("updated_at", ""),
      )
    }

    internal fun parseProfileRow(
      json: JSONObject,
      email: String,
      emailVerified: Boolean,
    ): UserProfile {
      val theme =
        when (json.optString("preferred_theme", "system").lowercase()) {
          "light" -> ThemeMode.LIGHT
          "dark" -> ThemeMode.DARK
          else -> ThemeMode.SYSTEM
        }
      return UserProfile(
        id = json.optString("id", ""),
        email = email,
        fullName = json.optString("full_name", ""),
        avatarUrl = json.optString("avatar_url", ""),
        preferredTheme = theme,
        accountStatus = json.optString("account_status", "active"),
        createdAtIso = json.optString("created_at", ""),
        updatedAtIso = json.optString("updated_at", ""),
        emailVerified = emailVerified,
      )
    }

    /** Parses OAuth, signup verification, or password recovery deep link callback URIs. */
    fun parseCallbackUri(uriString: String): CallbackOutcome {
      if (!AuthValidation.isAllowedRedirectUri(uriString)) {
        return CallbackOutcome.Error(
          AuthError(AuthErrorCode.INVALID_REDIRECT, "Callback URL is not allowed.")
        )
      }
      val uri = Uri.parse(uriString)
      val params = mutableMapOf<String, String>()
      uri.fragment?.split("&")?.forEach { part ->
        val kv = part.split("=", limit = 2)
        if (kv.size == 2) params[kv[0]] = Uri.decode(kv[1])
      }
      uri.queryParameterNames?.forEach { key ->
        uri.getQueryParameter(key)?.let { params.putIfAbsent(key, it) }
      }

      val err = params["error_description"] ?: params["error"]
      if (!err.isNullOrBlank()) {
        val cancelled = err.contains("cancel", ignoreCase = true) || err.contains("denied", ignoreCase = true)
        return CallbackOutcome.Error(
          AuthError(
            code = if (cancelled) AuthErrorCode.OAUTH_CANCELLED else AuthErrorCode.OAUTH_FAILED,
            message =
              if (cancelled) "Sign-in was cancelled."
              else SecretRedactor.redact(err),
          )
        )
      }

      val accessToken = params["access_token"].orEmpty()
      val refreshToken = params["refresh_token"].orEmpty()
      val expiresIn = params["expires_in"]?.toLongOrNull() ?: 3600L
      val type = params["type"].orEmpty()

      if (accessToken.isBlank() || refreshToken.isBlank()) {
        return CallbackOutcome.Error(
          AuthError(AuthErrorCode.OAUTH_FAILED, "Authentication callback did not include a valid session.")
        )
      }

      return CallbackOutcome.Authenticated(
        accessToken = accessToken,
        refreshToken = refreshToken,
        expiresInSec = expiresIn,
        isPasswordRecovery = type.equals("recovery", ignoreCase = true),
      )
    }

    fun defaultHttpClient(): OkHttpClient =
      OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
  }
}
