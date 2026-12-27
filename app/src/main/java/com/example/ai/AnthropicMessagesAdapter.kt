package com.example.ai

import android.util.Log
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "AnthropicMessagesAdapter"
private const val ANTHROPIC_MESSAGES_URL = "https://api.anthropic.com/v1/messages"
private const val ANTHROPIC_VERSION = "2023-06-01"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

/**
 * Official Anthropic Messages API adapter (/v1/messages) with SSE streaming.
 * Reads ANTHROPIC_API_KEY solely via the injected provider function (from BuildConfig/Secrets).
 */
class AnthropicMessagesAdapter(
  private val apiKeyProvider: () -> String,
  private val endpointUrl: String = ANTHROPIC_MESSAGES_URL,
  private val client: OkHttpClient = defaultHttpClient(),
) : AiProviderAdapter {
  override val providerId: AiProviderId = AiProviderId.ANTHROPIC

  override fun isConfigured(): Boolean = SecretRedactor.isConfiguredApiKey(apiKeyProvider())

  override fun stream(request: GatewayRequest): Flow<AiStreamEvent> = callbackFlow {
    val apiKey = apiKeyProvider().trim()
    if (!SecretRedactor.isConfiguredApiKey(apiKey)) {
      trySend(
        AiStreamEvent.Failed(
          requestId = request.requestId,
          error =
            AiError(
              code = AiErrorCode.MODEL_NOT_CONFIGURED,
              providerId = providerId,
              modelId = request.model.modelId,
              userMessage =
                "Anthropic Claude is not configured yet. Add ANTHROPIC_API_KEY in AI Studio Secrets or connect a server-side gateway.",
              canRetry = false,
            ),
        )
      )
      close()
      return@callbackFlow
    }

    val payload = buildRequestPayload(request).toString()
    val httpRequest =
      Request.Builder()
        .url(endpointUrl)
        .header("x-api-key", apiKey)
        .header("anthropic-version", ANTHROPIC_VERSION)
        .header("Accept", "text/event-stream")
        .header("Content-Type", "application/json")
        .post(payload.toRequestBody(JSON_MEDIA_TYPE))
        .build()

    val call = client.newCall(httpRequest)
    val accumulated = StringBuilder()

    trySend(
      AiStreamEvent.Started(
        requestId = request.requestId,
        providerId = providerId,
        modelId = request.model.modelId,
      )
    )

    call.enqueue(
      object : Callback {
        override fun onFailure(call: Call, e: IOException) {
          if (call.isCanceled()) {
            close()
            return
          }
          Log.e(TAG, "Anthropic request failed: ${SecretRedactor.redact(e.message)}")
          val code =
            if (e.message?.contains("timeout", ignoreCase = true) == true) AiErrorCode.TIMEOUT
            else AiErrorCode.NETWORK_ERROR
          trySend(
            AiStreamEvent.Failed(
              requestId = request.requestId,
              partialText = accumulated.toString(),
              error =
                AiError(
                  code = code,
                  providerId = providerId,
                  modelId = request.model.modelId,
                  userMessage =
                    if (code == AiErrorCode.TIMEOUT) {
                      "Anthropic Claude timed out while responding. Please retry."
                    } else {
                      "Network error while contacting Anthropic Claude. Check your connection and retry."
                    },
                ),
            )
          )
          close()
        }

        override fun onResponse(call: Call, response: Response) {
          response.use { res ->
            if (!res.isSuccessful) {
              val body = SecretRedactor.redact(res.body?.string().orEmpty())
              trySend(
                AiStreamEvent.Failed(
                  requestId = request.requestId,
                  error = mapHttpError(res.code, body, request.model.modelId),
                )
              )
              close()
              return
            }

            val source = res.body?.source()
            if (source == null) {
              trySend(
                AiStreamEvent.Failed(
                  requestId = request.requestId,
                  error =
                    AiError(
                      code = AiErrorCode.EMPTY_RESPONSE,
                      providerId = providerId,
                      modelId = request.model.modelId,
                      userMessage = "Anthropic Claude returned an empty stream.",
                    ),
                )
              )
              close()
              return
            }

            try {
              var currentEvent = ""
              while (!source.exhausted() && !call.isCanceled()) {
                val line = source.readUtf8Line() ?: break
                when {
                  line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                  line.startsWith("data:") -> {
                    val data = line.removePrefix("data:").trim()
                    when (val parsed = parseSseEvent(currentEvent, data)) {
                      is ParsedSse.Delta -> {
                        accumulated.append(parsed.text)
                        trySend(AiStreamEvent.Delta(request.requestId, parsed.text))
                      }
                      is ParsedSse.Error -> {
                        trySend(
                          AiStreamEvent.Failed(
                            requestId = request.requestId,
                            partialText = accumulated.toString(),
                            error =
                              AiError(
                                code = AiErrorCode.PROVIDER_ERROR,
                                providerId = providerId,
                                modelId = request.model.modelId,
                                userMessage = SecretRedactor.redact(parsed.message),
                              ),
                          )
                        )
                        close()
                        return
                      }
                      ParsedSse.Done,
                      ParsedSse.Ignore -> Unit
                    }
                  }
                }
              }

              if (call.isCanceled()) {
                close()
                return
              }

              val text = accumulated.toString()
              if (text.isBlank()) {
                trySend(
                  AiStreamEvent.Failed(
                    requestId = request.requestId,
                    error =
                      AiError(
                        code = AiErrorCode.EMPTY_RESPONSE,
                        providerId = providerId,
                        modelId = request.model.modelId,
                        userMessage = "Anthropic Claude returned an empty response.",
                      ),
                  )
                )
              } else {
                trySend(
                  AiStreamEvent.Completed(
                    requestId = request.requestId,
                    fullText = text,
                    effectiveModelId = request.model.modelId,
                  )
                )
              }
            } catch (e: CancellationException) {
              throw e
            } catch (e: Exception) {
              if (!call.isCanceled()) {
                Log.e(TAG, "Anthropic stream interrupted: ${SecretRedactor.redact(e.message)}")
                trySend(
                  AiStreamEvent.Failed(
                    requestId = request.requestId,
                    partialText = accumulated.toString(),
                    error =
                      AiError(
                        code = AiErrorCode.STREAM_INTERRUPTED,
                        providerId = providerId,
                        modelId = request.model.modelId,
                        userMessage = "The Anthropic response stream was interrupted. Please retry.",
                      ),
                  )
                )
              }
            } finally {
              close()
            }
          }
        }
      }
    )

    awaitClose { call.cancel() }
  }.flowOn(Dispatchers.IO)

  internal fun mapHttpError(statusCode: Int, rawBody: String, modelId: String): AiError {
    val bodyLower = rawBody.lowercase()
    return when (statusCode) {
      401, 403 ->
        AiError(
          code = AiErrorCode.INVALID_CREDENTIALS,
          providerId = providerId,
          modelId = modelId,
          userMessage =
            "Anthropic credentials are invalid or unauthorized. Verify ANTHROPIC_API_KEY.",
          canRetry = false,
        )
      404 ->
        AiError(
          code = AiErrorCode.INVALID_MODEL,
          providerId = providerId,
          modelId = modelId,
          userMessage = "Model '$modelId' was not found on Anthropic.",
          canRetry = false,
        )
      429 ->
        AiError(
          code = AiErrorCode.RATE_LIMITED,
          providerId = providerId,
          modelId = modelId,
          userMessage = "Anthropic rate limit reached. Please pause briefly or try another model.",
        )
      400 -> {
        val isContext = "context" in bodyLower || "token" in bodyLower
        AiError(
          code =
            if (isContext) AiErrorCode.CONTEXT_LENGTH_EXCEEDED else AiErrorCode.INVALID_INPUT,
          providerId = providerId,
          modelId = modelId,
          userMessage =
            if (isContext) {
              "Conversation exceeds the context limit for $modelId. Start a new chat or shorten your prompt."
            } else {
              "Anthropic rejected the request format. Please check your prompt and retry."
            },
          canRetry = false,
        )
      }
      502, 503, 504, 529 ->
        AiError(
          code = AiErrorCode.MODEL_UNAVAILABLE,
          providerId = providerId,
          modelId = modelId,
          userMessage = "Anthropic Claude is temporarily overloaded. Please retry or try another model.",
        )
      else ->
        AiError(
          code = AiErrorCode.PROVIDER_ERROR,
          providerId = providerId,
          modelId = modelId,
          userMessage = "Anthropic returned HTTP $statusCode.",
        )
    }
  }

  companion object {
    internal sealed interface ParsedSse {
      data class Delta(val text: String) : ParsedSse
      data class Error(val message: String) : ParsedSse
      data object Done : ParsedSse
      data object Ignore : ParsedSse
    }

    internal fun buildRequestPayload(request: GatewayRequest): JSONObject {
      val messagesArray = JSONArray()
      request.messages.forEach { msg ->
        if (msg.content.isNotBlank() && msg.role != GatewayRole.SYSTEM) {
          messagesArray.put(
            JSONObject()
              .put("role", msg.role.wireName)
              .put("content", msg.content)
          )
        }
      }
      return JSONObject()
        .put("model", request.model.modelId)
        .put("system", request.systemInstruction)
        .put("messages", messagesArray)
        .put("max_tokens", request.maxOutputTokens)
        .put("stream", true)
    }

    internal fun parseSseEvent(eventName: String, rawJson: String): ParsedSse {
      val json = runCatching { JSONObject(rawJson) }.getOrNull() ?: return ParsedSse.Ignore
      val type = json.optString("type", eventName)
      return when (type) {
        "content_block_delta" -> {
          val deltaObj = json.optJSONObject("delta")
          val deltaText =
            if (deltaObj?.optString("type") == "text_delta") deltaObj.optString("text", "") else ""
          if (deltaText.isNotEmpty()) ParsedSse.Delta(deltaText) else ParsedSse.Ignore
        }
        "message_stop" -> ParsedSse.Done
        "error" -> {
          val message =
            json.optJSONObject("error")?.optString("message")
              ?.takeIf { it.isNotBlank() }
              ?: json.optString("message", "Anthropic returned an error.")
          ParsedSse.Error(message)
        }
        else -> ParsedSse.Ignore
      }
    }

    fun defaultHttpClient(): OkHttpClient =
      OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
  }
}
