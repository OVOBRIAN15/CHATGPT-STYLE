# OVOBRIAN AI — Phase 4 Persistent Chat History Setup (Supabase)

Phase 4 connects OVOBRIAN AI's chat experience to **Supabase PostgreSQL** with forced **Row Level Security (RLS)**, idempotent message upserts, full-text search across titles and messages, archive management, optimistic concurrency control, and **Supabase Realtime** multi-device synchronization.

## 1. Apply the Database Migration

After running `supabase/migrations/001_profiles_rls.sql`, apply:

```text
supabase/migrations/002_conversations_messages_rls.sql
```

This creates:
- `public.conversations` — owner-scoped (`user_id`), tracks `provider_id`, `model_id`, `is_archived`, `archived_at`, and optimistic `version`.
- `public.messages` — owner- and conversation-scoped (`ON DELETE CASCADE`), enforces unique `(conversation_id, client_message_id)` for duplicate-safe streaming updates.
- Indexes for sorted pagination and English full-text search on conversation titles and message contents.
- `public.search_conversations(...)` (`SECURITY INVOKER` so RLS always filters results to `auth.uid()`).
- Triggers enforcing ownership match, immutable identity fields, archive timestamps, and auto-incremented versions.
- Forced RLS policies blocking anonymous access and cross-account reads/writes/deletes.
- Realtime publication enrollment for `public.conversations` and `public.messages`.

## 2. Redeploy the `delete-account` Edge Function

`supabase/functions/delete-account/index.ts` now explicitly removes a user's `messages` and `conversations` before deleting the auth record (defense in depth alongside `ON DELETE CASCADE`):

```bash
supabase functions deploy delete-account
```

## 3. Configure Secrets & Test Live Sync

Ensure `SUPABASE_URL` and `SUPABASE_ANON_KEY` are set in AI Studio Secrets (no service-role key on the client). Until configured, the app stays honest about sync being unavailable and continues supporting local in-memory chat without blocking users.
