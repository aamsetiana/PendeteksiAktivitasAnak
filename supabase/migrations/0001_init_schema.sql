-- =============================================================================
--  0001_init_schema.sql — Skema awal Penjaga Anak
--  Sumber: RANCANGAN.md §5.1 + DATABASE.md §3 (penguatan).
--  Semua tabel memakai RLS (lihat 0002_rls.sql).
-- =============================================================================

create extension if not exists pgcrypto;

-- ---------- Inti keluarga & perangkat ----------
create table if not exists families (
    id uuid primary key default gen_random_uuid(),
    owner_id uuid references auth.users (id) on delete set null,
    created_at timestamptz not null default now()
);

create table if not exists children (
    id uuid primary key default gen_random_uuid(),
    family_id uuid not null references families (id) on delete cascade,
    name text,
    birth_year int,
    age_profile text check (age_profile in ('sd_awal', 'sd_akhir')),
    created_at timestamptz not null default now()
);

create table if not exists devices (
    id uuid primary key default gen_random_uuid(),
    child_id uuid not null references children (id) on delete cascade,
    fcm_token text,
    model text,
    mode text not null default 'standard' check (mode in ('standard', 'device_owner')),
    agent_version text,
    policy_version_applied int not null default 0,
    last_seen timestamptz,
    heartbeat_at timestamptz,
    battery_pct int,
    apps_reported_at timestamptz,
    protection_ok boolean not null default true,
    created_at timestamptz not null default now()
);

create table if not exists pairing_codes (
    code text primary key,
    child_id uuid references children (id) on delete cascade,
    expires_at timestamptz not null,
    used boolean not null default false,
    attempts int not null default 0
);

create table if not exists device_tokens (
    device_id uuid not null references devices (id) on delete cascade,
    token_hash text not null,
    created_at timestamptz not null default now(),
    revoked_at timestamptz,
    primary key (device_id, token_hash)
);

-- ---------- Aturan (dievaluasi offline di perangkat) ----------
create table if not exists app_rules (
    child_id uuid not null references children (id) on delete cascade,
    package_name text not null,
    app_label text,
    category text,
    status text not null check (status in ('allowed', 'blocked', 'pending', 'limited')),
    daily_limit_min int,
    primary key (child_id, package_name)
);

create table if not exists category_rules (
    child_id uuid not null references children (id) on delete cascade,
    category text not null,
    status text not null check (status in ('allowed', 'blocked', 'limited')),
    daily_limit_min int,
    primary key (child_id, category)
);

create table if not exists web_rules (
    child_id uuid not null references children (id) on delete cascade,
    domain text not null,
    status text not null check (status in ('allow', 'block')),
    primary key (child_id, domain)
);

create table if not exists web_category_policy (
    child_id uuid not null references children (id) on delete cascade,
    category text not null,
    action text not null check (action in ('allow', 'block')),
    primary key (child_id, category)
);

create table if not exists schedules (
    id uuid primary key default gen_random_uuid(),
    child_id uuid not null references children (id) on delete cascade,
    name text,
    days int[] not null default '{}',
    start_time time not null,
    end_time time not null,
    mode text not null check (mode in ('lock_all', 'allow_only')),
    allowed_packages text[] not null default '{}'
);

create table if not exists policy_meta (
    child_id uuid primary key references children (id) on delete cascade,
    version int not null default 1,
    updated_at timestamptz not null default now()
);

-- ---------- Permintaan izin & grant ----------
create table if not exists access_requests (
    id uuid primary key default gen_random_uuid(),
    child_id uuid not null references children (id) on delete cascade,
    target_type text not null check (target_type in ('app', 'domain')),
    target text not null,
    reason text,
    status text not null default 'pending' check (status in ('pending', 'approved', 'denied', 'expired')),
    grant_minutes int,
    created_at timestamptz not null default now(),
    decided_at timestamptz
);

create table if not exists time_grants (
    id uuid primary key default gen_random_uuid(),
    child_id uuid not null references children (id) on delete cascade,
    target text not null,
    expires_at timestamptz not null
);

-- ---------- Event (dipartisi per bulan) ----------
create table if not exists app_events (
    device_id uuid not null references devices (id) on delete cascade,
    event_id uuid not null,
    ts timestamptz not null,
    package_name text not null,
    event text,
    duration_ms int,
    primary key (event_id, ts)
) partition by range (ts);

create table if not exists web_events (
    device_id uuid not null references devices (id) on delete cascade,
    event_id uuid not null,
    ts timestamptz not null,
    domain text not null,
    action text,
    primary key (event_id, ts)
) partition by range (ts);

-- Partisi awal (bulan berjalan) — job bulanan menambah berikutnya.
do $$
declare
    start_ts timestamptz := date_trunc('month', now());
    end_ts   timestamptz := start_ts + interval '1 month';
    part_app text := 'app_events_' || to_char(start_ts, 'YYYYMM');
    part_web text := 'web_events_' || to_char(start_ts, 'YYYYMM');
begin
    execute format(
        'create table if not exists %I partition of app_events for values from (%L) to (%L)',
        part_app, start_ts, end_ts);
    execute format(
        'create table if not exists %I partition of web_events for values from (%L) to (%L)',
        part_web, start_ts, end_ts);
end $$;

-- ---------- Agregat & peringatan ----------
create table if not exists usage_daily (
    child_id uuid not null references children (id) on delete cascade,
    day date not null,
    package_name text not null,
    total_ms bigint not null default 0,
    primary key (child_id, day, package_name)
);

create table if not exists alerts (
    id uuid primary key default gen_random_uuid(),
    child_id uuid not null references children (id) on delete cascade,
    type text not null,
    detail text,
    created_at timestamptz not null default now(),
    seen boolean not null default false
);

create table if not exists audit_log (
    id uuid primary key default gen_random_uuid(),
    actor_id uuid references auth.users (id) on delete set null,
    family_id uuid references families (id) on delete set null,
    action text,
    target text,
    detail jsonb,
    at timestamptz not null default now()
);

-- ---------- Indeks (DATABASE.md §7) ----------
create index if not exists idx_app_events_device_ts on app_events (device_id, ts desc);
create index if not exists idx_web_events_device_ts on web_events (device_id, ts desc);
create index if not exists idx_usage_daily_child_day on usage_daily (child_id, day);
create index if not exists idx_access_requests_child_status on access_requests (child_id, status, created_at desc);
create index if not exists idx_alerts_child_seen on alerts (child_id, seen, created_at desc);
create index if not exists idx_devices_child on devices (child_id);
create index if not exists idx_pairing_codes_expires on pairing_codes (expires_at);
