package com.example

import com.example.ai.SecretRedactor
import com.example.auth.AuthErrorCode
import com.example.auth.AuthRateLimiter
import com.example.auth.AuthResult
import com.example.auth.AuthSession
import com.example.auth.AuthValidation
import com.example.auth.CallbackOutcome
import com.example.auth.SupabaseAuthClient
import com.example.model.ThemeMode
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthSuiteTest {

  @Test
  fun emailValidation_acceptsValidAndRejectsInvalid() {
    assertNull(AuthValidation.validateEmail("user@ovobrian.tech"))
    assertNull(AuthValidation.validateEmail("  dev+ai@example.co.uk  "))

    assertNotNull(AuthValidation.validateEmail(""))
    assertNotNull(AuthValidation.validateEmail("not-an-email"))
    assertNotNull(AuthValidation.validateEmail("missing@domain"))
    assertNotNull(AuthValidation.validateEmail("@example.com"))
  }

  @Test
  fun passwordValidation_enforcesStrengthRules() {
    assertNull(AuthValidation.validatePassword("Str0ngPass!", checkStrength = true))
    assertNull(AuthValidation.validatePassword("short", checkStrength = false))

    assertNotNull(AuthValidation.validatePassword("", checkStrength = false))
    assertNotNull(AuthValidation.validatePassword("Short1", checkStrength = true))
    assertNotNull(AuthValidation.validatePassword("alllowercase1", checkStrength = true))
    assertNotNull(AuthValidation.validatePassword("ALLUPPERCASE1", checkStrength = true))
    assertNotNull(AuthValidation.validatePassword("NoDigitsHere", checkStrength = true))
  }

  @Test
  fun confirmPasswordAndNameValidation() {
    assertNull(AuthValidation.validateConfirmPassword("Abcd1234", "Abcd1234"))
    assertNotNull(AuthValidation.validateConfirmPassword("Abcd1234", ""))
    assertNotNull(AuthValidation.validateConfirmPassword("Abcd1234", "Different1"))

    assertNull(AuthValidation.validateFullName("Ada Lovelace"))
    assertNotNull(AuthValidation.validateFullName(" "))
    assertNotNull(AuthValidation.validateFullName("A"))
    assertNotNull(AuthValidation.validateFullName("X".repeat(121)))
  }

  @Test
  fun avatarUrlValidation_requiresHttpsOrEmpty() {
    assertNull(AuthValidation.validateAvatarUrl(""))
    assertNull(AuthValidation.validateAvatarUrl("https://cdn.example.com/avatar.png"))

    assertNotNull(AuthValidation.validateAvatarUrl("http://insecure.example.com/a.png"))
    assertNotNull(AuthValidation.validateAvatarUrl("javascript:alert(1)"))
    assertNotNull(AuthValidation.validateAvatarUrl("not a url"))
  }

  @Test
  fun redirectAllowlist_blocksOpenRedirects() {
    assertTrue(AuthValidation.isAllowedRedirectUri("ovobrianai://auth/callback"))
    assertTrue(AuthValidation.isAllowedRedirectUri("ovobrianai://auth/callback#access_token=abc&refresh_token=def"))

    assertFalse(AuthValidation.isAllowedRedirectUri("https://evil.example.com/callback"))
    assertFalse(AuthValidation.isAllowedRedirectUri("ovobrianai://other/callback"))
    assertFalse(AuthValidation.isAllowedRedirectUri("ovobrianai://auth/not-callback"))
    assertFalse(AuthValidation.isAllowedRedirectUri("javascript://auth/callback"))
  }

  @Test
  fun supabaseConfigChecks_rejectPlaceholdersAndHttp() {
    assertFalse(AuthValidation.isConfiguredSupabaseUrl(""))
    assertFalse(AuthValidation.isConfiguredSupabaseUrl("MY_SUPABASE_URL"))
    assertFalse(AuthValidation.isConfiguredSupabaseUrl("http://demo.supabase.co"))
    assertTrue(AuthValidation.isConfiguredSupabaseUrl("https://demo.supabase.co"))

    assertFalse(AuthValidation.isConfiguredAnonKey(""))
    assertFalse(AuthValidation.isConfiguredAnonKey("MY_SUPABASE_ANON_KEY"))
    assertFalse(AuthValidation.isConfiguredAnonKey("short"))
    assertFalse(AuthValidation.isConfiguredAnonKey("some_placeholder_anon_key_123456"))
    assertTrue(AuthValidation.isConfiguredAnonKey("sb_publishable_1234567890abcdef"))
  }

  @Test
  fun rateLimiter_enforcesLimitAndResetsAfterWindow() {
    var fakeClock = 1_000L
    val limiter = AuthRateLimiter(maxAttempts = 3, windowMs = 10_000L, clockMs = { fakeClock })

    assertTrue(limiter.tryAcquire("login"))
    assertTrue(limiter.tryAcquire("login"))
    assertTrue(limiter.tryAcquire("login"))
    assertFalse(limiter.tryAcquire("login"))

    // Independent action key is unaffected
    assertTrue(limiter.tryAcquire("recover"))

    // Advance past window
    fakeClock = 12_000L
    assertTrue(limiter.tryAcquire("login"))

    // Manual reset
    limiter.reset("login")
    assertTrue(limiter.tryAcquire("login"))
  }

  @Test
  fun secretRedactor_scrubsSupabaseSecretsJwtsAndPasswords() {
    val sample =
      "err sb_secret_abcd1234567890 " +
        "jwt=eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjMifQ.sig123 " +
        "access_token=abc123 refresh_token=xyz789 password=mySecretPassword"
    val redacted = SecretRedactor.redact(sample)

    assertFalse(redacted.contains("sb_secret_"))
    assertFalse(redacted.contains("eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9"))
    assertFalse(redacted.contains("abc123"))
    assertFalse(redacted.contains("xyz789"))
    assertFalse(redacted.contains("mySecretPassword"))
    assertTrue(redacted.contains("[REDACTED]"))
  }

  @Test
  fun unconfiguredClient_failsHonestlyWithoutFakeLogin() = runTest {
    val client =
      SupabaseAuthClient(
        supabaseUrlProvider = { "MY_SUPABASE_URL" },
        anonKeyProvider = { "MY_SUPABASE_ANON_KEY" },
      )

    assertFalse(client.isConfigured())

    val oauth = client.buildGoogleOAuthUri()
    assertTrue(oauth is AuthResult.Failure)
    assertEquals(AuthErrorCode.NOT_CONFIGURED, (oauth as AuthResult.Failure).error.code)

    val login = client.signInWithEmail("a@b.com", "Str0ngPass1", rememberSession = true)
    assertTrue(login is AuthResult.Failure)
    assertEquals(AuthErrorCode.NOT_CONFIGURED, (login as AuthResult.Failure).error.code)

    val signup = client.signUpWithEmail("Test User", "a@b.com", "Str0ngPass1")
    assertTrue(signup is AuthResult.Failure)
    assertEquals(AuthErrorCode.NOT_CONFIGURED, (signup as AuthResult.Failure).error.code)
  }

  @Test
  fun buildGoogleOAuthUri_rejectsDisallowedRedirectAndEncodesValid() {
    val client =
      SupabaseAuthClient(
        supabaseUrlProvider = { "https://demo.supabase.co" },
        anonKeyProvider = { "sb_publishable_1234567890abcdef" },
      )

    val invalid = client.buildGoogleOAuthUri("https://attacker.example.com/steal")
    assertTrue(invalid is AuthResult.Failure)
    assertEquals(AuthErrorCode.INVALID_REDIRECT, (invalid as AuthResult.Failure).error.code)

    val valid = client.buildGoogleOAuthUri()
    assertTrue(valid is AuthResult.Success)
    val url = (valid as AuthResult.Success).data
    assertTrue(url.startsWith("https://demo.supabase.co/auth/v1/authorize?provider=google&redirect_to="))
    assertTrue(url.contains("ovobrianai%3A%2F%2Fauth%2Fcallback"))
  }

  @Test
  fun parseCallbackUri_handlesTokensRecoveryCancellationAndInvalidRedirect() {
    val ok =
      SupabaseAuthClient.parseCallbackUri(
        "ovobrianai://auth/callback#access_token=tok1&refresh_token=ref1&expires_in=1800"
      )
    assertTrue(ok is CallbackOutcome.Authenticated)
    val auth = ok as CallbackOutcome.Authenticated
    assertEquals("tok1", auth.accessToken)
    assertEquals("ref1", auth.refreshToken)
    assertEquals(1800L, auth.expiresInSec)
    assertFalse(auth.isPasswordRecovery)

    val recovery =
      SupabaseAuthClient.parseCallbackUri(
        "ovobrianai://auth/callback#access_token=rec1&refresh_token=ref2&type=recovery"
      )
    assertTrue(recovery is CallbackOutcome.Authenticated)
    assertTrue((recovery as CallbackOutcome.Authenticated).isPasswordRecovery)

    val cancelled =
      SupabaseAuthClient.parseCallbackUri(
        "ovobrianai://auth/callback?error=access_denied&error_description=User+cancelled+login"
      )
    assertTrue(cancelled is CallbackOutcome.Error)
    assertEquals(AuthErrorCode.OAUTH_CANCELLED, (cancelled as CallbackOutcome.Error).error.code)

    val missingTokens = SupabaseAuthClient.parseCallbackUri("ovobrianai://auth/callback#foo=bar")
    assertTrue(missingTokens is CallbackOutcome.Error)
    assertEquals(AuthErrorCode.OAUTH_FAILED, (missingTokens as CallbackOutcome.Error).error.code)

    val disallowed =
      SupabaseAuthClient.parseCallbackUri("https://evil.example.com/callback#access_token=x&refresh_token=y")
    assertTrue(disallowed is CallbackOutcome.Error)
    assertEquals(AuthErrorCode.INVALID_REDIRECT, (disallowed as CallbackOutcome.Error).error.code)
  }

  @Test
  fun parseSessionAndProfileRow_andSessionExpiry() {
    val sessionJson =
      JSONObject()
        .put("access_token", "acc")
        .put("refresh_token", "ref")
        .put("expires_in", 3600)
        .put(
          "user",
          JSONObject()
            .put("id", "uuid-123")
            .put("email", "ada@ovobrian.tech")
            .put("email_confirmed_at", "2026-01-01T00:00:00Z"),
        )
    val session =
      SupabaseAuthClient.parseSessionFromJson(
        json = sessionJson,
        fallbackEmail = "fallback@ovobrian.tech",
        rememberSession = true,
        nowEpochSec = 10_000L,
      )
    assertNotNull(session)
    assertEquals("uuid-123", session!!.userId)
    assertEquals("ada@ovobrian.tech", session.email)
    assertTrue(session.emailVerified)
    assertFalse(session.isExpired(nowEpochSec = 10_500L))
    assertTrue(session.isExpired(nowEpochSec = 13_580L))

    val profileJson =
      JSONObject()
        .put("id", "uuid-123")
        .put("full_name", "Ada Lovelace")
        .put("avatar_url", "https://cdn.example.com/ada.png")
        .put("preferred_theme", "dark")
        .put("account_status", "active")
        .put("created_at", "2026-01-01T00:00:00Z")
    val profile =
      SupabaseAuthClient.parseProfileRow(
        json = profileJson,
        email = "ada@ovobrian.tech",
        emailVerified = true,
      )
    assertEquals("Ada Lovelace", profile.fullName)
    assertEquals(ThemeMode.DARK, profile.preferredTheme)
    assertEquals("active", profile.accountStatus)

    val expired = AuthSession("a", "r", expiresAtEpochSec = 100L, userId = "u", email = "e", emailVerified = true)
    assertTrue(expired.isExpired(nowEpochSec = 80L))
  }

  @Test
  fun mapHttpError_coversExpectedAuthStatusCodes() {
    val client =
      SupabaseAuthClient(
        supabaseUrlProvider = { "https://demo.supabase.co" },
        anonKeyProvider = { "sb_publishable_1234567890abcdef" },
      )

    assertEquals(
      AuthErrorCode.EMAIL_NOT_VERIFIED,
      client.mapHttpError(400, """{"msg":"Email not confirmed"}""").code,
    )
    assertEquals(
      AuthErrorCode.RATE_LIMITED,
      client.mapHttpError(429, """{"msg":"Too many requests"}""").code,
    )
    assertEquals(
      AuthErrorCode.SESSION_EXPIRED,
      client.mapHttpError(401, """{"msg":"JWT expired"}""").code,
    )
    assertEquals(
      AuthErrorCode.UNAUTHORIZED,
      client.mapHttpError(403, """{"msg":"Forbidden"}""").code,
    )
    assertEquals(
      AuthErrorCode.INVALID_CREDENTIALS,
      client.mapHttpError(400, """{"error":"invalid_grant","msg":"Invalid login credentials"}""").code,
    )
    assertEquals(
      AuthErrorCode.INVALID_INPUT,
      client.mapHttpError(422, """{"msg":"User already registered"}""").code,
    )
  }
}
