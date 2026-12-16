-- Kharcha cloud backup schema. Run once in your Supabase project's SQL editor.
-- The phone is the source of truth; this is a copy you can view online. Row-level security means
-- each login can only read and write its own rows.

-- Payments synced from the phone. local_id is the phone's own id for the row.
create table public.txns (
  user_id      uuid not null default auth.uid() references auth.users (id) on delete cascade,
  local_id     bigint not null,
  source       text not null,
  time         timestamptz not null,
  amount_paisa bigint not null,
  amount_rs    numeric generated always as (amount_paisa / 100.0) stored,
  payee        text not null default '',
  is_credit    boolean not null,
  category     text not null check (char_length(category) between 1 and 40), -- built-in or your own, e.g. Food, Gym
  unreadable   boolean not null default false,
  raw          text not null,
  note         text not null default '',
  reviewed     boolean not null default false,
  updated_at   timestamptz not null default now(),
  primary key (user_id, local_id)
);
create index txns_user_time on public.txns (user_id, time desc);

-- Payees you've categorized, so the next payment to them is sorted automatically.
create table public.rules (
  user_id   uuid not null default auth.uid() references auth.users (id) on delete cascade,
  payee_key text not null,
  category  text not null check (char_length(category) between 1 and 40),
  primary key (user_id, payee_key)
);

alter table public.txns enable row level security;
alter table public.rules enable row level security;

create policy "own txns" on public.txns for all to authenticated
  using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "own rules" on public.rules for all to authenticated
  using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);

create function public.touch_updated_at() returns trigger language plpgsql set search_path = '' as $$
begin new.updated_at := now(); return new; end $$;
create trigger txns_touch before update on public.txns for each row execute function public.touch_updated_at();

-- Monthly totals per category (spending only). Runs as the caller, so RLS applies.
create view public.monthly_spending with (security_invoker = true) as
select user_id,
       date_trunc('month', time at time zone 'Asia/Kathmandu')::date as month,
       category,
       sum(amount_paisa) / 100.0 as total_rs,
       count(*) as payments
from public.txns
where not is_credit and not unreadable and category <> 'Transfer'
group by 1, 2, 3;
