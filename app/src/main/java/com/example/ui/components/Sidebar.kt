package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.ViewSidebar
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.auth.AuthUiState
import com.example.model.ChatUiState
import com.example.model.Conversation
import com.example.model.PlaceholderModal
import com.example.ui.theme.OvobrianThemeTokens

@Composable
fun OvobrianSidebar(
  state: ChatUiState,
  authState: AuthUiState,
  onCloseSidebar: () -> Unit,
  onNewChat: () -> Unit,
  onSelectConversation: (String) -> Unit,
  onToggleSearch: (Boolean) -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onToggleArchivedSection: (Boolean) -> Unit,
  onArchiveConversation: (String) -> Unit,
  onRestoreConversation: (String) -> Unit,
  onLoadMoreConversations: () -> Unit,
  onRetryHistory: () -> Unit,
  onOpenSettings: () -> Unit,
  onToggleProfileMenu: (Boolean) -> Unit,
  onOpenLogin: () -> Unit,
  onOpenRegister: () -> Unit,
  onOpenProfile: () -> Unit,
  onSignOut: () -> Unit,
  onOpenPlaceholder: (PlaceholderModal, String?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = OvobrianThemeTokens.colors
  val hasMore =
    if (state.showArchivedSection) state.hasMoreArchivedConversations else state.hasMoreConversations

  Column(
    modifier =
      modifier
        .fillMaxHeight()
        .background(colors.sidebarBg)
        .windowInsetsPadding(WindowInsets.statusBars)
        .windowInsetsPadding(WindowInsets.navigationBars)
        .padding(horizontal = 8.dp, vertical = 6.dp),
  ) {
    // Top Brand Header + Collapse Sidebar Button
    Row(
      modifier = Modifier.fillMaxWidth().height(50.dp).padding(start = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OvobrianBrandMark(
        size = 24.dp,
        tint = colors.textPrimary,
        contentDescription = stringResource(R.string.cd_brand_mark),
      )
      Spacer(modifier = Modifier.width(10.dp))
      Text(
        text = stringResource(R.string.app_name),
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        color = colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      IconButton(
        onClick = onCloseSidebar,
        modifier = Modifier.testTag("sidebar_close_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.ViewSidebar,
          contentDescription = stringResource(R.string.nav_collapse_sidebar),
          tint = colors.textSecondary,
          modifier = Modifier.size(21.dp),
        )
      }
    }

    Spacer(modifier = Modifier.height(4.dp))

    // Primary Sidebar Actions
    SidebarNavItem(
      icon = Icons.Outlined.Edit,
      label = stringResource(R.string.nav_new_chat),
      onClick = onNewChat,
      testTag = "sidebar_new_chat",
    )
    SidebarNavItem(
      icon = Icons.Outlined.Search,
      label = stringResource(R.string.nav_search_chats),
      isActive = state.isSearchVisible,
      onClick = { onToggleSearch(!state.isSearchVisible) },
      testTag = "sidebar_search_chats",
    )

    // Inline Search Bar
    AnimatedVisibility(
      visible = state.isSearchVisible,
      enter = fadeIn() + expandVertically(),
      exit = fadeOut() + shrinkVertically(),
    ) {
      Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        color = colors.mainBg,
        border = BorderStroke(1.dp, colors.composerBorder),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = null,
            tint = colors.textTertiary,
            modifier = Modifier.size(17.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Box(modifier = Modifier.weight(1f)) {
            if (state.searchQuery.isEmpty()) {
              Text(
                text = stringResource(R.string.search_placeholder),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            BasicTextField(
              value = state.searchQuery,
              onValueChange = onSearchQueryChange,
              singleLine = true,
              textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
              cursorBrush = SolidColor(colors.textPrimary),
              modifier = Modifier.fillMaxWidth().testTag("sidebar_search_input"),
            )
          }
          if (state.isSearchingRemote) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = colors.textSecondary,
            )
            Spacer(modifier = Modifier.width(4.dp))
          }
          if (state.searchQuery.isNotEmpty()) {
            IconButton(
              onClick = { onSearchQueryChange("") },
              modifier = Modifier.testTag("sidebar_search_clear"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Clear search",
                tint = colors.textSecondary,
                modifier = Modifier.size(16.dp),
              )
            }
          }
        }
      }
    }

    SidebarNavItem(
      icon = Icons.Outlined.PhotoLibrary,
      label = stringResource(R.string.nav_library),
      trailingBadge = stringResource(R.string.phase_two_label),
      onClick = { onOpenPlaceholder(PlaceholderModal.LIBRARY, null) },
      testTag = "sidebar_library",
    )
    SidebarNavItem(
      icon = Icons.Outlined.Explore,
      label = stringResource(R.string.nav_explore_gpts),
      trailingBadge = stringResource(R.string.phase_two_label),
      onClick = { onOpenPlaceholder(PlaceholderModal.EXPLORE_GPTS, null) },
      testTag = "sidebar_explore_gpts",
    )

    SidebarNavItem(
      icon =
        if (state.showArchivedSection) Icons.AutoMirrored.Rounded.ArrowBack
        else Icons.Outlined.Archive,
      label =
        if (state.showArchivedSection) stringResource(R.string.nav_active_chats)
        else stringResource(R.string.nav_archived),
      isActive = state.showArchivedSection,
      trailingBadge =
        if (!state.showArchivedSection && state.archivedConversations.isNotEmpty()) {
          state.archivedConversations.size.toString()
        } else {
          null
        },
      onClick = { onToggleArchivedSection(!state.showArchivedSection) },
      testTag = "sidebar_archived_toggle",
    )

    if (!state.isCloudSyncActive && !authState.isAuthenticated) {
      Text(
        text = stringResource(R.string.history_sign_in_hint),
        style = MaterialTheme.typography.labelSmall,
        color = colors.textTertiary,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
      )
    }

    if (state.historyError != null) {
      Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        shape = RoundedCornerShape(10.dp),
        color = colors.mainBg,
        border = BorderStroke(1.dp, colors.danger.copy(alpha = 0.45f)),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.ErrorOutline,
            contentDescription = null,
            tint = colors.danger,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = state.historyError,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          TextButton(
            onClick = onRetryHistory,
            modifier = Modifier.heightIn(min = 48.dp).testTag("sidebar_history_retry"),
          ) {
            Text(stringResource(R.string.history_retry), color = colors.textPrimary)
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(6.dp))

    // Scrollable Chat History
    LazyColumn(
      modifier = Modifier.weight(1f).fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      val grouped = state.groupedConversations
      if (state.isHistoryLoading && grouped.isEmpty()) {
        item(key = "history_loading") {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = colors.textSecondary,
            )
            Text(
              text = stringResource(R.string.history_loading),
              style = MaterialTheme.typography.bodySmall,
              color = colors.textTertiary,
            )
          }
        }
      } else if (grouped.isEmpty()) {
        item(key = "history_empty") {
          val emptyRes =
            when {
              state.searchQuery.isNotBlank() -> R.string.search_empty
              state.showArchivedSection -> R.string.history_empty_archived
              else -> R.string.history_empty_active
            }
          Text(
            text = stringResource(emptyRes),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textTertiary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp),
          )
        }
      } else {
        grouped.forEach { (group, conversations) ->
          item(key = "header_${group.name}") {
            Text(
              text = group.label,
              style = MaterialTheme.typography.labelMedium,
              color = colors.textTertiary,
              modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
            )
          }
          items(items = conversations, key = { it.id }) { conversation ->
            ConversationHistoryRow(
              conversation = conversation,
              isSelected = conversation.id == state.activeConversationId,
              onClick = { onSelectConversation(conversation.id) },
              onRename = { onOpenPlaceholder(PlaceholderModal.RENAME_CHAT, conversation.id) },
              onArchiveOrRestore = {
                if (conversation.isArchived) onRestoreConversation(conversation.id)
                else onArchiveConversation(conversation.id)
              },
              onDelete = { onOpenPlaceholder(PlaceholderModal.DELETE_CONFIRM, conversation.id) },
            )
          }
        }

        if (hasMore && state.searchQuery.isBlank()) {
          item(key = "history_load_more") {
            Box(
              modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
              contentAlignment = Alignment.Center,
            ) {
              TextButton(
                onClick = onLoadMoreConversations,
                enabled = !state.isLoadingMoreConversations,
                modifier = Modifier.heightIn(min = 48.dp).testTag("sidebar_load_more"),
              ) {
                if (state.isLoadingMoreConversations) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 2.dp,
                    color = colors.textSecondary,
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                  text = stringResource(R.string.history_load_more),
                  style = MaterialTheme.typography.labelMedium,
                  color = colors.textSecondary,
                )
              }
            }
          }
        }
      }
    }

    HorizontalDivider(
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
      color = colors.divider,
    )

    // Settings quick access row + Profile dropdown footer
    SidebarNavItem(
      icon = Icons.Outlined.Settings,
      label = stringResource(R.string.nav_settings),
      onClick = onOpenSettings,
      testTag = "sidebar_settings",
    )

    Spacer(modifier = Modifier.height(2.dp))

    UserProfileFooter(
      authState = authState,
      menuExpanded = state.showProfileMenu,
      onToggleMenu = onToggleProfileMenu,
      onOpenLogin = onOpenLogin,
      onOpenRegister = onOpenRegister,
      onOpenProfile = onOpenProfile,
      onSignOut = onSignOut,
      onOpenSettings = onOpenSettings,
      onOpenPlaceholder = { modal -> onOpenPlaceholder(modal, null) },
    )
  }
}

