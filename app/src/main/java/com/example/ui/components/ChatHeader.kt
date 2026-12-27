package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.ViewSidebar
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.AvailabilityStatus
import com.example.ai.ModelRecord
import com.example.model.ChatUiState
import com.example.model.PlaceholderModal
import com.example.ui.theme.OvobrianThemeTokens

@Composable
fun ChatHeader(
  state: ChatUiState,
  isWideLayout: Boolean,
  onToggleSidebar: () -> Unit,
  onModelSelectorToggle: (Boolean) -> Unit,
  onSelectModel: (ModelRecord) -> Unit,
  onMoreMenuToggle: (Boolean) -> Unit,
  onNewChat: () -> Unit,
  onArchiveConversation: (String) -> Unit,
  onRestoreConversation: (String) -> Unit,
  onOpenSettings: () -> Unit,
  onOpenPlaceholder: (PlaceholderModal, String?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = OvobrianThemeTokens.colors
  val showSidebarButton = !isWideLayout || !state.isDesktopSidebarExpanded
  val hasActiveConversation = state.activeConversation != null

  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .background(colors.mainBg)
        .padding(horizontal = 6.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (showSidebarButton) {
      IconButton(
        onClick = onToggleSidebar,
        modifier = Modifier.testTag("header_sidebar_toggle"),
      ) {
        Icon(
          imageVector = if (isWideLayout) Icons.Outlined.ViewSidebar else Icons.Rounded.Notes,
          contentDescription = stringResource(R.string.cd_toggle_sidebar),
          tint = colors.textPrimary,
          modifier = Modifier.size(22.dp),
        )
      }
    } else {
      Spacer(modifier = Modifier.width(8.dp))
    }

    // Functional multi-provider model selector dropdown trigger
    Box {
      Row(
        modifier =
          Modifier.heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onModelSelectorToggle(!state.showModelSelector) }
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("header_model_selector"),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = state.selectedModel.displayName,
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
          color = colors.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (state.selectedModel.availability != AvailabilityStatus.AVAILABLE) {
          Spacer(modifier = Modifier.width(6.dp))
          Box(
            modifier =
              Modifier.size(7.dp)
                .clip(CircleShape)
                .background(Color(0xFFF59E0B))
          )
        }
        Spacer(modifier = Modifier.width(3.dp))
        Icon(
          imageVector = Icons.Rounded.KeyboardArrowDown,
          contentDescription = "Select model",
          tint = colors.textSecondary,
          modifier = Modifier.size(20.dp),
        )
      }

      ModelSelectorMenu(
        expanded = state.showModelSelector,
        providers = state.providers,
        models = state.availableModels,
        selectedModel = state.selectedModel,
        onSelectModel = onSelectModel,
        onDismiss = { onModelSelectorToggle(false) },
      )
    }

    Spacer(modifier = Modifier.weight(1f))

    IconButton(
      onClick = { onOpenPlaceholder(PlaceholderModal.SHARE, state.activeConversationId) },
      modifier = Modifier.testTag("header_share_button"),
    ) {
      Icon(
        imageVector = Icons.Outlined.FileUpload,
        contentDescription = stringResource(R.string.cd_share),
        tint = colors.textPrimary,
        modifier = Modifier.size(21.dp),
      )
    }

    if (!isWideLayout && hasActiveConversation) {
      IconButton(
        onClick = onNewChat,
        modifier = Modifier.testTag("header_new_chat_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.Edit,
          contentDescription = stringResource(R.string.cd_new_chat),
          tint = colors.textPrimary,
          modifier = Modifier.size(20.dp),
        )
      }
    }

    Box {
      IconButton(
        onClick = { onMoreMenuToggle(!state.showMoreMenu) },
        modifier = Modifier.testTag("header_more_options"),
      ) {
        Icon(
          imageVector = Icons.Rounded.MoreVert,
          contentDescription = stringResource(R.string.cd_more_options),
          tint = colors.textPrimary,
          modifier = Modifier.size(21.dp),
        )
      }

      DropdownMenu(
        expanded = state.showMoreMenu,
        onDismissRequest = { onMoreMenuToggle(false) },
        modifier = Modifier.width(216.dp).background(colors.elevatedSurface),
        shape = RoundedCornerShape(14.dp),
        containerColor = colors.elevatedSurface,
        tonalElevation = 0.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, colors.divider),
      ) {
        HeaderMenuRow(
          icon = Icons.Outlined.Edit,
          label = stringResource(R.string.nav_new_chat),
          onClick = onNewChat,
          testTag = "more_menu_new_chat",
        )
        if (hasActiveConversation) {
          HeaderMenuRow(
            icon = Icons.Outlined.FileUpload,
            label = stringResource(R.string.action_share),
            onClick = { onOpenPlaceholder(PlaceholderModal.SHARE, state.activeConversationId) },
            testTag = "more_menu_share",
          )
          HeaderMenuRow(
            icon = Icons.Outlined.Edit,
            label = stringResource(R.string.action_rename),
            onClick = {
              onOpenPlaceholder(PlaceholderModal.RENAME_CHAT, state.activeConversationId)
            },
            testTag = "more_menu_rename",
          )
          val activeConvo = state.activeConversation
          if (activeConvo != null) {
            HeaderMenuRow(
              icon =
                if (activeConvo.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
              label =
                if (activeConvo.isArchived) stringResource(R.string.action_restore)
                else stringResource(R.string.action_archive),
              onClick = {
                onMoreMenuToggle(false)
                if (activeConvo.isArchived) onRestoreConversation(activeConvo.id)
                else onArchiveConversation(activeConvo.id)
              },
              testTag = "more_menu_archive_toggle",
            )
          }
          HeaderMenuRow(
            icon = Icons.Outlined.DeleteOutline,
            label = stringResource(R.string.action_delete),
            isDestructive = true,
            onClick = {
              onOpenPlaceholder(PlaceholderModal.DELETE_CONFIRM, state.activeConversationId)
            },
            testTag = "more_menu_delete",
          )
          HorizontalDivider(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            color = colors.divider,
          )
        }
        HeaderMenuRow(
          icon = Icons.Outlined.Settings,
          label = stringResource(R.string.nav_settings),
          onClick = onOpenSettings,
          testTag = "more_menu_settings",
        )
      }
    }
  }
}

@Composable
private fun HeaderMenuRow(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  testTag: String,
  isDestructive: Boolean = false,
) {
  val colors = OvobrianThemeTokens.colors
  val tint = if (isDestructive) colors.danger else colors.textPrimary
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .heightIn(min = 48.dp)
        .clickable(onClick = onClick)
        .padding(horizontal = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = tint,
      modifier = Modifier.size(18.dp),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = tint,
      modifier = Modifier.testTag(testTag),
    )
  }
}
