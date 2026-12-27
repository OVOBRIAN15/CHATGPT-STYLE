package com.example

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.configureAppCheck
import com.example.auth.AuthResult
import com.example.auth.AuthValidation
import com.example.auth.AuthViewModel
import com.example.model.ThemeMode
import com.example.ui.OvobrianApp
import com.example.ui.theme.OvobrianTheme
import com.example.viewmodel.OvobrianViewModel

class MainActivity : ComponentActivity() {
  private val viewModel: OvobrianViewModel by viewModels()
  private val authViewModel: AuthViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    // Configure Firebase App Check with launch intent before Compose UI or any Firebase call.
    configureAppCheck(this, intent)

    authViewModel.attachCallbacks(
      onThemeSynced = viewModel::setThemeMode,
      onToast = viewModel::showToast,
    )
    handleAuthCallbackIntent(intent)

    enableEdgeToEdge()
    setContent {
      val state by viewModel.uiState.collectAsStateWithLifecycle()
      val systemDark = isSystemInDarkTheme()
      val useDarkTheme =
        when (state.themeMode) {
          ThemeMode.SYSTEM -> systemDark
          ThemeMode.LIGHT -> false
          ThemeMode.DARK -> true
        }

      DisposableEffect(useDarkTheme) {
        enableEdgeToEdge(
          statusBarStyle =
            if (useDarkTheme) {
              SystemBarStyle.dark(Color.TRANSPARENT)
            } else {
              SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            },
          navigationBarStyle =
            if (useDarkTheme) {
              SystemBarStyle.dark(Color.TRANSPARENT)
            } else {
              SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            },
        )
        onDispose {}
      }

      OvobrianTheme(darkTheme = useDarkTheme) {
        OvobrianApp(
          viewModel = viewModel,
          authViewModel = authViewModel,
          onLaunchGoogleOAuth = ::launchGoogleOAuth,
        )
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleAuthCallbackIntent(intent)
  }

  override fun onResume() {
    super.onResume()
    viewModel.refreshConversationsIfSignedIn()
  }

  private fun handleAuthCallbackIntent(incomingIntent: Intent?) {
    val dataString = incomingIntent?.dataString ?: return
    if (AuthValidation.isAllowedRedirectUri(dataString)) {
      authViewModel.handleCallbackUri(dataString)
      incomingIntent.data = null
    }
  }

  private fun launchGoogleOAuth() {
    when (val res = authViewModel.getGoogleOAuthUrl()) {
      is AuthResult.Success -> {
        try {
          val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(res.data))
          startActivity(browserIntent)
        } catch (_: ActivityNotFoundException) {
          viewModel.showToast("No browser found to complete Google sign-in.")
        } catch (_: Exception) {
          viewModel.showToast("Unable to open Google sign-in. Please try again.")
        }
      }
      is AuthResult.Failure -> {
        // Error banner is already populated in AuthUiState.
      }
    }
  }
}
