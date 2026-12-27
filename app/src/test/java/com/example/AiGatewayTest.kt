package com.example

import com.example.ai.AiError
import com.example.ai.AiErrorCode
import com.example.ai.AiGateway
import com.example.ai.AiProviderAdapter
import com.example.ai.AiProviderId
import com.example.ai.AiStreamEvent
import com.example.ai.AnthropicMessagesAdapter
import com.example.ai.AvailabilityStatus
import com.example.ai.GatewayMessage
import com.example.ai.GatewayRequest
import com.example.ai.GatewayRole
import com.example.ai.GuardrailCheckResult
import com.example.ai.InMemoryUsageStore
import com.example.ai.ModelRegistry
import com.example.ai.OpenAiResponsesAdapter
import com.example.ai.SecretRedactor
import com.example.ai.UsageGuardrails
import com.example.ai.UsageLimitsConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiGatewayTest {

  private class FakeAdapter(
    override val providerId: AiProviderId,
    private val configured: Boolean = true,
    private val handler: (GatewayRequest) -> Flow<AiStreamEvent>,
  ) : AiProviderAdapter {
    override fun isConfigured(): Boolean = configured
    override fun stream(request: GatewayRequest): Flow<AiStreamEvent> = handler(request)
  }

  @Test
  fun `secret redactor strips provider keys and bearer tokens`() {
    val raw =
      "Error using Bearer eyJhbGciOiJIUzI1NiJ9.token and sk-ant-api03-1234567890abcdef and sk-proj-1234567890abcdef and AIzaSyA12345678901234567890"
    val sanitized = SecretRedactor.redact(raw)
    assertFalse(sanitized.contains("sk-ant-"))
    assertFalse(sanitized.contains("sk-proj-"))
    assertFalse(sanitized.contains("AIzaSy"))
    assertFalse(sanitized.contains("eyJhbGciOi"))
    assertTrue(sanitized.contains("[REDACTED]"))
    assertFalse(SecretRedactor.isConfiguredApiKey(""))
    assertFalse(SecretRedactor.isConfiguredApiKey("MY_OPENAI_API_KEY"))
    assertFalse(SecretRedactor.isConfiguredApiKey("MY_ANTHROPIC_API_KEY"))
    assertTrue(SecretRedactor.isConfiguredApiKey("test-configured-token-value"))
  }

  @Test
  fun `model registry marks unconfigured third-party providers honestly`() {
    val registry =
      ModelRegistry(
        isGeminiAvailable = true,
        isOpenAiConfigured = false,
        isAnthropicConfigured = false,
      )
    val gemini = registry.findById(ModelRegistry.GEMINI_HYDROGEN)
    val openAi = registry.findById(ModelRegistry.OPENAI_GPT_41)
    val anthropic = registry.findById(ModelRegistry.ANTHROPIC_CLAUDE_SONNET_4)

    assertEquals(AvailabilityStatus.AVAILABLE, gemini?.availability)
    assertEquals(AvailabilityStatus.NOT_CONFIGURED, openAi?.availability)
    assertEquals(AvailabilityStatus.NOT_CONFIGURED, anthropic?.availability)
    assertTrue(gemini!!.isSelectable)
    assertFalse(openAi!!.isSelectable)
    assertFalse(anthropic!!.isSelectable)
  }

  @Test
  fun `usage guardrails enforce input length, rate limit, daily quota, and concurrency`() {
    val model = ModelRegistry().defaultModel()
    var fakeTime = 1_000_000L
    val guardrails =
      UsageGuardrails(
        config =
          UsageLimitsConfig(
            maxInputCharacters = 20,
            maxRequestsPerMinute = 2,
            maxDailyRequests = 3,
            maxConcurrentRequests = 1,
          ),
        store = InMemoryUsageStore(),
        clockMs = { fakeTime },
      )

    // Oversized input rejected
    val tooLong = guardrails.validateAndReserve("a".repeat(25), model)
    assertTrue(tooLong is GuardrailCheckResult.Rejected)
    assertEquals(AiErrorCode.INVALID_INPUT, (tooLong as GuardrailCheckResult.Rejected).error.code)

    // First request allowed and holds slot
    assertEquals(GuardrailCheckResult.Allowed, guardrails.validateAndReserve("hello", model))
    val concurrent = guardrails.validateAndReserve("second", model)
    assertTrue(concurrent is GuardrailCheckResult.Rejected)
    assertEquals(
      AiErrorCode.CONCURRENCY_LIMIT,
      (concurrent as GuardrailCheckResult.Rejected).error.code,
    )
    guardrails.releaseSlot()

    // Second request allowed within per-minute limit
    assertEquals(GuardrailCheckResult.Allowed, guardrails.validateAndReserve("two", model))
    guardrails.releaseSlot()

    // Third request in same minute hits rate limit
    val rateLimited = guardrails.validateAndReserve("three", model)
    assertTrue(rateLimited is GuardrailCheckResult.Rejected)
    assertEquals(
      AiErrorCode.RATE_LIMITED,
      (rateLimited as GuardrailCheckResult.Rejected).error.code,
    )

    // Advance past 60s window -> third daily request allowed
    fakeTime += 61_000L
    assertEquals(GuardrailCheckResult.Allowed, guardrails.validateAndReserve("three", model))
    guardrails.releaseSlot()

    // Fourth daily request hits daily cap
    fakeTime += 61_000L
    val dailyLimit = guardrails.validateAndReserve("four", model)
    assertTrue(dailyLimit is GuardrailCheckResult.Rejected)
    assertEquals(
      AiErrorCode.DAILY_LIMIT_REACHED,
      (dailyLimit as GuardrailCheckResult.Rejected).error.code,
    )
  }

  @Test
  fun `openai responses adapter parses delta, completed, error, and http errors`() {
    val adapter = OpenAiResponsesAdapter(apiKeyProvider = { "" })
    assertFalse(adapter.isConfigured())

    val delta =
      OpenAiResponsesAdapter.parseSseEvent(
        "response.output_text.delta",
        """{"type":"response.output_text.delta","delta":"Hello "}""",
      )
    assertEquals(OpenAiResponsesAdapter.Companion.ParsedSse.Delta("Hello "), delta)

    val done =
      OpenAiResponsesAdapter.parseSseEvent(
        "response.completed",
        """{"type":"response.completed"}""",
      )
    assertEquals(OpenAiResponsesAdapter.Companion.ParsedSse.Done, done)

    val err =
      OpenAiResponsesAdapter.parseSseEvent(
        "error",
        """{"type":"error","error":{"message":"Quota exceeded"}}""",
      )
    assertTrue(err is OpenAiResponsesAdapter.Companion.ParsedSse.Error)
    assertEquals("Quota exceeded", (err as OpenAiResponsesAdapter.Companion.ParsedSse.Error).message)

    val authErr = adapter.mapHttpError(401, "unauthorized", ModelRegistry.OPENAI_GPT_41)
    assertEquals(AiErrorCode.INVALID_CREDENTIALS, authErr.code)
    assertFalse(authErr.canRetry)

    val rateErr = adapter.mapHttpError(429, "rate limit", ModelRegistry.OPENAI_GPT_41)
    assertEquals(AiErrorCode.RATE_LIMITED, rateErr.code)
    assertTrue(rateErr.canRetry)

    val ctxErr = adapter.mapHttpError(400, "context length exceeded", ModelRegistry.OPENAI_GPT_41)
    assertEquals(AiErrorCode.CONTEXT_LENGTH_EXCEEDED, ctxErr.code)
  }

  @Test
  fun `anthropic messages adapter parses delta, stop, error, and payload`() {
    val adapter = AnthropicMessagesAdapter(apiKeyProvider = { "" })
    assertFalse(adapter.isConfigured())

    val model = ModelRegistry(isAnthropicConfigured = true).findById(ModelRegistry.ANTHROPIC_CLAUDE_SONNET_4)!!
    val payload =
      AnthropicMessagesAdapter.buildRequestPayload(
        GatewayRequest(
          conversationId = "c1",
          model = model,
          messages = listOf(GatewayMessage("m1", GatewayRole.USER, "Hi Claude")),
          requestId = "r1",
        )
      )
    assertEquals(ModelRegistry.ANTHROPIC_CLAUDE_SONNET_4, payload.getString("model"))
    assertTrue(payload.getBoolean("stream"))
    assertEquals(1, payload.getJSONArray("messages").length())

    val delta =
      AnthropicMessagesAdapter.parseSseEvent(
        "content_block_delta",
        """{"type":"content_block_delta","delta":{"type":"text_delta","text":"World"}}""",
      )
    assertEquals(AnthropicMessagesAdapter.Companion.ParsedSse.Delta("World"), delta)

    val stop =
      AnthropicMessagesAdapter.parseSseEvent(
        "message_stop",
        """{"type":"message_stop"}""",
      )
    assertEquals(AnthropicMessagesAdapter.Companion.ParsedSse.Done, stop)

    val overloadErr = adapter.mapHttpError(529, "overloaded", model.modelId)
    assertEquals(AiErrorCode.MODEL_UNAVAILABLE, overloadErr.code)
    assertTrue(overloadErr.canRetry)
  }

  @Test
  fun `gateway rejects unconfigured model and suggests fallback without silent switch`() = runTest {
    val registry =
      ModelRegistry(
        isGeminiAvailable = true,
        isOpenAiConfigured = false,
        isAnthropicConfigured = false,
      )
    val geminiAdapter =
      FakeAdapter(AiProviderId.GEMINI, configured = true) { req ->
        flow {
          emit(AiStreamEvent.Delta(req.requestId, "Gemini reply"))
          emit(AiStreamEvent.Completed(req.requestId, "Gemini reply", req.model.modelId))
        }
      }
    val openAiAdapter = FakeAdapter(AiProviderId.OPENAI, configured = false) { flow {} }
    val gateway = AiGateway(listOf(geminiAdapter, openAiAdapter), UsageGuardrails(), registry)

    val events =
      gateway
        .streamChat(
          conversationId = "c1",
          modelId = ModelRegistry.OPENAI_GPT_41,
          messages = listOf(GatewayMessage("m1", GatewayRole.USER, "Hello")),
        )
        .toList()

    assertEquals(1, events.size)
    val failure = events.first() as AiStreamEvent.Failed
    assertEquals(AiErrorCode.MODEL_NOT_CONFIGURED, failure.error.code)
    assertEquals(ModelRegistry.OPENAI_GPT_41, failure.error.modelId)
    assertEquals(ModelRegistry.GEMINI_HYDROGEN, failure.error.suggestedFallbackModelId)
  }

  @Test
  fun `gateway streams deltas and releases concurrency slot on failure`() = runTest {
    val registry = ModelRegistry(isGeminiAvailable = true, isOpenAiConfigured = true)
    var callCount = 0
    val failingGemini =
      FakeAdapter(AiProviderId.GEMINI, configured = true) { req ->
        callCount++
        flow {
          emit(AiStreamEvent.Started(req.requestId, AiProviderId.GEMINI, req.model.modelId))
          emit(
            AiStreamEvent.Failed(
              requestId = req.requestId,
              error =
                AiError(
                  code = AiErrorCode.PROVIDER_ERROR,
                  providerId = AiProviderId.GEMINI,
                  modelId = req.model.modelId,
                  userMessage = "Temporary outage",
                ),
            )
          )
        }
      }
    val openAiAdapter =
      FakeAdapter(AiProviderId.OPENAI, configured = true) { req ->
        flow {
          emit(AiStreamEvent.Started(req.requestId, AiProviderId.OPENAI, req.model.modelId))
          emit(AiStreamEvent.Delta(req.requestId, "Hi "))
          emit(AiStreamEvent.Delta(req.requestId, "there"))
          emit(AiStreamEvent.Completed(req.requestId, "Hi there", req.model.modelId))
        }
      }

    val gateway = AiGateway(listOf(failingGemini, openAiAdapter), UsageGuardrails(), registry)

    // First call fails on Gemini and suggests fallback explicitly
    val firstEvents =
      gateway
        .streamChat(
          conversationId = "c1",
          modelId = ModelRegistry.GEMINI_HYDROGEN,
          messages = listOf(GatewayMessage("m1", GatewayRole.USER, "Test")),
        )
        .toList()
    val failed = firstEvents.last() as AiStreamEvent.Failed
    assertNotNull(failed.error.suggestedFallbackModelId)
    assertEquals(0, gateway.usageSnapshot().activeRequests)

    // Second call succeeds on OpenAI with full context
    val secondEvents =
      gateway
        .streamChat(
          conversationId = "c1",
          modelId = ModelRegistry.OPENAI_GPT_41,
          messages =
            listOf(
              GatewayMessage("m1", GatewayRole.USER, "Test"),
              GatewayMessage("m2", GatewayRole.ASSISTANT, "Context", AiProviderId.GEMINI),
              GatewayMessage("m3", GatewayRole.USER, "Follow up"),
            ),
        )
        .toList()
    val completed = secondEvents.last() as AiStreamEvent.Completed
    assertEquals("Hi there", completed.fullText)
    assertEquals(0, gateway.usageSnapshot().activeRequests)
    assertNull(registry.findById("nonexistent-model"))
    assertEquals(1, callCount)
  }
}
