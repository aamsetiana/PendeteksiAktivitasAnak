-- =============================================================================
--  0011_child_data_rights.sql — Hak subjek data: ekspor & hapus permanen anak
--
--  **Celah yang ditutup:** `PRD.md` FR-15 AC2 ("Hapus semua data anak"),
--  `RANCANGAN.md` §10.1 ("hak subjek data: hapus"), dan `SECURITY-PRIVACY.md`
--  §5 menjanjikan tombol "Hapus data anak" yang menghapus permanen. Tombol itu
--  belum pernah ada, dan ternyata **tidak bisa dibuat** tanpa perbaikan di bawah:
--  `delete from children` gagal dengan
--    insert or update on table "policy_meta" violates foreign key constraint
--  karena trigger `bump_policy_version` (0003) mencoba menulis `policy_meta`
--  untuk anak yang sedang dihapus. Semua tabel aturan memakai `on delete
--  cascade` ke `children`, jadi penghapusan anak memicu trigger itu untuk setiap
--  baris aturan yang ikut terhapus — dan gagal. Artinya hak hapus di UU PDP
--  No. 27/2022 tidak bisa dijalankan sama sekali, bahkan oleh operator.
--
--  **Kenapa diperbaiki di fungsi trigger, bukan dengan mematikan trigger:**
--  trigger yang dimatikan saat penghapusan berarti perubahan aturan lain
--  kehilangan jejak audit. Yang salah hanya perilakunya pada baris yang anaknya
--  sudah tidak ada — di situ tidak ada versi aturan yang perlu dinaikkan dan
--  tidak ada keluarga yang perlu dicatat.
--
--  **Kenapa audit juga dilewati saat cascade:** `log_policy_change` menyimpan
--  `to_jsonb(old)` — nama paket, nama jadwal, dan `child_id`. Menulis baris itu
--  saat anak sedang dihapus berarti data anak tetap tersimpan setelah orang tua
--  meminta penghapusan permanen.
-- =============================================================================

-- -----------------------------------------------------------------------------
--  Versi aturan: jangan menaikkan `policy_meta` untuk anak yang sudah hilang.
--
--  Definisi selebihnya sama dengan `0003_triggers.sql`; `create or replace`
--  menjaga fungsi ini tetap `security definer` seperti semula.
-- -----------------------------------------------------------------------------
create or replace function bump_policy_version()
returns trigger language plpgsql security definer set search_path = public as $$
declare
    cid uuid;
begin
    cid := coalesce(new.child_id, old.child_id);

    -- Baris ini ikut terhapus karena `children` dihapus (cascade), atau anaknya
    -- memang sudah tidak ada. `policy_meta` punya FK ke `children`, jadi menulis
    -- ke sana justru menggagalkan seluruh penghapusan.
    if not exists (select 1 from children where id = cid) then
        return coalesce(new, old);
    end if;

    insert into policy_meta (child_id, version, updated_at)
        values (cid, 1, now())
    on conflict (child_id) do update
        set version = policy_meta.version + 1,
            updated_at = now();
    return coalesce(new, old);
end;
$$;

-- -----------------------------------------------------------------------------
--  Audit aturan: jangan menulis jejak baru yang memuat data anak yang sedang
--  dihapus.
-- -----------------------------------------------------------------------------
create or replace function log_policy_change()
returns trigger language plpgsql security definer set search_path = public as $$
declare
    cid uuid := coalesce(new.child_id, old.child_id);
begin
    if not exists (select 1 from children where id = cid) then
        return coalesce(new, old);
    end if;

    insert into audit_log (actor_id, family_id, action, target, detail)
    values (
        auth.uid(),
        child_family(cid),
        tg_op,
        tg_table_name,
        to_jsonb(coalesce(new, old))
    );
    return coalesce(new, old);
end;
$$;

-- -----------------------------------------------------------------------------
--  Akun auth perangkat anak, disimpan agar bisa dihapus saat anak dihapus.
--
--  `pair-redeem` membuat satu baris `auth.users` per perangkat (email sintetis
--  `device-<uuid>@penjagaanak.internal`, klaim `device_id` + `child_id` di
--  `app_metadata`). Tanpa kolom ini, penghapusan anak meninggalkan akun auth
--  yatim: token perangkat yang sudah bocor tetap bisa di-refresh selamanya dan
--  `app_metadata` masih menyebut `child_id` anak yang sudah dihapus.
-- -----------------------------------------------------------------------------
alter table devices
    add column if not exists auth_user_id uuid references auth.users (id) on delete set null;

comment on column devices.auth_user_id is
    'Akun auth perangkat (dibuat pair-redeem). Dihapus bersama anak (FR-15 AC2).';

-- -----------------------------------------------------------------------------
--  Indeks untuk mencari baris audit milik satu anak saat penghapusan.
--
--  `audit_log` tidak punya kolom `child_id` (detail-nya jsonb bebas bentuk), jadi
--  pencarian memakai `detail->>'child_id'`. Tanpa indeks, setiap penghapusan
--  memindai seluruh audit_log — tabel yang tumbuh paling cepat di sistem ini.
-- -----------------------------------------------------------------------------
create index if not exists idx_audit_log_child_detail
    on audit_log ((detail ->> 'child_id'));