@Composable
private fun SidebarNavItem(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  testTag: String,
  isActive: Boolean = false,
  trailingBadge: String? = null,
) {
  val colors = OvobrianThemeTokens.colors
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(if (isActive) colors.activeItemBg else colors.sidebarBg)
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp)
        .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = colors.textPrimary,
      modifier = Modifier.size(19.dp),
    )
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Normal),
      color = colors.textPrimary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (trailingBadge != null) {
      Surface(color = colors.badgeBg, shape = RoundedCornerShape(6.dp)) {
        Text(
          text = trailingBadge,
          style = MaterialTheme.typography.labelSmall,
          color = colors.textTertiary,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
    }
  }
}

@Composable
private fun ConversationHistoryRow(
  conversation: Conversation,
  isSelected: Boolean,
  onClick: () -> Unit,
  onRename: () -> Unit,
  onArchiveOrRestore: () -> Unit,
  onDelete: () -> Unit,
) {
  val colors = OvobrianThemeTokens.colors
  var menuOpen by remember { mutableStateOf(false) }

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(if (isSelected) colors.activeItemBg else colors.sidebarBg)
        .clickable(onClick = onClick)
        .padding(start = 12.dp, end = 2.dp)
        .testTag("conversation_item_${conversation.id}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = conversation.title,
      style =
        MaterialTheme.typography.bodyMedium.copy(
          fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal
        ),
      color = colors.textPrimary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f).padding(vertical = 10.dp),
    )

    Box {
      IconButton(
        onClick = { menuOpen = true },
        modifier = Modifier.testTag("conversation_more_${conversation.id}"),
      ) {
        Icon(
          imageVector = Icons.Rounded.MoreHoriz,
          contentDescription = "Conversation options",
          tint = if (isSelected) colors.textPrimary else colors.textTertiary,
          modifier = Modifier.size(18.dp),
        )
      }

      DropdownMenu(
        expanded = menuOpen,
        onDismissRequest = { menuOpen = false },
        modifier = Modifier.width(176.dp).background(colors.elevatedSurface),
        shape = RoundedCornerShape(14.dp),
        containerColor = colors.elevatedSurface,
        tonalElevation = 0.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, colors.divider),
      ) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .heightIn(min = 48.dp)
              .clickable {
                menuOpen = false
                onRename()
              }
              .padding(horizontal = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.Edit,
            contentDescription = null,
            tint = colors.textPrimary,
            modifier = Modifier.size(17.dp),
          )
          Text(
            text = stringResource(R.string.action_rename),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textPrimary,
          )
        }
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .heightIn(min = 48.dp)
              .clickable {
                menuOpen = false
                onArchiveOrRestore()
              }
              .padding(horizontal = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector =
              if (conversation.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
            contentDescription = null,
            tint = colors.textPrimary,
            modifier = Modifier.size(17.dp),
          )
          Text(
            text =
              if (conversation.isArchived) stringResource(R.string.action_restore)
              else stringResource(R.string.action_archive),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textPrimary,
          )
        }
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .heightIn(min = 48.dp)
              .clickable {
                menuOpen = false
                onDelete()
              }
              .padding(horizontal = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = null,
            tint = colors.danger,
            modifier = Modifier.size(17.dp),
          )
          Text(
            text = stringResource(R.string.action_delete),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.danger,
          )
        }
      }
    }
  }
}
