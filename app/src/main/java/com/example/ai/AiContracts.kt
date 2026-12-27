package com.example.ai

import androidx.compose.runtime.Immutable

enum class AiProviderId(val id: String, val displayName: String) {
  GEMINI("google_gemini", "Google Gemini"),
  OPENAI("openai", "OpenAI"),
  ANTHROPIC("anthropic", "Anthropic Claude"),
}

enum class AvailabilityStatus(val label: String) {
  AVAILABLE("Available"),
  NOT_CONFIGURED("Not configured"),
  TEMPORARILY_UNAVAILABLE("Unavailable"),
}

@Immutable
data class ModelCapabilities(
  val supportsStreaming: Boolean = true,
  val supportsImageInput: Boolean = false,
  val supportsMarkdown: Boolean = true,
  val supportsMath: Boolean = true,
  val supportsCode: Boolean = true,
  val supportsMultiTurn: Boolean = true,
)

@Immutable
data class ModelRecord(
  val providerId: AiProviderId,
  val modelId: String,
  val displayName: String,
  val description: String,
  val availability: AvailabilityStatus,
  val capabilities: ModelCapabilities,
  val contextLimitTokens: Int? = null,
  val maxOutputTokens: Int = 2048,
  val badge: String? = null,
  val unavailableReason: String? = null,
) {
  val isSelectable: Boolean
    get() = availability == AvailabilityStatus.AVAILABLE
}

@Immutable
data class ProviderDescriptor(
  val id: AiProviderId,
  val displayName: String,
  val apiProtocol: String,
  val availability: AvailabilityStatus,
  val note: String,
)

enum class GatewayRole(val wireName: String) {
  USER("user"),
  ASSISTANT("assistant"),
  SYSTEM("system"),
}

@Immutable
data class GatewayMessage(
  val id: String,
  val role: GatewayRole,
  val content: String,
  val providerId: AiProviderId? = null,
  val modelId: String? = null,
  val createdAtEpochMs: Long = System.currentTimeMillis(),
)

data class GatewayRequest(
  val conversationId: String,
  val model: ModelRecord,
  val messages: List<GatewayMessage>,
  val systemInstruction: String = DEFAULT_SYSTEM_INSTRUCTION,
  val maxOutputTokens: Int = model.maxOutputTokens,
  val requestId: String,
) {
  companion object {
    const val DEFAULT_SYSTEM_INSTRUCTION =
      "You are OVOBRIAN AI, a helpful, clear, and accurate AI assistant built by OVOBRIAN TECH. " +
        "Format responses cleanly using Markdown (headings, lists, tables, fenced code blocks with language tags, " +
        "inline code, clickable links, and clean mathematical notation when helpful). Be concise and direct."
  }
}

enum class AiErrorCode(val isRetryable: Boolean) {
  INVALID_INPUT(false),
  MODEL_NOT_CONFIGURED(false),
  MODEL_UNAVAILABLE(true),
  INVALID_CREDENTIALS(false),
  RATE_LIMITED(true),
  DAILY_LIMIT_REACHED(false),
  CONCURRENCY_LIMIT(true),
  CONTEXT_LENGTH_EXCEEDED(false),
  NETWORK_ERROR(true),
  TIMEOUT(true),
  PROVIDER_ERROR(true),
  INVALID_MODEL(false),
  APP_CHECK_FAILED(false),
  STREAM_INTERRUPTED(true),
  CANCELLED(false),
  EMPTY_RESPONSE(true),
}

@Immutable
data class AiError(
  val code: AiErrorCode,
  val providerId: AiProviderId?,
  val modelId: String?,
  val userMessage: String,
  val canRetry: Boolean = code.isRetryable,
  val suggestedFallbackModelId: String? = null,
)

sealed interface AiStreamEvent {
  data class Started(
    val requestId: String,
    val providerId: AiProviderId,
    val modelId: String,
    val effectiveModelId: String = modelId,
  ) : AiStreamEvent

  data class Delta(
    val requestId: String,
    val text: String,
  ) : AiStreamEvent

  data class Notice(
    val requestId: String,
    val message: String,
  ) : AiStreamEvent

  data class Completed(
    val requestId: String,
    val fullText: String,
    val effectiveModelId: String,
    val completedAtEpochMs: Long = System.currentTimeMillis(),
  ) : AiStreamEvent

  data class Failed(
    val requestId: String,
    val error: AiError,
    val partialText: String = "",
  ) : AiStreamEvent
}

@Immutable
data class UsageLimitsConfig(
  val maxInputCharacters: Int = 8_000,
  val maxOutputTokens: Int = 4_096,
  val maxRequestsPerMinute: Int = 12,
  val maxDailyRequests: Int = 120,
  val maxConcurrentRequests: Int = 1,
  val maxContextMessages: Int = 24,
  val providerDailyQuotas: Map<AiProviderId, Int> =
    mapOf(
      AiProviderId.GEMINI to 120,
      AiProviderId.OPENAI to 60,
      AiProviderId.ANTHROPIC to 60,
    ),
)

@Immutable
data class UsageSnapshot(
  val requestsLastMinute: Int,
  val maxRequestsPerMinute: Int,
  val requestsToday: Int,
  val maxDailyRequests: Int,
  val activeRequests: Int,
  val maxConcurrentRequests: Int,
  val maxInputCharacters: Int,
  val providerUsageToday: Map<AiProviderId, Int> = emptyMap(),
)
