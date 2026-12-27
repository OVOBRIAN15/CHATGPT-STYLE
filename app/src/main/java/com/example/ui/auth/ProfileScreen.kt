package com.example.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.auth.AuthUiState
import com.example.model.ThemeMode
import com.example.ui.theme.OvobrianThemeTokens

@Composable
fun ProfileScreen(
  state: AuthUiState,
  currentThemeMode: ThemeMode,
  onBack: () -> Unit,
  onSaveProfile: (fullName: String, avatarUrl: String, themeMode: ThemeMode) -> Unit,
  onSignOut: () -> Unit,
  onRequestDeleteAccount: () -> Unit,
  onDismissDeleteDialog: () -> Unit,
  onConfirmDeleteAccount: () -> Unit,
  onCopiedToast: (String) -> Unit,
) {
  val colors = OvobrianThemeTokens.colors
  val profile = state.profile ?: return
  val clipboard = LocalClipboardManager.current

  var fullName by remember(profile.id, profile.fullName) { mutableStateOf(profile.fullName) }
  var avatarUrl by remember(profile.id, profile.avatarUrl) { mutableStateOf(profile.avatarUrl) }
  var selectedTheme by remember(profile.id, currentThemeMode) { mutableStateOf(currentThemeMode) }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(colors.mainBg)
        .windowInsetsPadding(WindowInsets.statusBars)
        .windowInsetsPadding(WindowInsets.navigationBars)
        .imePadding(),
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      // Top Header
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onBack,
          modifier = Modifier.testTag("profile_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
            tint = colors.textPrimary,
          )
        }
        Text(
          text = "Profile & Account",
          style = MaterialTheme.typography.titleLarge,
          color = colors.textPrimary,
        )
      }

      HorizontalDivider(color = colors.divider)

      Column(
        modifier =
          Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          state.errorMessage?.let { StatusBanner(text = it, isError = true) }
          state.infoMessage?.let { StatusBanner(text = it, isError = false) }

          // Identity Summary Card
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.sidebarBg,
            border = BorderStroke(1.dp, colors.divider),
          ) {
            Row(
              modifier = Modifier.padding(16.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              Surface(
                modifier = Modifier.size(52.dp),
                shape = CircleShape,
                color = colors.textPrimary,
              ) {
                Box(contentAlignment = Alignment.Center) {
                  val initial =
                    (profile.fullName.ifBlank { profile.email }).firstOrNull()?.uppercase() ?: "O"
                  Text(
                    text = initial,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.mainBg,
                  )
                }
              }
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = profile.fullName.ifBlank { "OVOBRIAN Member" },
                  style = MaterialTheme.typography.titleMedium,
                  color = colors.textPrimary,
                )
                Text(
                  text = profile.email,
                  style = MaterialTheme.typography.bodySmall,
                  color = colors.textSecondary,
                )
                Row(
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  modifier = Modifier.padding(top = 4.dp),
                ) {
                  Surface(color = colors.badgeBg, shape = RoundedCornerShape(6.dp)) {
                    Text(
                      text = profile.accountStatus.replaceFirstChar { it.uppercase() },
                      style = MaterialTheme.typography.labelSmall,
                      color = colors.badgeText,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                  }
                  if (profile.emailVerified) {
                    Surface(color = colors.badgeBg, shape = RoundedCornerShape(6.dp)) {
                      Text(
                        text = "Email verified",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.badgeText,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                      )
                    }
                  }
                }
              }
            }
          }

          // Edit Profile Fields
          OutlinedTextField(
            value = fullName,
            onValueChange = { fullName = it },
            singleLine = true,
            label = { Text("Display name") },
            shape = RoundedCornerShape(12.dp),
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.textPrimary,
                unfocusedBorderColor = colors.composerBorder,
                focusedTextColor = colors.textPrimary,
                unfocusedTextColor = colors.textPrimary,
                cursorColor = colors.textPrimary,
              ),
            modifier = Modifier.fillMaxWidth().testTag("profile_name_input"),
          )

          OutlinedTextField(
            value = avatarUrl,
            onValueChange = { avatarUrl = it },
            singleLine = true,
            label = { Text("Profile picture URL (https://)") },
            placeholder = { Text("https://example.com/avatar.png") },
            shape = RoundedCornerShape(12.dp),
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.textPrimary,
                unfocusedBorderColor = colors.composerBorder,
                focusedTextColor = colors.textPrimary,
                unfocusedTextColor = colors.textPrimary,
                cursorColor = colors.textPrimary,
              ),
            modifier = Modifier.fillMaxWidth().testTag("profile_avatar_input"),
          )

          // Read-only account metadata
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = colors.sidebarBg,
            border = BorderStroke(1.dp, colors.divider),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "User ID",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary,
                  )
                  Text(
                    text = profile.id.take(18) + if (profile.id.length > 18) "…" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                  )
                }
                IconButton(
                  onClick = {
                    clipboard.setText(AnnotatedString(profile.id))
                    onCopiedToast("User ID copied")
                  },
                ) {
                  Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "Copy user ID",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(17.dp),
                  )
                }
              }
              if (profile.createdAtIso.isNotBlank()) {
                Text(
                  text = "Member since: ${profile.createdAtIso.take(10)}",
                  style = MaterialTheme.typography.bodySmall,
                  color = colors.textSecondary,
                )
              }
            }
          }

          Button(
            onClick = { onSaveProfile(fullName, avatarUrl, selectedTheme) },
            enabled = !state.isBusy,
            shape = RoundedCornerShape(24.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = colors.sendActiveBg,
                contentColor = colors.sendActiveFg,
              ),
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("profile_save_button"),
          ) {
            if (state.isBusy) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = colors.sendActiveFg,
              )
              Spacer(modifier = Modifier.width(8.dp))
            }
            Text("Save profile changes")
          }

          OutlinedButton(
            onClick = onSignOut,
            enabled = !state.isBusy,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, colors.composerBorder),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("profile_logout_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.Logout,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Log out")
          }

          HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 4.dp))

          // Permanent Account Deletion
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = colors.sidebarBg,
            border = BorderStroke(1.dp, colors.danger.copy(alpha = 0.45f)),
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Text(
                text = "Delete account",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.danger,
              )
              Text(
                text =
                  "Permanently deletes your authentication record and profile data. This action cannot be undone.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
              )
              OutlinedButton(
                onClick = onRequestDeleteAccount,
                enabled = !state.isBusy,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, colors.danger.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.danger),
                modifier = Modifier.heightIn(min = 48.dp).testTag("profile_delete_account_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.DeleteForever,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Delete account")
              }
            }
          }
        }
      }
    }
  }

  if (state.showDeleteConfirmDialog) {
    ConfirmAccountDeletionDialog(
      onDismiss = onDismissDeleteDialog,
      onConfirm = onConfirmDeleteAccount,
    )
  }
}

