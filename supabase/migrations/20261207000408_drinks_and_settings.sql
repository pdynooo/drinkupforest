-- 물 기록: 기기가 만든 id 로 올려서 같은 기록을 두 번 올려도 하나다. 지우기는 deleted 로 표시해 다른 기기도 알게 한다.
create table public.drinks (
  id uuid primary key,
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  day date not null,
  t timestamptz not null,
  ml integer not null check (ml between 1 and 5000),
  deleted boolean not null default false,
  updated_at timestamptz not null default now()
);
create index drinks_user_updated on public.drinks (user_id, updated_at);

-- 설정 · 오늘 출근 기록: 사용자당 한 줄
create table public.settings (
  user_id uuid primary key default auth.uid() references auth.users(id) on delete cascade,
  data jsonb not null default '{}'::jsonb check (pg_column_size(data) < 4000),
  work jsonb check (work is null or pg_column_size(work) < 500),
  updated_at timestamptz not null default now()
);

-- updated_at 은 서버 시계로만 정한다(기기 시계가 틀려도 동기화 순서가 맞게)
create function public.touch_updated_at() returns trigger
language plpgsql set search_path = '' as $$
begin new.updated_at := now(); return new; end $$;
create trigger drinks_touch before insert or update on public.drinks for each row execute function public.touch_updated_at();
create trigger settings_touch before insert or update on public.settings for each row execute function public.touch_updated_at();

alter table public.drinks enable row level security;
alter table public.settings enable row level security;

create policy "본인 기록 보기" on public.drinks for select to authenticated using (user_id = (select auth.uid()));
create policy "본인 기록 넣기" on public.drinks for insert to authenticated with check (user_id = (select auth.uid()));
create policy "본인 기록 고치기" on public.drinks for update to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy "본인 설정 보기" on public.settings for select to authenticated using (user_id = (select auth.uid()));
create policy "본인 설정 넣기" on public.settings for insert to authenticated with check (user_id = (select auth.uid()));
create policy "본인 설정 고치기" on public.settings for update to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));

revoke all on public.drinks, public.settings from anon;
grant select, insert, update on public.drinks, public.settings to authenticated;
