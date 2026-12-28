-- =============================================================================
--  0007_daily_limit_total.sql — Batas pemakaian total semua aplikasi per hari
--
--  **Mengapa tabel baru, bukan kolom di `children`:** batas ini adalah *aturan*
--  yang ditegakkan di HP anak, jadi ia harus naik `policy_meta.version` dan
--  tercatat di `audit_log` seperti aturan lain (`0003_triggers.sql`). Kolom di
--  `children` tidak punya trigger itu, dan RLS `children` memberi pemilik hak
--  tulis penuh — perubahan batas akan lolos tanpa jejak.
--
--  `daily_limit_min` boleh NULL: artinya orang tua **belum menetapkan** batas
--  total. Dibedakan dari angka bawaan — launcher tidak boleh menampilkan "1 jam
--  tersisa" untuk batas yang tidak pernah dipilih orang tua (Larangan L8).
-- =============================================================================

create table if not exists daily_limits (
    child_id uuid primary key references children (id) on delete cascade,
    -- 1..1440 menit (24 jam), sama dengan batas atas batas per aplikasi.
    -- Nilai di luar itu pasti salah ketik dan akan mengunci HP anak sepanjang hari.
    daily_limit_min int check (daily_limit_min is null or daily_limit_min between 1 and 1440),
    updated_at timestamptz not null default now()
);

comment on table daily_limits is
    'Batas pemakaian total semua aplikasi per hari (menit). NULL = belum ditetapkan orang tua.';
comment on column daily_limits.daily_limit_min is
    'Batas total harian dalam menit (1..1440); NULL = orang tua belum menetapkan batas.';

-- ---------------------------------------------------------------------------
--  RLS: pemilik membaca/menulis, perangkat hanya membaca anaknya sendiri.
--  Tanpa policy = deny, jadi tabel ini wajib masuk daftar.
-- ---------------------------------------------------------------------------
alter table daily_limits enable row level security;

drop policy if exists daily_limits_owner on daily_limits;
create policy daily_limits_owner on daily_limits
    for all using (is_family_owner(child_family(child_id)))
    with check (is_family_owner(child_family(child_id)));

drop policy if exists daily_limits_device_read on daily_limits;
create policy daily_limits_device_read on daily_limits
    for select using (device_owns_child(child_id));

-- ---------------------------------------------------------------------------
--  Trigger: naikkan policy_meta.version + catat ke audit_log.
--  Tanpa ini perangkat anak tidak pernah tahu batas total berubah (polling
--  `/policy` memakai `since >= version` → 304).
-- ---------------------------------------------------------------------------
drop trigger if exists trg_daily_limits_ver on daily_limits;
create trigger trg_daily_limits_ver
    after insert or update or delete on daily_limits
    for each row execute function bump_policy_version();

drop trigger if exists trg_daily_limits_audit on daily_limits;
create trigger trg_daily_limits_audit
    after insert or update or delete on daily_limits
    for each row execute function log_policy_change();
