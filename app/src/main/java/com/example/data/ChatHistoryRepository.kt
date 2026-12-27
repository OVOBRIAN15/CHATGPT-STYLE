package com.example.data

import com.example.ai.AiProviderId
import com.example.auth.AuthSession
import com.example.model.ChatMessage
import com.example.model.Conversation

enum class ChatRepoErrorCode {
  NOT_CONFIGURED,
  UNAUTHORIZED,
  CONFLICT,
  NOT_FOUND,
  INVALID_INPUT,
  NETWORK_ERROR,
  SERVER_ERROR,
}

data class ChatRepoError(
  val code: ChatRepoErrorCode,
  val message: String,
)

sealed interface ChatRepoResult<out T> {
  data class Success<T>(val data: T) : ChatRepoResult<T>
  data class Failure(val error: ChatRepoError) : ChatRepoResult<Nothing>
}

data class MessagesPage(
  val messages: List<ChatMessage>,
  val hasMore: Boolean,
)

sealed interface RealtimeSyncEvent {
  data class ConversationChanged(val conversationId: String) : RealtimeSyncEvent
  data class MessageChanged(val conversationId: String) : RealtimeSyncEvent
}

interface ChatHistoryRepository {
  fun isConfigured(): Boolean

  suspend fun fetchConversations(
    session: AuthSession,
    archived: Boolean,
    limit: Int = 25,
    offset: Int = 0,
  ): ChatRepoResult<List<Conversation>>

  suspend fun searchConversations(
    session: AuthSession,
    query: String,
    includeArchived: Boolean,
    limit: Int = 25,
    offset: Int = 0,
  ): ChatRepoResult<List<Conversation>>

  suspend fun createConversation(
    session: AuthSession,
    conversation: Conversation,
  ): ChatRepoResult<Conversation>

  suspend fun renameConversation(
    session: AuthSession,
    conversationId: String,
    title: String,
    expectedVersion: Int,
  ): ChatRepoResult<Conversation>

  suspend fun setArchived(
    session: AuthSession,
    conversationId: String,
    archived: Boolean,
    expectedVersion: Int,
  ): ChatRepoResult<Conversation>

  suspend fun updateConversationModel(
    session: AuthSession,
    conversationId: String,
    providerId: AiProviderId,
    modelId: String,
  ): ChatRepoResult<Unit>

  suspend fun deleteConversation(
    session: AuthSession,
    conversationId: String,
  ): ChatRepoResult<Unit>

  suspend fun fetchMessages(
    session: AuthSession,
    conversationId: String,
    limit: Int = 40,
    beforeEpochMs: Long? = null,
  ): ChatRepoResult<MessagesPage>

  suspend fun upsertMessage(
    session: AuthSession,
    message: ChatMessage,
  ): ChatRepoResult<ChatMessage>

  suspend fun deleteMessagesAfter(
    session: AuthSession,
    conversationId: String,
    afterEpochMsInclusive: Long,
  ): ChatRepoResult<Unit>

  fun subscribeRealtime(
    session: AuthSession,
    onEvent: (RealtimeSyncEvent) -> Unit,
  ): AutoCloseable?
}
