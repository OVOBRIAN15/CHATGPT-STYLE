package com.example.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.auth.AuthScreenRoute
import com.example.auth.AuthUiState
import com.example.ui.components.OvobrianBrandMark
import com.example.ui.theme.OvobrianThemeTokens

@Composable
fun AuthScreen(
  state: AuthUiState,
  onNavigateRoute: (AuthScreenRoute) -> Unit,
  onBackToChat: () -> Unit,
  onGoogleSignIn: () -> Unit,
  onEmailSignIn: (email: String, password: String, rememberSession: Boolean) -> Unit,
  onEmailRegister: (fullName: String, email: String, password: String, confirm: String) -> Unit,
  onSendPasswordReset: (email: String) -> Unit,
  onCompletePasswordReset: (newPassword: String, confirm: String) -> Unit,
  onResendVerification: (email: String) -> Unit,
) {
  val colors = OvobrianThemeTokens.colors

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(colors.mainBg)
        .windowInsetsPadding(WindowInsets.statusBars)
        .windowInsetsPadding(WindowInsets.navigationBars)
        .imePadding(),
  ) {
    // Top bar returning to chat interface
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onBackToChat,
        modifier = Modifier.testTag("auth_back_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = "Back to chat",
          tint = colors.textPrimary,
        )
      }
      Text(
        text = "Back to chat",
        style = MaterialTheme.typography.labelLarge,
        color = colors.textSecondary,
        modifier = Modifier.clickable(onClick = onBackToChat).padding(vertical = 8.dp),
      )
    }

    Column(
      modifier =
        Modifier.fillMaxSize()
          .padding(top = 56.dp)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 24.dp, vertical = 16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Surface(
        modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
        shape = RoundedCornerShape(20.dp),
        color = colors.mainBg,
        border = BorderStroke(1.dp, colors.divider),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          OvobrianBrandMark(size = 34.dp, tint = colors.textPrimary)

          if (!state.isConfigured) {
            StatusBanner(
              text =
                "Supabase is not configured yet. Add SUPABASE_URL and SUPABASE_ANON_KEY in AI Studio Secrets to enable real sign-in.",
              isError = false,
            )
          }

          state.errorMessage?.let { StatusBanner(text = it, isError = true) }
          state.infoMessage?.let { StatusBanner(text = it, isError = false) }

          when (state.activeRoute) {
            AuthScreenRoute.LOGIN ->
              LoginForm(
                isBusy = state.isBusy,
                onSignIn = onEmailSignIn,
                onGoogleSignIn = onGoogleSignIn,
                onForgotPassword = { onNavigateRoute(AuthScreenRoute.FORGOT_PASSWORD) },
                onCreateAccount = { onNavigateRoute(AuthScreenRoute.REGISTER) },
              )
            AuthScreenRoute.REGISTER ->
              RegisterForm(
                isBusy = state.isBusy,
                onRegister = onEmailRegister,
                onGoogleSignIn = onGoogleSignIn,
                onGoToLogin = { onNavigateRoute(AuthScreenRoute.LOGIN) },
              )
            AuthScreenRoute.FORGOT_PASSWORD ->
              ForgotPasswordForm(
                isBusy = state.isBusy,
                onSendReset = onSendPasswordReset,
                onBackToLogin = { onNavigateRoute(AuthScreenRoute.LOGIN) },
              )
            AuthScreenRoute.RESET_PASSWORD ->
              ResetPasswordForm(
                isBusy = state.isBusy,
                onCompleteReset = onCompletePasswordReset,
                onBackToLogin = { onNavigateRoute(AuthScreenRoute.LOGIN) },
              )
            AuthScreenRoute.VERIFY_EMAIL ->
              VerifyEmailView(
                initialEmail = state.pendingVerificationEmail,
                isBusy = state.isBusy,
                onResend = onResendVerification,
                onBackToLogin = { onNavigateRoute(AuthScreenRoute.LOGIN) },
              )
            else -> Unit
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))
      Text(
        text = "OVOBRIAN AI · Free access · OVOBRIAN TECH",
        style = MaterialTheme.typography.bodySmall,
        color = colors.textTertiary,
        textAlign = TextAlign.Center,
      )
    }
  }
}

