-- Supabase (PostgreSQL + PostGIS) 스키마. 여러 번 실행해도 됩니다.
-- 코스 업로드(README "DB 연결")가 이 파일을 먼저 실행하므로 따로 적용하지 않아도 됩니다.
create extension if not exists postgis;

-- 코스는 courses.json의 항목을 그대로 data에 넣고, 거리 계산에 쓰는 경로만 따로 둡니다.
create table if not exists courses (
    id        text primary key,                        -- olle-14, dulle-1 ...
    position  int not null,                            -- courses.json 순서
    data      jsonb not null,
    route     geography(LineString, 4326) not null
);

-- 스테이션 예시 데이터. 서버는 아직 data/rpm.sample.json을 읽습니다 (startRoutes 등은 파일에만 있음).
create table if not exists rpm_stations (
    id        text primary key,
    name      text not null,
    address   text,
    location  geography(Point, 4326) not null,
    services  text[]
);

-- 기어 드롭 신청 (#34). 이름·연락처가 있어 시연 후 지웁니다 (README "신청 내역 삭제")
create table if not exists gear_drop_requests (
    id               uuid primary key default gen_random_uuid(),
    course_id        text references courses(id),
    items            jsonb not null,             -- [{gearId, size}]
    delivery_place   text not null,
    delivery_at      timestamptz not null,
    pickup_place     text not null,
    pickup_at        timestamptz not null,
    name             text not null,
    phone            text not null,
    consent          boolean not null,
    status           text not null default 'REQUESTED', -- REQUESTED / CONFIRMED / CANCELED
    created_at       timestamptz not null default now()
);
-- 신청한 사람의 Supabase 사용자 id (#122). 로그인 전에 들어온 신청은 비어 있음
alter table gear_drop_requests add column if not exists user_id uuid;

-- Supabase는 public 테이블을 공개 API로도 열어 둡니다. 정책 없이 RLS만 켜서 그 길을 막습니다.
-- 서버는 테이블 소유자(postgres)로 접속하므로 영향이 없습니다.
alter table courses enable row level security;
alter table rpm_stations enable row level security;
alter table gear_drop_requests enable row level security;
