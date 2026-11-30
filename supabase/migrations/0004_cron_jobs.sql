-- =============================================================================
--  0004_cron_jobs.sql — Job terjadwal (pg_cron)
--  Sumber: DATABASE.md §6. Butuh ekstensi pg_cron (tersedia di Supabase).
--  Jika pg_cron belum aktif, migration ini aman dilewati (lihat blok DO).
-- =============================================================================

-- pg_cron tersedia di Supabase (dashboard > Database > Extensions). Dibuat
-- secara defensif agar migrasi tidak gagal bila ekstensi belum tersedia.
do $$
begin
    create extension if not exists pg_cron;
exception
    when others then
        raise notice 'pg_cron tidak dapat dibuat — job tidak akan dijadwalkan: %', sqlerrm;
end $$;

-- ---------- Fungsi job ----------

-- Ringkas event hari kemarin ke usage_daily.
create or replace function job_aggregate_usage_daily()
returns void language sql security definer set search_path = public as $$
    insert into usage_daily (child_id, day, package_name, total_ms)
    select d.child_id,
           (e.ts at time zone 'UTC')::date as day,
           e.package_name,
           coalesce(sum(e.duration_ms), 0) as total_ms
    from app_events e
    join devices d on d.id = e.device_id
    where (e.ts at time zone 'UTC')::date = (now() at time zone 'UTC')::date - 1
    group by d.child_id, (e.ts at time zone 'UTC')::date, e.package_name
    on conflict (child_id, day, package_name)
    do update set total_ms = excluded.total_ms;
$$;

-- Tandai device offline bila last_seen lama.
create or replace function job_flag_offline_devices()
returns void language plpgsql security definer set search_path = public as $$
begin
    update devices
    set protection_ok = false
    where last_seen < now() - interval '45 minutes'
      and protection_ok = true;

    insert into alerts (child_id, type, detail)
    select d.child_id, 'device_offline', 'Perangkat tidak mengirim heartbeat > 45 menit'
    from devices d
    where d.last_seen < now() - interval '45 minutes'
      and d.protection_ok = false
      and not exists (
          select 1 from alerts a
          where a.child_id = d.child_id
            and a.type = 'device_offline'
            and a.created_at > now() - interval '6 hours'
      );
end;
$$;

-- Tutup permintaan izin yang lewat TTL (default 24 jam).
create or replace function job_expire_access_requests()
returns void language sql security definer set search_path = public as $$
    update access_requests
    set status = 'expired', decided_at = now()
    where status = 'pending'
      and created_at < now() - interval '24 hours';
$$;

-- Hapus grant kedaluwarsa.
create or replace function job_purge_expired_grants()
returns void language sql security definer set search_path = public as $$
    delete from time_grants where expires_at < now();
$$;

-- Buat partisi bulan depan (dijalankan tiap awal bulan).
create or replace function job_create_next_partition()
returns void language plpgsql security definer set search_path = public as $$
declare
    next_start timestamptz := date_trunc('month', now()) + interval '1 month';
    next_end   timestamptz := next_start + interval '1 month';
begin
    execute format(
        'create table if not exists %I partition of app_events for values from (%L) to (%L)',
        'app_events_' || to_char(next_start, 'YYYYMM'), next_start, next_end);
    execute format(
        'create table if not exists %I partition of web_events for values from (%L) to (%L)',
        'web_events_' || to_char(next_start, 'YYYYMM'), next_start, next_end);
end;
$$;

-- ---------- Jadwalkan (idempoten: hapus dulu nama yang sama) ----------
do $$
begin
    perform cron.unschedule('aggregate_usage_daily') where exists (select 1 from cron.job where jobname = 'aggregate_usage_daily');
    perform cron.unschedule('flag_offline_devices') where exists (select 1 from cron.job where jobname = 'flag_offline_devices');
    perform cron.unschedule('expire_access_requests') where exists (select 1 from cron.job where jobname = 'expire_access_requests');
    perform cron.unschedule('purge_expired_grants') where exists (select 1 from cron.job where jobname = 'purge_expired_grants');
    perform cron.unschedule('create_next_partition') where exists (select 1 from cron.job where jobname = 'create_next_partition');

    perform cron.schedule('aggregate_usage_daily', '0 18 * * *', 'select job_aggregate_usage_daily()');      -- 01:00 WIB
    perform cron.schedule('flag_offline_devices', '*/15 * * * *', 'select job_flag_offline_devices()');
    perform cron.schedule('expire_access_requests', '*/30 * * * *', 'select job_expire_access_requests()');
    perform cron.schedule('purge_expired_grants', '0 * * * *', 'select job_purge_expired_grants()');
    perform cron.schedule('create_next_partition', '0 1 1 * *', 'select job_create_next_partition()');
exception
    when others then
        raise notice 'pg_cron tidak tersedia/aktif — job tidak dijadwalkan: %', sqlerrm;
end $$;