@Composable
private fun LoginForm(
  isBusy: Boolean,
  onSignIn: (String, String, Boolean) -> Unit,
  onGoogleSignIn: () -> Unit,
  onForgotPassword: () -> Unit,
  onCreateAccount: () -> Unit,
) {
  val colors = OvobrianThemeTokens.colors
  var email by remember { mutableStateOf("") }
  var password by remember { mutableStateOf("") }
  var showPassword by remember { mutableStateOf(false) }
  var rememberSession by remember { mutableStateOf(true) }

  Text(
    text = "Welcome back",
    style = MaterialTheme.typography.headlineMedium,
    color = colors.textPrimary,
    textAlign = TextAlign.Center,
  )
  Text(
    text = "Sign in to access your OVOBRIAN AI profile and saved preferences.",
    style = MaterialTheme.typography.bodySmall,
    color = colors.textSecondary,
    textAlign = TextAlign.Center,
  )

  AuthTextField(
    value = email,
    onValueChange = { email = it },
    label = "Email address",
    keyboardType = KeyboardType.Email,
    testTag = "login_email_input",
  )

  PasswordTextField(
    value = password,
    onValueChange = { password = it },
    label = "Password",
    visible = showPassword,
    onToggleVisible = { showPassword = !showPassword },
    testTag = "login_password_input",
  )

  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier =
        Modifier.clip(RoundedCornerShape(8.dp))
          .clickable { rememberSession = !rememberSession }
          .padding(end = 6.dp),
    ) {
      Checkbox(
        checked = rememberSession,
        onCheckedChange = { rememberSession = it },
        colors =
          CheckboxDefaults.colors(
            checkedColor = colors.textPrimary,
            checkmarkColor = colors.mainBg,
            uncheckedColor = colors.textTertiary,
          ),
        modifier = Modifier.testTag("login_remember_checkbox"),
      )
      Text(
        text = "Remember me",
        style = MaterialTheme.typography.bodySmall,
        color = colors.textSecondary,
      )
    }

    TextButton(
      onClick = onForgotPassword,
      modifier = Modifier.heightIn(min = 48.dp).testTag("login_forgot_password_link"),
    ) {
      Text(
        text = "Forgot password?",
        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
        color = colors.textPrimary,
      )
    }
  }

  PrimaryAuthButton(
    label = "Sign in",
    isBusy = isBusy,
    onClick = { onSignIn(email, password, rememberSession) },
    testTag = "login_submit_button",
  )

  OrDivider()

  GoogleOAuthButton(
    label = "Continue with Google",
    enabled = !isBusy,
    onClick = onGoogleSignIn,
    testTag = "login_google_button",
  )

  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.Center,
  ) {
    Text(
      text = "Don't have an account?",
      style = MaterialTheme.typography.bodySmall,
      color = colors.textSecondary,
    )
    TextButton(
      onClick = onCreateAccount,
      modifier = Modifier.heightIn(min = 48.dp).testTag("login_create_account_link"),
    ) {
      Text(
        text = "Sign up",
        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
        color = colors.textPrimary,
      )
    }
  }
}

@Composable
private fun RegisterForm(
  isBusy: Boolean,
  onRegister: (String, String, String, String) -> Unit,
  onGoogleSignIn: () -> Unit,
  onGoToLogin: () -> Unit,
) {
  val colors = OvobrianThemeTokens.colors
  var fullName by remember { mutableStateOf("") }
  var email by remember { mutableStateOf("") }
  var password by remember { mutableStateOf("") }
  var confirmPassword by remember { mutableStateOf("") }
  var showPassword by remember { mutableStateOf(false) }

  Text(
    text = "Create your account",
    style = MaterialTheme.typography.headlineMedium,
    color = colors.textPrimary,
    textAlign = TextAlign.Center,
  )
  Text(
    text = "Free access to OVOBRIAN AI across all configured models.",
    style = MaterialTheme.typography.bodySmall,
    color = colors.textSecondary,
    textAlign = TextAlign.Center,
  )

  AuthTextField(
    value = fullName,
    onValueChange = { fullName = it },
    label = "Full name",
    capitalization = KeyboardCapitalization.Words,
    testTag = "register_name_input",
  )

  AuthTextField(
    value = email,
    onValueChange = { email = it },
    label = "Email address",
    keyboardType = KeyboardType.Email,
    testTag = "register_email_input",
  )

  PasswordTextField(
    value = password,
    onValueChange = { password = it },
    label = "Password",
    visible = showPassword,
    onToggleVisible = { showPassword = !showPassword },
    testTag = "register_password_input",
  )

  Text(
    text = "Use 8+ characters with uppercase, lowercase, and a number.",
    style = MaterialTheme.typography.labelSmall,
    color = colors.textTertiary,
    modifier = Modifier.fillMaxWidth(),
  )

  PasswordTextField(
    value = confirmPassword,
    onValueChange = { confirmPassword = it },
    label = "Confirm password",
    visible = showPassword,
    onToggleVisible = { showPassword = !showPassword },
    testTag = "register_confirm_password_input",
  )

  PrimaryAuthButton(
    label = "Create account",
    isBusy = isBusy,
    onClick = { onRegister(fullName, email, password, confirmPassword) },
    testTag = "register_submit_button",
  )

  OrDivider()

  GoogleOAuthButton(
    label = "Sign up with Google",
    enabled = !isBusy,
    onClick = onGoogleSignIn,
    testTag = "register_google_button",
  )

  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.Center,
  ) {
    Text(
      text = "Already have an account?",
      style = MaterialTheme.typography.bodySmall,
      color = colors.textSecondary,
    )
    TextButton(
      onClick = onGoToLogin,
      modifier = Modifier.heightIn(min = 48.dp).testTag("register_login_link"),
    ) {
      Text(
        text = "Sign in",
        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
        color = colors.textPrimary,
      )
    }
  }
}

