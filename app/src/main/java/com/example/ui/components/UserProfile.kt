package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.auth.AuthUiState
import com.example.model.PlaceholderModal
import com.example.ui.theme.OvobrianThemeTokens

@Composable
fun UserProfileFooter(
  authState: AuthUiState,
  menuExpanded: Boolean,
  onToggleMenu: (Boolean) -> Unit,
  onOpenLogin: () -> Unit,
  onOpenRegister: () -> Unit,
  onOpenProfile: () -> Unit,
  onSignOut: () -> Unit,
  onOpenSettings: () -> Unit,
  onOpenPlaceholder: (PlaceholderModal) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = OvobrianThemeTokens.colors
  val profile = authState.profile
  val isAuthenticated = authState.isAuthenticated && profile != null

  val displayName =
    if (isAuthenticated) {
      profile!!.fullName.ifBlank { profile.email.substringBefore('@').ifBlank { "OVOBRIAN Member" } }
    } else {
      stringResource(R.string.auth_sign_in)
    }

  val subtitle =
    if (isAuthenticated) {
      profile!!.email
    } else {
      stringResource(R.string.auth_free_account)
    }

  val initial =
    if (isAuthenticated) {
      displayName.firstOrNull()?.uppercase() ?: "O"
    } else {
      "O"
    }

  Box(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .heightIn(min = 52.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(if (menuExpanded) colors.activeItemBg else colors.sidebarBg)
          .clickable { onToggleMenu(!menuExpanded) }
          .padding(horizontal = 10.dp, vertical = 8.dp)
          .testTag("user_profile_button"),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        modifier = Modifier.size(34.dp),
        shape = CircleShape,
        color = colors.textPrimary,
      ) {
        Box(contentAlignment = Alignment.Center) {
          Text(
            text = initial,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = colors.mainBg,
          )
        }
      }
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = displayName,
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
          color = colors.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = colors.textSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Icon(
        imageVector = Icons.Rounded.UnfoldMore,
        contentDescription = "Open profile menu",
        tint = colors.textTertiary,
        modifier = Modifier.size(18.dp),
      )
    }

    DropdownMenu(
      expanded = menuExpanded,
      onDismissRequest = { onToggleMenu(false) },
      modifier = Modifier.width(248.dp).background(colors.elevatedSurface),
      shape = RoundedCornerShape(16.dp),
      containerColor = colors.elevatedSurface,
      tonalElevation = 0.dp,
      shadowElevation = 6.dp,
      border = BorderStroke(1.dp, colors.divider),
    ) {
      Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
          Text(
            text = stringResource(R.string.brand_company),
            style = MaterialTheme.typography.labelSmall,
            color = colors.textTertiary,
          )
          Text(
            text =
              if (isAuthenticated) {
                profile!!.email
              } else {
                stringResource(R.string.auth_not_signed_in)
              },
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        HorizontalDivider(
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          color = colors.divider,
        )
        if (isAuthenticated) {
          ProfileMenuItem(
            icon = Icons.Outlined.Person,
            label = stringResource(R.string.auth_profile_account),
            onClick = {
              onToggleMenu(false)
              onOpenProfile()
            },
            testTag = "profile_menu_account",
          )
        } else {
          ProfileMenuItem(
            icon = Icons.AutoMirrored.Outlined.Login,
            label = stringResource(R.string.auth_sign_in),
            onClick = {
              onToggleMenu(false)
              onOpenLogin()
            },
            testTag = "profile_menu_sign_in",
          )
          ProfileMenuItem(
            icon = Icons.Outlined.PersonAdd,
            label = stringResource(R.string.auth_create_account),
            onClick = {
              onToggleMenu(false)
              onOpenRegister()
            },
            testTag = "profile_menu_create_account",
          )
        }
        ProfileMenuItem(
          icon = Icons.Outlined.Settings,
          label = stringResource(R.string.nav_settings),
          onClick = {
            onToggleMenu(false)
            onOpenSettings()
          },
          testTag = "profile_menu_settings",
        )
        ProfileMenuItem(
          icon = Icons.Outlined.Info,
          label = stringResource(R.string.profile_about),
          onClick = {
            onToggleMenu(false)
            onOpenPlaceholder(PlaceholderModal.ABOUT)
          },
          testTag = "profile_menu_about",
        )
        ProfileMenuItem(
          icon = Icons.AutoMirrored.Outlined.HelpOutline,
          label = stringResource(R.string.profile_help),
          onClick = {
            onToggleMenu(false)
            onOpenPlaceholder(PlaceholderModal.HELP)
          },
          testTag = "profile_menu_help",
        )
        if (isAuthenticated) {
          HorizontalDivider(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            color = colors.divider,
          )
          ProfileMenuItem(
            icon = Icons.AutoMirrored.Outlined.Logout,
            label = stringResource(R.string.profile_logout),
            onClick = {
              onToggleMenu(false)
              onSignOut()
            },
            testTag = "profile_menu_logout",
          )
        }
      }
    }
  }
}

@Composable
private fun ProfileMenuItem(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  testTag: String,
  trailingBadge: String? = null,
) {
  val colors = OvobrianThemeTokens.colors
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(10.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp)
        .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = colors.textPrimary,
      modifier = Modifier.size(19.dp),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = colors.textPrimary,
      modifier = Modifier.weight(1f),
    )
    if (trailingBadge != null) {
      Surface(color = colors.badgeBg, shape = RoundedCornerShape(6.dp)) {
        Text(
          text = trailingBadge,
          style = MaterialTheme.typography.labelSmall,
          color = colors.badgeText,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
    }
  }
}
