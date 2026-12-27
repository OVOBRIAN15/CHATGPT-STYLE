package com.example.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiFirebaseAdapter"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES =
  listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
  )

/**
 * Google Gemini provider adapter powered by Firebase AI Logic + App Check.
 * Uses keyless backend attestation (no GEMINI_API_KEY required on client).
 */
class GeminiFirebaseAdapter : AiProviderAdapter {
  override val providerId: AiProviderId = AiProviderId.GEMINI

  private val hydrogenModel by lazy {
    createModel(
      modelName = ModelRegistry.GEMINI_HYDROGEN,
      level = ThinkingLevel.LOW,
      maxTokens = 4_096,
      systemInstructionText = GatewayRequest.DEFAULT_SYSTEM_INSTRUCTION,
    )
  }

  private val flash38Model by lazy {
    createModel(
      modelName = ModelRegistry.GEMINI_FLASH_38,
      level = ThinkingLevel.LOW,
      maxTokens = 4_096,
      systemInstructionText = GatewayRequest.DEFAULT_SYSTEM_INSTRUCTION,
    )
  }

  private val flashLiteModel by lazy {
    createModel(
      modelName = ModelRegistry.GEMINI_FLASH_LITE,
      level = ThinkingLevel.MINIMAL,
      maxTokens = 2_048,
      systemInstructionText = GatewayRequest.DEFAULT_SYSTEM_INSTRUCTION,
    )
  }

  private val fallbackFlashLiteModel by lazy {
    createModel(
      modelName = ModelRegistry.GEMINI_FLASH_LITE,
      level = ThinkingLevel.MINIMAL,
      maxTokens = 4_096,
      systemInstructionText = GatewayRequest.DEFAULT_SYSTEM_INSTRUCTION,
    )
  }

  override fun isConfigured(): Boolean = true

  private fun createModel(
    modelName: String,
    level: ThinkingLevel,
    maxTokens: Int,
    systemInstructionText: String,
  ): GenerativeModel =
    Firebase.ai.generativeModel(
      modelName = modelName,
      generationConfig =
        generationConfig {
          maxOutputTokens = maxTokens
          thinkingConfig = thinkingConfig { thinkingLevel = level }
        },
      systemInstruction = content { text(systemInstructionText) },
    )

  private fun resolveModel(modelId: String): GenerativeModel =
    when (modelId) {
      ModelRegistry.GEMINI_HYDROGEN -> hydrogenModel
      ModelRegistry.GEMINI_FLASH_38 -> flash38Model
      ModelRegistry.GEMINI_FLASH_LITE -> flashLiteModel
      else -> hydrogenModel
    }

