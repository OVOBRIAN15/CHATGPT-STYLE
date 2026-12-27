package com.example.data

import com.example.ai.AiProviderId
import com.example.ai.SecretRedactor
import com.example.auth.AuthSession
import com.example.auth.AuthValidation
import com.example.model.ChatMessage
import com.example.model.Conversation
import com.example.model.MessageRole
import com.example.model.MessageStatus
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject

/**
 * Real Supabase PostgreSQL repository for conversations and messages protected by forced RLS.
 *
 * Uses strictly client-safe SUPABASE_URL + SUPABASE_ANON_KEY + the signed-in user's Bearer JWT.
 * Never embeds or requires SUPABASE_SERVICE_ROLE_KEY.
 */
class SupabaseChatRepository(
  private val supabaseUrlProvider: () -> String,
  private val anonKeyProvider: () -> String,
  private val client: OkHttpClient = defaultHttpClient(),
) : ChatHistoryRepository {

  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

  override fun isConfigured(): Boolean =
    AuthValidation.isConfiguredSupabaseUrl(supabaseUrlProvider()) &&
      AuthValidation.isConfiguredAnonKey(anonKeyProvider())

  private fun baseUrl(): String = supabaseUrlProvider().trim().trimEnd('/')
  private fun anonKey(): String = anonKeyProvider().trim()

  private fun notConfiguredError(): ChatRepoError =
    ChatRepoError(
      code = ChatRepoErrorCode.NOT_CONFIGURED,
      message = "Supabase is not configured. Add SUPABASE_URL and SUPABASE_ANON_KEY in Secrets.",
    )

  override suspend fun fetchConversations(
    session: AuthSession,
    archived: Boolean,
    limit: Int,
    offset: Int,
  ): ChatRepoResult<List<Conversation>> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext ChatRepoResult.Failure(notConfiguredError())
    val safeLimit = limit.coerceIn(1, 50)
    val safeOffset = offset.coerceAtLeast(0)
    val url =
      "${baseUrl()}/rest/v1/conversations" +
        "?select=$CONVERSATION_COLUMNS" +
        "&is_archived=eq.$archived" +
        "&order=updated_at.desc" +
        "&limit=$safeLimit" +
        "&offset=$safeOffset"

    val request = authedRequest(url, session).get().build()
    executeCall(request) { body ->
      parseConversationsArray(JSONArray(body))
    }
  }

  override suspend fun searchConversations(
    session: AuthSession,
    query: String,
    includeArchived: Boolean,
    limit: Int,
    offset: Int,
  ): ChatRepoResult<List<Conversation>> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext ChatRepoResult.Failure(notConfiguredError())
    val payload =
      JSONObject()
        .put("p_query", query.trim().take(200))
        .put("p_include_archived", includeArchived)
        .put("p_limit", limit.coerceIn(1, 50))
        .put("p_offset", offset.coerceAtLeast(0))
        .toString()

    val request =
      authedRequest("${baseUrl()}/rest/v1/rpc/search_conversations", session)
        .header("Content-Type", "application/json")
        .post(payload.toRequestBody(jsonMediaType))
        .build()

    executeCall(request) { body ->
      parseConversationsArray(JSONArray(body))
    }
  }

  override suspend fun createConversation(
    session: AuthSession,
    conversation: Conversation,
  ): ChatRepoResult<Conversation> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext ChatRepoResult.Failure(notConfiguredError())
    if (!isValidUuid(conversation.id)) {
      return@withContext ChatRepoResult.Failure(
        ChatRepoError(ChatRepoErrorCode.INVALID_INPUT, "Invalid conversation identifier.")
      )
    }

    val safeTitle = conversation.title.trim().take(160).ifEmpty { "New chat" }
    val payload =
      JSONObject()
        .put("id", conversation.id)
        .put("user_id", session.userId)
        .put("title", safeTitle)
        .put("provider_id", providerToWire(conversation.lastProviderId) ?: JSONObject.NULL)
        .put("model_id", conversation.lastModelId?.take(120) ?: JSONObject.NULL)
        .put("is_archived", conversation.isArchived)
        .put("created_at", TimestampUtils.epochMsToIsoUtc(conversation.createdAtEpochMs))
        .put("updated_at", TimestampUtils.epochMsToIsoUtc(conversation.updatedAtEpochMs))
        .toString()

    val request =
      authedRequest("${baseUrl()}/rest/v1/conversations?on_conflict=id", session)
        .header("Content-Type", "application/json")
        .header("Prefer", "resolution=merge-duplicates,return=representation")
        .post(payload.toRequestBody(jsonMediaType))
        .build()

    executeCall(request) { body ->
      val arr = JSONArray(body)
      if (arr.length() == 0) {
        throw IOException("Conversation creation returned no row.")
      }
      parseConversationRow(arr.getJSONObject(0)).copy(
        messages = conversation.messages,
        messagesLoaded = true,
      )
    }
  }

  override suspend fun renameConversation(
    session: AuthSession,
    conversationId: String,
    title: String,
    expectedVersion: Int,
  ): ChatRepoResult<Conversation> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext ChatRepoResult.Failure(notConfiguredError())
    if (!isValidUuid(conversationId)) {
      return@withContext ChatRepoResult.Failure(
        ChatRepoError(ChatRepoErrorCode.INVALID_INPUT, "Invalid conversation identifier.")
      )
    }
    val safeTitle = title.trim().take(160)
    if (safeTitle.isEmpty()) {
      return@withContext ChatRepoResult.Failure(
        ChatRepoError(ChatRepoErrorCode.INVALID_INPUT, "Conversation title cannot be empty.")
      )
    }

    val payload = JSONObject().put("title", safeTitle).toString()
    val url =
      "${baseUrl()}/rest/v1/conversations" +
        "?id=eq.${enc(conversationId)}" +
        "&version=eq.$expectedVersion"

    val request =
      authedRequest(url, session)
        .header("Content-Type", "application/json")
        .header("Prefer", "return=representation")
        .patch(payload.toRequestBody(jsonMediaType))
        .build()

    when (val res = executeCall(request) { body -> JSONArray(body) }) {
      is ChatRepoResult.Success -> {
        if (res.data.length() == 0) {
          ChatRepoResult.Failure(
            ChatRepoError(
              ChatRepoErrorCode.CONFLICT,
              "This conversation was updated on another device. Refreshing latest version.",
            )
          )
        } else {
          ChatRepoResult.Success(parseConversationRow(res.data.getJSONObject(0)))
        }
      }
      is ChatRepoResult.Failure -> res
    }
  }

  override suspend fun setArchived(
    session: AuthSession,
    conversationId: String,
    archived: Boolean,
    expectedVersion: Int,
  ): ChatRepoResult<Conversation> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext ChatRepoResult.Failure(notConfiguredError())
    if (!isValidUuid(conversationId)) {
      return@withContext ChatRepoResult.Failure(
        ChatRepoError(ChatRepoErrorCode.INVALID_INPUT, "Invalid conversation identifier.")
      )
    }

    val payload =
      JSONObject()
        .put("is_archived", archived)
        .put("archived_at", if (archived) TimestampUtils.epochMsToIsoUtc(System.currentTimeMillis()) else JSONObject.NULL)
        .toString()

    val url =
      "${baseUrl()}/rest/v1/conversations" +
        "?id=eq.${enc(conversationId)}" +
        "&version=eq.$expectedVersion"

    val request =
      authedRequest(url, session)
        .header("Content-Type", "application/json")
        .header("Prefer", "return=representation")
        .patch(payload.toRequestBody(jsonMediaType))
        .build()

    when (val res = executeCall(request) { body -> JSONArray(body) }) {
      is ChatRepoResult.Success -> {
        if (res.data.length() == 0) {
          ChatRepoResult.Failure(
            ChatRepoError(
              ChatRepoErrorCode.CONFLICT,
              "Conversation changed on another device. Please try again after refresh.",
            )
          )
        } else {
          ChatRepoResult.Success(parseConversationRow(res.data.getJSONObject(0)))
        }
      }
      is ChatRepoResult.Failure -> res
    }
  }

  override suspend fun updateConversationModel(
    session: AuthSession,
    conversationId: String,
    providerId: AiProviderId,
    modelId: String,
  ): ChatRepoResult<Unit> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext ChatRepoResult.Failure(notConfiguredError())
    if (!isValidUuid(conversationId)) {
      return@withContext ChatRepoResult.Failure(
        ChatRepoError(ChatRepoErrorCode.INVALID_INPUT, "Invalid conversation identifier.")
      )
    }

    val payload =
      JSONObject()
        .put("provider_id", providerToWire(providerId))
        .put("model_id", modelId.take(120))
        .toString()

    val request =
      authedRequest("${baseUrl()}/rest/v1/conversations?id=eq.${enc(conversationId)}", session)
        .header("Content-Type", "application/json")
        .patch(payload.toRequestBody(jsonMediaType))
        .build()

    executeCall(request) { Unit }
  }

  override suspend fun deleteConversation(
    session: AuthSession,
    conversationId: String,
  ): ChatRepoResult<Unit> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext ChatRepoResult.Failure(notConfiguredError())
    if (!isValidUuid(conversationId)) {
      return@withContext ChatRepoResult.Failure(
        ChatRepoError(ChatRepoErrorCode.INVALID_INPUT, "Invalid conversation identifier.")
      )
    }

    val request =
      authedRequest("${baseUrl()}/rest/v1/conversations?id=eq.${enc(conversationId)}", session)
        .delete()
        .build()

    executeCall(request) { Unit }
  }

  override suspend fun fetchMessages(
    session: AuthSession,
    conversationId: String,
    limit: Int,
    beforeEpochMs: Long?,
  ): ChatRepoResult<MessagesPage> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext ChatRepoResult.Failure(notConfiguredError())
    if (!isValidUuid(conversationId)) {
      return@withContext ChatRepoResult.Failure(
        ChatRepoError(ChatRepoErrorCode.INVALID_INPUT, "Invalid conversation identifier.")
      )
    }

    val safeLimit = limit.coerceIn(1, 100)
    val beforeFilter =
      if (beforeEpochMs != null) {
        "&created_at=lt.${enc(TimestampUtils.epochMsToIsoUtc(beforeEpochMs))}"
      } else {
        ""
      }

    val url =
      "${baseUrl()}/rest/v1/messages" +
        "?select=$MESSAGE_COLUMNS" +
        "&conversation_id=eq.${enc(conversationId)}" +
        beforeFilter +
        "&order=created_at.desc" +
        "&limit=${safeLimit + 1}"

    val request = authedRequest(url, session).get().build()
    executeCall(request) { body ->
      parseMessagesPage(JSONArray(body), safeLimit)
    }
  }

  override suspend fun upsertMessage(
    session: AuthSession,
    message: ChatMessage,
  ): ChatRepoResult<ChatMessage> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext ChatRepoResult.Failure(notConfiguredError())
    if (!isValidUuid(message.conversationId) || !isValidUuid(message.id)) {
      return@withContext ChatRepoResult.Failure(
        ChatRepoError(ChatRepoErrorCode.INVALID_INPUT, "Invalid message or conversation identifier.")
      )
    }

    val metadata = JSONObject().put("timestamp_label", message.timestampLabel)
    message.error?.let { err ->
      metadata.put("error_code", err.code.name)
      metadata.put("error_message", SecretRedactor.redact(err.userMessage).take(400))
    }

    val payload =
      JSONObject()
        .put("id", message.id)
        .put("conversation_id", message.conversationId)
        .put("user_id", session.userId)
        .put("client_message_id", message.id)
        .put("role", if (message.role == MessageRole.USER) "user" else "assistant")
        .put("content", message.content.take(100_000))
        .put("provider_id", providerToWire(message.providerId) ?: JSONObject.NULL)
        .put("model_id", message.modelId?.take(120) ?: JSONObject.NULL)
        .put("status", message.status.name.lowercase())
        .put("notice", message.notice?.take(500) ?: JSONObject.NULL)
        .put("metadata", metadata)
        .put("created_at", TimestampUtils.epochMsToIsoUtc(message.createdAtEpochMs))
        .toString()

    val url = "${baseUrl()}/rest/v1/messages?on_conflict=conversation_id,client_message_id"
    val request =
      authedRequest(url, session)
        .header("Content-Type", "application/json")
        .header("Prefer", "resolution=merge-duplicates,return=representation")
        .post(payload.toRequestBody(jsonMediaType))
        .build()

    executeCall(request) { body ->
      val arr = JSONArray(body)
      if (arr.length() == 0) {
        message
      } else {
        parseMessageRow(arr.getJSONObject(0))
      }
    }
  }

  override suspend fun deleteMessagesAfter(
    session: AuthSession,
    conversationId: String,
    afterEpochMsInclusive: Long,
  ): ChatRepoResult<Unit> = withContext(Dispatchers.IO) {
    if (!isConfigured()) return@withContext ChatRepoResult.Failure(notConfiguredError())
    if (!isValidUuid(conversationId)) {
      return@withContext ChatRepoResult.Failure(
        ChatRepoError(ChatRepoErrorCode.INVALID_INPUT, "Invalid conversation identifier.")
      )
    }

    val url =
      "${baseUrl()}/rest/v1/messages" +
        "?conversation_id=eq.${enc(conversationId)}" +
        "&created_at=gte.${enc(TimestampUtils.epochMsToIsoUtc(afterEpochMsInclusive))}"

    val request = authedRequest(url, session).delete().build()
    executeCall(request) { Unit }
  }

  override fun subscribeRealtime(
    session: AuthSession,
    onEvent: (RealtimeSyncEvent) -> Unit,
  ): AutoCloseable? {
    if (!isConfigured()) return null
    val wsUrl = buildRealtimeWsUrl(baseUrl(), anonKey()) ?: return null
    val refCounter = AtomicInteger(1)
    val scheduler = Executors.newSingleThreadScheduledExecutor()
    var heartbeatTask: ScheduledFuture<*>? = null

    val request = Request.Builder().url(wsUrl).build()
    val socket =
      client.newWebSocket(
        request,
        object : WebSocketListener() {
          override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send(buildJoinPayload(refCounter.getAndIncrement(), "conversations", session))
            webSocket.send(buildJoinPayload(refCounter.getAndIncrement(), "messages", session))
            heartbeatTask =
              scheduler.scheduleAtFixedRate(
                {
                  val hb =
                    JSONObject()
                      .put("topic", "phoenix")
                      .put("event", "heartbeat")
                      .put("payload", JSONObject())
                      .put("ref", refCounter.getAndIncrement().toString())
                      .toString()
                  runCatching { webSocket.send(hb) }
                },
                25,
                25,
                TimeUnit.SECONDS,
              )
          }

          override fun onMessage(webSocket: WebSocket, text: String) {
            parseRealtimeEvent(text)?.let(onEvent)
          }

          override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            heartbeatTask?.cancel(false)
          }

          override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            heartbeatTask?.cancel(false)
          }
        },
      )

    return AutoCloseable {
      heartbeatTask?.cancel(false)
      scheduler.shutdownNow()
      runCatching { socket.close(1000, "Session ended") }
    }
  }

  private fun authedRequest(url: String, session: AuthSession): Request.Builder =
    Request.Builder()
      .url(url)
      .header("apikey", anonKey())
      .header("Authorization", "Bearer ${session.accessToken}")

  private fun <T> executeCall(request: Request, parser: (String) -> T): ChatRepoResult<T> {
    return try {
      client.newCall(request).execute().use { res ->
        val body = res.body?.string().orEmpty()
        if (!res.isSuccessful) {
          return ChatRepoResult.Failure(mapHttpError(res.code, SecretRedactor.redact(body)))
        }
        ChatRepoResult.Success(parser(body))
      }
    } catch (_: IOException) {
      ChatRepoResult.Failure(
        ChatRepoError(ChatRepoErrorCode.NETWORK_ERROR, "Network error while syncing chat history.")
      )
    } catch (e: Exception) {
      ChatRepoResult.Failure(
        ChatRepoError(
          ChatRepoErrorCode.SERVER_ERROR,
          SecretRedactor.redact(e.message).ifBlank { "Unable to sync chat history." },
        )
      )
    }
  }

  internal fun mapHttpError(statusCode: Int, safeBody: String): ChatRepoError {
    val lower = safeBody.lowercase()
    return when {
      statusCode == 401 ->
        ChatRepoError(ChatRepoErrorCode.UNAUTHORIZED, "Your session expired. Sign in again to sync chats.")
      statusCode == 403 ->
        ChatRepoError(ChatRepoErrorCode.UNAUTHORIZED, "You do not have permission to access this conversation.")
      statusCode == 404 ->
        ChatRepoError(ChatRepoErrorCode.NOT_FOUND, "Conversation was not found.")
      statusCode == 409 ->
        ChatRepoError(ChatRepoErrorCode.CONFLICT, "Conversation changed on another device. Refreshing.")
      statusCode == 400 || statusCode == 422 || "check constraint" in lower ->
        ChatRepoError(ChatRepoErrorCode.INVALID_INPUT, "Invalid conversation or message data.")
      else ->
        ChatRepoError(ChatRepoErrorCode.SERVER_ERROR, "Sync failed (HTTP $statusCode).")
    }
  }

  companion object {
    private const val CONVERSATION_COLUMNS =
      "id,user_id,title,provider_id,model_id,is_archived,archived_at,version,created_at,updated_at"
    private const val MESSAGE_COLUMNS =
      "id,conversation_id,client_message_id,role,content,provider_id,model_id,status,notice,metadata,created_at,updated_at"

    private val UUID_REGEX =
      Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

    fun isValidUuid(raw: String): Boolean = UUID_REGEX.matches(raw.trim())

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun providerToWire(provider: AiProviderId?): String? =
      when (provider) {
        AiProviderId.GEMINI -> "gemini"
        AiProviderId.OPENAI -> "openai"
        AiProviderId.ANTHROPIC -> "anthropic"
        null -> null
      }

    internal fun parseProviderId(raw: String?): AiProviderId? =
      when (raw?.trim()?.lowercase()) {
        "gemini" -> AiProviderId.GEMINI
        "openai" -> AiProviderId.OPENAI
        "anthropic" -> AiProviderId.ANTHROPIC
        else -> null
      }

    internal fun parseMessageStatus(raw: String?): MessageStatus =
      when (raw?.trim()?.lowercase()) {
        "loading" -> MessageStatus.LOADING
        "streaming" -> MessageStatus.STREAMING
        "stopped" -> MessageStatus.STOPPED
        "error" -> MessageStatus.ERROR
        else -> MessageStatus.COMPLETE
      }

    internal fun parseConversationsArray(arr: JSONArray): List<Conversation> {
      val list = ArrayList<Conversation>(arr.length())
      for (i in 0 until arr.length()) {
        list.add(parseConversationRow(arr.getJSONObject(i)))
      }
      return list
    }

    internal fun parseConversationRow(
      json: JSONObject,
      nowEpochMs: Long = System.currentTimeMillis(),
    ): Conversation {
      val createdMs = TimestampUtils.parseIsoToEpochMs(json.optString("created_at", ""), nowEpochMs)
      val updatedMs = TimestampUtils.parseIsoToEpochMs(json.optString("updated_at", ""), createdMs)
      val archivedAtRaw = json.optString("archived_at", "").takeIf { it.isNotBlank() && it != "null" }
      val archivedAtMs = archivedAtRaw?.let { TimestampUtils.parseIsoToEpochMs(it, updatedMs) }
      val provider = parseProviderId(json.optString("provider_id", "").takeIf { it != "null" })
      val modelId = json.optString("model_id", "").takeIf { it.isNotBlank() && it != "null" }
      val isArchived = json.optBoolean("is_archived", false)

      return Conversation(
        id = json.optString("id", ""),
        title = json.optString("title", "New chat"),
        group = TimestampUtils.groupForTimestamp(updatedMs, nowEpochMs),
        messages = emptyList(),
        createdAtEpochMs = createdMs,
        updatedAtEpochMs = updatedMs,
        lastProviderId = provider,
        lastModelId = modelId,
        isArchived = isArchived,
        archivedAtEpochMs = archivedAtMs,
        version = json.optInt("version", 1).coerceAtLeast(1),
        messagesLoaded = false,
        hasMoreMessages = false,
      )
    }

    internal fun parseMessagesPage(arr: JSONArray, requestedLimit: Int): MessagesPage {
      val hasMore = arr.length() > requestedLimit
      val count = minOf(arr.length(), requestedLimit)
      val parsed = ArrayList<ChatMessage>(count)
      for (i in 0 until count) {
        parsed.add(parseMessageRow(arr.getJSONObject(i)))
      }
      // API returns newest-first for pagination; reverse to chronological order for chat UI.
      parsed.reverse()
      return MessagesPage(messages = parsed, hasMore = hasMore)
    }

    internal fun parseMessageRow(json: JSONObject): ChatMessage {
      val createdMs = TimestampUtils.parseIsoToEpochMs(json.optString("created_at", ""))
      val meta = json.optJSONObject("metadata")
      val label =
        meta?.optString("timestamp_label", "")?.takeIf { it.isNotBlank() }
          ?: TimestampUtils.formatMessageTime(createdMs)
      val role =
        if (json.optString("role", "user").equals("assistant", ignoreCase = true)) {
          MessageRole.ASSISTANT
        } else {
          MessageRole.USER
        }
      val id =
        json.optString("client_message_id", "")
          .ifBlank { json.optString("id", "") }
      val provider = parseProviderId(json.optString("provider_id", "").takeIf { it != "null" })
      val modelId = json.optString("model_id", "").takeIf { it.isNotBlank() && it != "null" }
      val notice = json.optString("notice", "").takeIf { it.isNotBlank() && it != "null" }

      return ChatMessage(
        id = id,
        conversationId = json.optString("conversation_id", ""),
        role = role,
        content = json.optString("content", ""),
        createdAtEpochMs = createdMs,
        timestampLabel = label,
        providerId = provider,
        modelId = modelId,
        status = parseMessageStatus(json.optString("status", "complete")),
        notice = notice,
      )
    }

    internal fun buildRealtimeWsUrl(httpBaseUrl: String, anonKey: String): String? {
      val uri = runCatching { URI(httpBaseUrl) }.getOrNull() ?: return null
      val host = uri.host ?: return null
      val wsScheme = if (uri.scheme.equals("https", ignoreCase = true)) "wss" else "ws"
      val portPart = if (uri.port > 0) ":${uri.port}" else ""
      return "$wsScheme://$host$portPart/realtime/v1/websocket?apikey=${enc(anonKey)}&vsn=1.0.0"
    }

    private fun buildJoinPayload(ref: Int, table: String, session: AuthSession): String {
      val filter =
        JSONObject()
          .put("event", "*")
          .put("schema", "public")
          .put("table", table)
          .put("filter", "user_id=eq.${session.userId}")
      val config =
        JSONObject()
          .put("postgres_changes", JSONArray().put(filter))
      return JSONObject()
        .put("topic", "realtime:public:$table")
        .put("event", "phx_join")
        .put("payload", JSONObject().put("config", config).put("access_token", session.accessToken))
        .put("ref", ref.toString())
        .toString()
    }

    internal fun parseRealtimeEvent(rawJson: String): RealtimeSyncEvent? {
      return runCatching {
        val obj = JSONObject(rawJson)
        if (obj.optString("event") != "postgres_changes") return null
        val payload = obj.optJSONObject("payload") ?: return null
        val data = payload.optJSONObject("data") ?: return null
        val table = data.optString("table")
        val record = data.optJSONObject("record")
        val oldRecord = data.optJSONObject("old_record")
        when (table) {
          "conversations" -> {
            val id = record?.optString("id").orEmpty().ifBlank { oldRecord?.optString("id").orEmpty() }
            if (id.isNotBlank()) RealtimeSyncEvent.ConversationChanged(id) else null
          }
          "messages" -> {
            val convoId =
              record?.optString("conversation_id").orEmpty()
                .ifBlank { oldRecord?.optString("conversation_id").orEmpty() }
            if (convoId.isNotBlank()) RealtimeSyncEvent.MessageChanged(convoId) else null
          }
          else -> null
        }
      }.getOrNull()
    }

    fun defaultHttpClient(): OkHttpClient =
      OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
  }
}