-- -----------------------------------------------------------------------------
--  Hapus permanen seluruh data satu anak (FR-15 AC2).
--
--  **Kenapa satu fungsi, bukan sederet DELETE dari Edge Function:** penghapusan
--  yang terputus di tengah (jaringan, timeout, galat tak terduga) meninggalkan
--  data anak setengah terhapus — dan orang tua mengira sudah selesai. Fungsi ini
--  berjalan dalam satu transaksi: semuanya terhapus, atau tidak sama sekali.
--
--  **Kenapa `p_actor` dikirim, bukan `auth.uid()`:** fungsi ini dipanggil Edge
--  Function dengan service role, yang tidak membawa JWT pengguna. Aktor dicatat
--  eksplisit supaya jejak audit tetap menyebut siapa yang meminta penghapusan.
--  Karena itu hak eksekusinya dicabut dari `public`/`anon`/`authenticated`
--  (lihat bagian hak eksekusi di bawah) — kalau tidak, siapa pun bisa menghapus
--  data anak orang lain dengan mengarang `p_actor`.
--
--  **Yang ikut terhapus (cascade dari `children`):** devices, pairing_codes,
--  app_rules, category_rules, web_rules, web_category_policy, schedules,
--  policy_meta, daily_limits, access_requests, time_grants, usage_daily, alerts,
--  app_events, web_events, device_tokens.
--
--  **Yang dihapus terpisah:** baris `audit_log` yang `detail->>'child_id'`-nya
--  anak ini — isinya salinan baris aturan (nama paket, nama jadwal) yang tidak
--  boleh tertinggal setelah penghapusan permanen.
--
--  **Yang sengaja DIBUAT, bukan dihapus:** satu baris `audit_log` berisi
--  penghapusan itu sendiri (aktor, waktu, jumlah baris) **tanpa** data anak
--  selain UUID. Akuntabilitas (SECURITY-PRIVACY.md §2) menuntut bukti bahwa
--  penghapusan benar terjadi; tanpa itu, permintaan "hapus data saya" tidak bisa
--  dibuktikan telah dijalankan. UUID saja tidak mengidentifikasi anak.
--
--  Mengembalikan `null` bila anak tidak ada (atau sudah dihapus) — pemanggil
--  menjawab 404, bukan 200 yang mengarang keberhasilan.
-- -----------------------------------------------------------------------------
create or replace function delete_child_data(p_child uuid, p_actor uuid)
returns jsonb language plpgsql security definer set search_path = public as $$
declare
    v_family uuid;
    v_counts jsonb;
begin
    select family_id into v_family from children where id = p_child;
    if v_family is null then
        return null;
    end if;

    -- Hitung sebelum dihapus: sesudahnya angkanya sudah tidak bisa dibaca, dan
    -- justru angka inilah yang ditunjukkan ke orang tua sebagai bukti.
    select jsonb_build_object(
        'children', 1,
        'devices', (select count(*) from devices where child_id = p_child),
        'app_rules', (select count(*) from app_rules where child_id = p_child),
        'category_rules', (select count(*) from category_rules where child_id = p_child),
        'web_rules', (select count(*) from web_rules where child_id = p_child),
        'web_category_policy', (select count(*) from web_category_policy where child_id = p_child),
        'schedules', (select count(*) from schedules where child_id = p_child),
        'daily_limits', (select count(*) from daily_limits where child_id = p_child),
        'access_requests', (select count(*) from access_requests where child_id = p_child),
        'time_grants', (select count(*) from time_grants where child_id = p_child),
        'usage_daily', (select count(*) from usage_daily where child_id = p_child),
        'alerts', (select count(*) from alerts where child_id = p_child),
        'app_events', (
            select count(*) from app_events e
            join devices d on d.id = e.device_id
            where d.child_id = p_child
        ),
        'web_events', (
            select count(*) from web_events e
            join devices d on d.id = e.device_id
            where d.child_id = p_child
        )
    ) into v_counts;

    -- Satu pernyataan: seluruh tabel anak terhapus lewat cascade.
    delete from children where id = p_child;

    -- Jejak aturan memuat salinan baris aturan (nama paket, nama jadwal).
    delete from audit_log where detail ->> 'child_id' = p_child::text;

    insert into audit_log (actor_id, family_id, action, target, detail)
    values (
        p_actor,
        v_family,
        'delete',
        'children',
        jsonb_build_object('child_id', p_child, 'deleted', v_counts)
    );

    return v_counts;
end;
$$;

comment on function delete_child_data(uuid, uuid) is
    'Hapus permanen seluruh data satu anak + catat penghapusannya (FR-15 AC2).';

-- -----------------------------------------------------------------------------
--  Hak eksekusi.
--
--  Sama seperti `0009`: fungsi di schema `public` diekspos PostgREST sebagai RPC.
--  `delete_child_data` menerima `p_actor` dari pemanggil, jadi bila bisa
--  dipanggil langsung lewat RPC, siapa pun yang punya JWT bisa menghapus data
--  anak keluarga lain. Postgres memberi EXECUTE ke `PUBLIC` secara default —
--  cabut dulu, baru berikan ke `service_role` (Edge Function).
-- -----------------------------------------------------------------------------
revoke all on function delete_child_data(uuid, uuid) from public;

do $$
begin
    if exists (select 1 from pg_roles where rolname = 'anon') then
        execute 'revoke all on function delete_child_data(uuid, uuid) from anon';
    end if;
    if exists (select 1 from pg_roles where rolname = 'authenticated') then
        execute 'revoke all on function delete_child_data(uuid, uuid) from authenticated';
    end if;
    if exists (select 1 from pg_roles where rolname = 'service_role') then
        execute 'grant execute on function delete_child_data(uuid, uuid) to service_role';
    end if;
end $$;