  private fun isTransientFailure(e: Exception): Boolean {
    if (e is RequestTimeoutException || e is QuotaExceededException) {
      return true
    }
    if (e is ServerException) {
      val message = e.message.orEmpty().lowercase()
      if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
        return false
      }
      return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
        TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
    }
    return false
  }

  override fun stream(request: GatewayRequest): Flow<AiStreamEvent> = flow {
    val primaryId = request.model.modelId
    val primary = resolveModel(primaryId)
    val canFallback = primaryId != ModelRegistry.GEMINI_FLASH_LITE
    val historyMessages = request.messages.dropLast(1)
    val latestUserMessage = request.messages.lastOrNull()?.content.orEmpty()

    if (latestUserMessage.isBlank()) {
      emit(
        AiStreamEvent.Failed(
          requestId = request.requestId,
          error =
            AiError(
              code = AiErrorCode.INVALID_INPUT,
              providerId = providerId,
              modelId = primaryId,
              userMessage = "Please enter a message before sending.",
              canRetry = false,
            ),
        )
      )
      return@flow
    }

    val historyContent: List<Content> =
      historyMessages
        .filter { it.content.isNotBlank() }
        .map { msg ->
          val role = if (msg.role == GatewayRole.ASSISTANT) "model" else "user"
          content(role) { text(msg.content) }
        }

    var effectiveModelId = primaryId
    val accumulated = StringBuilder()

    try {
      emit(
        AiStreamEvent.Started(
          requestId = request.requestId,
          providerId = providerId,
          modelId = primaryId,
          effectiveModelId = effectiveModelId,
        )
      )

      var usedFallback = false
      try {
        withTimeout(PRIMARY_TIMEOUT_MS) {
          val chat = primary.startChat(history = historyContent)
          chat.sendMessageStream(latestUserMessage).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
              accumulated.append(delta)
              emit(AiStreamEvent.Delta(request.requestId, delta))
            }
          }
        }
      } catch (e: TimeoutCancellationException) {
        currentCoroutineContext().ensureActive()
        if (!canFallback || accumulated.isNotEmpty()) throw e
        Log.w(TAG, "Primary Gemini model timed out after ${PRIMARY_TIMEOUT_MS}ms; trying fallback")
        usedFallback = true
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (!canFallback || accumulated.isNotEmpty() || !isTransientFailure(e)) throw e
        Log.w(TAG, "Primary Gemini model hit transient failure; trying fallback: ${SecretRedactor.redact(e.message)}")
        usedFallback = true
      }

      if (usedFallback) {
        effectiveModelId = ModelRegistry.GEMINI_FLASH_LITE
        emit(
          AiStreamEvent.Notice(
            requestId = request.requestId,
            message =
              "Primary Gemini model was temporarily busy; continuing with Gemini 3.5 Flash-Lite.",
          )
        )
        withTimeout(FALLBACK_TIMEOUT_MS) {
          val chat = fallbackFlashLiteModel.startChat(history = historyContent)
          chat.sendMessageStream(latestUserMessage).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
              accumulated.append(delta)
              emit(AiStreamEvent.Delta(request.requestId, delta))
            }
          }
        }
      }

      val fullText = accumulated.toString()
      if (fullText.isBlank()) {
        emit(
          AiStreamEvent.Failed(
            requestId = request.requestId,
            error =
              AiError(
                code = AiErrorCode.EMPTY_RESPONSE,
                providerId = providerId,
                modelId = effectiveModelId,
                userMessage = "The model returned an empty response. Please try again.",
              ),
          )
        )
      } else {
        emit(
          AiStreamEvent.Completed(
            requestId = request.requestId,
            fullText = fullText,
            effectiveModelId = effectiveModelId,
          )
        )
      }
    } catch (e: TimeoutCancellationException) {
      Log.e(TAG, "Gemini streaming timed out", e)
      emit(
        AiStreamEvent.Failed(
          requestId = request.requestId,
          partialText = accumulated.toString(),
          error =
            AiError(
              code = AiErrorCode.TIMEOUT,
              providerId = providerId,
              modelId = effectiveModelId,
              userMessage = "The request timed out. Please retry in a moment.",
            ),
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      val safeMessage = SecretRedactor.redact(e.message)
      Log.e(TAG, "Gemini streaming failed: $safeMessage")
      emit(
        AiStreamEvent.Failed(
          requestId = request.requestId,
          partialText = accumulated.toString(),
          error = mapGeminiException(e, effectiveModelId),
        )
      )
    }
  }

  private fun mapGeminiException(e: Exception, modelId: String): AiError {
    val raw = SecretRedactor.redact(e.message).lowercase()
    return when {
      e is QuotaExceededException || "quota" in raw || "429" in raw || "rate limit" in raw ->
        AiError(
          code = AiErrorCode.RATE_LIMITED,
          providerId = providerId,
          modelId = modelId,
          userMessage =
            "Google Gemini is temporarily rate-limited. Please wait briefly and try again.",
        )
      "app check" in raw || "403" in raw ->
        AiError(
          code = AiErrorCode.APP_CHECK_FAILED,
          providerId = providerId,
          modelId = modelId,
          userMessage =
            "App verification failed for Firebase AI Logic. Ensure App Check is configured for this build.",
          canRetry = false,
        )
      "context" in raw || "token" in raw && "limit" in raw ->
        AiError(
          code = AiErrorCode.CONTEXT_LENGTH_EXCEEDED,
          providerId = providerId,
          modelId = modelId,
          userMessage =
            "This conversation is too long for the selected model context window. Start a new chat or shorten your prompt.",
          canRetry = false,
        )
      "network" in raw || "unable to resolve host" in raw || "connect" in raw ->
        AiError(
          code = AiErrorCode.NETWORK_ERROR,
          providerId = providerId,
          modelId = modelId,
          userMessage = "Network error while contacting Google Gemini. Check your connection and retry.",
        )
      "503" in raw || "overloaded" in raw || "unavailable" in raw ->
        AiError(
          code = AiErrorCode.MODEL_UNAVAILABLE,
          providerId = providerId,
          modelId = modelId,
          userMessage = "Google Gemini is temporarily busy. Please retry or try another model.",
        )
      else ->
        AiError(
          code = AiErrorCode.PROVIDER_ERROR,
          providerId = providerId,
          modelId = modelId,
          userMessage =
            SecretRedactor.redact(e.localizedMessage)
              .ifBlank { "Google Gemini failed to generate a response." },
        )
    }
  }
}
