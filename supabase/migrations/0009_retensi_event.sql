-- =============================================================================
--  0009_retensi_event.sql — Retensi event mentah + pembersihan alert
--
--  **Celah yang ditutup:** `DATABASE.md` §6 dan `SECURITY-PRIVACY.md` sudah
--  menjanjikan `prune_events` ("hapus event > 30 hari") dan `purge_old_alerts`
--  ("hapus alert > 90 hari"), tetapi keduanya belum pernah ada. Akibatnya event
--  mentah — nama aplikasi + jam pemakaian anak, data paling sensitif di sistem
--  ini — tersimpan selamanya, bertentangan dengan NFR-02 (retensi terbatas) dan
--  PRD FR-04 AC3 (retensi 7–30 hari).
--
--  **Kenapa `aggregate_usage_range` ikut diperbaiki di sini:** begitu event
--  mentah benar-benar dipangkas, hitung ulang dari event yang **sebagian sudah
--  dihapus** akan menghasilkan angka lebih kecil lalu **menurunkan**
--  `usage_daily` yang dulu benar — laporan orang tua berubah mundur tanpa sebab
--  yang terlihat (Larangan L8). `usage_daily` adalah catatan jangka panjang
--  (`DATABASE.md` §1.4: "agregat lebih lama"), jadi hitung ulang tidak boleh
--  menurunkannya.
-- =============================================================================

-- -----------------------------------------------------------------------------
--  Masa retensi event mentah — satu sumber kebenaran.
--
--  Batas 7..30 hari datang dari PRD FR-04 AC3. Bisa diubah tanpa migrasi:
--    alter database postgres set app.event_retention_days = '14';
--  Nilai di luar rentang dijepit, bukan ditolak: job pembersih yang menolak
--  berjalan karena salah konfigurasi berarti data anak tetap tersimpan
--  selamanya. Konfigurasi rusak (mis. 'abc') juga jatuh ke bawaan 30 hari
--  dengan alasan yang sama — `current_setting(...)::int` biasa akan melempar
--  galat dan menggagalkan seluruh job.
-- -----------------------------------------------------------------------------
create or replace function event_retention_days()
returns int language plpgsql stable as $$
declare
    mentah text := nullif(current_setting('app.event_retention_days', true), '');
    hari int;
begin
    if mentah is null then
        return 30;
    end if;
    begin
        hari := mentah::int;
    exception
        when invalid_text_representation or numeric_value_out_of_range then
            return 30;
    end;
    return greatest(7, least(30, hari));
end;
$$;

comment on function event_retention_days() is
    'Masa retensi event mentah (hari), 7..30. Bawaan 30; diatur lewat app.event_retention_days.';

-- -----------------------------------------------------------------------------
--  Hitung ulang tidak boleh menurunkan angka yang sudah tercatat.
--
--  `usage_daily` diringkas dari `app_events` yang bersifat append-only dan
--  di-dedup saat masuk (`event_id`), jadi satu-satunya sebab hasil hitung ulang
--  lebih kecil adalah event mentahnya sudah dipangkas retensi. `greatest`
--  mempertahankan angka lama untuk hari yang eventnya sudah tidak utuh.
--
--  Konsekuensi yang diterima: angka yang terlanjur terlalu **tinggi** karena bug
--  tidak bisa diperbaiki lewat hitung ulang. Itu disengaja — memilih menampilkan
--  angka yang mungkin terlalu tinggi daripada menurunkan angka yang sudah benar
--  setiap kali job pembersih berjalan.
--
--  Definisi selebihnya sama persis dengan `0006_usage_local_day.sql`; `create or
--  replace` menjaga hak eksekusi yang sudah dicabut dari `public` di sana.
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
    do update set total_ms = greatest(usage_daily.total_ms, excluded.total_ms);
$$;