@Composable
private fun ForgotPasswordForm(
  isBusy: Boolean,
  onSendReset: (String) -> Unit,
  onBackToLogin: () -> Unit,
) {
  val colors = OvobrianThemeTokens.colors
  var email by remember { mutableStateOf("") }

  Text(
    text = "Reset password",
    style = MaterialTheme.typography.headlineMedium,
    color = colors.textPrimary,
    textAlign = TextAlign.Center,
  )
  Text(
    text = "Enter your email address and we'll send a password recovery link if an account exists.",
    style = MaterialTheme.typography.bodySmall,
    color = colors.textSecondary,
    textAlign = TextAlign.Center,
  )

  AuthTextField(
    value = email,
    onValueChange = { email = it },
    label = "Email address",
    keyboardType = KeyboardType.Email,
    testTag = "forgot_email_input",
  )

  PrimaryAuthButton(
    label = "Send reset link",
    isBusy = isBusy,
    onClick = { onSendReset(email) },
    testTag = "forgot_submit_button",
  )

  TextButton(
    onClick = onBackToLogin,
    modifier = Modifier.heightIn(min = 48.dp),
  ) {
    Text("Back to sign in", color = colors.textPrimary)
  }
}

@Composable
private fun ResetPasswordForm(
  isBusy: Boolean,
  onCompleteReset: (String, String) -> Unit,
  onBackToLogin: () -> Unit,
) {
  val colors = OvobrianThemeTokens.colors
  var newPassword by remember { mutableStateOf("") }
  var confirmPassword by remember { mutableStateOf("") }
  var showPassword by remember { mutableStateOf(false) }

  Text(
    text = "Set new password",
    style = MaterialTheme.typography.headlineMedium,
    color = colors.textPrimary,
    textAlign = TextAlign.Center,
  )

  PasswordTextField(
    value = newPassword,
    onValueChange = { newPassword = it },
    label = "New password",
    visible = showPassword,
    onToggleVisible = { showPassword = !showPassword },
    testTag = "reset_new_password_input",
  )

  PasswordTextField(
    value = confirmPassword,
    onValueChange = { confirmPassword = it },
    label = "Confirm new password",
    visible = showPassword,
    onToggleVisible = { showPassword = !showPassword },
    testTag = "reset_confirm_password_input",
  )

  PrimaryAuthButton(
    label = "Update password",
    isBusy = isBusy,
    onClick = { onCompleteReset(newPassword, confirmPassword) },
    testTag = "reset_submit_button",
  )

  TextButton(onClick = onBackToLogin, modifier = Modifier.heightIn(min = 48.dp)) {
    Text("Back to sign in", color = colors.textPrimary)
  }
}

@Composable
private fun VerifyEmailView(
  initialEmail: String,
  isBusy: Boolean,
  onResend: (String) -> Unit,
  onBackToLogin: () -> Unit,
) {
  val colors = OvobrianThemeTokens.colors
  var email by remember(initialEmail) { mutableStateOf(initialEmail) }

  Icon(
    imageVector = Icons.Outlined.MarkEmailRead,
    contentDescription = null,
    tint = colors.textPrimary,
    modifier = Modifier.size(36.dp),
  )
  Text(
    text = "Verify your email",
    style = MaterialTheme.typography.headlineMedium,
    color = colors.textPrimary,
    textAlign = TextAlign.Center,
  )
  Text(
    text = "Open the verification link sent to your inbox, then return here to sign in.",
    style = MaterialTheme.typography.bodySmall,
    color = colors.textSecondary,
    textAlign = TextAlign.Center,
  )

  AuthTextField(
    value = email,
    onValueChange = { email = it },
    label = "Email address",
    keyboardType = KeyboardType.Email,
    testTag = "verify_email_input",
  )

  PrimaryAuthButton(
    label = "Resend verification email",
    isBusy = isBusy,
    onClick = { onResend(email) },
    testTag = "verify_resend_button",
  )

  TextButton(onClick = onBackToLogin, modifier = Modifier.heightIn(min = 48.dp)) {
    Text("Back to sign in", color = colors.textPrimary)
  }
}

