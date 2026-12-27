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

private const val TAG = "OpenAiResponsesAdapter"
private const val OPENAI_RESPONSES_URL = "https://api.openai.com/v1/responses"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

/**
 * Official OpenAI Responses API adapter (/v1/responses) with SSE streaming.
 * Reads OPENAI_API_KEY solely via the injected provider function (from BuildConfig/Secrets).
 */
class OpenAiResponsesAdapter(
  private val apiKeyProvider: () -> String,
  private val endpointUrl: String = OPENAI_RESPONSES_URL,
  private val client: OkHttpClient = defaultHttpClient(),
) : AiProviderAdapter {
  override val providerId: AiProviderId = AiProviderId.OPENAI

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
                "OpenAI is not configured yet. Add OPENAI_API_KEY in AI Studio Secrets or connect a server-side gateway.",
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
        .header("Authorization", "Bearer $apiKey")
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
          val msg = SecretRedactor.redact(e.message)
          Log.e(TAG, "OpenAI request failed: $msg")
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
                      "OpenAI timed out while responding. Please retry."
                    } else {
                      "Network error while contacting OpenAI. Check your connection and retry."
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
                      userMessage = "OpenAI returned an empty stream.",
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
                    if (data == "[DONE]") break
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
                        userMessage = "OpenAI returned an empty response.",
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
                Log.e(TAG, "OpenAI stream interrupted: ${SecretRedactor.redact(e.message)}")
                trySend(
                  AiStreamEvent.Failed(
                    requestId = request.requestId,
                    partialText = accumulated.toString(),
                    error =
                      AiError(
                        code = AiErrorCode.STREAM_INTERRUPTED,
                        providerId = providerId,
                        modelId = request.model.modelId,
                        userMessage = "The OpenAI response stream was interrupted. Please retry.",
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
          userMessage = "OpenAI credentials are invalid or unauthorized. Verify OPENAI_API_KEY.",
          canRetry = false,
        )
      404 ->
        AiError(
          code = AiErrorCode.INVALID_MODEL,
          providerId = providerId,
          modelId = modelId,
          userMessage = "Model '$modelId' was not found on OpenAI.",
          canRetry = false,
        )
      429 ->
        AiError(
          code = AiErrorCode.RATE_LIMITED,
          providerId = providerId,
          modelId = modelId,
          userMessage = "OpenAI rate limit reached. Please pause briefly or try another model.",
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
              "OpenAI rejected the request format. Please check your prompt and retry."
            },
          canRetry = false,
        )
      }
      502, 503, 504 ->
        AiError(
          code = AiErrorCode.MODEL_UNAVAILABLE,
          providerId = providerId,
          modelId = modelId,
          userMessage = "OpenAI is temporarily unavailable. Please retry or pick another model.",
        )
      else ->
        AiError(
          code = AiErrorCode.PROVIDER_ERROR,
          providerId = providerId,
          modelId = modelId,
          userMessage = "OpenAI returned HTTP $statusCode.",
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
      val inputArray = JSONArray()
      request.messages.forEach { msg ->
        if (msg.content.isNotBlank()) {
          val textType = if (msg.role == GatewayRole.ASSISTANT) "output_text" else "input_text"
          inputArray.put(
            JSONObject()
              .put("role", msg.role.wireName)
              .put(
                "content",
                JSONArray().put(
                  JSONObject().put("type", textType).put("text", msg.content)
                ),
              )
          )
        }
      }
      return JSONObject()
        .put("model", request.model.modelId)
        .put("instructions", request.systemInstruction)
        .put("input", inputArray)
        .put("max_output_tokens", request.maxOutputTokens)
        .put("stream", true)
    }

    internal fun parseSseEvent(eventName: String, rawJson: String): ParsedSse {
      val json = runCatching { JSONObject(rawJson) }.getOrNull() ?: return ParsedSse.Ignore
      val type = json.optString("type", eventName)
      return when (type) {
        "response.output_text.delta" -> {
          val delta = json.optString("delta", "")
          if (delta.isNotEmpty()) ParsedSse.Delta(delta) else ParsedSse.Ignore
        }
        "response.completed" -> ParsedSse.Done
        "response.failed", "error" -> {
          val errorObj = json.optJSONObject("error") ?: json.optJSONObject("response")?.optJSONObject("error")
          val message =
            errorObj?.optString("message")
              ?.takeIf { it.isNotBlank() }
              ?: json.optString("message", "OpenAI returned an error.")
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
