package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.ai.AiGateway
import com.example.ai.AiStreamEvent
import com.example.ai.AnthropicMessagesAdapter
import com.example.ai.GatewayMessage
import com.example.ai.GatewayRole
import com.example.ai.GeminiFirebaseAdapter
import com.example.ai.ModelRecord
import com.example.ai.ModelRegistry
import com.example.ai.OpenAiResponsesAdapter
import com.example.ai.SharedPrefsUsageStore
import com.example.ai.UsageGuardrails
import com.example.auth.AuthSession
import com.example.data.ChatHistoryRepository
import com.example.data.ChatRepoError
import com.example.data.ChatRepoErrorCode
import com.example.data.ChatRepoResult
import com.example.data.RealtimeSyncEvent
import com.example.data.SupabaseChatRepository
import com.example.data.ThemePreferences
import com.example.data.TimestampUtils
import com.example.model.ChatMessage
import com.example.model.ChatUiState
import com.example.model.Conversation
import com.example.model.ConversationGroup
import com.example.model.MessageRole
import com.example.model.MessageStatus
import com.example.model.PlaceholderModal
import com.example.model.ThemeMode
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class OvobrianViewModel(application: Application) : AndroidViewModel(application) {
  private val themePreferences = ThemePreferences(application.applicationContext)

  private val geminiAdapter = GeminiFirebaseAdapter()
  private val openAiAdapter = OpenAiResponsesAdapter(apiKeyProvider = { BuildConfig.OPENAI_API_KEY })
  private val anthropicAdapter =
    AnthropicMessagesAdapter(apiKeyProvider = { BuildConfig.ANTHROPIC_API_KEY })

  private val initialRegistry =
    ModelRegistry(
      isGeminiAvailable = geminiAdapter.isConfigured(),
      isOpenAiConfigured = openAiAdapter.isConfigured(),
      isAnthropicConfigured = anthropicAdapter.isConfigured(),
    )

  private val aiGateway =
    AiGateway(
      adapters = listOf(geminiAdapter, openAiAdapter, anthropicAdapter),
      guardrails = UsageGuardrails(store = SharedPrefsUsageStore(application.applicationContext)),
      initialRegistry = initialRegistry,
    )

  internal var chatRepository: ChatHistoryRepository =
    SupabaseChatRepository(
      supabaseUrlProvider = { BuildConfig.SUPABASE_URL },
      anonKeyProvider = { BuildConfig.SUPABASE_ANON_KEY },
    )

  private val _uiState =
    MutableStateFlow(
      ChatUiState(
        conversations = emptyList(),
        activeConversationId = null,
        selectedModel = initialRegistry.defaultModel(),
        availableModels = initialRegistry.models,
        providers = initialRegistry.providers,
        usageSnapshot = aiGateway.usageSnapshot(),
        themeMode = themePreferences.loadThemeMode(),
        compactMessages = themePreferences.loadCompactMessages(),
        enterToSend = themePreferences.loadEnterToSend(),
      )
    )
  val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

  private var activeSession: AuthSession? = null
  private var onSessionExpiredCallback: (() -> Unit)? = null
  private var realtimeHandle: AutoCloseable? = null
  private var realtimeDebounceJob: Job? = null
  private var searchDebounceJob: Job? = null
  private var archivedLoadedOnce = false

  private val conversationMutexes = ConcurrentHashMap<String, Mutex>()
  private val persistedConversationIds = Collections.synchronizedSet(mutableSetOf<String>())

  private var activeStreamJob: Job? = null
  private var activeStreamingMessageId: String? = null
  private var activeStreamingConversationId: String? = null

  private fun mutexFor(conversationId: String): Mutex =
    conversationMutexes.getOrPut(conversationId) { Mutex() }

  private fun formatTimeNow(): String = TimestampUtils.formatMessageTime(System.currentTimeMillis())

  /**
   * Binds the current authenticated Supabase session (or null on sign-out).
   * Switching users immediately clears prior in-memory history for strict account isolation.
   */
  fun bindAuthSession(
    session: AuthSession?,
    accountEmail: String?,
    onSessionExpired: () -> Unit,
  ) {
    onSessionExpiredCallback = onSessionExpired
    val previous = activeSession

    if (session == null) {
      if (previous != null || _uiState.value.isCloudSyncActive) {
        teardownSyncAndResetHistory()
      }
      return
    }

    val sameUser = previous?.userId == session.userId
    val sameToken = previous?.accessToken == session.accessToken
    activeSession = session

    if (sameUser && sameToken && _uiState.value.isCloudSyncActive) {
      return
    }

    if (!sameUser) {
      stopGenerating()
      closeRealtime()
      persistedConversationIds.clear()
      conversationMutexes.clear()
      archivedLoadedOnce = false
      _uiState.update {
        it.copy(
          conversations = emptyList(),
          archivedConversations = emptyList(),
          showArchivedSection = false,
          activeConversationId = null,
          remoteSearchResults = null,
          historyError = null,
          messageSyncError = null,
          hasMoreConversations = false,
          hasMoreArchivedConversations = false,
          isCloudSyncActive = chatRepository.isConfigured(),
          activeAccountEmail = accountEmail,
        )
      }
    } else {
      _uiState.update {
        it.copy(
          isCloudSyncActive = chatRepository.isConfigured(),
          activeAccountEmail = accountEmail,
        )
      }
    }

    if (chatRepository.isConfigured()) {
      refreshConversations(silent = sameUser)
      startRealtimeSubscription(session)
    }
  }

  private fun teardownSyncAndResetHistory() {
    stopGenerating()
    closeRealtime()
    searchDebounceJob?.cancel()
    activeSession = null
    persistedConversationIds.clear()
    conversationMutexes.clear()
    archivedLoadedOnce = false
    _uiState.update {
      it.copy(
        conversations = emptyList(),
        archivedConversations = emptyList(),
        showArchivedSection = false,
        activeConversationId = null,
        searchQuery = "",
        isSearchVisible = false,
        remoteSearchResults = null,
        isSearchingRemote = false,
        isHistoryLoading = false,
        isLoadingMoreConversations = false,
        hasMoreConversations = false,
        hasMoreArchivedConversations = false,
        isMessagesLoading = false,
        historyError = null,
        messageSyncError = null,
        isCloudSyncActive = false,
        activeAccountEmail = null,
      )
    }
  }

  private fun startRealtimeSubscription(session: AuthSession) {
    closeRealtime()
    realtimeHandle =
      chatRepository.subscribeRealtime(session) { event ->
        realtimeDebounceJob?.cancel()
        realtimeDebounceJob =
          viewModelScope.launch {
            delay(450L)
            handleRealtimeEvent(event)
          }
      }
  }

  private fun closeRealtime() {
    realtimeDebounceJob?.cancel()
    realtimeDebounceJob = null
    realtimeHandle?.let { runCatching { it.close() } }
    realtimeHandle = null
  }

  private fun handleRealtimeEvent(event: RealtimeSyncEvent) {
    val session = activeSession ?: return
    if (session.isExpired()) return
    when (event) {
      is RealtimeSyncEvent.ConversationChanged -> {
        refreshConversations(silent = true)
        if (_uiState.value.showArchivedSection || archivedLoadedOnce) {
          refreshArchivedConversations(silent = true)
        }
      }
      is RealtimeSyncEvent.MessageChanged -> {
        if (event.conversationId == _uiState.value.activeConversationId && !_uiState.value.isGenerating) {
          loadConversationMessages(event.conversationId, forceRefresh = true)
        }
      }
    }
  }

  fun refreshConversationsIfSignedIn() {
    if (activeSession != null && chatRepository.isConfigured() && !_uiState.value.isGenerating) {
      refreshConversations(silent = true)
    }
  }

  fun refreshConversations(silent: Boolean = false) {
    val session = activeSession ?: return
    if (!chatRepository.isConfigured()) return

    if (!silent) {
      _uiState.update { it.copy(isHistoryLoading = true, historyError = null) }
    }
    viewModelScope.launch {
      when (val res = chatRepository.fetchConversations(session, archived = false, limit = PAGE_SIZE, offset = 0)) {
        is ChatRepoResult.Success -> {
          val fetched = res.data
          fetched.forEach { persistedConversationIds.add(it.id) }
          val existingById = _uiState.value.conversations.associateBy { it.id }
          val merged =
            fetched.map { remote ->
              val existing = existingById[remote.id]
              if (existing != null && existing.messagesLoaded) {
                remote.copy(
                  messages = existing.messages,
                  messagesLoaded = true,
                  hasMoreMessages = existing.hasMoreMessages,
                )
              } else {
                remote
              }
            }
          _uiState.update { state ->
            val currentActive = state.activeConversationId
            val stillExists =
              currentActive == null ||
                merged.any { it.id == currentActive } ||
                state.archivedConversations.any { it.id == currentActive }
            state.copy(
              conversations = merged,
              activeConversationId = if (stillExists) currentActive else null,
              hasMoreConversations = fetched.size >= PAGE_SIZE,
              isHistoryLoading = false,
              historyError = null,
            )
          }
        }
        is ChatRepoResult.Failure -> {
          handleRepoFailure(res.error, isHistory = true)
        }
      }
    }
  }

  fun refreshArchivedConversations(silent: Boolean = false) {
    val session = activeSession ?: return
    if (!chatRepository.isConfigured()) return

    if (!silent) {
      _uiState.update { it.copy(isHistoryLoading = true, historyError = null) }
    }
    viewModelScope.launch {
      when (val res = chatRepository.fetchConversations(session, archived = true, limit = PAGE_SIZE, offset = 0)) {
        is ChatRepoResult.Success -> {
          archivedLoadedOnce = true
          val fetched = res.data
          fetched.forEach { persistedConversationIds.add(it.id) }
          val existingById = _uiState.value.archivedConversations.associateBy { it.id }
          val merged =
            fetched.map { remote ->
              val existing = existingById[remote.id]
              if (existing != null && existing.messagesLoaded) {
                remote.copy(
                  messages = existing.messages,
                  messagesLoaded = true,
                  hasMoreMessages = existing.hasMoreMessages,
                )
              } else {
                remote
              }
            }
          _uiState.update {
            it.copy(
              archivedConversations = merged,
              hasMoreArchivedConversations = fetched.size >= PAGE_SIZE,
              isHistoryLoading = false,
              historyError = null,
            )
          }
        }
        is ChatRepoResult.Failure -> {
          handleRepoFailure(res.error, isHistory = true)
        }
      }
    }
  }

  fun loadMoreConversations() {
    val session = activeSession ?: return
    val state = _uiState.value
    if (!chatRepository.isConfigured() || state.isLoadingMoreConversations) return

    val loadArchived = state.showArchivedSection
    val currentList = if (loadArchived) state.archivedConversations else state.conversations
    val hasMore = if (loadArchived) state.hasMoreArchivedConversations else state.hasMoreConversations
    if (!hasMore) return

    _uiState.update { it.copy(isLoadingMoreConversations = true, historyError = null) }
    viewModelScope.launch {
      when (
        val res =
          chatRepository.fetchConversations(
            session = session,
            archived = loadArchived,
            limit = PAGE_SIZE,
            offset = currentList.size,
          )
      ) {
        is ChatRepoResult.Success -> {
          val fetched = res.data
          fetched.forEach { persistedConversationIds.add(it.id) }
          _uiState.update { cur ->
            val target = if (loadArchived) cur.archivedConversations else cur.conversations
            val existingIds = target.mapTo(hashSetOf()) { it.id }
            val appended = target + fetched.filterNot { it.id in existingIds }
            if (loadArchived) {
              cur.copy(
                archivedConversations = appended,
                hasMoreArchivedConversations = fetched.size >= PAGE_SIZE,
                isLoadingMoreConversations = false,
              )
            } else {
              cur.copy(
                conversations = appended,
                hasMoreConversations = fetched.size >= PAGE_SIZE,
                isLoadingMoreConversations = false,
              )
            }
          }
        }
        is ChatRepoResult.Failure -> {
          _uiState.update { it.copy(isLoadingMoreConversations = false) }
          handleRepoFailure(res.error, isHistory = true)
        }
      }
    }
  }

  fun setShowArchivedSection(showArchived: Boolean) {
    _uiState.update {
      it.copy(
        showArchivedSection = showArchived,
        remoteSearchResults = null,
        historyError = null,
      )
    }
    if (showArchived && activeSession != null && chatRepository.isConfigured() && !archivedLoadedOnce) {
      refreshArchivedConversations(silent = false)
    }
    val q = _uiState.value.searchQuery.trim()
    if (q.isNotEmpty()) {
      triggerRemoteSearch(q)
    }
  }

  fun retryHistoryLoad() {
    if (_uiState.value.showArchivedSection) {
      refreshArchivedConversations(silent = false)
    } else {
      refreshConversations(silent = false)
    }
  }

  fun retryLoadActiveConversationMessages() {
    val activeId = _uiState.value.activeConversationId ?: return
    loadConversationMessages(activeId, forceRefresh = true)
  }

  fun startNewChat() {
    if (_uiState.value.isGenerating) {
      stopGenerating()
    }
    _uiState.update {
      it.copy(
        activeConversationId = null,
        composerText = "",
        messageSyncError = null,
        showModelSelector = false,
        showMoreMenu = false,
        showProfileMenu = false,
      )
    }
  }

  fun selectConversation(conversationId: String) {
    val target =
      _uiState.value.conversations.firstOrNull { it.id == conversationId }
        ?: _uiState.value.archivedConversations.firstOrNull { it.id == conversationId }
        ?: _uiState.value.remoteSearchResults?.firstOrNull { it.id == conversationId }

    val restoredModel =
      target?.lastModelId?.let { aiGateway.registry.findById(it) }?.takeIf { it.isSelectable }

    _uiState.update { state ->
      val ensuredConversations =
        if (target != null && !target.isArchived && state.conversations.none { it.id == target.id }) {
          listOf(target) + state.conversations
        } else {
          state.conversations
        }
      val ensuredArchived =
        if (target != null && target.isArchived && state.archivedConversations.none { it.id == target.id }) {
          listOf(target) + state.archivedConversations
        } else {
          state.archivedConversations
        }
      state.copy(
        conversations = ensuredConversations,
        archivedConversations = ensuredArchived,
        activeConversationId = conversationId,
        selectedModel = restoredModel ?: state.selectedModel,
        messageSyncError = null,
        showModelSelector = false,
        showMoreMenu = false,
        showProfileMenu = false,
      )
    }

    if (activeSession != null && chatRepository.isConfigured() && target?.messagesLoaded == false) {
      loadConversationMessages(conversationId, forceRefresh = false)
    }
  }

  private fun loadConversationMessages(conversationId: String, forceRefresh: Boolean) {
    val session = activeSession ?: return
    if (!chatRepository.isConfigured()) return

    val target =
      _uiState.value.conversations.firstOrNull { it.id == conversationId }
        ?: _uiState.value.archivedConversations.firstOrNull { it.id == conversationId }
    if (!forceRefresh && target?.messagesLoaded == true) return

    _uiState.update { it.copy(isMessagesLoading = true, messageSyncError = null) }
    viewModelScope.launch {
      when (
        val res =
          chatRepository.fetchMessages(
            session = session,
            conversationId = conversationId,
            limit = MESSAGES_PAGE_SIZE,
            beforeEpochMs = null,
          )
      ) {
        is ChatRepoResult.Success -> {
          replaceConversationMessages(
            conversationId = conversationId,
            messages = res.data.messages,
            hasMoreMessages = res.data.hasMore,
          )
          _uiState.update { it.copy(isMessagesLoading = false, messageSyncError = null) }
        }
        is ChatRepoResult.Failure -> {
          _uiState.update {
            it.copy(
              isMessagesLoading = false,
              messageSyncError = res.error.message,
            )
          }
          if (res.error.code == ChatRepoErrorCode.UNAUTHORIZED) {
            onSessionExpiredCallback?.invoke()
          }
        }
      }
    }
  }

  fun loadEarlierMessages(conversationId: String) {
    val session = activeSession ?: return
    val convo =
      _uiState.value.conversations.firstOrNull { it.id == conversationId }
        ?: _uiState.value.archivedConversations.firstOrNull { it.id == conversationId }
        ?: return
    val oldest = convo.messages.firstOrNull() ?: return
    if (!convo.hasMoreMessages || _uiState.value.isMessagesLoading) return

    _uiState.update { it.copy(isMessagesLoading = true, messageSyncError = null) }
    viewModelScope.launch {
      when (
        val res =
          chatRepository.fetchMessages(
            session = session,
            conversationId = conversationId,
            limit = MESSAGES_PAGE_SIZE,
            beforeEpochMs = oldest.createdAtEpochMs,
          )
      ) {
        is ChatRepoResult.Success -> {
          val existingIds = convo.messages.mapTo(hashSetOf()) { it.id }
          val prepended = res.data.messages.filterNot { it.id in existingIds }
          replaceConversationMessages(
            conversationId = conversationId,
            messages = prepended + convo.messages,
            hasMoreMessages = res.data.hasMore,
          )
          _uiState.update { it.copy(isMessagesLoading = false, messageSyncError = null) }
        }
        is ChatRepoResult.Failure -> {
          _uiState.update { it.copy(isMessagesLoading = false, messageSyncError = res.error.message) }
        }
      }
    }
  }

  private fun replaceConversationMessages(
    conversationId: String,
    messages: List<ChatMessage>,
    hasMoreMessages: Boolean,
  ) {
    _uiState.update { state ->
      state.copy(
        conversations =
          state.conversations.map { convo ->
            if (convo.id == conversationId) {
              convo.copy(
                messages = messages,
                messagesLoaded = true,
                hasMoreMessages = hasMoreMessages,
              )
            } else convo
          },
        archivedConversations =
          state.archivedConversations.map { convo ->
            if (convo.id == conversationId) {
              convo.copy(
                messages = messages,
                messagesLoaded = true,
                hasMoreMessages = hasMoreMessages,
              )
            } else convo
          },
      )
    }
  }

  fun updateSearchQuery(query: String) {
    _uiState.update { it.copy(searchQuery = query) }
    val trimmed = query.trim()
    if (trimmed.isEmpty()) {
      searchDebounceJob?.cancel()
      _uiState.update { it.copy(remoteSearchResults = null, isSearchingRemote = false) }
      return
    }
    triggerRemoteSearch(trimmed)
  }

  private fun triggerRemoteSearch(trimmedQuery: String) {
    val session = activeSession ?: return
    if (!chatRepository.isConfigured()) return
    searchDebounceJob?.cancel()
    searchDebounceJob =
      viewModelScope.launch {
        delay(300L)
        _uiState.update { it.copy(isSearchingRemote = true) }
        when (
          val res =
            chatRepository.searchConversations(
              session = session,
              query = trimmedQuery,
              includeArchived = _uiState.value.showArchivedSection,
              limit = PAGE_SIZE,
              offset = 0,
            )
        ) {
          is ChatRepoResult.Success -> {
            _uiState.update {
              it.copy(
                remoteSearchResults = res.data,
                isSearchingRemote = false,
                historyError = null,
              )
            }
          }
          is ChatRepoResult.Failure -> {
            _uiState.update { it.copy(isSearchingRemote = false) }
            handleRepoFailure(res.error, isHistory = true)
          }
        }
      }
  }

  fun toggleSearchVisibility(visible: Boolean) {
    searchDebounceJob?.cancel()
    _uiState.update {
      it.copy(
        isSearchVisible = visible,
        searchQuery = if (visible) it.searchQuery else "",
        remoteSearchResults = if (visible) it.remoteSearchResults else null,
        isSearchingRemote = false,
      )
    }
  }

  fun updateComposerText(text: String) {
    _uiState.update { it.copy(composerText = text) }
  }

  fun applySuggestionPrompt(starterText: String) {
    _uiState.update { it.copy(composerText = starterText) }
  }

  fun sendMessage() {
    val stateSnapshot = _uiState.value
    val draft = stateSnapshot.composerText.trim()
    if (draft.isEmpty()) return

    val selectedModel = stateSnapshot.selectedModel
    val nowMs = System.currentTimeMillis()
    val timeLabel = TimestampUtils.formatMessageTime(nowMs)
    val existingId = stateSnapshot.activeConversationId
    val conversationId = existingId ?: UUID.randomUUID().toString()

    val userMessage =
      ChatMessage(
        id = UUID.randomUUID().toString(),
        conversationId = conversationId,
        role = MessageRole.USER,
        content = draft,
        createdAtEpochMs = nowMs,
        timestampLabel = timeLabel,
        providerId = selectedModel.providerId,
        modelId = selectedModel.modelId,
        status = MessageStatus.COMPLETE,
      )

    val existingConvo =
      existingId?.let { id ->
        stateSnapshot.conversations.firstOrNull { it.id == id }
          ?: stateSnapshot.archivedConversations.firstOrNull { it.id == id }
      }
    val contextForRequest: List<ChatMessage> =
      if (existingConvo != null) existingConvo.messages + userMessage else listOf(userMessage)

    var createdConversation: Conversation? = null
    _uiState.update { state ->
      val updatedConversations =
        if (existingId != null && state.conversations.any { it.id == existingId }) {
          state.conversations.map { convo ->
            if (convo.id == existingId) {
              convo.copy(
                messages = convo.messages + userMessage,
                group = ConversationGroup.TODAY,
                updatedAtEpochMs = nowMs,
                lastProviderId = selectedModel.providerId,
                lastModelId = selectedModel.modelId,
                messagesLoaded = true,
              )
            } else {
              convo
            }
          }.sortedByDescending { it.updatedAtEpochMs }
        } else {
          val generatedTitle =
            draft
              .replace('\n', ' ')
              .take(40)
              .let { if (draft.length > 40) "$it…" else it }
          val newConversation =
            Conversation(
              id = conversationId,
              title = generatedTitle,
              group = ConversationGroup.TODAY,
              messages = listOf(userMessage),
              createdAtEpochMs = nowMs,
              updatedAtEpochMs = nowMs,
              lastProviderId = selectedModel.providerId,
              lastModelId = selectedModel.modelId,
              messagesLoaded = true,
            )
          createdConversation = newConversation
          listOf(newConversation) + state.conversations
        }

      state.copy(
        conversations = updatedConversations,
        activeConversationId = conversationId,
        showArchivedSection = false,
        composerText = "",
        messageSyncError = null,
      )
    }

    persistConversationAndMessageAsync(
      conversationForCreate = createdConversation ?: existingConvo,
      message = userMessage,
    )

    streamAssistantReply(
      conversationId = conversationId,
      model = selectedModel,
      historyMessages = contextForRequest,
    )
  }

  private fun persistConversationAndMessageAsync(
    conversationForCreate: Conversation?,
    message: ChatMessage,
  ) {
    val session = activeSession ?: return
    if (!chatRepository.isConfigured()) return

    viewModelScope.launch {
      mutexFor(message.conversationId).withLock {
        if (message.conversationId !in persistedConversationIds && conversationForCreate != null) {
          when (val createRes = chatRepository.createConversation(session, conversationForCreate)) {
            is ChatRepoResult.Success -> {
              persistedConversationIds.add(createRes.data.id)
              updateConversationMetadata(createRes.data.id) { convo ->
                convo.copy(version = createRes.data.version)
              }
            }
            is ChatRepoResult.Failure -> {
              handleSyncMessageError(createRes.error)
              return@withLock
            }
          }
        }
        when (val msgRes = chatRepository.upsertMessage(session, message)) {
          is ChatRepoResult.Success -> {
            _uiState.update { it.copy(messageSyncError = null) }
          }
          is ChatRepoResult.Failure -> {
            handleSyncMessageError(msgRes.error)
          }
        }
      }
    }
  }

  private fun persistMessageAsync(message: ChatMessage) {
    val session = activeSession ?: return
    if (!chatRepository.isConfigured()) return
    viewModelScope.launch {
      mutexFor(message.conversationId).withLock {
        if (message.conversationId !in persistedConversationIds) return@withLock
        when (val res = chatRepository.upsertMessage(session, message)) {
          is ChatRepoResult.Success -> Unit
          is ChatRepoResult.Failure -> handleSyncMessageError(res.error)
        }
      }
    }
  }

  fun stopGenerating() {
    val job = activeStreamJob ?: return
    val convoId = activeStreamingConversationId
    val msgId = activeStreamingMessageId
    job.cancel()
    activeStreamJob = null
    activeStreamingConversationId = null
    activeStreamingMessageId = null

    var stoppedSnapshot: ChatMessage? = null
    _uiState.update { state ->
      val nextConversations =
        if (convoId != null && msgId != null) {
          state.conversations.map { convo ->
            if (convo.id == convoId) {
              convo.copy(
                messages =
                  convo.messages.map { msg ->
                    if (msg.id == msgId &&
                      (msg.status == MessageStatus.LOADING || msg.status == MessageStatus.STREAMING)
                    ) {
                      val updated =
                        msg.copy(
                          status = MessageStatus.STOPPED,
                          notice = msg.notice ?: "Generation stopped.",
                        )
                      stoppedSnapshot = updated
                      updated
                    } else {
                      msg
                    }
                  }
              )
            } else {
              convo
            }
          }
        } else {
          state.conversations
        }
      state.copy(
        conversations = nextConversations,
        isGenerating = false,
        usageSnapshot = aiGateway.usageSnapshot(),
      )
    }
    stoppedSnapshot?.let { persistMessageAsync(it) }
  }

  fun regenerateMessage(assistantMessageId: String) {
    if (_uiState.value.isGenerating) return
    val activeConvo = _uiState.value.activeConversation ?: return
    val targetIndex = activeConvo.messages.indexOfFirst { it.id == assistantMessageId }
    if (targetIndex < 0) return

    val removedTimestampMs = activeConvo.messages[targetIndex].createdAtEpochMs
    val retainedMessages = activeConvo.messages.take(targetIndex)
    if (retainedMessages.none { it.role == MessageRole.USER }) return

    replaceConversationMessages(activeConvo.id, retainedMessages, activeConvo.hasMoreMessages)
    val session = activeSession
    if (session != null && chatRepository.isConfigured() && activeConvo.id in persistedConversationIds) {
      viewModelScope.launch {
        mutexFor(activeConvo.id).withLock {
          chatRepository.deleteMessagesAfter(session, activeConvo.id, removedTimestampMs)
        }
      }
    }

    streamAssistantReply(
      conversationId = activeConvo.id,
      model = _uiState.value.selectedModel,
      historyMessages = retainedMessages,
    )
  }

  fun retryFailedMessage(failedMessageId: String) {
    regenerateMessage(failedMessageId)
  }

  fun switchToFallbackAndRetry(failedMessageId: String, fallbackModelId: String) {
    val fallbackModel = aiGateway.registry.findById(fallbackModelId) ?: return
    if (!fallbackModel.isSelectable) return
    _uiState.update {
      it.copy(
        selectedModel = fallbackModel,
        feedbackToast = "Switched to ${fallbackModel.displayName}",
      )
    }
    regenerateMessage(failedMessageId)
  }

  fun openEditLatestUserMessage(messageId: String) {
    _uiState.update {
      it.copy(
        activePlaceholderModal = PlaceholderModal.EDIT_MESSAGE,
        targetMessageIdForEdit = messageId,
      )
    }
  }

  fun submitEditedUserMessage(messageId: String, newContent: String) {
    val cleanText = newContent.trim()
    if (cleanText.isEmpty()) return
    if (_uiState.value.isGenerating) stopGenerating()

    val activeConvo = _uiState.value.activeConversation ?: return
    val targetIndex = activeConvo.messages.indexOfFirst { it.id == messageId }
    if (targetIndex < 0) return

    val original = activeConvo.messages[targetIndex]
    val editedMessage =
      original.copy(
        content = cleanText,
        timestampLabel = "${formatTimeNow()} (edited)",
      )
    val trimmedHistory = activeConvo.messages.take(targetIndex) + editedMessage

    _uiState.update { state ->
      state.copy(
        conversations =
          state.conversations.map { convo ->
            if (convo.id == activeConvo.id) {
              convo.copy(
                messages = trimmedHistory,
                updatedAtEpochMs = System.currentTimeMillis(),
              )
            } else {
              convo
            }
          },
        activePlaceholderModal = PlaceholderModal.NONE,
        targetMessageIdForEdit = null,
      )
    }

    val session = activeSession
    if (session != null && chatRepository.isConfigured() && activeConvo.id in persistedConversationIds) {
      val firstAfter = activeConvo.messages.getOrNull(targetIndex + 1)?.createdAtEpochMs
      viewModelScope.launch {
        mutexFor(activeConvo.id).withLock {
          if (firstAfter != null) {
            chatRepository.deleteMessagesAfter(session, activeConvo.id, firstAfter)
          }
          chatRepository.upsertMessage(session, editedMessage)
        }
      }
    }

    streamAssistantReply(
      conversationId = activeConvo.id,
      model = _uiState.value.selectedModel,
      historyMessages = trimmedHistory,
    )
  }

  private fun streamAssistantReply(
    conversationId: String,
    model: ModelRecord,
    historyMessages: List<ChatMessage>,
  ) {
    val assistantMsgId = UUID.randomUUID().toString()
    val placeholder =
      ChatMessage(
        id = assistantMsgId,
        conversationId = conversationId,
        role = MessageRole.ASSISTANT,
        content = "",
        createdAtEpochMs = System.currentTimeMillis(),
        timestampLabel = formatTimeNow(),
        providerId = model.providerId,
        modelId = model.modelId,
        status = MessageStatus.LOADING,
      )

    _uiState.update { state ->
      state.copy(
        conversations =
          state.conversations.map { convo ->
            if (convo.id == conversationId) {
              convo.copy(messages = convo.messages + placeholder)
            } else {
              convo
            }
          },
        isGenerating = true,
      )
    }

    val gatewayHistory =
      historyMessages
        .filter { it.status != MessageStatus.ERROR && it.content.isNotBlank() }
        .map { msg ->
          GatewayMessage(
            id = msg.id,
            role = if (msg.role == MessageRole.USER) GatewayRole.USER else GatewayRole.ASSISTANT,
            content = msg.content,
            providerId = msg.providerId,
            modelId = msg.modelId,
            createdAtEpochMs = msg.createdAtEpochMs,
          )
        }

    activeStreamingConversationId = conversationId
    activeStreamingMessageId = assistantMsgId

    activeStreamJob =
      viewModelScope.launch {
        val buffer = StringBuilder()
        var currentNotice: String? = null
        var currentEffectiveModelId: String = model.modelId
        var lastPersistedMs = 0L

        aiGateway
          .streamChat(
            conversationId = conversationId,
            modelId = model.modelId,
            messages = gatewayHistory,
          )
          .collect { event ->
            when (event) {
              is AiStreamEvent.Started -> {
                currentEffectiveModelId = event.effectiveModelId
                _uiState.update { it.copy(usageSnapshot = aiGateway.usageSnapshot()) }
              }
              is AiStreamEvent.Notice -> {
                currentNotice = event.message
                updateAssistantMessage(conversationId, assistantMsgId) { msg ->
                  msg.copy(notice = event.message)
                }
              }
              is AiStreamEvent.Delta -> {
                buffer.append(event.text)
                var latestMsg: ChatMessage? = null
                updateAssistantMessage(conversationId, assistantMsgId) { msg ->
                  val next =
                    msg.copy(
                      content = buffer.toString(),
                      status = MessageStatus.STREAMING,
                      modelId = currentEffectiveModelId,
                      notice = currentNotice,
                    )
                  latestMsg = next
                  next
                }
                val now = System.currentTimeMillis()
                if (latestMsg != null && (lastPersistedMs == 0L || now - lastPersistedMs >= STREAM_SAVE_INTERVAL_MS)) {
                  lastPersistedMs = now
                  persistMessageAsync(latestMsg!!)
                }
              }
              is AiStreamEvent.Completed -> {
                var finalMsg: ChatMessage? = null
                updateAssistantMessage(conversationId, assistantMsgId) { msg ->
                  val next =
                    msg.copy(
                      content = event.fullText,
                      status = MessageStatus.COMPLETE,
                      modelId = event.effectiveModelId,
                      timestampLabel = formatTimeNow(),
                      notice = currentNotice,
                      error = null,
                    )
                  finalMsg = next
                  next
                }
                finalMsg?.let { persistMessageAsync(it) }
                finishGeneration()
              }
              is AiStreamEvent.Failed -> {
                val finalContent = event.partialText.ifEmpty { buffer.toString() }
                var failedMsg: ChatMessage? = null
                updateAssistantMessage(conversationId, assistantMsgId) { msg ->
                  val next =
                    msg.copy(
                      content = finalContent,
                      status = MessageStatus.ERROR,
                      error = event.error,
                      notice = currentNotice,
                    )
                  failedMsg = next
                  next
                }
                failedMsg?.let { persistMessageAsync(it) }
                finishGeneration()
              }
            }
          }
      }
  }

  private fun updateAssistantMessage(
    conversationId: String,
    messageId: String,
    transform: (ChatMessage) -> ChatMessage,
  ) {
    _uiState.update { state ->
      state.copy(
        conversations =
          state.conversations.map { convo ->
            if (convo.id == conversationId) {
              convo.copy(
                messages =
                  convo.messages.map { msg ->
                    if (msg.id == messageId) transform(msg) else msg
                  }
              )
            } else {
              convo
            }
          }
      )
    }
  }

  private fun updateConversationMetadata(
    conversationId: String,
    transform: (Conversation) -> Conversation,
  ) {
    _uiState.update { state ->
      state.copy(
        conversations = state.conversations.map { if (it.id == conversationId) transform(it) else it },
        archivedConversations =
          state.archivedConversations.map { if (it.id == conversationId) transform(it) else it },
      )
    }
  }

  private fun finishGeneration() {
    activeStreamJob = null
    activeStreamingConversationId = null
    activeStreamingMessageId = null
    _uiState.update {
      it.copy(
        isGenerating = false,
        usageSnapshot = aiGateway.usageSnapshot(),
        availableModels = aiGateway.registry.models,
        providers = aiGateway.registry.providers,
      )
    }
  }

  fun selectModel(model: ModelRecord) {
    val activeConvo = _uiState.value.activeConversation
    val message =
      if (model.isSelectable) {
        "Switched to ${model.displayName}"
      } else {
        model.unavailableReason ?: "${model.displayName} is not configured."
      }
    _uiState.update { state ->
      val updatedActiveId = activeConvo?.id
      state.copy(
        selectedModel = model,
        conversations =
          if (updatedActiveId != null && model.isSelectable) {
            state.conversations.map {
              if (it.id == updatedActiveId) {
                it.copy(lastProviderId = model.providerId, lastModelId = model.modelId)
              } else it
            }
          } else state.conversations,
        showModelSelector = false,
        feedbackToast = message,
      )
    }

    val session = activeSession
    if (session != null &&
      chatRepository.isConfigured() &&
      model.isSelectable &&
      activeConvo != null &&
      activeConvo.id in persistedConversationIds
    ) {
      viewModelScope.launch {
        chatRepository.updateConversationModel(
          session = session,
          conversationId = activeConvo.id,
          providerId = model.providerId,
          modelId = model.modelId,
        )
      }
    }
  }

  fun setModelSelectorVisible(visible: Boolean) {
    _uiState.update {
      it.copy(
        showModelSelector = visible,
        showMoreMenu = false,
        showProfileMenu = false,
      )
    }
  }

  fun setMoreMenuVisible(visible: Boolean) {
    _uiState.update {
      it.copy(
        showMoreMenu = visible,
        showModelSelector = false,
        showProfileMenu = false,
      )
    }
  }

  fun setProfileMenuVisible(visible: Boolean) {
    _uiState.update {
      it.copy(
        showProfileMenu = visible,
        showModelSelector = false,
        showMoreMenu = false,
      )
    }
  }

  fun toggleDesktopSidebar() {
    _uiState.update { it.copy(isDesktopSidebarExpanded = !it.isDesktopSidebarExpanded) }
  }

  fun setSettingsOpen(open: Boolean) {
    _uiState.update {
      it.copy(
        isSettingsOpen = open,
        showProfileMenu = false,
        showMoreMenu = false,
        usageSnapshot = aiGateway.usageSnapshot(),
      )
    }
  }

  fun setThemeMode(mode: ThemeMode) {
    themePreferences.saveThemeMode(mode)
    _uiState.update { it.copy(themeMode = mode) }
  }

  fun setCompactMessages(enabled: Boolean) {
    themePreferences.saveCompactMessages(enabled)
    _uiState.update { it.copy(compactMessages = enabled) }
  }

  fun setEnterToSend(enabled: Boolean) {
    themePreferences.saveEnterToSend(enabled)
    _uiState.update { it.copy(enterToSend = enabled) }
  }

  fun openPlaceholderModal(modal: PlaceholderModal, targetConversationId: String? = null) {
    _uiState.update {
      it.copy(
        activePlaceholderModal = modal,
        targetConversationIdForAction = targetConversationId ?: it.activeConversationId,
        showProfileMenu = false,
        showMoreMenu = false,
        showModelSelector = false,
      )
    }
  }

  fun closePlaceholderModal() {
    _uiState.update {
      it.copy(
        activePlaceholderModal = PlaceholderModal.NONE,
        targetConversationIdForAction = null,
        targetMessageIdForEdit = null,
      )
    }
  }

  fun renameConversation(conversationId: String, newTitle: String) {
    val cleanTitle = newTitle.trim().take(160)
    if (cleanTitle.isEmpty()) return

    val previous =
      _uiState.value.conversations.firstOrNull { it.id == conversationId }
        ?: _uiState.value.archivedConversations.firstOrNull { it.id == conversationId }
        ?: return

    // Optimistic update
    updateConversationMetadata(conversationId) { it.copy(title = cleanTitle) }
    _uiState.update {
      it.copy(
        activePlaceholderModal = PlaceholderModal.NONE,
        targetConversationIdForAction = null,
      )
    }

    val session = activeSession
    if (session == null || !chatRepository.isConfigured() || conversationId !in persistedConversationIds) {
      showToast("Conversation renamed")
      return
    }

    viewModelScope.launch {
      when (val res = chatRepository.renameConversation(session, conversationId, cleanTitle, previous.version)) {
        is ChatRepoResult.Success -> {
          updateConversationMetadata(conversationId) { convo ->
            convo.copy(
              title = res.data.title,
              version = res.data.version,
              updatedAtEpochMs = res.data.updatedAtEpochMs,
              group = res.data.group,
            )
          }
          showToast("Conversation renamed")
        }
        is ChatRepoResult.Failure -> {
          // Roll back on failure or version conflict
          updateConversationMetadata(conversationId) { it.copy(title = previous.title) }
          handleRepoFailure(res.error, isHistory = true)
          if (res.error.code == ChatRepoErrorCode.CONFLICT) {
            refreshConversations(silent = true)
          }
        }
      }
    }
  }

  fun archiveConversation(conversationId: String) {
    setConversationArchived(conversationId, archived = true)
  }

  fun restoreConversation(conversationId: String) {
    setConversationArchived(conversationId, archived = false)
  }

  private fun setConversationArchived(conversationId: String, archived: Boolean) {
    val sourceList = if (archived) _uiState.value.conversations else _uiState.value.archivedConversations
    val target = sourceList.firstOrNull { it.id == conversationId } ?: return
    val moved =
      target.copy(
        isArchived = archived,
        archivedAtEpochMs = if (archived) System.currentTimeMillis() else null,
      )

    // Optimistic move between active and archived collections
    _uiState.update { state ->
      val nextActive =
        if (archived) state.conversations.filterNot { it.id == conversationId }
        else (listOf(moved) + state.conversations.filterNot { it.id == conversationId })
          .sortedByDescending { it.updatedAtEpochMs }
      val nextArchived =
        if (archived) (listOf(moved) + state.archivedConversations.filterNot { it.id == conversationId })
          .sortedByDescending { it.updatedAtEpochMs }
        else state.archivedConversations.filterNot { it.id == conversationId }
      val nextSelectedId =
        if (archived && state.activeConversationId == conversationId) null
        else state.activeConversationId
      state.copy(
        conversations = nextActive,
        archivedConversations = nextArchived,
        activeConversationId = nextSelectedId,
        showMoreMenu = false,
      )
    }

    val session = activeSession
    if (session == null || !chatRepository.isConfigured() || conversationId !in persistedConversationIds) {
      showToast(if (archived) "Conversation archived" else "Conversation restored")
      return
    }

    viewModelScope.launch {
      when (val res = chatRepository.setArchived(session, conversationId, archived, target.version)) {
        is ChatRepoResult.Success -> {
          updateConversationMetadata(conversationId) {
            it.copy(
              isArchived = res.data.isArchived,
              archivedAtEpochMs = res.data.archivedAtEpochMs,
              version = res.data.version,
              updatedAtEpochMs = res.data.updatedAtEpochMs,
            )
          }
          showToast(if (archived) "Conversation archived" else "Conversation restored")
        }
        is ChatRepoResult.Failure -> {
          // Roll back move
          _uiState.update { state ->
            val rolledBackActive =
              if (archived) (listOf(target) + state.conversations.filterNot { it.id == conversationId })
                .sortedByDescending { it.updatedAtEpochMs }
              else state.conversations.filterNot { it.id == conversationId }
            val rolledBackArchived =
              if (archived) state.archivedConversations.filterNot { it.id == conversationId }
              else (listOf(target) + state.archivedConversations.filterNot { it.id == conversationId })
                .sortedByDescending { it.updatedAtEpochMs }
            state.copy(
              conversations = rolledBackActive,
              archivedConversations = rolledBackArchived,
            )
          }
          handleRepoFailure(res.error, isHistory = true)
          if (res.error.code == ChatRepoErrorCode.CONFLICT) {
            refreshConversations(silent = true)
            if (archivedLoadedOnce) refreshArchivedConversations(silent = true)
          }
        }
      }
    }
  }

  fun deleteConversation(conversationId: String) {
    if (activeStreamingConversationId == conversationId) {
      stopGenerating()
    }
    val removedActive = _uiState.value.conversations.firstOrNull { it.id == conversationId }
    val removedArchived = _uiState.value.archivedConversations.firstOrNull { it.id == conversationId }
    val removed = removedActive ?: removedArchived

    // Optimistic delete
    _uiState.update { state ->
      state.copy(
        conversations = state.conversations.filterNot { it.id == conversationId },
        archivedConversations = state.archivedConversations.filterNot { it.id == conversationId },
        remoteSearchResults = state.remoteSearchResults?.filterNot { it.id == conversationId },
        activeConversationId =
          if (state.activeConversationId == conversationId) null else state.activeConversationId,
        activePlaceholderModal = PlaceholderModal.NONE,
        targetConversationIdForAction = null,
      )
    }

    val session = activeSession
    if (session == null || !chatRepository.isConfigured() || conversationId !in persistedConversationIds) {
      persistedConversationIds.remove(conversationId)
      showToast("Conversation deleted")
      return
    }

    viewModelScope.launch {
      when (val res = chatRepository.deleteConversation(session, conversationId)) {
        is ChatRepoResult.Success -> {
          persistedConversationIds.remove(conversationId)
          conversationMutexes.remove(conversationId)
          showToast("Conversation deleted")
        }
        is ChatRepoResult.Failure -> {
          // Roll back deleted conversation
          if (removed != null) {
            _uiState.update { state ->
              if (removed.isArchived) {
                state.copy(
                  archivedConversations =
                    (listOf(removed) + state.archivedConversations).sortedByDescending { it.updatedAtEpochMs }
                )
              } else {
                state.copy(
                  conversations =
                    (listOf(removed) + state.conversations).sortedByDescending { it.updatedAtEpochMs }
                )
              }
            }
          }
          handleRepoFailure(res.error, isHistory = true)
        }
      }
    }
  }

  private fun handleRepoFailure(error: ChatRepoError, isHistory: Boolean) {
    _uiState.update {
      it.copy(
        isHistoryLoading = false,
        isLoadingMoreConversations = false,
        historyError = if (isHistory) error.message else it.historyError,
        feedbackToast = error.message,
      )
    }
    if (error.code == ChatRepoErrorCode.UNAUTHORIZED) {
      onSessionExpiredCallback?.invoke()
    }
  }

  private fun handleSyncMessageError(error: ChatRepoError) {
    _uiState.update {
      it.copy(
        messageSyncError = error.message,
        feedbackToast = error.message,
      )
    }
    if (error.code == ChatRepoErrorCode.UNAUTHORIZED) {
      onSessionExpiredCallback?.invoke()
    }
  }

  fun showToast(message: String) {
    _uiState.update { it.copy(feedbackToast = message) }
  }

  fun consumeToast() {
    _uiState.update { it.copy(feedbackToast = null) }
  }

  override fun onCleared() {
    activeStreamJob?.cancel()
    searchDebounceJob?.cancel()
    closeRealtime()
    super.onCleared()
  }

  companion object {
    const val PAGE_SIZE = 25
    const val MESSAGES_PAGE_SIZE = 40
    private const val STREAM_SAVE_INTERVAL_MS = 800L
  }
}
