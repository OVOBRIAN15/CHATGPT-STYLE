package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.AuthScreenRoute
import com.example.auth.AuthViewModel
import com.example.model.ChatUiState
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.ProfileScreen
import com.example.ui.components.ChatArea
import com.example.ui.components.ChatHeader
import com.example.ui.components.MessageComposer
import com.example.ui.components.OvobrianSidebar
import com.example.ui.components.PlaceholderModalHost
import com.example.ui.components.SettingsPanelDialog
import com.example.ui.theme.OvobrianThemeTokens
import com.example.viewmodel.OvobrianViewModel
import kotlinx.coroutines.launch

@Composable
fun OvobrianApp(
  viewModel: OvobrianViewModel,
  authViewModel: AuthViewModel,
  onLaunchGoogleOAuth: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val authState by authViewModel.uiState.collectAsStateWithLifecycle()
  val colors = OvobrianThemeTokens.colors
  val snackbarHostState = remember { SnackbarHostState() }
  val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
  val scope = rememberCoroutineScope()

  LaunchedEffect(state.feedbackToast) {
    state.feedbackToast?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.consumeToast()
    }
  }

  LaunchedEffect(authState.session?.userId, authState.session?.accessToken, authState.profile?.email) {
    viewModel.bindAuthSession(
      session = authState.session,
      accountEmail = authState.profile?.email,
      onSessionExpired = {
        authViewModel.openRoute(AuthScreenRoute.LOGIN)
      },
    )
  }

  BackHandler(enabled = authState.activeRoute != AuthScreenRoute.NONE) {
    authViewModel.closeAuthOverlay()
  }

  BackHandler(enabled = authState.activeRoute == AuthScreenRoute.NONE && drawerState.isOpen) {
    scope.launch { drawerState.close() }
  }

  BackHandler(
    enabled =
      authState.activeRoute == AuthScreenRoute.NONE &&
        !drawerState.isOpen &&
        state.activeConversationId != null
  ) {
    viewModel.startNewChat()
  }

  Box(modifier = Modifier.fillMaxSize().background(colors.mainBg)) {
    when (authState.activeRoute) {
      AuthScreenRoute.PROFILE -> {
        ProfileScreen(
          state = authState,
          currentThemeMode = state.themeMode,
          onBack = authViewModel::closeAuthOverlay,
          onSaveProfile = authViewModel::updateProfile,
          onSignOut = authViewModel::signOut,
          onRequestDeleteAccount = { authViewModel.setDeleteConfirmDialogVisible(true) },
          onDismissDeleteDialog = { authViewModel.setDeleteConfirmDialogVisible(false) },
          onConfirmDeleteAccount = authViewModel::confirmDeleteAccount,
          onCopiedToast = viewModel::showToast,
        )
      }
      AuthScreenRoute.LOGIN,
      AuthScreenRoute.REGISTER,
      AuthScreenRoute.FORGOT_PASSWORD,
      AuthScreenRoute.RESET_PASSWORD,
      AuthScreenRoute.VERIFY_EMAIL -> {
        AuthScreen(
          state = authState,
          onNavigateRoute = { route -> authViewModel.openRoute(route) },
          onBackToChat = authViewModel::closeAuthOverlay,
          onGoogleSignIn = onLaunchGoogleOAuth,
          onEmailSignIn = authViewModel::signInWithEmail,
          onEmailRegister = authViewModel::registerWithEmail,
          onSendPasswordReset = authViewModel::sendPasswordReset,
          onCompletePasswordReset = authViewModel::completePasswordReset,
          onResendVerification = authViewModel::resendVerificationEmail,
        )
      }
      AuthScreenRoute.NONE -> {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(colors.mainBg)) {
          val isWideLayout = maxWidth >= 768.dp

          if (isWideLayout) {
            Row(modifier = Modifier.fillMaxSize()) {
              AnimatedVisibility(
                visible = state.isDesktopSidebarExpanded,
                enter = expandHorizontally(tween(220)) + fadeIn(tween(180)),
                exit = shrinkHorizontally(tween(200)) + fadeOut(tween(150)),
              ) {
                Row(modifier = Modifier.fillMaxHeight()) {
                  OvobrianSidebar(
                    state = state,
                    authState = authState,
                    onCloseSidebar = viewModel::toggleDesktopSidebar,
                    onNewChat = viewModel::startNewChat,
                    onSelectConversation = viewModel::selectConversation,
                    onToggleSearch = viewModel::toggleSearchVisibility,
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onToggleArchivedSection = viewModel::setShowArchivedSection,
                    onArchiveConversation = viewModel::archiveConversation,
                    onRestoreConversation = viewModel::restoreConversation,
                    onLoadMoreConversations = viewModel::loadMoreConversations,
                    onRetryHistory = viewModel::retryHistoryLoad,
                    onOpenSettings = { viewModel.setSettingsOpen(true) },
                    onToggleProfileMenu = viewModel::setProfileMenuVisible,
                    onOpenLogin = { authViewModel.openRoute(AuthScreenRoute.LOGIN) },
                    onOpenRegister = { authViewModel.openRoute(AuthScreenRoute.REGISTER) },
                    onOpenProfile = { authViewModel.openRoute(AuthScreenRoute.PROFILE) },
                    onSignOut = authViewModel::signOut,
                    onOpenPlaceholder = { modal, targetId ->
                      viewModel.openPlaceholderModal(modal, targetId)
                    },
                    modifier = Modifier.width(268.dp),
                  )
                  VerticalDivider(color = colors.divider, thickness = 1.dp)
                }
              }

              MainChatScaffold(
                state = state,
                isWideLayout = true,
                snackbarHostState = snackbarHostState,
                onToggleSidebar = viewModel::toggleDesktopSidebar,
                viewModel = viewModel,
                modifier = Modifier.weight(1f),
              )
            }
          } else {
            ModalNavigationDrawer(
              drawerState = drawerState,
              drawerContent = {
                ModalDrawerSheet(
                  drawerContainerColor = colors.sidebarBg,
                  drawerContentColor = colors.textPrimary,
                  windowInsets = WindowInsets(0, 0, 0, 0),
                  modifier = Modifier.width(300.dp),
                ) {
                  OvobrianSidebar(
                    state = state,
                    authState = authState,
                    onCloseSidebar = { scope.launch { drawerState.close() } },
                    onNewChat = {
                      viewModel.startNewChat()
                      scope.launch { drawerState.close() }
                    },
                    onSelectConversation = { id ->
                      viewModel.selectConversation(id)
                      scope.launch { drawerState.close() }
                    },
                    onToggleSearch = viewModel::toggleSearchVisibility,
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onToggleArchivedSection = viewModel::setShowArchivedSection,
                    onArchiveConversation = viewModel::archiveConversation,
                    onRestoreConversation = viewModel::restoreConversation,
                    onLoadMoreConversations = viewModel::loadMoreConversations,
                    onRetryHistory = viewModel::retryHistoryLoad,
                    onOpenSettings = {
                      scope.launch { drawerState.close() }
                      viewModel.setSettingsOpen(true)
                    },
                    onToggleProfileMenu = viewModel::setProfileMenuVisible,
                    onOpenLogin = {
                      scope.launch { drawerState.close() }
                      authViewModel.openRoute(AuthScreenRoute.LOGIN)
                    },
                    onOpenRegister = {
                      scope.launch { drawerState.close() }
                      authViewModel.openRoute(AuthScreenRoute.REGISTER)
                    },
                    onOpenProfile = {
                      scope.launch { drawerState.close() }
                      authViewModel.openRoute(AuthScreenRoute.PROFILE)
                    },
                    onSignOut = {
                      scope.launch { drawerState.close() }
                      authViewModel.signOut()
                    },
                    onOpenPlaceholder = { modal, targetId ->
                      scope.launch { drawerState.close() }
                      viewModel.openPlaceholderModal(modal, targetId)
                    },
                    modifier = Modifier.fillMaxSize(),
                  )
                }
              },
            ) {
              MainChatScaffold(
                state = state,
                isWideLayout = false,
                snackbarHostState = snackbarHostState,
                onToggleSidebar = { scope.launch { drawerState.open() } },
                viewModel = viewModel,
                modifier = Modifier.fillMaxSize(),
              )
            }
          }
        }
      }
    }

    if (authState.activeRoute != AuthScreenRoute.NONE) {
      SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
      ) { data ->
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = colors.textPrimary,
          shadowElevation = 4.dp,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
          Text(
            text = data.visuals.message,
            color = colors.mainBg,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          )
        }
      }
    }
  }

  if (state.isSettingsOpen) {
    SettingsPanelDialog(
      themeMode = state.themeMode,
      compactMessages = state.compactMessages,
      enterToSend = state.enterToSend,
      providers = state.providers,
      usageSnapshot = state.usageSnapshot,
      onSelectTheme = { mode ->
        viewModel.setThemeMode(mode)
        authViewModel.syncPreferredTheme(mode)
      },
      onToggleCompactMessages = viewModel::setCompactMessages,
      onToggleEnterToSend = viewModel::setEnterToSend,
      onDismiss = { viewModel.setSettingsOpen(false) },
    )
  }

  val targetConversation =
    state.conversations.firstOrNull { it.id == state.targetConversationIdForAction }
      ?: state.activeConversation
  val targetMessageForEdit =
    state.activeConversation?.messages?.firstOrNull { it.id == state.targetMessageIdForEdit }

  PlaceholderModalHost(
    modal = state.activePlaceholderModal,
    targetConversation = targetConversation,
    targetMessageForEdit = targetMessageForEdit,
    onDismiss = viewModel::closePlaceholderModal,
    onRenameConfirm = viewModel::renameConversation,
    onDeleteConfirm = viewModel::deleteConversation,
    onEditMessageConfirm = viewModel::submitEditedUserMessage,
    onCopiedToast = viewModel::showToast,
  )
}

