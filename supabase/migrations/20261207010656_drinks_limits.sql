-- 한 계정이 넣을 수 있는 기록을 묶는다: 날짜는 최근 30일 ~ 내일, 계정당 2만 줄까지
create or replace function public.drinks_guard() returns trigger
language plpgsql security invoker set search_path = '' as $$
begin
  if new.day < current_date - 30 or new.day > current_date + 1 then
    raise exception 'day out of range' using errcode = '22023';
  end if;
  if tg_op = 'INSERT' and (select count(*) from public.drinks d where d.user_id = new.user_id) >= 20000 then
    raise exception 'too many rows' using errcode = '54000';
  end if;
  return new;
end $$;
drop trigger if exists drinks_guard on public.drinks;
create trigger drinks_guard before insert or update on public.drinks
  for each row execute function public.drinks_guard();
revoke execute on function public.drinks_guard() from public, anon, authenticated;
