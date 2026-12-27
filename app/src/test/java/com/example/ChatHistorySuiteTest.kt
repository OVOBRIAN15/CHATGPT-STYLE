package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.ai.AiProviderId
import com.example.auth.AuthSession
import com.example.data.ChatHistoryRepository
import com.example.data.ChatRepoError
import com.example.data.ChatRepoErrorCode
import com.example.data.ChatRepoResult
import com.example.data.MessagesPage
import com.example.data.RealtimeSyncEvent
import com.example.data.SupabaseChatRepository
import com.example.data.TimestampUtils
import com.example.model.ChatMessage
import com.example.model.Conversation
import com.example.model.ConversationGroup
import com.example.model.MessageRole
import com.example.model.MessageStatus
import com.example.viewmodel.OvobrianViewModel
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatHistorySuiteTest {
  private val testDispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun timestampGrouping_assignsAllFiveBucketsAccurately() {
    val tz = TimeZone.getTimeZone("UTC")
    val now =
      Calendar.getInstance(tz).apply {
        set(2026, Calendar.DECEMBER, 26, 15, 0, 0)
        set(Calendar.MILLISECOND, 0)
      }.timeInMillis

    fun daysAgo(days: Int, hour: Int = 12): Long =
      Calendar.getInstance(tz).apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, -days)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
      }.timeInMillis

    assertEquals(ConversationGroup.TODAY, TimestampUtils.groupForTimestamp(daysAgo(0, 0), now, tz))
    assertEquals(ConversationGroup.YESTERDAY, TimestampUtils.groupForTimestamp(daysAgo(1, 23), now, tz))
    assertEquals(ConversationGroup.PREVIOUS_7_DAYS, TimestampUtils.groupForTimestamp(daysAgo(4), now, tz))
    assertEquals(ConversationGroup.PREVIOUS_7_DAYS, TimestampUtils.groupForTimestamp(daysAgo(7, 0), now, tz))
    assertEquals(ConversationGroup.PREVIOUS_30_DAYS, TimestampUtils.groupForTimestamp(daysAgo(14), now, tz))
    assertEquals(ConversationGroup.PREVIOUS_30_DAYS, TimestampUtils.groupForTimestamp(daysAgo(30, 0), now, tz))
    assertEquals(ConversationGroup.OLDER, TimestampUtils.groupForTimestamp(daysAgo(31), now, tz))
  }

  @Test
  fun isoTimestampRoundTrip_supportsFractionalSecondsAndOffsets() {
    val originalMs = 1_766_780_000_123L
    val iso = TimestampUtils.epochMsToIsoUtc(originalMs)
    assertEquals(originalMs, TimestampUtils.parseIsoToEpochMs(iso))
    assertEquals(
      TimestampUtils.parseIsoToEpochMs("2026-12-26T12:00:00Z"),
      TimestampUtils.parseIsoToEpochMs("2026-12-26T14:00:00+02:00"),
    )
  }

  @Test
  fun unconfiguredRepository_reportsNotConfiguredHonestly() = runTest {
    val repo =
      SupabaseChatRepository(
        supabaseUrlProvider = { "MY_SUPABASE_URL" },
        anonKeyProvider = { "MY_SUPABASE_ANON_KEY" },
      )
    val session = testSession("user-a")
    assertFalse(repo.isConfigured())

    val res = repo.fetchConversations(session, archived = false)
    assertTrue(res is ChatRepoResult.Failure)
    assertEquals(ChatRepoErrorCode.NOT_CONFIGURED, (res as ChatRepoResult.Failure).error.code)
  }

  @Test
  fun repository_rejectsInvalidUuidsAndMapsHttpErrors() = runTest {
    val repo =
      SupabaseChatRepository(
        supabaseUrlProvider = { "https://demo.supabase.co" },
        anonKeyProvider = { "sb_publishable_1234567890abcdef" },
      )
    val session = testSession(UUID.randomUUID().toString())

    val badDelete = repo.deleteConversation(session, "not-a-uuid")
    assertTrue(badDelete is ChatRepoResult.Failure)
    assertEquals(ChatRepoErrorCode.INVALID_INPUT, (badDelete as ChatRepoResult.Failure).error.code)

    assertEquals(ChatRepoErrorCode.UNAUTHORIZED, repo.mapHttpError(401, "expired").code)
    assertEquals(ChatRepoErrorCode.UNAUTHORIZED, repo.mapHttpError(403, "forbidden").code)
    assertEquals(ChatRepoErrorCode.NOT_FOUND, repo.mapHttpError(404, "missing").code)
    assertEquals(ChatRepoErrorCode.CONFLICT, repo.mapHttpError(409, "conflict").code)
    assertEquals(ChatRepoErrorCode.INVALID_INPUT, repo.mapHttpError(422, "check constraint").code)
  }

  @Test
  fun repositoryParsers_parseConversationsMessagesPaginationAndRealtime() {
    val convoJson =
      JSONObject()
        .put("id", "11111111-1111-1111-1111-111111111111")
        .put("title", "Architecture notes")
        .put("provider_id", "anthropic")
        .put("model_id", "claude-sonnet-4")
        .put("is_archived", true)
        .put("version", 3)
        .put("created_at", "2026-12-26T10:00:00Z")
        .put("updated_at", "2026-12-26T11:00:00Z")
    val convo = SupabaseChatRepository.parseConversationRow(convoJson)
    assertEquals("Architecture notes", convo.title)
    assertEquals(AiProviderId.ANTHROPIC, convo.lastProviderId)
    assertEquals("claude-sonnet-4", convo.lastModelId)
    assertTrue(convo.isArchived)
    assertEquals(3, convo.version)
    assertFalse(convo.messagesLoaded)

    val pageJson =
      JSONArray()
        .put(
          JSONObject()
            .put("client_message_id", "m3")
            .put("conversation_id", convo.id)
            .put("role", "assistant")
            .put("content", "Third")
            .put("provider_id", "openai")
            .put("model_id", "gpt-5")
            .put("status", "complete")
            .put("created_at", "2026-12-26T10:03:00Z")
        )
        .put(
          JSONObject()
            .put("client_message_id", "m2")
            .put("conversation_id", convo.id)
            .put("role", "user")
            .put("content", "Second")
            .put("status", "complete")
            .put("created_at", "2026-12-26T10:02:00Z")
        )
        .put(
          JSONObject()
            .put("client_message_id", "m1")
            .put("conversation_id", convo.id)
            .put("role", "user")
            .put("content", "First")
            .put("status", "complete")
            .put("created_at", "2026-12-26T10:01:00Z")
        )
    val page = SupabaseChatRepository.parseMessagesPage(pageJson, requestedLimit = 2)
    assertTrue(page.hasMore)
    assertEquals(listOf("m2", "m3"), page.messages.map { it.id })
    assertEquals(AiProviderId.OPENAI, page.messages.last().providerId)

    val wsUrl =
      SupabaseChatRepository.buildRealtimeWsUrl("https://proj.supabase.co", "sb_pub_abc")
    assertEquals("wss://proj.supabase.co/realtime/v1/websocket?apikey=sb_pub_abc&vsn=1.0.0", wsUrl)

    val evtJson =
      JSONObject()
        .put("event", "postgres_changes")
        .put(
          "payload",
          JSONObject().put(
            "data",
            JSONObject()
              .put("table", "messages")
              .put("record", JSONObject().put("conversation_id", convo.id)),
          ),
        )
        .toString()
    val parsedEvt = SupabaseChatRepository.parseRealtimeEvent(evtJson)
    assertEquals(RealtimeSyncEvent.MessageChanged(convo.id), parsedEvt)
  }

  @Test
  fun viewModel_isolatesAccountsHandlesArchiveRenameDeleteRollbackAndPagination() = runTest {
    val vm = OvobrianViewModel(ApplicationProvider.getApplicationContext())
    val fakeRepo = FakeChatHistoryRepository()
    vm.chatRepository = fakeRepo

    val userA = testSession("user-a")
    val userB = testSession("user-b")

    val c1 = fakeRepo.seedConversation(userA.userId, "Gemini Thread", AiProviderId.GEMINI, "gemini-4-hydrogen", messagesCount = 50)
    val c2 = fakeRepo.seedConversation(userA.userId, "OpenAI Thread", AiProviderId.OPENAI, "gpt-5", messagesCount = 2)
    fakeRepo.seedConversation(userA.userId, "Old Archived", AiProviderId.ANTHROPIC, "claude-sonnet-4", archived = true)
    fakeRepo.seedConversation(userB.userId, "User B Private", AiProviderId.GEMINI, "gemini-3.8-flash", messagesCount = 1)

    // Bind User A
    vm.bindAuthSession(userA, "a@ovobrian.tech") {}
    advanceUntilIdle()
    assertTrue(vm.uiState.value.isCloudSyncActive)
    assertEquals(2, vm.uiState.value.conversations.size)
    assertFalse(vm.uiState.value.conversations.any { it.title == "User B Private" })

    // Opening conversation loads latest page (40) with hasMoreMessages = true, then load earlier loads remaining 10
    vm.selectConversation(c1.id)
    advanceUntilIdle()
    assertEquals(40, vm.uiState.value.activeConversation?.messages?.size)
    assertTrue(vm.uiState.value.activeConversation?.hasMoreMessages == true)

    vm.loadEarlierMessages(c1.id)
    advanceUntilIdle()
    assertEquals(50, vm.uiState.value.activeConversation?.messages?.size)
    assertFalse(vm.uiState.value.activeConversation?.hasMoreMessages == true)

    // Rename succeeds and increments version
    vm.renameConversation(c2.id, "Renamed OpenAI")
    advanceUntilIdle()
    assertEquals("Renamed OpenAI", vm.uiState.value.conversations.first { it.id == c2.id }.title)

    // Rename conflict rolls back title
    fakeRepo.nextError = ChatRepoError(ChatRepoErrorCode.CONFLICT, "Updated on another device")
    vm.renameConversation(c2.id, "Should Rollback")
    advanceUntilIdle()
    assertEquals("Renamed OpenAI", vm.uiState.value.conversations.first { it.id == c2.id }.title)

    // Archive and restore
    vm.archiveConversation(c2.id)
    advanceUntilIdle()
    assertFalse(vm.uiState.value.conversations.any { it.id == c2.id })
    assertTrue(vm.uiState.value.archivedConversations.any { it.id == c2.id })

    vm.restoreConversation(c2.id)
    advanceUntilIdle()
    assertTrue(vm.uiState.value.conversations.any { it.id == c2.id })

    // Delete failure rolls back
    fakeRepo.nextError = ChatRepoError(ChatRepoErrorCode.NETWORK_ERROR, "Offline")
    vm.deleteConversation(c2.id)
    advanceUntilIdle()
    assertTrue(vm.uiState.value.conversations.any { it.id == c2.id })

    // Delete success removes conversation
    vm.deleteConversation(c2.id)
    advanceUntilIdle()
    assertFalse(vm.uiState.value.conversations.any { it.id == c2.id })

    // Logout clears state completely
    vm.bindAuthSession(null, null) {}
    advanceUntilIdle()
    assertTrue(vm.uiState.value.conversations.isEmpty())
    assertNull(vm.uiState.value.activeConversationId)

    // Login as User B isolates history completely
    vm.bindAuthSession(userB, "b@ovobrian.tech") {}
    advanceUntilIdle()
    assertEquals(listOf("User B Private"), vm.uiState.value.conversations.map { it.title })
  }

  @Test
  fun viewModel_searchMatchesRemoteMessageContentAndPaginationLoadsMore() = runTest {
    val vm = OvobrianViewModel(ApplicationProvider.getApplicationContext())
    val fakeRepo = FakeChatHistoryRepository()
    vm.chatRepository = fakeRepo

    val user = testSession("user-pag")
    repeat(30) { idx ->
      val c = fakeRepo.seedConversation(user.userId, "Chat $idx", AiProviderId.GEMINI, "gemini-3.8-flash", messagesCount = 1, updatedOffsetSec = -idx * 60L)
      if (idx == 29) {
        fakeRepo.appendMessage(c.id, user.userId, "Special secret needle token", MessageRole.USER)
      }
    }

    vm.bindAuthSession(user, "p@ovobrian.tech") {}
    advanceUntilIdle()
    assertEquals(25, vm.uiState.value.conversations.size)
    assertTrue(vm.uiState.value.hasMoreConversations)

    // Load page 2
    vm.loadMoreConversations()
    advanceUntilIdle()
    assertEquals(30, vm.uiState.value.conversations.size)
    assertFalse(vm.uiState.value.hasMoreConversations)

    // Remote search finds message content match
    vm.updateSearchQuery("needle token")
    advanceUntilIdle()
    assertEquals(1, vm.uiState.value.filteredConversations.size)
    assertEquals("Chat 29", vm.uiState.value.filteredConversations.first().title)
    assertNotNull(vm.uiState.value.remoteSearchResults)
  }

  private fun testSession(userId: String): AuthSession =
    AuthSession(
      accessToken = "tok-$userId",
      refreshToken = "ref-$userId",
      expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + 3600L,
      userId = userId,
      email = "$userId@ovobrian.tech",
      emailVerified = true,
    )
}

