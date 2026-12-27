-- OVOBRIAN AI — Phase 4: Persistent Conversations, Messages, Indexes, Search RPC & Strict RLS
-- Apply after 001_profiles_rls.sql in your Supabase SQL Editor or via `supabase db push`.

create extension if not exists "pgcrypto";

-- 1. Conversations table (reuses auth.users & public.profiles identity)
create table if not exists public.conversations (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users (id) on delete cascade,
  title text not null check (char_length(trim(title)) between 1 and 160),
  provider_id text check (
    provider_id is null or provider_id in ('gemini', 'openai', 'anthropic')
  ),
  model_id text check (model_id is null or char_length(model_id) <= 120),
  is_archived boolean not null default false,
  archived_at timestamptz,
  version integer not null default 1 check (version >= 1),
  created_at timestamptz not null default timezone('utc', now()),
  updated_at timestamptz not null default timezone('utc', now())
);

comment on table public.conversations is
  'User-owned AI conversations with archive state and optimistic concurrency version.';

-- 2. Messages table (scoped to conversation + owner, idempotent per conversation)
create table if not exists public.messages (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references public.conversations (id) on delete cascade,
  user_id uuid not null references auth.users (id) on delete cascade,
  client_message_id uuid not null,
  role text not null check (role in ('user', 'assistant')),
  content text not null default '' check (char_length(content) <= 100000),
  provider_id text check (
    provider_id is null or provider_id in ('gemini', 'openai', 'anthropic')
  ),
  model_id text check (model_id is null or char_length(model_id) <= 120),
  status text not null default 'complete' check (
    status in ('complete', 'loading', 'streaming', 'stopped', 'error')
  ),
  notice text check (notice is null or char_length(notice) <= 500),
  metadata jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default timezone('utc', now()),
  updated_at timestamptz not null default timezone('utc', now()),
  unique (conversation_id, client_message_id)
);

comment on table public.messages is
  'User and assistant messages belonging strictly to an owner-verified conversation.';

-- 3. Performance indexes
create index if not exists idx_conversations_user_archived_updated
  on public.conversations (user_id, is_archived, updated_at desc);

create index if not exists idx_conversations_title_fts
  on public.conversations using gin (to_tsvector('english', title));

create index if not exists idx_messages_conversation_created
  on public.messages (conversation_id, created_at asc);

create index if not exists idx_messages_user_conversation
  on public.messages (user_id, conversation_id);

create index if not exists idx_messages_content_fts
  on public.messages using gin (to_tsvector('english', content));

-- 4. Ownership, immutability, archive consistency, and optimistic version triggers
create or replace function public.handle_conversation_before_update()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  if new.id is distinct from old.id then
    raise exception 'Cannot modify conversation id';
  end if;
  if new.user_id is distinct from old.user_id then
    raise exception 'Cannot transfer conversation ownership';
  end if;
  if new.created_at is distinct from old.created_at then
    raise exception 'Cannot modify created_at';
  end if;

  if new.is_archived and not old.is_archived then
    new.archived_at := coalesce(new.archived_at, timezone('utc', now()));
  elsif not new.is_archived and old.is_archived then
    new.archived_at := null;
  end if;

  new.version := old.version + 1;
  new.updated_at := timezone('utc', now());
  return new;
end;
$$;

drop trigger if exists trg_conversations_before_update on public.conversations;
create trigger trg_conversations_before_update
  before update on public.conversations
  for each row
  execute function public.handle_conversation_before_update();

create or replace function public.handle_message_before_write()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
  owner_id uuid;
begin
  select c.user_id into owner_id
  from public.conversations c
  where c.id = new.conversation_id;

  if owner_id is null then
    raise exception 'Conversation not found';
  end if;

  if owner_id is distinct from new.user_id then
    raise exception 'Message owner does not match conversation owner';
  end if;

  if tg_op = 'UPDATE' then
    if new.id is distinct from old.id then
      raise exception 'Cannot modify message id';
    end if;
    if new.conversation_id is distinct from old.conversation_id then
      raise exception 'Cannot move message between conversations';
    end if;
    if new.user_id is distinct from old.user_id then
      raise exception 'Cannot transfer message ownership';
    end if;
  end if;

  new.updated_at := timezone('utc', now());
  return new;
end;
$$;

drop trigger if exists trg_messages_before_write on public.messages;
create trigger trg_messages_before_write
  before insert or update on public.messages
  for each row
  execute function public.handle_message_before_write();

create or replace function public.handle_message_after_insert()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  update public.conversations
  set updated_at = timezone('utc', now()),
      provider_id = coalesce(new.provider_id, provider_id),
      model_id = coalesce(new.model_id, model_id)
  where id = new.conversation_id
    and user_id = new.user_id;
  return new;
end;
$$;

drop trigger if exists trg_messages_after_insert on public.messages;
create trigger trg_messages_after_insert
  after insert on public.messages
  for each row
  execute function public.handle_message_after_insert();

