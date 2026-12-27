package com.example.ai

import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * Central Multi-Model AI Gateway for OVOBRIAN AI.
 *
 * Validates inputs, enforces free-access guardrails, checks model availability,
 * routes requests to the selected provider adapter, and normalizes streaming events
 * and errors without ever silently switching models.
 */
class AiGateway(
  adapters: List<AiProviderAdapter>,
  val guardrails: UsageGuardrails,
  initialRegistry: ModelRegistry,
) {
  private val adapterByProvider: Map<AiProviderId, AiProviderAdapter> =
    adapters.associateBy { it.providerId }

  @Volatile
  var registry: ModelRegistry = initialRegistry
    private set

  fun streamChat(
    conversationId: String,
    modelId: String,
    messages: List<GatewayMessage>,
    requestId: String = UUID.randomUUID().toString(),
  ): Flow<AiStreamEvent> = flow {
    val model = registry.findById(modelId)
    if (model == null) {
      emit(
        AiStreamEvent.Failed(
          requestId = requestId,
          error =
            AiError(
              code = AiErrorCode.INVALID_MODEL,
              providerId = null,
              modelId = modelId,
              userMessage = "The selected model is no longer registered.",
              canRetry = false,
              suggestedFallbackModelId = registry.suggestFallback(modelId)?.modelId,
            ),
        )
      )
      return@flow
    }

    val adapter = adapterByProvider[model.providerId]
    if (!model.isSelectable || adapter == null || !adapter.isConfigured()) {
      emit(
        AiStreamEvent.Failed(
          requestId = requestId,
          error =
            AiError(
              code =
                if (model.availability == AvailabilityStatus.TEMPORARILY_UNAVAILABLE) {
                  AiErrorCode.MODEL_UNAVAILABLE
                } else {
                  AiErrorCode.MODEL_NOT_CONFIGURED
                },
              providerId = model.providerId,
              modelId = model.modelId,
              userMessage =
                model.unavailableReason
                  ?: "${model.displayName} is not currently available.",
              canRetry = model.availability == AvailabilityStatus.TEMPORARILY_UNAVAILABLE,
              suggestedFallbackModelId = registry.suggestFallback(model.modelId)?.modelId,
            ),
        )
      )
      return@flow
    }

    val latestPrompt = messages.lastOrNull { it.role == GatewayRole.USER }?.content.orEmpty()
    when (val check = guardrails.validateAndReserve(latestPrompt, model)) {
      is GuardrailCheckResult.Rejected -> {
        val fallback =
          if (check.error.code == AiErrorCode.DAILY_LIMIT_REACHED ||
            check.error.code == AiErrorCode.RATE_LIMITED
          ) {
            registry.suggestFallback(model.modelId)
              ?.takeIf { it.providerId != model.providerId }
              ?.modelId
          } else {
            null
          }
        emit(
          AiStreamEvent.Failed(
            requestId = requestId,
            error = check.error.copy(suggestedFallbackModelId = fallback),
          )
        )
        return@flow
      }
      GuardrailCheckResult.Allowed -> Unit
    }

    // Trim conversation context to stay within configured free-access bounds.
    val boundedMessages = messages.takeLast(guardrails.config.maxContextMessages)
    val clampedMaxTokens = minOf(model.maxOutputTokens, guardrails.config.maxOutputTokens)
    val request =
      GatewayRequest(
        conversationId = conversationId,
        model = model,
        messages = boundedMessages,
        maxOutputTokens = clampedMaxTokens,
        requestId = requestId,
      )

    try {
      emitAll(
        adapter.stream(request).map { event ->
          if (event is AiStreamEvent.Failed) {
            val fallbackId = registry.suggestFallback(model.modelId)?.modelId
            event.copy(
              error =
                event.error.copy(
                  suggestedFallbackModelId =
                    event.error.suggestedFallbackModelId ?: fallbackId
                )
            )
          } else {
            event
          }
        }
      )
    } finally {
      guardrails.releaseSlot()
    }
  }

  fun markModelTemporarilyUnavailable(modelId: String, unavailable: Boolean) {
    registry = registry.withUnavailable(modelId, unavailable)
  }

  fun usageSnapshot(): UsageSnapshot = guardrails.snapshot()
}