private class FakeChatHistoryRepository : ChatHistoryRepository {
  private val conversationsByUser = mutableMapOf<String, MutableList<Conversation>>()
  private val messagesByConvo = mutableMapOf<String, MutableList<ChatMessage>>()
  var nextError: ChatRepoError? = null

  override fun isConfigured(): Boolean = true

  fun seedConversation(
    userId: String,
    title: String,
    providerId: AiProviderId,
    modelId: String,
    archived: Boolean = false,
    messagesCount: Int = 0,
    updatedOffsetSec: Long = 0L,
  ): Conversation {
    val nowMs = System.currentTimeMillis() + updatedOffsetSec * 1000L
    val id = UUID.randomUUID().toString()
    val convo =
      Conversation(
        id = id,
        title = title,
        group = ConversationGroup.TODAY,
        messages = emptyList(),
        createdAtEpochMs = nowMs - 10_000L,
        updatedAtEpochMs = nowMs,
        lastProviderId = providerId,
        lastModelId = modelId,
        isArchived = archived,
        version = 1,
        messagesLoaded = false,
      )
    conversationsByUser.getOrPut(userId) { mutableListOf() }.add(convo)
    repeat(messagesCount) { idx ->
      appendMessage(
        conversationId = id,
        userId = userId,
        content = "msg-$idx",
        role = if (idx % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT,
        createdAtMs = nowMs - (messagesCount - idx) * 1000L,
      )
    }
    return convo
  }

  fun appendMessage(
    conversationId: String,
    userId: String,
    content: String,
    role: MessageRole,
    createdAtMs: Long = System.currentTimeMillis(),
  ) {
    messagesByConvo
      .getOrPut(conversationId) { mutableListOf() }
      .add(
        ChatMessage(
          id = UUID.randomUUID().toString(),
          conversationId = conversationId,
          role = role,
          content = content,
          createdAtEpochMs = createdAtMs,
          status = MessageStatus.COMPLETE,
        )
      )
  }

  private fun consumeError(): ChatRepoError? = nextError.also { nextError = null }

  override suspend fun fetchConversations(
    session: AuthSession,
    archived: Boolean,
    limit: Int,
    offset: Int,
  ): ChatRepoResult<List<Conversation>> {
    consumeError()?.let { return ChatRepoResult.Failure(it) }
    val filtered =
      conversationsByUser[session.userId]
        .orEmpty()
        .filter { it.isArchived == archived }
        .sortedByDescending { it.updatedAtEpochMs }
        .drop(offset)
        .take(limit)
        .map { it.copy(messages = emptyList(), messagesLoaded = false) }
    return ChatRepoResult.Success(filtered)
  }

  override suspend fun searchConversations(
    session: AuthSession,
    query: String,
    includeArchived: Boolean,
    limit: Int,
    offset: Int,
  ): ChatRepoResult<List<Conversation>> {
    consumeError()?.let { return ChatRepoResult.Failure(it) }
    val matches =
      conversationsByUser[session.userId]
        .orEmpty()
        .filter { convo ->
          (includeArchived || !convo.isArchived) &&
            (convo.title.contains(query, ignoreCase = true) ||
              messagesByConvo[convo.id].orEmpty().any { it.content.contains(query, ignoreCase = true) })
        }
        .sortedByDescending { it.updatedAtEpochMs }
        .drop(offset)
        .take(limit)
    return ChatRepoResult.Success(matches)
  }

  override suspend fun createConversation(
    session: AuthSession,
    conversation: Conversation,
  ): ChatRepoResult<Conversation> {
    consumeError()?.let { return ChatRepoResult.Failure(it) }
    val list = conversationsByUser.getOrPut(session.userId) { mutableListOf() }
    list.removeAll { it.id == conversation.id }
    val saved = conversation.copy(version = 1)
    list.add(saved)
    return ChatRepoResult.Success(saved)
  }

  override suspend fun renameConversation(
    session: AuthSession,
    conversationId: String,
    title: String,
    expectedVersion: Int,
  ): ChatRepoResult<Conversation> {
    consumeError()?.let { return ChatRepoResult.Failure(it) }
    val list = conversationsByUser[session.userId] ?: return ChatRepoResult.Failure(ChatRepoError(ChatRepoErrorCode.NOT_FOUND, "Not found"))
    val idx = list.indexOfFirst { it.id == conversationId }
    if (idx < 0) return ChatRepoResult.Failure(ChatRepoError(ChatRepoErrorCode.NOT_FOUND, "Not found"))
    if (list[idx].version != expectedVersion) {
      return ChatRepoResult.Failure(ChatRepoError(ChatRepoErrorCode.CONFLICT, "Conflict"))
    }
    val updated = list[idx].copy(title = title, version = expectedVersion + 1)
    list[idx] = updated
    return ChatRepoResult.Success(updated)
  }

  override suspend fun setArchived(
    session: AuthSession,
    conversationId: String,
    archived: Boolean,
    expectedVersion: Int,
  ): ChatRepoResult<Conversation> {
    consumeError()?.let { return ChatRepoResult.Failure(it) }
    val list = conversationsByUser[session.userId] ?: return ChatRepoResult.Failure(ChatRepoError(ChatRepoErrorCode.NOT_FOUND, "Not found"))
    val idx = list.indexOfFirst { it.id == conversationId }
    if (idx < 0) return ChatRepoResult.Failure(ChatRepoError(ChatRepoErrorCode.NOT_FOUND, "Not found"))
    val updated =
      list[idx].copy(
        isArchived = archived,
        archivedAtEpochMs = if (archived) System.currentTimeMillis() else null,
        version = expectedVersion + 1,
      )
    list[idx] = updated
    return ChatRepoResult.Success(updated)
  }

  override suspend fun updateConversationModel(
    session: AuthSession,
    conversationId: String,
    providerId: AiProviderId,
    modelId: String,
  ): ChatRepoResult<Unit> {
    val list = conversationsByUser[session.userId] ?: return ChatRepoResult.Success(Unit)
    val idx = list.indexOfFirst { it.id == conversationId }
    if (idx >= 0) {
      list[idx] = list[idx].copy(lastProviderId = providerId, lastModelId = modelId)
    }
    return ChatRepoResult.Success(Unit)
  }

  override suspend fun deleteConversation(
    session: AuthSession,
    conversationId: String,
  ): ChatRepoResult<Unit> {
    consumeError()?.let { return ChatRepoResult.Failure(it) }
    conversationsByUser[session.userId]?.removeAll { it.id == conversationId }
    messagesByConvo.remove(conversationId)
    return ChatRepoResult.Success(Unit)
  }

  override suspend fun fetchMessages(
    session: AuthSession,
    conversationId: String,
    limit: Int,
    beforeEpochMs: Long?,
  ): ChatRepoResult<MessagesPage> {
    consumeError()?.let { return ChatRepoResult.Failure(it) }
    val owned = conversationsByUser[session.userId].orEmpty().any { it.id == conversationId }
    if (!owned) return ChatRepoResult.Failure(ChatRepoError(ChatRepoErrorCode.UNAUTHORIZED, "Forbidden"))
    val sorted =
      messagesByConvo[conversationId]
        .orEmpty()
        .filter { beforeEpochMs == null || it.createdAtEpochMs < beforeEpochMs }
        .sortedByDescending { it.createdAtEpochMs }
    val hasMore = sorted.size > limit
    val page = sorted.take(limit).reversed()
    return ChatRepoResult.Success(MessagesPage(page, hasMore))
  }

  override suspend fun upsertMessage(
    session: AuthSession,
    message: ChatMessage,
  ): ChatRepoResult<ChatMessage> {
    consumeError()?.let { return ChatRepoResult.Failure(it) }
    val list = messagesByConvo.getOrPut(message.conversationId) { mutableListOf() }
    val idx = list.indexOfFirst { it.id == message.id }
    if (idx >= 0) list[idx] = message else list.add(message)
    return ChatRepoResult.Success(message)
  }

  override suspend fun deleteMessagesAfter(
    session: AuthSession,
    conversationId: String,
    afterEpochMsInclusive: Long,
  ): ChatRepoResult<Unit> {
    messagesByConvo[conversationId]?.removeAll { it.createdAtEpochMs >= afterEpochMsInclusive }
    return ChatRepoResult.Success(Unit)
  }

  override fun subscribeRealtime(
    session: AuthSession,
    onEvent: (RealtimeSyncEvent) -> Unit,
  ): AutoCloseable? = null
}
