-- OVOBRIAN AI — Phase 3: Profiles Table, Constraints & Strict Row Level Security (RLS)
-- Apply this migration in your Supabase SQL Editor or via Supabase CLI (`supabase db push`).

create extension if not exists "pgcrypto";

create table if not exists public.profiles (
  id uuid primary key references auth.users (id) on delete cascade,
  full_name text not null default '' check (char_length(full_name) <= 120),
  avatar_url text check (
    avatar_url is null
    or avatar_url = ''
    or avatar_url ~* '^https://[^[:space:]]+$'
  ),
  preferred_theme text not null default 'system' check (
    preferred_theme in ('system', 'light', 'dark')
  ),
  account_status text not null default 'active' check (
    account_status in ('active', 'suspended', 'pending_deletion')
  ),
  created_at timestamptz not null default timezone('utc', now()),
  updated_at timestamptz not null default timezone('utc', now())
);

comment on table public.profiles is
  'User profiles linked 1:1 with auth.users. Ordinary users may only read and update safe profile fields on their own row.';

-- Automatically maintain updated_at and protect immutable/privileged columns.
create or replace function public.handle_profile_before_update()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  -- Block ordinary authenticated users from changing identity or privileged status fields.
  if auth.role() = 'authenticated' then
    if new.id is distinct from old.id then
      raise exception 'Cannot modify profile id';
    end if;
    if new.created_at is distinct from old.created_at then
      raise exception 'Cannot modify created_at';
    end if;
    if new.account_status is distinct from old.account_status then
      raise exception 'Cannot modify account_status';
    end if;
  end if;

  new.updated_at := timezone('utc', now());
  return new;
end;
$$;

drop trigger if exists trg_profiles_before_update on public.profiles;
create trigger trg_profiles_before_update
  before update on public.profiles
  for each row
  execute function public.handle_profile_before_update();

-- Automatically provision a profile row whenever a new auth.users record is created.
create or replace function public.handle_new_auth_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
  initial_name text;
  initial_avatar text;
begin
  initial_name := coalesce(
    nullif(trim(new.raw_user_meta_data ->> 'full_name'), ''),
    nullif(trim(new.raw_user_meta_data ->> 'name'), ''),
    ''
  );
  initial_avatar := nullif(trim(new.raw_user_meta_data ->> 'avatar_url'), '');
  if initial_avatar is not null and initial_avatar !~* '^https://[^[:space:]]+$' then
    initial_avatar := null;
  end if;

  insert into public.profiles (id, full_name, avatar_url)
  values (new.id, left(initial_name, 120), initial_avatar)
  on conflict (id) do nothing;

  return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
  after insert on auth.users
  for each row
  execute function public.handle_new_auth_user();

-- Enable strict Row Level Security.
alter table public.profiles enable row level security;
alter table public.profiles force row level security;

drop policy if exists "Users can read their own profile" on public.profiles;
create policy "Users can read their own profile"
  on public.profiles
  for select
  to authenticated
  using (auth.uid() = id);

drop policy if exists "Users can update their own profile" on public.profiles;
create policy "Users can update their own profile"
  on public.profiles
  for update
  to authenticated
  using (auth.uid() = id)
  with check (auth.uid() = id);

-- Explicitly disallow direct client INSERT or DELETE; creation uses the auth trigger
-- and deletion uses the authenticated server-side Edge Function (`delete-account`).
revoke insert, delete on public.profiles from anon, authenticated;
grant select, update (full_name, avatar_url, preferred_theme) on public.profiles to authenticated;
