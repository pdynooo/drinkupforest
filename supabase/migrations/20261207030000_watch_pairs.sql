-- 워치 연결 코드(docs/안드로이드.md 「워치 연결 코드」). Edge Function watch-pair(service role)만 읽고 쓴다
create table public.watch_pairs (
  code text primary key check (code ~ '^[0-9]{6}$'),
  secret_hash text not null unique,          -- 워치만 아는 secret 의 SHA-256(원문은 저장하지 않는다)
  user_id uuid references auth.users on delete cascade,
  expires_at timestamptz not null,
  created_at timestamptz not null default now()
);
-- 연결 시도 기록: 한 계정이 코드를 마구 넣어 보지 못하게 센다
create table public.watch_pair_tries (
  user_id uuid not null references auth.users on delete cascade,
  at timestamptz not null default now()
);
create index watch_pair_tries_user_at on public.watch_pair_tries (user_id, at);
alter table public.watch_pairs enable row level security;
alter table public.watch_pair_tries enable row level security;
revoke all on public.watch_pairs, public.watch_pair_tries from anon, authenticated;

-- (2026-12-07 보안 리뷰) 로그인 없이 부르는 start 를 IP 별로 센다. IP 원문은 저장하지 않는다
create table public.watch_pair_starts (
  ip_hash text not null,
  at timestamptz not null default now()
);
create index watch_pair_starts_ip_at on public.watch_pair_starts (ip_hash, at);
alter table public.watch_pair_starts enable row level security;
revoke all on public.watch_pair_starts from anon, authenticated;
