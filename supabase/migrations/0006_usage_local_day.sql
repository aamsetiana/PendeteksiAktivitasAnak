-- =============================================================================
--  0006_usage_local_day.sql — Laporan harian memuat hari berjalan
--
--  **Masalah yang ditutup:** Beranda orang tua meminta `GET /reports/daily`
--  untuk **hari ini**, sedangkan `usage_daily` hanya diisi
--  `job_aggregate_usage_daily` sekali sehari (01:00 WIB) untuk **hari kemarin**.
--  Akibatnya "Aktivitas hari ini" selalu kosong sepanjang hari meskipun event
--  sudah masuk `app_events` (FR-04 AC1/AC2). Data baru muncul keesokan harinya.
--
--  **Masalah kedua yang ikut diperbaiki:** pengelompokan hari memakai tanggal
--  **UTC**. Untuk WIB (UTC+7), pemakaian 00:00–07:00 waktu setempat jatuh ke
--  tanggal UTC kemarin — laporan menampilkan "kemarin" untuk aktivitas pagi ini.
--  Satu-satunya pihak yang tahu hari lokal adalah HP anak, dan ia sudah
--  menghitungnya (`UsageSlice.day`) saat mencatat `daily_usage` lokal. Jadi
--  perangkat mengirim tanggal lokalnya per event (`local_day`), dan agregasi
--  mengelompokkan laporan memakai tanggal itu.
--
--  Perangkat yang belum mengirim `local_day` tetap dilayani dengan tanggal UTC
--  (kolom nullable + `coalesce`). Itu perkiraan, bukan kebenaran — tetapi lebih
--  baik daripada event yang hilang dari laporan.
-- =============================================================================

alter table app_events
    add column if not exists local_day date;

comment on column app_events.local_day is
    'Tanggal lokal perangkat anak saat pemakaian terjadi (dikirim klien). NULL = klien lama; agregasi memakai tanggal UTC sebagai perkiraan.';

-- Agregasi memindai beberapa hari terakhir per anak.
create index if not exists idx_app_events_local_day on app_events (local_day);

-- -----------------------------------------------------------------------------
--  Hitung ulang `usage_daily` dari event mentah untuk satu rentang hari.
--
--  Semua baris dihitung penuh dengan `sum(...)` lalu `on conflict do update`,
--  jadi idempoten: boleh dipanggil sesering apa pun, angka tidak menggandakan.
--
--  @param p_child  batasi ke satu anak (NULL = semua anak)
--  @param p_from   hari pertama yang dihitung ulang (inklusif)
--  @param p_to     hari terakhir (inklusif)
--
--  **Mengapa berupa rentang, bukan "N hari terakhir":** `events-batch`
--  memanggilnya dengan rentang yang **benar-benar ada di batch itu**. Perangkat
--  yang offline 4 hari lalu mengirim antriannya akan langsung mengisi hari-hari
--  lamanya, tanpa menunggu cron harian (FR-04 AC4).
--
--  **Batas aman:** jangan panggil dengan rentang melebihi masa retensi
--  `app_events` (`DATABASE.md` §1: 7–30 hari). Bila event mentah sudah dihapus
--  retensi, hitung ulang akan menurunkan angka yang dulu benar. Pemanggil di
--  bawah membatasi ke 7 hari; job pembersih event belum ada.
-- -----------------------------------------------------------------------------
create or replace function aggregate_usage_range(
    p_child uuid,
    p_from date,
    p_to date
)
returns void language sql security definer set search_path = public as $$
    insert into usage_daily (child_id, day, package_name, total_ms)
    select d.child_id,
           coalesce(e.local_day, (e.ts at time zone 'UTC')::date) as day,
           e.package_name,
           coalesce(sum(e.duration_ms), 0) as total_ms
    from app_events e
    join devices d on d.id = e.device_id
    where (p_child is null or d.child_id = p_child)
      and coalesce(e.local_day, (e.ts at time zone 'UTC')::date) between p_from and p_to
      -- Syarat `ts` hanya memangkas partisi yang dipindai. Kebenaran harinya
      -- tetap ditentukan `local_day` — tanggal lokal perangkat.
      and e.ts >= (p_from - 2)::timestamp at time zone 'UTC'
    group by d.child_id,
             coalesce(e.local_day, (e.ts at time zone 'UTC')::date),
             e.package_name
    on conflict (child_id, day, package_name)
    do update set total_ms = excluded.total_ms;
$$;