@Composable
private fun MainChatScaffold(
  state: ChatUiState,
  isWideLayout: Boolean,
  snackbarHostState: SnackbarHostState,
  onToggleSidebar: () -> Unit,
  viewModel: OvobrianViewModel,
  modifier: Modifier = Modifier,
) {
  val colors = OvobrianThemeTokens.colors

  Scaffold(
    modifier = modifier.background(colors.mainBg),
    containerColor = colors.mainBg,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = {
      SnackbarHost(hostState = snackbarHostState) { data ->
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = colors.textPrimary,
          shadowElevation = 4.dp,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
          Text(
            text = data.visuals.message,
            color = colors.mainBg,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          )
        }
      }
    },
  ) { innerPadding ->
    Column(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .windowInsetsPadding(WindowInsets.statusBars),
    ) {
      ChatHeader(
        state = state,
        isWideLayout = isWideLayout,
        onToggleSidebar = onToggleSidebar,
        onModelSelectorToggle = viewModel::setModelSelectorVisible,
        onSelectModel = viewModel::selectModel,
        onMoreMenuToggle = viewModel::setMoreMenuVisible,
        onNewChat = viewModel::startNewChat,
        onArchiveConversation = viewModel::archiveConversation,
        onRestoreConversation = viewModel::restoreConversation,
        onOpenSettings = { viewModel.setSettingsOpen(true) },
        onOpenPlaceholder = viewModel::openPlaceholderModal,
      )

      Box(modifier = Modifier.weight(1f)) {
        ChatArea(
          conversation = state.activeConversation,
          availableModels = state.availableModels,
          isGenerating = state.isGenerating,
          isMessagesLoading = state.isMessagesLoading,
          messageSyncError = state.messageSyncError,
          compactMessages = state.compactMessages,
          onSuggestionSelected = viewModel::applySuggestionPrompt,
          onRegenerate = viewModel::regenerateMessage,
          onRetryFailed = viewModel::retryFailedMessage,
          onSwitchFallbackAndRetry = viewModel::switchToFallbackAndRetry,
          onEditUserMessage = viewModel::openEditLatestUserMessage,
          onLoadEarlierMessages = viewModel::loadEarlierMessages,
          onRetryLoadMessages = viewModel::retryLoadActiveConversationMessages,
          onLinkClicked = { url -> viewModel.showToast("Opening $url") },
        )
      }

      MessageComposer(
        text = state.composerText,
        isGenerating = state.isGenerating,
        maxInputCharacters = state.usageSnapshot.maxInputCharacters,
        enterToSend = state.enterToSend,
        onTextChange = viewModel::updateComposerText,
        onSend = viewModel::sendMessage,
        onStopGenerating = viewModel::stopGenerating,
        onOpenPlaceholder = { modal ->
          viewModel.openPlaceholderModal(modal, state.activeConversationId)
        },
      )
    }
  }
}
