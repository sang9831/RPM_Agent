-- Supabase (PostgreSQL + PostGIS) 스키마 초안
create extension if not exists postgis;

create table if not exists courses (
    id               text primary key,          -- olle-14, dulle-1 ...
    name             text not null,
    category         text not null,             -- OLLE / DULLE
    type             text not null,             -- SEA / FOREST / ISLAND
    region           text not null,             -- JEJU_EAST / JEJU_WEST / SEOGWIPO_EAST / SEOGWIPO_WEST / CHUJA(추자도)
    length_km        numeric(5,2),
    walk_minutes     int,
    start_name       text,
    start_address    text,
    end_name         text,
    end_address      text,
    waypoints        text[],
    tags             jsonb not null default '{}',
    intro_text       text,                      -- AI가 미리 생성한 소개글
    route            geography(LineStringZ, 4326),
    data_checked_at  date,
    source_url       text
);
create index if not exists courses_route_gix on courses using gist (route);

create table if not exists rpm_stations (
    id        text primary key,
    name      text not null,
    address   text,
    location  geography(Point, 4326) not null,
    services  text[]
);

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

-- 근처 코스: 경로 위 가장 가까운 지점까지의 직선거리
-- select id, st_distance(route, st_makepoint(:lng, :lat)::geography) / 1000 as km
--   from courses order by km limit 5;
