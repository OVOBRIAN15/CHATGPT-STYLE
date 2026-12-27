package com.example.ai

/**
 * Centralized registry of supported OVOBRIAN AI providers and models.
 *
 * Google Gemini is powered by Firebase AI Logic with App Check attestation (no API key required).
 * OpenAI and Anthropic models only report AVAILABLE when their API keys are configured via
 * AI Studio Secrets (.env) or a backend gateway.
 */
class ModelRegistry(
  private val isGeminiAvailable: Boolean = true,
  private val isOpenAiConfigured: Boolean = false,
  private val isAnthropicConfigured: Boolean = false,
  private val runtimeUnavailableIds: Set<String> = emptySet(),
) {

  val providers: List<ProviderDescriptor>
    get() =
      listOf(
        ProviderDescriptor(
          id = AiProviderId.GEMINI,
          displayName = AiProviderId.GEMINI.displayName,
          apiProtocol = "Firebase AI Logic (Streaming + App Check)",
          availability =
            if (isGeminiAvailable) AvailabilityStatus.AVAILABLE
            else AvailabilityStatus.TEMPORARILY_UNAVAILABLE,
          note =
            if (isGeminiAvailable) {
              "Enabled via Firebase AI Logic — no client API key required."
            } else {
              "Temporarily unavailable."
            },
        ),
        ProviderDescriptor(
          id = AiProviderId.OPENAI,
          displayName = AiProviderId.OPENAI.displayName,
          apiProtocol = "OpenAI Responses API (/v1/responses)",
          availability =
            if (isOpenAiConfigured) AvailabilityStatus.AVAILABLE
            else AvailabilityStatus.NOT_CONFIGURED,
          note =
            if (isOpenAiConfigured) {
              "API key configured via Secrets."
            } else {
              "Requires OPENAI_API_KEY in AI Studio Secrets or a server-side gateway."
            },
        ),
        ProviderDescriptor(
          id = AiProviderId.ANTHROPIC,
          displayName = AiProviderId.ANTHROPIC.displayName,
          apiProtocol = "Anthropic Messages API (/v1/messages)",
          availability =
            if (isAnthropicConfigured) AvailabilityStatus.AVAILABLE
            else AvailabilityStatus.NOT_CONFIGURED,
          note =
            if (isAnthropicConfigured) {
              "API key configured via Secrets."
            } else {
              "Requires ANTHROPIC_API_KEY in AI Studio Secrets or a server-side gateway."
            },
        ),
      )

  val models: List<ModelRecord>
    get() = buildList {
      add(
        record(
          providerId = AiProviderId.GEMINI,
          modelId = GEMINI_HYDROGEN,
          displayName = "Gemini 4 Hydrogen",
          description = "Flagship speed & intelligence for coding and daily tasks",
          configured = isGeminiAvailable,
          capabilities =
            ModelCapabilities(supportsStreaming = true, supportsImageInput = true),
          contextLimitTokens = 1_048_576,
          maxOutputTokens = 4_096,
          badge = "Default",
        )
      )
      add(
        record(
          providerId = AiProviderId.GEMINI,
          modelId = GEMINI_FLASH_38,
          displayName = "Gemini 3.8 Flash",
          description = "Balanced reasoning and versatile general assistance",
          configured = isGeminiAvailable,
          capabilities =
            ModelCapabilities(supportsStreaming = true, supportsImageInput = true),
          contextLimitTokens = 1_048_576,
          maxOutputTokens = 4_096,
        )
      )
      add(
        record(
          providerId = AiProviderId.GEMINI,
          modelId = GEMINI_FLASH_LITE,
          displayName = "Gemini 3.5 Flash-Lite",
          description = "Ultra-fast responses for concise, lightweight questions",
          configured = isGeminiAvailable,
          capabilities =
            ModelCapabilities(supportsStreaming = true, supportsImageInput = true),
          contextLimitTokens = 1_048_576,
          maxOutputTokens = 2_048,
          badge = "Fast",
        )
      )
      add(
        record(
          providerId = AiProviderId.OPENAI,
          modelId = OPENAI_GPT_41,
          displayName = "GPT-4.1",
          description = "OpenAI Responses API for complex coding and analysis",
          configured = isOpenAiConfigured,
          capabilities =
            ModelCapabilities(supportsStreaming = true, supportsImageInput = true),
          contextLimitTokens = 1_047_576,
          maxOutputTokens = 4_096,
          unconfiguredReason = "Configure OPENAI_API_KEY in Secrets to enable.",
        )
      )
      add(
        record(
          providerId = AiProviderId.OPENAI,
          modelId = OPENAI_GPT_41_MINI,
          displayName = "GPT-4.1 mini",
          description = "OpenAI Responses API for fast everyday assistance",
          configured = isOpenAiConfigured,
          capabilities =
            ModelCapabilities(supportsStreaming = true, supportsImageInput = true),
          contextLimitTokens = 1_047_576,
          maxOutputTokens = 4_096,
          unconfiguredReason = "Configure OPENAI_API_KEY in Secrets to enable.",
        )
      )
      add(
        record(
          providerId = AiProviderId.ANTHROPIC,
          modelId = ANTHROPIC_CLAUDE_SONNET_4,
          displayName = "Claude Sonnet 4",
          description = "Anthropic Messages API for writing, code, and nuance",
          configured = isAnthropicConfigured,
          capabilities =
            ModelCapabilities(supportsStreaming = true, supportsImageInput = true),
          contextLimitTokens = 200_000,
          maxOutputTokens = 4_096,
          unconfiguredReason = "Configure ANTHROPIC_API_KEY in Secrets to enable.",
        )
      )
      add(
        record(
          providerId = AiProviderId.ANTHROPIC,
          modelId = ANTHROPIC_CLAUDE_HAIKU_35,
          displayName = "Claude 3.5 Haiku",
          description = "Anthropic Messages API for quick, crisp replies",
          configured = isAnthropicConfigured,
          capabilities =
            ModelCapabilities(supportsStreaming = true, supportsImageInput = true),
          contextLimitTokens = 200_000,
          maxOutputTokens = 4_096,
          unconfiguredReason = "Configure ANTHROPIC_API_KEY in Secrets to enable.",
        )
      )
    }

  private fun record(
    providerId: AiProviderId,
    modelId: String,
    displayName: String,
    description: String,
    configured: Boolean,
    capabilities: ModelCapabilities,
    contextLimitTokens: Int?,
    maxOutputTokens: Int,
    badge: String? = null,
    unconfiguredReason: String? = null,
  ): ModelRecord {
    val status =
      when {
        !configured -> AvailabilityStatus.NOT_CONFIGURED
        modelId in runtimeUnavailableIds -> AvailabilityStatus.TEMPORARILY_UNAVAILABLE
        else -> AvailabilityStatus.AVAILABLE
      }
    val reason =
      when (status) {
        AvailabilityStatus.NOT_CONFIGURED ->
          unconfiguredReason ?: "${providerId.displayName} is not configured."
        AvailabilityStatus.TEMPORARILY_UNAVAILABLE ->
          "$displayName is temporarily unavailable. Try another model or retry."
        AvailabilityStatus.AVAILABLE -> null
      }
    return ModelRecord(
      providerId = providerId,
      modelId = modelId,
      displayName = displayName,
      description = description,
      availability = status,
      capabilities = capabilities,
      contextLimitTokens = contextLimitTokens,
      maxOutputTokens = maxOutputTokens,
      badge = badge,
      unavailableReason = reason,
    )
  }

  fun findById(modelId: String): ModelRecord? = models.firstOrNull { it.modelId == modelId }

  fun defaultModel(): ModelRecord =
    models.firstOrNull { it.isSelectable } ?: models.first()

  fun suggestFallback(excludeModelId: String?): ModelRecord? =
    models.firstOrNull { it.isSelectable && it.modelId != excludeModelId }

  fun withUnavailable(modelId: String, unavailable: Boolean): ModelRegistry {
    val updated =
      if (unavailable) runtimeUnavailableIds + modelId else runtimeUnavailableIds - modelId
    return ModelRegistry(
      isGeminiAvailable = isGeminiAvailable,
      isOpenAiConfigured = isOpenAiConfigured,
      isAnthropicConfigured = isAnthropicConfigured,
      runtimeUnavailableIds = updated,
    )
  }

  companion object {
    const val GEMINI_HYDROGEN = "gemini-4-hydrogen"
    const val GEMINI_FLASH_38 = "gemini-3.8-flash"
    const val GEMINI_FLASH_LITE = "gemini-3.5-flash-lite"

    const val OPENAI_GPT_41 = "gpt-4.1"
    const val OPENAI_GPT_41_MINI = "gpt-4.1-mini"

    const val ANTHROPIC_CLAUDE_SONNET_4 = "claude-sonnet-4-20250514"
    const val ANTHROPIC_CLAUDE_HAIKU_35 = "claude-3-5-haiku-latest"
  }
}