@Composable
private fun AuthTextField(
  value: String,
  onValueChange: (String) -> Unit,
  label: String,
  testTag: String,
  keyboardType: KeyboardType = KeyboardType.Text,
  capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
) {
  val colors = OvobrianThemeTokens.colors
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    singleLine = true,
    label = { Text(label) },
    keyboardOptions =
      KeyboardOptions(keyboardType = keyboardType, capitalization = capitalization),
    shape = RoundedCornerShape(12.dp),
    colors =
      OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.textPrimary,
        unfocusedBorderColor = colors.composerBorder,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        focusedLabelColor = colors.textPrimary,
        unfocusedLabelColor = colors.textSecondary,
        cursorColor = colors.textPrimary,
      ),
    modifier = Modifier.fillMaxWidth().testTag(testTag),
  )
}

@Composable
private fun PasswordTextField(
  value: String,
  onValueChange: (String) -> Unit,
  label: String,
  visible: Boolean,
  onToggleVisible: () -> Unit,
  testTag: String,
) {
  val colors = OvobrianThemeTokens.colors
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    singleLine = true,
    label = { Text(label) },
    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    trailingIcon = {
      IconButton(onClick = onToggleVisible) {
        Icon(
          imageVector = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
          contentDescription = if (visible) "Hide password" else "Show password",
          tint = colors.textSecondary,
        )
      }
    },
    shape = RoundedCornerShape(12.dp),
    colors =
      OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.textPrimary,
        unfocusedBorderColor = colors.composerBorder,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        focusedLabelColor = colors.textPrimary,
        unfocusedLabelColor = colors.textSecondary,
        cursorColor = colors.textPrimary,
      ),
    modifier = Modifier.fillMaxWidth().testTag(testTag),
  )
}

@Composable
private fun PrimaryAuthButton(
  label: String,
  isBusy: Boolean,
  onClick: () -> Unit,
  testTag: String,
) {
  val colors = OvobrianThemeTokens.colors
  Button(
    onClick = onClick,
    enabled = !isBusy,
    shape = RoundedCornerShape(24.dp),
    colors =
      ButtonDefaults.buttonColors(
        containerColor = colors.sendActiveBg,
        contentColor = colors.sendActiveFg,
        disabledContainerColor = colors.sendDisabledBg,
        disabledContentColor = colors.sendDisabledFg,
      ),
    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag(testTag),
  ) {
    if (isBusy) {
      CircularProgressIndicator(
        modifier = Modifier.size(18.dp),
        strokeWidth = 2.dp,
        color = colors.sendActiveFg,
      )
      Spacer(modifier = Modifier.width(10.dp))
    }
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
  }
}

@Composable
private fun GoogleOAuthButton(
  label: String,
  enabled: Boolean,
  onClick: () -> Unit,
  testTag: String,
) {
  val colors = OvobrianThemeTokens.colors
  OutlinedButton(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(24.dp),
    border = BorderStroke(1.dp, colors.composerBorder),
    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag(testTag),
  ) {
    Text(
      text = "G",
      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      color = colors.textPrimary,
    )
    Spacer(modifier = Modifier.width(10.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge,
      color = colors.textPrimary,
    )
  }
}

@Composable
private fun OrDivider() {
  val colors = OvobrianThemeTokens.colors
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    HorizontalDivider(modifier = Modifier.weight(1f), color = colors.divider)
    Text(
      text = "OR",
      style = MaterialTheme.typography.labelSmall,
      color = colors.textTertiary,
    )
    HorizontalDivider(modifier = Modifier.weight(1f), color = colors.divider)
  }
}

@Composable
internal fun StatusBanner(text: String, isError: Boolean) {
  val colors = OvobrianThemeTokens.colors
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(12.dp),
    color = colors.sidebarBg,
    border =
      BorderStroke(
        1.dp,
        if (isError) colors.danger.copy(alpha = 0.45f) else colors.divider,
      ),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = if (isError) Icons.Outlined.ErrorOutline else Icons.Outlined.Info,
        contentDescription = null,
        tint = if (isError) colors.danger else colors.textSecondary,
        modifier = Modifier.padding(top = 1.dp).size(17.dp),
      )
      Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = colors.textPrimary,
      )
    }
  }
}
