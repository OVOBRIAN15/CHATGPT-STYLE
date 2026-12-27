package com.example.auth

import androidx.compose.runtime.Immutable
import com.example.model.ThemeMode

enum class AuthScreenRoute {
  NONE,
  LOGIN,
  REGISTER,
  FORGOT_PASSWORD,
  RESET_PASSWORD,
  VERIFY_EMAIL,
  PROFILE,
}

enum class AuthErrorCode {
  NOT_CONFIGURED,
  INVALID_INPUT,
  INVALID_CREDENTIALS,
  EMAIL_NOT_VERIFIED,
  RATE_LIMITED,
  SESSION_EXPIRED,
  NETWORK_ERROR,
  OAUTH_CANCELLED,
  OAUTH_FAILED,
  INVALID_REDIRECT,
  UNAUTHORIZED,
  SERVER_ERROR,
}

@Immutable
data class AuthError(
  val code: AuthErrorCode,
  val message: String,
)

sealed interface AuthResult<out T> {
  data class Success<T>(val data: T) : AuthResult<T>
  data class Failure(val error: AuthError) : AuthResult<Nothing>
}

@Immutable
data class AuthSession(
  val accessToken: String,
  val refreshToken: String,
  val expiresAtEpochSec: Long,
  val userId: String,
  val email: String,
  val emailVerified: Boolean,
  val rememberSession: Boolean = true,
) {
  fun isExpired(nowEpochSec: Long = System.currentTimeMillis() / 1000L): Boolean =
    nowEpochSec >= expiresAtEpochSec - 30L
}

@Immutable
data class UserProfile(
  val id: String,
  val email: String,
  val fullName: String,
  val avatarUrl: String,
  val preferredTheme: ThemeMode = ThemeMode.SYSTEM,
  val accountStatus: String = "active",
  val createdAtIso: String = "",
  val updatedAtIso: String = "",
  val emailVerified: Boolean = false,
)

sealed interface CallbackOutcome {
  data class Authenticated(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSec: Long,
    val isPasswordRecovery: Boolean,
  ) : CallbackOutcome

  data class Error(val error: AuthError) : CallbackOutcome
}

@Immutable
data class AuthUiState(
  val isConfigured: Boolean = false,
  val isRestoringSession: Boolean = false,
  val isBusy: Boolean = false,
  val session: AuthSession? = null,
  val profile: UserProfile? = null,
  val activeRoute: AuthScreenRoute = AuthScreenRoute.NONE,
  val returnDestination: AuthScreenRoute = AuthScreenRoute.NONE,
  val pendingVerificationEmail: String = "",
  val recoveryAccessToken: String? = null,
  val errorMessage: String? = null,
  val infoMessage: String? = null,
  val showDeleteConfirmDialog: Boolean = false,
) {
  val isAuthenticated: Boolean
    get() = session != null && profile != null
}