@Composable
private fun ConfirmAccountDeletionDialog(
  onDismiss: () -> Unit,
  onConfirm: () -> Unit,
) {
  val colors = OvobrianThemeTokens.colors
  var confirmationText by remember { mutableStateOf("") }
  val canDelete = confirmationText.trim() == "DELETE"

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).widthIn(max = 420.dp),
      shape = RoundedCornerShape(20.dp),
      color = colors.elevatedSurface,
      border = BorderStroke(1.dp, colors.divider),
      shadowElevation = 10.dp,
    ) {
      Column(
        modifier = Modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = "Permanently delete account?",
          style = MaterialTheme.typography.titleLarge,
          color = colors.danger,
        )
        Text(
          text =
            "This permanently removes your OVOBRIAN AI account and profile via a secure server request. Type DELETE to confirm.",
          style = MaterialTheme.typography.bodyMedium,
          color = colors.textSecondary,
        )
        OutlinedTextField(
          value = confirmationText,
          onValueChange = { confirmationText = it },
          singleLine = true,
          label = { Text("Type DELETE") },
          shape = RoundedCornerShape(12.dp),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = colors.danger,
              unfocusedBorderColor = colors.composerBorder,
              focusedTextColor = colors.textPrimary,
              unfocusedTextColor = colors.textPrimary,
              cursorColor = colors.danger,
            ),
          modifier = Modifier.fillMaxWidth().testTag("delete_account_confirm_input"),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
        ) {
          OutlinedButton(
            onClick = onDismiss,
            border = BorderStroke(1.dp, colors.composerBorder),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Text("Cancel")
          }
          Button(
            onClick = onConfirm,
            enabled = canDelete,
            colors = ButtonDefaults.buttonColors(containerColor = colors.danger),
            modifier = Modifier.heightIn(min = 48.dp).testTag("delete_account_confirm_button"),
          ) {
            Text("Delete permanently")
          }
        }
      }
    }
  }
}
