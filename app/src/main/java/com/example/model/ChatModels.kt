package com.example.model

import androidx.compose.runtime.Immutable
import com.example.ai.AiError
import com.example.ai.AiProviderId
import com.example.ai.ModelRecord
import com.example.ai.ProviderDescriptor
import com.example.ai.UsageSnapshot

enum class ThemeMode(val label: String) {
  SYSTEM("System"),
  LIGHT("Light"),
  DARK("Dark"),
}

enum class MessageRole {
  USER,
  ASSISTANT,
}

enum class MessageStatus {
  COMPLETE,
  LOADING,
  STREAMING,
  STOPPED,
  ERROR,
}

enum class ConversationGroup(val label: String, val sortOrder: Int) {
  TODAY("Today", 0),
  YESTERDAY("Yesterday", 1),
  PREVIOUS_7_DAYS("Previous 7 Days", 2),
  PREVIOUS_30_DAYS("Previous 30 Days", 3),
  OLDER("Older", 4),
}

enum class PlaceholderModal {
  NONE,
  LIBRARY,
  EXPLORE_GPTS,
  SHARE,
  PLUS_TOOLS,
  ATTACHMENTS,
  VOICE_INPUT,
  ABOUT,
  HELP,
  LOGOUT,
  RENAME_CHAT,
  DELETE_CONFIRM,
  EDIT_MESSAGE,
}

@Immutable
data class ChatMessage(
  val id: String,
  val conversationId: String,
  val role: MessageRole,
  val content: String,
  val createdAtEpochMs: Long = System.currentTimeMillis(),
  val timestampLabel: String = "",
  val providerId: AiProviderId? = null,
  val modelId: String? = null,
  val status: MessageStatus = MessageStatus.COMPLETE,
  val error: AiError? = null,
  val notice: String? = null,
)

@Immutable
data class Conversation(
  val id: String,
  val title: String,
  val group: ConversationGroup,
  val messages: List<ChatMessage>,
  val createdAtEpochMs: Long = System.currentTimeMillis(),
  val updatedAtEpochMs: Long = System.currentTimeMillis(),
  val lastProviderId: AiProviderId? = null,
  val lastModelId: String? = null,
  val isArchived: Boolean = false,
  val archivedAtEpochMs: Long? = null,
  val version: Int = 1,
  val messagesLoaded: Boolean = true,
  val hasMoreMessages: Boolean = false,
)

@Immutable
data class SuggestionPrompt(
  val id: String,
  val title: String,
  val starterText: String,
  val iconType: SuggestionIconType,
)

enum class SuggestionIconType {
  WRITE,
  EXPLAIN,
  IDEA,
  CODE,
}

@Immutable
data class ChatUiState(
  val conversations: List<Conversation> = emptyList(),
  val archivedConversations: List<Conversation> = emptyList(),
  val showArchivedSection: Boolean = false,
  val activeConversationId: String? = null,
  val searchQuery: String = "",
  val isSearchVisible: Boolean = false,
  val remoteSearchResults: List<Conversation>? = null,
  val isSearchingRemote: Boolean = false,
  val isHistoryLoading: Boolean = false,
  val isLoadingMoreConversations: Boolean = false,
  val hasMoreConversations: Boolean = false,
  val hasMoreArchivedConversations: Boolean = false,
  val isMessagesLoading: Boolean = false,
  val historyError: String? = null,
  val messageSyncError: String? = null,
  val isCloudSyncActive: Boolean = false,
  val activeAccountEmail: String? = null,
  val composerText: String = "",
  val selectedModel: ModelRecord,
  val availableModels: List<ModelRecord>,
  val providers: List<ProviderDescriptor>,
  val usageSnapshot: UsageSnapshot,
  val themeMode: ThemeMode = ThemeMode.SYSTEM,
  val isDesktopSidebarExpanded: Boolean = true,
  val isSettingsOpen: Boolean = false,
  val activePlaceholderModal: PlaceholderModal = PlaceholderModal.NONE,
  val targetConversationIdForAction: String? = null,
  val targetMessageIdForEdit: String? = null,
  val isGenerating: Boolean = false,
  val showModelSelector: Boolean = false,
  val showMoreMenu: Boolean = false,
  val showProfileMenu: Boolean = false,
  val feedbackToast: String? = null,
  val compactMessages: Boolean = false,
  val enterToSend: Boolean = true,
) {
  val activeConversation: Conversation?
    get() =
      conversations.firstOrNull { it.id == activeConversationId }
        ?: archivedConversations.firstOrNull { it.id == activeConversationId }

  val visibleSourceConversations: List<Conversation>
    get() = if (showArchivedSection) archivedConversations else conversations

  val filteredConversations: List<Conversation>
    get() {
      val trimmed = searchQuery.trim()
      if (trimmed.isEmpty()) return visibleSourceConversations
      val localMatches =
        visibleSourceConversations.filter { conversation ->
          conversation.title.contains(trimmed, ignoreCase = true) ||
            conversation.messages.any { it.content.contains(trimmed, ignoreCase = true) }
        }
      val remote = remoteSearchResults ?: return localMatches
      val merged = linkedMapOf<String, Conversation>()
      localMatches.forEach { merged[it.id] = it }
      remote
        .filter { it.isArchived == showArchivedSection }
        .forEach { r -> merged.putIfAbsent(r.id, r) }
      return merged.values.sortedByDescending { it.updatedAtEpochMs }
    }

  val groupedConversations: Map<ConversationGroup, List<Conversation>>
    get() =
      filteredConversations
        .sortedByDescending { it.updatedAtEpochMs }
        .groupBy { it.group }
        .toSortedMap(compareBy { it.sortOrder })
}