-- -----------------------------------------------------------------------------
--  Job cron: hitung ulang N hari terakhir untuk semua anak.
--
--  Sekarang hanya **jaring pengaman**. Laporan hari berjalan sudah diisi oleh
--  panggilan `aggregate_usage_range` dari `events-batch`, jadi jeda 15 menit
--  cukup dan jauh lebih ringan daripada tiap menit.
--
--  **Versi lama dibuang lebih dulu.** `0004` mendefinisikan
--  `job_aggregate_usage_daily()` tanpa argumen. `create or replace` dengan
--  signature berbeda TIDAK menggantinya — ia menambah **overload**, sehingga
--  `select job_aggregate_usage_daily()` menjadi ambigu
--  (`function ... is not unique`) dan job lama bisa tetap memanggil versi
--  "hari kemarin" yang salah. Karena itu fungsi lama di-drop eksplisit.
-- -----------------------------------------------------------------------------
drop function if exists job_aggregate_usage_daily();

create or replace function job_aggregate_usage_daily(p_days int default 3)
returns void language sql security definer set search_path = public as $$
    select aggregate_usage_range(
        null,
        -- Batas bawah: `p_days - 1` hari ke belakang. Batas atas `+ 1` hari
        -- karena zona waktu perangkat bisa di depan UTC (maks +14 jam), sehingga
        -- `local_day` bisa "lebih maju" dari tanggal UTC saat ini.
        (now() at time zone 'UTC')::date - (p_days - 1),
        (now() at time zone 'UTC')::date + 1
    );
$$;

-- -----------------------------------------------------------------------------
--  Hak eksekusi.
--
--  `aggregate_usage_range` dipanggil `events-batch` (service role). Fungsi ini
--  di schema `public` sehingga PostgREST mengeksposnya sebagai RPC ke siapa pun
--  yang punya JWT — padahal ia menulis ke `usage_daily` milik **semua** anak bila
--  dipanggil dengan `p_child = null`, dan bisa dipanggil dengan rentang hari
--  yang sudah dipangkas retensi untuk **menurunkan** angka yang dulu benar.
--
--  **`public` harus dicabut lebih dulu.** Postgres memberi EXECUTE ke `PUBLIC`
--  secara default, jadi mencabut dari `anon`/`authenticated` saja tidak cukup:
--  peran lain tetap mewarisi hak dari `PUBLIC` (terbukti saat diuji: peran baru
--  tanpa grant eksplisit masih bisa memanggil `aggregate_usage_range(null, …)`).
--  Setelah itu baru diberikan ke `service_role`.
--
--  Dijaga blok DO karena peran-peran Supabase itu tidak ada di Postgres biasa
--  (mis. saat migrasi diuji lokal tanpa Supabase).
-- -----------------------------------------------------------------------------
revoke all on function aggregate_usage_range(uuid, date, date) from public;

-- Job cron juga tidak untuk umum: ia menghitung ulang **semua** anak, jadi
-- panggilan berulang dari luar bisa membebani database tanpa perlu. Cron
-- berjalan sebagai pemilik database sehingga tetap bisa memanggilnya.
revoke all on function job_aggregate_usage_daily(int) from public;

do $$
begin
    if exists (select 1 from pg_roles where rolname = 'anon') then
        execute 'revoke all on function aggregate_usage_range(uuid, date, date) from anon';
    end if;
    if exists (select 1 from pg_roles where rolname = 'authenticated') then
        execute 'revoke all on function aggregate_usage_range(uuid, date, date) from authenticated';
    end if;
    if exists (select 1 from pg_roles where rolname = 'service_role') then
        execute 'grant execute on function aggregate_usage_range(uuid, date, date) to service_role';
    end if;
end $$;

-- -----------------------------------------------------------------------------
--  Jadwal.
-- -----------------------------------------------------------------------------
do $$
begin
    perform cron.unschedule('aggregate_usage_daily')
        where exists (select 1 from cron.job where jobname = 'aggregate_usage_daily');
    perform cron.unschedule('repair_usage_daily')
        where exists (select 1 from cron.job where jobname = 'repair_usage_daily');

    perform cron.schedule(
        'aggregate_usage_daily',
        '*/15 * * * *',
        'select job_aggregate_usage_daily(3)'
    );
    -- Harian 03:00 WIB: telusuri ulang 7 hari untuk event yang telat sinkron.
    perform cron.schedule(
        'repair_usage_daily',
        '0 20 * * *',
        'select job_aggregate_usage_daily(7)'
    );
exception
    when others then
        raise notice 'pg_cron tidak tersedia/aktif — job tidak dijadwalkan: %', sqlerrm;
end $$;
