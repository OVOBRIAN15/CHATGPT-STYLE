# OVOBRIAN AI — Provider Setup Guide (Phase 2)

## 1. Google Gemini (Enabled via Firebase AI Logic)

- **Protocol**: Firebase AI Logic (`Firebase.ai`) with streaming (`sendMessageStream`).
- **Authentication**: Firebase App Check attestation (Debug provider in debug builds, reCAPTCHA Enterprise in release builds).
- **API Key Required?**: **No.** Do not add `GEMINI_API_KEY` to `.env.example` or client code.
- **Supported Models**:
  - `gemini-4-hydrogen` (default, `ThinkingLevel.LOW`, transient failover to `gemini-3.5-flash-lite`)
  - `gemini-3.8-flash` (`ThinkingLevel.LOW`, transient failover to `gemini-3.5-flash-lite`)
  - `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`)

## 2. OpenAI (Optional — Responses API)

- **Protocol**: Official OpenAI Responses API (`POST https://api.openai.com/v1/responses`) with SSE streaming (`response.output_text.delta`).
- **Models**: `gpt-4.1`, `gpt-4.1-mini`.
- **Configuration**:
  - For **prototype/local testing**: set `OPENAI_API_KEY` in the **Secrets panel in AI Studio** (mapped to `BuildConfig.OPENAI_API_KEY` by the Secrets Gradle Plugin). Never commit `.env`.
  - For **production**: route OpenAI requests through a server-side proxy so API keys are never bundled inside an APK.
  - When empty, OpenAI models appear honestly as **Not configured** in the model selector.

## 3. Anthropic Claude (Optional — Messages API)

- **Protocol**: Official Anthropic Messages API (`POST https://api.anthropic.com/v1/messages`, `anthropic-version: 2023-06-01`) with SSE streaming (`content_block_delta`).
- **Models**: `claude-sonnet-4-20250514`, `claude-3-5-haiku-latest`.
- **Configuration**:
  - For **prototype/local testing**: set `ANTHROPIC_API_KEY` in the **Secrets panel in AI Studio**. Never commit `.env`.
  - For **production**: route Anthropic requests through a server-side proxy so API keys are never bundled inside an APK.
  - When empty, Anthropic models appear honestly as **Not configured** in the model selector.

## 4. Security Notes

- **Secret Redaction**: `SecretRedactor` strips `sk-`, `sk-ant-`, `AIza`, and `Bearer` tokens before logging or surfacing error details.
- **No Silent Model Switching**: If a selected provider fails or is unconfigured, the app preserves the user's message, surfaces a clear error, allows retrying, and offers an explicit optional button to switch to an available model.
- **APK Extraction Warning**: Third-party keys placed into `BuildConfig` for prototyping can be extracted from decompiled APKs. Do not distribute APKs containing private third-party API keys publicly; deploy a server-side gateway proxy for production.
