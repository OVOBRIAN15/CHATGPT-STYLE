package com.example.auth

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.ThemePreferences
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AuthViewModel(application: Application) : AndroidViewModel(application) {
  private val sessionStorage: SessionStorage = SecureSessionStorage(application.applicationContext)
  private val themePreferences = ThemePreferences(application.applicationContext)
  private val rateLimiter = AuthRateLimiter(maxAttempts = 5, windowMs = 60_000L)

  private val authClient =
    SupabaseAuthClient(
      supabaseUrlProvider = { BuildConfig.SUPABASE_URL },
      anonKeyProvider = { BuildConfig.SUPABASE_ANON_KEY },
    )

  private val _uiState =
    MutableStateFlow(
      AuthUiState(isConfigured = authClient.isConfigured())
    )
  val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

  private var onThemeSyncedFromProfile: ((ThemeMode) -> Unit)? = null
  private var onAuthMessage: ((String) -> Unit)? = null

  init {
    restoreSessionOnStart()
  }

  fun attachCallbacks(
    onThemeSynced: (ThemeMode) -> Unit,
    onToast: (String) -> Unit,
  ) {
    onThemeSyncedFromProfile = onThemeSynced
    onAuthMessage = onToast
  }

  fun openRoute(route: AuthScreenRoute, returnTo: AuthScreenRoute = AuthScreenRoute.NONE) {
    // Protected route guard: Profile requires an authenticated session.
    if (route == AuthScreenRoute.PROFILE && !_uiState.value.isAuthenticated) {
      _uiState.update {
        it.copy(
          activeRoute = AuthScreenRoute.LOGIN,
          returnDestination = AuthScreenRoute.PROFILE,
          errorMessage = null,
          infoMessage = "Sign in to view and manage your profile.",
        )
      }
      return
    }
    _uiState.update {
      it.copy(
        activeRoute = route,
        returnDestination = returnTo,
        errorMessage = null,
        infoMessage = null,
      )
    }
  }

  fun closeAuthOverlay() {
    _uiState.update {
      it.copy(
        activeRoute = AuthScreenRoute.NONE,
        returnDestination = AuthScreenRoute.NONE,
        errorMessage = null,
        infoMessage = null,
        showDeleteConfirmDialog = false,
      )
    }
  }

  fun clearMessages() {
    _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
  }

  private fun restoreSessionOnStart() {
    val saved = sessionStorage.load() ?: return
    if (!authClient.isConfigured()) return

    _uiState.update { it.copy(isRestoringSession = true) }
    viewModelScope.launch {
      val activeSession =
        if (saved.isExpired()) {
          when (val refreshed = authClient.refreshSession(saved.refreshToken, saved.rememberSession)) {
            is AuthResult.Success -> {
              sessionStorage.save(refreshed.data)
              refreshed.data
            }
            is AuthResult.Failure -> {
              sessionStorage.clear()
              _uiState.update {
                it.copy(
                  isRestoringSession = false,
                  session = null,
                  profile = null,
                  errorMessage = "Your previous session expired. Please sign in again.",
                )
              }
              return@launch
            }
          }
        } else {
          saved
        }

      when (val profileRes = authClient.fetchProfile(activeSession)) {
        is AuthResult.Success -> {
          val profile = profileRes.data
          _uiState.update {
            it.copy(
              isRestoringSession = false,
              session = activeSession,
              profile = profile,
            )
          }
          onThemeSyncedFromProfile?.invoke(profile.preferredTheme)
        }
        is AuthResult.Failure -> {
          if (profileRes.error.code == AuthErrorCode.SESSION_EXPIRED) {
            sessionStorage.clear()
          }
          _uiState.update {
            it.copy(
              isRestoringSession = false,
              session = null,
              profile = null,
            )
          }
        }
      }
    }
  }

  fun getGoogleOAuthUrl(): AuthResult<String> {
    if (!rateLimiter.tryAcquire("oauth")) {
      val err =
        AuthError(
          AuthErrorCode.RATE_LIMITED,
          "Too many sign-in attempts. Please wait a moment and try again.",
        )
      _uiState.update { it.copy(errorMessage = err.message) }
      return AuthResult.Failure(err)
    }
    return when (val result = authClient.buildGoogleOAuthUri()) {
      is AuthResult.Success -> result
      is AuthResult.Failure -> {
        _uiState.update { it.copy(errorMessage = result.error.message) }
        result
      }
    }
  }

  /** Handles OAuth, email confirmation, or password recovery deep links. */
  fun handleCallbackUri(uriString: String) {
    when (val outcome = SupabaseAuthClient.parseCallbackUri(uriString)) {
      is CallbackOutcome.Error -> {
        _uiState.update {
          it.copy(
            activeRoute =
              if (it.activeRoute == AuthScreenRoute.NONE) AuthScreenRoute.LOGIN else it.activeRoute,
            errorMessage = outcome.error.message,
            isBusy = false,
          )
        }
      }
      is CallbackOutcome.Authenticated -> {
        if (outcome.isPasswordRecovery) {
          _uiState.update {
            it.copy(
              activeRoute = AuthScreenRoute.RESET_PASSWORD,
              recoveryAccessToken = outcome.accessToken,
              errorMessage = null,
              infoMessage = "Enter a new password for your account.",
            )
          }
          return
        }

        _uiState.update { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
          when (val userRes = authClient.fetchAuthenticatedUser(outcome.accessToken)) {
            is AuthResult.Success -> {
              val user = userRes.data
              val nowSec = System.currentTimeMillis() / 1000L
              val session =
                AuthSession(
                  accessToken = outcome.accessToken,
                  refreshToken = outcome.refreshToken,
                  expiresAtEpochSec = nowSec + outcome.expiresInSec,
                  userId = user.id,
                  email = user.email,
                  emailVerified = user.emailVerified,
                  rememberSession = true,
                )
              sessionStorage.save(session)
              val profile =
                when (val profileRes = authClient.fetchProfile(session)) {
                  is AuthResult.Success -> profileRes.data
                  is AuthResult.Failure -> user
                }
              val nextRoute =
                if (_uiState.value.returnDestination == AuthScreenRoute.PROFILE) {
                  AuthScreenRoute.PROFILE
                } else {
                  AuthScreenRoute.NONE
                }
              _uiState.update {
                it.copy(
                  isBusy = false,
                  session = session,
                  profile = profile,
                  activeRoute = nextRoute,
                  returnDestination = AuthScreenRoute.NONE,
                  errorMessage = null,
                )
              }
              onThemeSyncedFromProfile?.invoke(profile.preferredTheme)
              onAuthMessage?.invoke("Signed in successfully")
            }
            is AuthResult.Failure -> {
              _uiState.update {
                it.copy(
                  isBusy = false,
                  activeRoute = AuthScreenRoute.LOGIN,
                  errorMessage = userRes.error.message,
                )
              }
            }
          }
        }
      }
    }
  }

  fun signInWithEmail(email: String, password: String, rememberSession: Boolean) {
    val emailErr = AuthValidation.validateEmail(email)
    val passErr = AuthValidation.validatePassword(password, checkStrength = false)
    if (emailErr != null || passErr != null) {
      _uiState.update { it.copy(errorMessage = emailErr ?: passErr, infoMessage = null) }
      return
    }
    if (!rateLimiter.tryAcquire("login")) {
      _uiState.update {
        it.copy(errorMessage = "Too many login attempts. Please wait a minute and try again.")
      }
      return
    }

    _uiState.update { it.copy(isBusy = true, errorMessage = null, infoMessage = null) }
    viewModelScope.launch {
      when (val res = authClient.signInWithEmail(email, password, rememberSession)) {
        is AuthResult.Success -> {
          val session = res.data
          sessionStorage.save(session)
          val profile =
            when (val profileRes = authClient.fetchProfile(session)) {
              is AuthResult.Success -> profileRes.data
              is AuthResult.Failure ->
                UserProfile(
                  id = session.userId,
                  email = session.email,
                  fullName = "",
                  avatarUrl = "",
                  preferredTheme = themePreferences.loadThemeMode(),
                  emailVerified = session.emailVerified,
                )
            }
          val nextRoute =
            if (_uiState.value.returnDestination == AuthScreenRoute.PROFILE) {
              AuthScreenRoute.PROFILE
            } else {
              AuthScreenRoute.NONE
            }
          _uiState.update {
            it.copy(
              isBusy = false,
              session = session,
              profile = profile,
              activeRoute = nextRoute,
              returnDestination = AuthScreenRoute.NONE,
              errorMessage = null,
            )
          }
          onThemeSyncedFromProfile?.invoke(profile.preferredTheme)
          onAuthMessage?.invoke("Welcome back${profile.fullName.takeIf { it.isNotBlank() }?.let { ", $it" }.orEmpty()}")
        }
        is AuthResult.Failure -> {
          val pendingVerify =
            if (res.error.code == AuthErrorCode.EMAIL_NOT_VERIFIED) email.trim()
            else _uiState.value.pendingVerificationEmail
          _uiState.update {
            it.copy(
              isBusy = false,
              errorMessage = res.error.message,
              pendingVerificationEmail = pendingVerify,
              activeRoute =
                if (res.error.code == AuthErrorCode.EMAIL_NOT_VERIFIED) {
                  AuthScreenRoute.VERIFY_EMAIL
                } else {
                  it.activeRoute
                },
            )
          }
        }
      }
    }
  }

  fun registerWithEmail(
    fullName: String,
    email: String,
    password: String,
    confirmPassword: String,
  ) {
    val nameErr = AuthValidation.validateFullName(fullName)
    val emailErr = AuthValidation.validateEmail(email)
    val passErr = AuthValidation.validatePassword(password, checkStrength = true)
    val confirmErr = AuthValidation.validateConfirmPassword(password, confirmPassword)
    val firstErr = nameErr ?: emailErr ?: passErr ?: confirmErr
    if (firstErr != null) {
      _uiState.update { it.copy(errorMessage = firstErr, infoMessage = null) }
      return
    }
    if (!rateLimiter.tryAcquire("register")) {
      _uiState.update {
        it.copy(errorMessage = "Too many registration attempts. Please wait a minute and try again.")
      }
      return
    }

    _uiState.update { it.copy(isBusy = true, errorMessage = null, infoMessage = null) }
    viewModelScope.launch {
      when (val res = authClient.signUpWithEmail(fullName, email, password)) {
        is AuthResult.Success -> {
          when (val outcome = res.data) {
            is SupabaseAuthClient.Companion.SignUpOutcome.SignedIn -> {
              val session = outcome.session
              sessionStorage.save(session)
              val profile =
                when (val profileRes = authClient.fetchProfile(session)) {
                  is AuthResult.Success -> profileRes.data
                  is AuthResult.Failure ->
                    UserProfile(
                      id = session.userId,
                      email = session.email,
                      fullName = fullName.trim(),
                      avatarUrl = "",
                      preferredTheme = themePreferences.loadThemeMode(),
                      emailVerified = session.emailVerified,
                    )
                }
              _uiState.update {
                it.copy(
                  isBusy = false,
                  session = session,
                  profile = profile,
                  activeRoute = AuthScreenRoute.NONE,
                  returnDestination = AuthScreenRoute.NONE,
                )
              }
              onAuthMessage?.invoke("Account created")
            }
            is SupabaseAuthClient.Companion.SignUpOutcome.NeedsEmailVerification -> {
              _uiState.update {
                it.copy(
                  isBusy = false,
                  pendingVerificationEmail = outcome.email,
                  activeRoute = AuthScreenRoute.VERIFY_EMAIL,
                  infoMessage =
                    "Account created. Check ${outcome.email} for a verification link before signing in.",
                  errorMessage = null,
                )
              }
            }
          }
        }
        is AuthResult.Failure -> {
          _uiState.update { it.copy(isBusy = false, errorMessage = res.error.message) }
        }
      }
    }
  }

  fun sendPasswordReset(email: String) {
    val emailErr = AuthValidation.validateEmail(email)
    if (emailErr != null) {
      _uiState.update { it.copy(errorMessage = emailErr, infoMessage = null) }
      return
    }
    if (!rateLimiter.tryAcquire("recover")) {
      _uiState.update {
        it.copy(errorMessage = "Please wait a minute before requesting another reset link.")
      }
      return
    }

    _uiState.update { it.copy(isBusy = true, errorMessage = null, infoMessage = null) }
    viewModelScope.launch {
      when (val res = authClient.sendPasswordResetEmail(email)) {
        is AuthResult.Success -> {
          // Neutral confirmation prevents account enumeration.
          _uiState.update {
            it.copy(
              isBusy = false,
              infoMessage =
                "If an account exists for ${email.trim()}, a password reset link has been sent.",
            )
          }
        }
        is AuthResult.Failure -> {
          _uiState.update { it.copy(isBusy = false, errorMessage = res.error.message) }
        }
      }
    }
  }

  fun completePasswordReset(newPassword: String, confirmPassword: String) {
    val passErr = AuthValidation.validatePassword(newPassword, checkStrength = true)
    val confirmErr = AuthValidation.validateConfirmPassword(newPassword, confirmPassword)
    val firstErr = passErr ?: confirmErr
    if (firstErr != null) {
      _uiState.update { it.copy(errorMessage = firstErr, infoMessage = null) }
      return
    }
    val token = _uiState.value.recoveryAccessToken
    if (token.isNullOrBlank()) {
      _uiState.update {
        it.copy(
          errorMessage = "Recovery link expired. Request a new password reset email.",
          activeRoute = AuthScreenRoute.FORGOT_PASSWORD,
        )
      }
      return
    }

    _uiState.update { it.copy(isBusy = true, errorMessage = null, infoMessage = null) }
    viewModelScope.launch {
      when (val res = authClient.updatePassword(token, newPassword)) {
        is AuthResult.Success -> {
          _uiState.update {
            it.copy(
              isBusy = false,
              recoveryAccessToken = null,
              activeRoute = AuthScreenRoute.LOGIN,
              infoMessage = "Password updated. You can now sign in with your new password.",
            )
          }
        }
        is AuthResult.Failure -> {
          _uiState.update { it.copy(isBusy = false, errorMessage = res.error.message) }
        }
      }
    }
  }

  fun resendVerificationEmail(email: String) {
    val emailErr = AuthValidation.validateEmail(email)
    if (emailErr != null) {
      _uiState.update { it.copy(errorMessage = emailErr, infoMessage = null) }
      return
    }
    if (!rateLimiter.tryAcquire("resend")) {
      _uiState.update {
        it.copy(errorMessage = "Please wait a minute before resending the verification email.")
      }
      return
    }

    _uiState.update { it.copy(isBusy = true, errorMessage = null, infoMessage = null) }
    viewModelScope.launch {
      when (val res = authClient.resendVerificationEmail(email)) {
        is AuthResult.Success -> {
          _uiState.update {
            it.copy(
              isBusy = false,
              infoMessage = "Verification email sent if the address is awaiting confirmation.",
            )
          }
        }
        is AuthResult.Failure -> {
          _uiState.update { it.copy(isBusy = false, errorMessage = res.error.message) }
        }
      }
    }
  }

  fun updateProfile(fullName: String, avatarUrl: String, preferredTheme: ThemeMode) {
    val session = ensureValidSessionOrRedirect() ?: return
    val nameErr = AuthValidation.validateFullName(fullName)
    val avatarErr = AuthValidation.validateAvatarUrl(avatarUrl)
    if (nameErr != null || avatarErr != null) {
      _uiState.update { it.copy(errorMessage = nameErr ?: avatarErr, infoMessage = null) }
      return
    }

    _uiState.update { it.copy(isBusy = true, errorMessage = null, infoMessage = null) }
    viewModelScope.launch {
      when (val res = authClient.updateProfile(session, fullName, avatarUrl, preferredTheme)) {
        is AuthResult.Success -> {
          _uiState.update {
            it.copy(
              isBusy = false,
              profile = res.data,
              infoMessage = "Profile updated.",
            )
          }
          onThemeSyncedFromProfile?.invoke(res.data.preferredTheme)
          onAuthMessage?.invoke("Profile saved")
        }
        is AuthResult.Failure -> {
          if (res.error.code == AuthErrorCode.SESSION_EXPIRED) {
            handleExpiredSession()
          } else {
            _uiState.update { it.copy(isBusy = false, errorMessage = res.error.message) }
          }
        }
      }
    }
  }

  /** Syncs theme changes from Settings to Supabase profiles when signed in. */
  fun syncPreferredTheme(mode: ThemeMode) {
    val session = _uiState.value.session ?: return
    val profile = _uiState.value.profile ?: return
    if (!authClient.isConfigured() || session.isExpired()) return
    viewModelScope.launch {
      when (val res = authClient.updateProfile(session, profile.fullName, profile.avatarUrl, mode)) {
        is AuthResult.Success -> _uiState.update { it.copy(profile = res.data) }
        is AuthResult.Failure -> {
          if (res.error.code == AuthErrorCode.SESSION_EXPIRED) {
            handleExpiredSession()
          }
        }
      }
    }
  }

  fun setDeleteConfirmDialogVisible(visible: Boolean) {
    _uiState.update { it.copy(showDeleteConfirmDialog = visible, errorMessage = null) }
  }

  fun confirmDeleteAccount() {
    val session = ensureValidSessionOrRedirect() ?: return
    _uiState.update { it.copy(isBusy = true, errorMessage = null, showDeleteConfirmDialog = false) }
    viewModelScope.launch {
      when (val res = authClient.deleteAccount(session)) {
        is AuthResult.Success -> {
          sessionStorage.clear()
          _uiState.update {
            it.copy(
              isBusy = false,
              session = null,
              profile = null,
              activeRoute = AuthScreenRoute.NONE,
              returnDestination = AuthScreenRoute.NONE,
              showDeleteConfirmDialog = false,
            )
          }
          onAuthMessage?.invoke("Account permanently deleted")
        }
        is AuthResult.Failure -> {
          if (res.error.code == AuthErrorCode.SESSION_EXPIRED) {
            handleExpiredSession()
          } else {
            _uiState.update { it.copy(isBusy = false, errorMessage = res.error.message) }
          }
        }
      }
    }
  }

  fun signOut() {
    val currentToken = _uiState.value.session?.accessToken
    _uiState.update { it.copy(isBusy = true) }
    viewModelScope.launch {
      if (!currentToken.isNullOrBlank()) {
        authClient.signOut(currentToken)
      }
      sessionStorage.clear()
      _uiState.update {
        it.copy(
          isBusy = false,
          session = null,
          profile = null,
          activeRoute = AuthScreenRoute.NONE,
          returnDestination = AuthScreenRoute.NONE,
          showDeleteConfirmDialog = false,
          errorMessage = null,
          infoMessage = null,
        )
      }
      onAuthMessage?.invoke("Signed out")
    }
  }

  private fun ensureValidSessionOrRedirect(): AuthSession? {
    val session = _uiState.value.session
    if (session == null || session.isExpired()) {
      handleExpiredSession()
      return null
    }
    return session
  }

  private fun handleExpiredSession() {
    sessionStorage.clear()
    _uiState.update {
      it.copy(
        isBusy = false,
        session = null,
        profile = null,
        activeRoute = AuthScreenRoute.LOGIN,
        returnDestination = AuthScreenRoute.PROFILE,
        errorMessage = "Your session has expired. Please sign in again.",
      )
    }
  }
}
