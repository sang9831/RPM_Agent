-- 회원·역할 (#122). Supabase 대시보드의 SQL Editor에서 한 번 실행합니다 (여러 번 실행해도 됨).
-- auth.users는 Supabase에만 있어서 schema.sql(코스 업로드 때 자동 실행)과 나눠 둡니다.

-- 사용자마다 한 줄. role이 admin이면 관리자 페이지에 들어갈 수 있음
create table if not exists public.profiles (
    id          uuid primary key references auth.users(id) on delete cascade,
    email       text,
    role        text not null default 'user' check (role in ('user', 'admin')),
    created_at  timestamptz not null default now()
);
-- 공개 API로는 못 읽게 정책 없이 RLS만 켬. 서버는 테이블 소유자로 접속해 영향 없음
alter table public.profiles enable row level security;

-- 가입하면(카카오·구글·이메일 모두) profiles에 user로 한 줄 추가
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer set search_path = ''
as $$
begin
  insert into public.profiles (id, email) values (new.id, new.email) on conflict (id) do nothing;
  return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
  after insert on auth.users
  for each row execute function public.handle_new_user();

-- 이 파일을 실행하기 전에 가입한 사용자도 채움
insert into public.profiles (id, email) select id, email from auth.users on conflict (id) do nothing;

-- 관리자 지정: 그 계정으로 한 번 로그인한 뒤 이메일을 넣어 실행
-- update public.profiles set role = 'admin' where email = '관리자@이메일';