-- 5. Safe parameterized search RPC covering both titles and message contents (security invoker = RLS enforced)
create or replace function public.search_conversations(
  p_query text,
  p_include_archived boolean default false,
  p_limit integer default 25,
  p_offset integer default 0
)
returns setof public.conversations
language plpgsql
stable
security invoker
set search_path = public
as $$
declare
  clean_query text := trim(coalesce(p_query, ''));
  safe_limit integer := least(greatest(coalesce(p_limit, 25), 1), 50);
  safe_offset integer := greatest(coalesce(p_offset, 0), 0);
  escaped_like text;
begin
  if auth.uid() is null then
    return;
  end if;

  if clean_query = '' then
    return query
      select c.*
      from public.conversations c
      where c.user_id = auth.uid()
        and (p_include_archived or c.is_archived = false)
      order by c.updated_at desc
      limit safe_limit
      offset safe_offset;
    return;
  end if;

  escaped_like := '%' || replace(replace(replace(clean_query, '\', '\\'), '%', '\%'), '_', '\_') || '%';

  return query
    select c.*
    from public.conversations c
    where c.user_id = auth.uid()
      and (p_include_archived or c.is_archived = false)
      and (
        c.title ilike escaped_like escape '\'
        or to_tsvector('english', c.title) @@ plainto_tsquery('english', clean_query)
        or exists (
          select 1
          from public.messages m
          where m.conversation_id = c.id
            and m.user_id = auth.uid()
            and (
              m.content ilike escaped_like escape '\'
              or to_tsvector('english', m.content) @@ plainto_tsquery('english', clean_query)
            )
        )
      )
    order by c.updated_at desc
    limit safe_limit
    offset safe_offset;
end;
$$;

-- 6. Strict Row Level Security (RLS)
alter table public.conversations enable row level security;
alter table public.conversations force row level security;

alter table public.messages enable row level security;
alter table public.messages force row level security;

drop policy if exists "Users can view their own conversations" on public.conversations;
create policy "Users can view their own conversations"
  on public.conversations
  for select
  to authenticated
  using (auth.uid() = user_id);

drop policy if exists "Users can insert their own conversations" on public.conversations;
create policy "Users can insert their own conversations"
  on public.conversations
  for insert
  to authenticated
  with check (auth.uid() = user_id);

drop policy if exists "Users can update their own conversations" on public.conversations;
create policy "Users can update their own conversations"
  on public.conversations
  for update
  to authenticated
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

drop policy if exists "Users can delete their own conversations" on public.conversations;
create policy "Users can delete their own conversations"
  on public.conversations
  for delete
  to authenticated
  using (auth.uid() = user_id);

drop policy if exists "Users can view messages in their conversations" on public.messages;
create policy "Users can view messages in their conversations"
  on public.messages
  for select
  to authenticated
  using (
    auth.uid() = user_id
    and exists (
      select 1 from public.conversations c
      where c.id = conversation_id and c.user_id = auth.uid()
    )
  );

drop policy if exists "Users can insert messages in their conversations" on public.messages;
create policy "Users can insert messages in their conversations"
  on public.messages
  for insert
  to authenticated
  with check (
    auth.uid() = user_id
    and exists (
      select 1 from public.conversations c
      where c.id = conversation_id and c.user_id = auth.uid()
    )
  );

drop policy if exists "Users can update messages in their conversations" on public.messages;
create policy "Users can update messages in their conversations"
  on public.messages
  for update
  to authenticated
  using (
    auth.uid() = user_id
    and exists (
      select 1 from public.conversations c
      where c.id = conversation_id and c.user_id = auth.uid()
    )
  )
  with check (
    auth.uid() = user_id
    and exists (
      select 1 from public.conversations c
      where c.id = conversation_id and c.user_id = auth.uid()
    )
  );

drop policy if exists "Users can delete messages in their conversations" on public.messages;
create policy "Users can delete messages in their conversations"
  on public.messages
  for delete
  to authenticated
  using (
    auth.uid() = user_id
    and exists (
      select 1 from public.conversations c
      where c.id = conversation_id and c.user_id = auth.uid()
    )
  );

-- 7. Least-privilege grants
revoke all on public.conversations, public.messages from anon;
grant select, insert, update, delete on public.conversations, public.messages to authenticated;
revoke all on function public.search_conversations(text, boolean, integer, integer) from public, anon;
grant execute on function public.search_conversations(text, boolean, integer, integer) to authenticated;

-- 8. Realtime replication for multi-device synchronization
do $$
begin
  if exists (select 1 from pg_publication where pubname = 'supabase_realtime') then
    if not exists (
      select 1 from pg_publication_tables
      where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'conversations'
    ) then
      alter publication supabase_realtime add table public.conversations;
    end if;
    if not exists (
      select 1 from pg_publication_tables
      where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'messages'
    ) then
      alter publication supabase_realtime add table public.messages;
    end if;
  end if;
end $$;
