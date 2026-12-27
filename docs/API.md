# OVOBRIAN AI — Gateway API Specification (Phase 2)

This document defines the normalized multi-provider contract shared by the Android client and future Web / React Native clients connecting to an OVOBRIAN AI server-side gateway.

## Base Endpoints (Future Cross-Platform Server Gateway)

| Method | Path | Description |
| --- | --- | --- |
| `GET` | `/v1/models` | Returns configured providers and models with live availability status. |
| `POST` | `/v1/chat/stream` | Streams normalized SSE events (`started`, `delta`, `notice`, `completed`, `failed`). |
| `GET` | `/v1/usage` | Returns caller's current free-access quota snapshot (no provider costs exposed). |

## Reusable TypeScript Types (Web & React Native)

```ts
export type AiProviderId = 'google_gemini' | 'openai' | 'anthropic';

export type AvailabilityStatus =
  | 'available'
  | 'not_configured'
  | 'temporarily_unavailable';

export interface ModelCapabilities {
  supportsStreaming: boolean;
  supportsImageInput: boolean;
  supportsMarkdown: boolean;
  supportsMath: boolean;
  supportsCode: boolean;
  supportsMultiTurn: boolean;
}

export interface ModelRecord {
  providerId: AiProviderId;
  modelId: string;
  displayName: string;
  description: string;
  availability: AvailabilityStatus;
  capabilities: ModelCapabilities;
  contextLimitTokens?: number;
  maxOutputTokens: number;
  badge?: string;
  unavailableReason?: string;
}

export interface GatewayMessage {
  id: string;
  role: 'user' | 'assistant' | 'system';
  content: string;
  providerId?: AiProviderId;
  modelId?: string;
  createdAtEpochMs: number;
}

export interface Conversation {
  id: string;
  title: string;
  messages: GatewayMessage[];
  createdAtEpochMs: number;
  updatedAtEpochMs: number;
  lastModelId?: string;
}

export type AiErrorCode =
  | 'INVALID_INPUT'
  | 'MODEL_NOT_CONFIGURED'
  | 'MODEL_UNAVAILABLE'
  | 'INVALID_CREDENTIALS'
  | 'RATE_LIMITED'
  | 'DAILY_LIMIT_REACHED'
  | 'CONCURRENCY_LIMIT'
  | 'CONTEXT_LENGTH_EXCEEDED'
  | 'NETWORK_ERROR'
  | 'TIMEOUT'
  | 'PROVIDER_ERROR'
  | 'INVALID_MODEL'
  | 'APP_CHECK_FAILED'
  | 'STREAM_INTERRUPTED'
  | 'CANCELLED'
  | 'EMPTY_RESPONSE';

export interface AiError {
  code: AiErrorCode;
  providerId?: AiProviderId;
  modelId?: string;
  userMessage: string;
  canRetry: boolean;
  suggestedFallbackModelId?: string;
}

export type AiStreamEvent =
  | { type: 'started'; requestId: string; providerId: AiProviderId; modelId: string; effectiveModelId: string }
  | { type: 'delta'; requestId: string; text: string }
  | { type: 'notice'; requestId: string; message: string }
  | { type: 'completed'; requestId: string; fullText: string; effectiveModelId: string; completedAtEpochMs: number }
  | { type: 'failed'; requestId: string; error: AiError; partialText?: string };
```

## Streaming Transport (`POST /v1/chat/stream`)

Responses use `Content-Type: text/event-stream`. Each event encodes one JSON payload matching `AiStreamEvent`:

```
event: started
data: {"type":"started","requestId":"...","providerId":"google_gemini","modelId":"gemini-4-hydrogen","effectiveModelId":"gemini-4-hydrogen"}

event: delta
data: {"type":"delta","requestId":"...","text":"Hello "}

event: completed
data: {"type":"completed","requestId":"...","fullText":"Hello world","effectiveModelId":"gemini-4-hydrogen","completedAtEpochMs":1766780000000}
```

## Free-Access Safeguards

- Configurable `maxInputCharacters` (default `8,000`)
- Configurable `maxOutputTokens` (default `4,096`)
- Configurable `maxRequestsPerMinute` (default `12/min`)
- Configurable `maxDailyRequests` (default `120/day`)
- Configurable per-provider daily quotas
- Configurable `maxConcurrentRequests` (default `1`)
- No billing pages, paywalls, or internal provider cost exposure.

## Future Database Compatibility (PostgreSQL / Supabase)

`Conversation` and `GatewayMessage` identifiers use UUID strings and epoch millisecond timestamps (`createdAtEpochMs`, `updatedAtEpochMs`) so active session state maps directly onto relational `conversations` and `messages` tables in Phase 3.