-- -----------------------------------------------------------------------------
--  Job: pangkas event mentah yang melewati masa retensi.
--
--  Dihapus per baris, bukan dengan `drop table` partisi: retensi bisa lebih
--  pendek dari satu bulan (7 hari), sehingga satu partisi bulanan bisa memuat
--  event yang sudah kedaluwarsa **dan** yang masih berlaku. Partisi kosong yang
--  tertinggal tidak berisi data dan tidak mengubah hasil laporan.
--
--  Batasnya `ts` (waktu kejadian), bukan `local_day`: `ts` yang dipakai partisi
--  sehingga pemindaian hanya menyentuh partisi lama.
-- -----------------------------------------------------------------------------
create or replace function job_prune_events()
returns void language plpgsql security definer set search_path = public as $$
declare
    cutoff timestamptz := now() - make_interval(days => event_retention_days());
begin
    delete from app_events where ts < cutoff;
    delete from web_events where ts < cutoff;
end;
$$;

-- -----------------------------------------------------------------------------
--  Job: buang alert lama.
--
--  90 hari, terpisah dari retensi event: alert adalah catatan kejadian untuk
--  orang tua (HP offline, tamper), bukan jejak pemakaian anak, jadi wajar
--  disimpan lebih lama daripada event mentah.
-- -----------------------------------------------------------------------------
create or replace function job_purge_old_alerts()
returns void language plpgsql security definer set search_path = public as $$
begin
    delete from alerts where created_at < now() - interval '90 days';
end;
$$;

-- -----------------------------------------------------------------------------
--  Hak eksekusi.
--
--  Sama seperti `0006`: fungsi di schema `public` diekspos PostgREST sebagai RPC
--  ke siapa pun yang punya JWT. `job_prune_events()` menghapus data **semua
--  keluarga** dan `job_purge_old_alerts()` menghapus alert semua keluarga —
--  keduanya tidak boleh bisa dipanggil dari aplikasi. Postgres memberi EXECUTE
--  ke `PUBLIC` secara default, jadi `public` harus dicabut lebih dulu, baru
--  diberikan ke `service_role`. Cron berjalan sebagai pemilik database sehingga
--  tetap bisa memanggilnya.
--
--  Dijaga blok DO karena peran Supabase itu tidak ada di Postgres biasa.
-- -----------------------------------------------------------------------------
revoke all on function job_prune_events() from public;
revoke all on function job_purge_old_alerts() from public;

do $$
begin
    if exists (select 1 from pg_roles where rolname = 'anon') then
        execute 'revoke all on function job_prune_events() from anon';
        execute 'revoke all on function job_purge_old_alerts() from anon';
    end if;
    if exists (select 1 from pg_roles where rolname = 'authenticated') then
        execute 'revoke all on function job_prune_events() from authenticated';
        execute 'revoke all on function job_purge_old_alerts() from authenticated';
    end if;
    if exists (select 1 from pg_roles where rolname = 'service_role') then
        execute 'grant execute on function job_prune_events() to service_role';
        execute 'grant execute on function job_purge_old_alerts() to service_role';
    end if;
end $$;

-- -----------------------------------------------------------------------------
--  Jadwal.
--
--  03:30 WIB, setengah jam setelah `repair_usage_daily` (03:00 WIB) selesai —
--  job hitung ulang tidak boleh berjalan bersamaan dengan pembersihan yang
--  sedang menghapus sumber datanya. Urutan ini bukan pengaman kebenaran
--  (angka lama sudah dilindungi `greatest`), hanya menghindari berebut kunci.
-- -----------------------------------------------------------------------------
do $$
begin
    perform cron.unschedule('prune_events')
        where exists (select 1 from cron.job where jobname = 'prune_events');
    perform cron.unschedule('purge_old_alerts')
        where exists (select 1 from cron.job where jobname = 'purge_old_alerts');

    perform cron.schedule('prune_events', '30 20 * * *', 'select job_prune_events()');
    perform cron.schedule('purge_old_alerts', '45 20 * * *', 'select job_purge_old_alerts()');
exception
    when others then
        raise notice 'pg_cron tidak tersedia/aktif — job tidak dijadwalkan: %', sqlerrm;
end $$;
