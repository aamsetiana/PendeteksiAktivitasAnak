# DATABASE.md — Skema, RLS, dan Job Terjadwal

> Rujukan desain: `RANCANGAN.md` §5. Migrasi disimpan di `supabase/migrations/`.
> **Aturan:** semua tabel punya RLS aktif. Tidak ada tabel yang bisa dibaca lintas keluarga.

---

## 1. Prinsip Data

1. **Data minimal:** hanya nama aplikasi, domain, durasi. Tidak ada isi pesan/layar.
2. **Kepemilikan:** semua baris anak dapat ditelusuri ke `families.owner_id`.
3. **Perangkat terbatas:** token perangkat hanya bisa akses data anaknya sendiri.
4. **Retensi:** event mentah 7–30 hari; agregat `usage_daily` lebih lama.
5. **Audit:** perubahan aturan tercatat di `audit_log`.

---

## 2. ERD Ringkas

```
auth.users ──< families ──< children ──< devices
                                │
                                ├──< app_rules
                                ├──< category_rules
                                ├──< web_rules
                                ├──< web_category_policy
                                ├──< schedules
                                ├──< daily_limits          (1 baris/anak, batas total)
                                ├──< policy_meta
                                ├──< access_requests ──< time_grants
                                ├──< usage_daily
                                └──< alerts

devices ──< app_events / web_events   (milik device, turunan child)
```

---

## 3. Skema Dasar (ringkas)

Lihat `RANCANGAN.md` §5.1 untuk DDL awal. Perubahan/penguatan di bawah ini **wajib** diterapkan.

### 3.1 Tambahan kolom

```sql
-- devices
alter table devices add column heartbeat_at timestamptz;
alter table devices add column battery_pct int;
alter table devices add column apps_reported_at timestamptz;

-- pairing_codes
alter table pairing_codes add column attempts int default 0;

-- app_events / web_events (dedup)
alter table app_events add column event_id uuid;
alter table web_events add column event_id uuid;
create unique index app_events_event_id_ts on app_events (event_id, ts);
create unique index web_events_event_id_ts on web_events (event_id, ts);

-- app_events: tanggal lokal perangkat (migrasi 0006).
-- Diisi klien karena hanya perangkat yang tahu zona waktunya; NULL = klien lama
-- dan agregasi memakai tanggal UTC sebagai perkiraan.
alter table app_events add column local_day date;
create index idx_app_events_local_day on app_events (local_day);

-- schedules: sakelar aktif/nonaktif per jadwal (migrasi 0008).
-- FALSE = jadwal disimpan tetapi tidak ditegakkan (sakelar di tab Jadwal).
-- Kolom, bukan menghapus baris: orang tua mematikan jadwal saat libur tanpa
-- harus mengetik ulang hari dan jamnya. Trigger 0003 yang sudah terpasang ikut
-- menaikkan policy_meta.version dan mencatat perubahan di audit_log.
alter table schedules add column enabled boolean not null default true;

-- devices: akun auth perangkat (migrasi 0011).
-- Diisi `pair-redeem` dari `auth.admin.createUser`. Tanpa kolom ini, akun auth
-- perangkat tidak bisa ditelusuri dari anaknya — dan saat orang tua menghapus
-- data anak (FR-15 AC2), akun itu tertinggal; token perangkat yang sudah bocor
-- tetap bisa di-refresh selamanya.
alter table devices add column auth_user_id uuid references auth.users (id) on delete set null;
```

### 3.2 Tabel baru

```sql
create table device_tokens (
  device_id uuid references devices(id),
  token_hash text,
  created_at timestamptz default now(),
  revoked_at timestamptz,
  primary key (device_id, token_hash)
);

create table audit_log (
  id uuid primary key default gen_random_uuid(),
  actor_id uuid references auth.users,
  family_id uuid references families,
  action text,
  target text,
  detail jsonb,
  at timestamptz default now()
);

-- Batas pemakaian total semua aplikasi (migrasi 0007). Satu baris per anak.
-- Tabel sendiri, bukan kolom `children`, supaya perubahan batas naik
-- policy_meta.version + tercatat di audit_log seperti aturan lain.
create table daily_limits (
  child_id uuid primary key references children (id) on delete cascade,
  daily_limit_min int check (daily_limit_min is null or daily_limit_min between 1 and 1440),
  updated_at timestamptz not null default now()
);

-- Riwayat persetujuan Kebijakan Privasi orang tua (migrasi 0010).
-- Satu baris per (akun, versi) — riwayat lama TIDAK ditimpa karena justru itu
-- buktinya (UU PDP: dasar pemrosesan). `unique (user_id, policy_version)`
-- membuat pengulangan setelah jaringan putus idempoten.
create table privacy_consents (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users (id) on delete cascade,
  consented_email text,
  policy_version text not null
    check (policy_version ~ '^[0-9]+(\.[0-9]+)*$' and char_length(policy_version) <= 20),
  consented_at timestamptz not null default now(),
  unique (user_id, policy_version)
);
create index idx_privacy_consents_user on privacy_consents (user_id, consented_at desc);
```

---

## 4. Row Level Security (RLS)

### 4.1 Fungsi bantu
```sql
create or replace function is_family_owner(family_id uuid)
returns boolean language sql stable as $$
  select exists (
    select 1 from families f
    where f.id = family_id and f.owner_id = auth.uid()
  );
$$;

create or replace function child_family(child uuid)
returns uuid language sql stable as $$
  select family_id from children where id = child;
$$;
```

### 4.2 Contoh policy (pola umum)

**Contoh: `children`**
```sql
alter table children enable row level security;

create policy child_owner_select on children
  for select using (is_family_owner(family_id));

create policy child_owner_write on children
  for all using (is_family_owner(family_id))
  with check (is_family_owner(family_id));
```

**Contoh: `app_rules`** (berlaku untuk semua tabel aturan)
```sql
alter table app_rules enable row level security;

create policy app_rules_owner on app_rules
  for all using (is_family_owner(child_family(child_id)))
  with check (is_family_owner(child_family(child_id)));
```

**Contoh: `device` membaca aturan anaknya** (via klaim `device_id`)
```sql
-- diterapkan pada app_rules, category_rules, web_rules, schedules, dll.
create policy app_rules_device_read on app_rules
  for select using (
    exists (
      select 1 from devices d
      where d.id = current_setting('request.jwt.claims', true)::json->>'device_id'
        and d.child_id = app_rules.child_id
    )
  );
```

**Contoh: `app_events` insert hanya device sendiri**
```sql
alter table app_events enable row level security;

create policy app_events_device_insert on app_events
  for insert with check (
    device_id = (current_setting('request.jwt.claims', true)::json->>'device_id')::uuid
  );

create policy app_events_owner_read on app_events
  for select using (
    exists (
      select 1 from devices d
      join children c on c.id = d.child_id
      where d.id = app_events.device_id and is_family_owner(c.family_id)
    )
  );
```

### 4.3 Matriks RLS

| Tabel | Orang tua | Device (klaim) | Service role |
|---|---|---|---|
| families | select/update sendiri | — | all |
| children | all (keluarga) | select anaknya | all |
| devices | all (keluarga) | update barisnya | all |
| app_rules / category_rules / web_rules / web_category_policy / schedules / daily_limits / policy_meta | all (keluarga) | select anaknya | all |
| access_requests | select/update (keluarga) | insert (anaknya), select miliknya | all |
| time_grants | all (keluarga) | select (anaknya) | all |
| app_events / web_events | select (keluarga) | insert barisnya, select miliknya | all |
| usage_daily | select (keluarga) | — | write (cron + `events-batch`) |
| alerts | select/update (keluarga) | — | write (job) |
| device_tokens | — | — | all (Edge) |
| privacy_consents | select (barisnya sendiri) | — | all (Edge) |
| audit_log | select (keluarga) | — | write |

---

## 5. Trigger

### 5.1 Naikkan versi aturan
```sql
create or replace function bump_policy_version()
returns trigger language plpgsql as $$
declare cid uuid;
begin
  cid := coalesce(new.child_id, old.child_id);
  -- Anak sudah tidak ada (baris ikut terhapus lewat cascade)? Tidak ada versi
  -- aturan yang perlu dinaikkan, dan `policy_meta` punya FK ke `children` —
  -- menulis ke sana justru menggagalkan seluruh penghapusan anak (migrasi 0011).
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

create trigger trg_app_rules_ver after insert or update or delete on app_rules
  for each row execute function bump_policy_version();
-- ulangi untuk category_rules, web_rules, web_category_policy, schedules
```

### 5.2 Audit perubahan aturan
```sql
create or replace function log_policy_change()
returns trigger language plpgsql as $$
begin
  -- Sama seperti 5.1: baris yang anaknya sudah tidak ada dilewati. `to_jsonb(old)`
  -- memuat nama paket, nama jadwal, dan `child_id` — menulisnya saat penghapusan
  -- berarti data anak tetap tersimpan setelah orang tua meminta hapus permanen.
  if not exists (select 1 from children where id = coalesce(new.child_id, old.child_id)) then
    return coalesce(new, old);
  end if;
  insert into audit_log (actor_id, family_id, action, target, detail)
  values (auth.uid(), child_family(coalesce(new.child_id, old.child_id)),
          tg_op, tg_table_name, to_jsonb(coalesce(new, old)));
  return coalesce(new, old);
end;
$$;
-- pasang trigger setelah trg_*_ver
```

### 5.3 Batas harian: dua tingkat yang berbeda

| Aturan | Tabel | Dibandingkan dengan | Ditegakkan di |
|---|---|---|---|
| Batas **per aplikasi/kategori** | `app_rules.daily_limit_min` / `category_rules.daily_limit_min` | pemakaian aplikasi (kategori) itu | `PolicyEngine` langkah 8–9 |
| Batas **total semua aplikasi** | `daily_limits.daily_limit_min` | jumlah pemakaian **seluruh** aplikasi hari itu | `PolicyEngine` langkah 7 |

Keduanya `NULL` = belum ditetapkan; **jangan** diperlakukan sebagai `0` (akan
mengunci semua aplikasi sepanjang hari) dan jangan diganti angka bawaan di klien
(Larangan L8). Batas total berlaku juga untuk aplikasi berstatus `allowed` —
karena itu ia diperiksa **sebelum** aturan per-aplikasi. Perubahan `daily_limits`
menaikkan `policy_meta.version` dan tercatat di `audit_log` lewat
`trg_daily_limits_ver` / `trg_daily_limits_audit` (migrasi `0007`).

### 5.4 Persetujuan privasi: append-only, ditulis hanya oleh server

`privacy_consents` (migrasi `0010`) sengaja **tidak** punya policy INSERT,
UPDATE, atau DELETE. Satu-satunya penulis adalah Edge Function
`privacy-consent` lewat service role, dan identitas pemberi diambil dari sesi
terverifikasi — bukan dari body permintaan. Bila klien bisa menulis langsung
lewat PostgREST, kolom `consented_email` dan `consented_at` bisa diisi apa saja
dan catatan persetujuan berhenti menjadi bukti.

Policy SELECT-nya pun dibatasi ke baris sendiri **dan** hanya untuk sesi
pengguna (`current_device_id() is null`), supaya token perangkat anak — yang
juga punya `auth.uid()` sendiri — tidak pernah bisa membaca tabel ini.

Setiap insert dicatat ke `audit_log` oleh `trg_privacy_consents_audit`
(`log_privacy_consent()`), sehingga akuntabilitasnya tidak bergantung pada jalur
penulisan mana pun — termasuk skrip perbaikan manual.

`unique (user_id, policy_version)` membuat pengulangan permintaan (retry setelah
jaringan putus) idempoten; `consented_at` yang lama **tidak ditimpa** karena
waktu persetujuan pertama itulah yang berlaku.

### 5.5 Hapus permanen data anak: satu transaksi, satu fungsi

`delete_child_data(p_child uuid, p_actor uuid)` (migrasi `0011`) menghapus
seluruh data satu anak dalam **satu transaksi** dan mengembalikan jumlah baris
terhapus per tabel (`jsonb`). Dipanggil Edge Function `child-data` (API.md §6b).

- **Satu fungsi, bukan sederet `DELETE` dari Edge Function:** penghapusan yang
  terputus di tengah meninggalkan data anak setengah terhapus sementara orang tua
  mengira sudah selesai.
- **`p_actor` dikirim eksplisit**, bukan `auth.uid()`: Edge Function memakai
  service role tanpa JWT pengguna. Karena itu EXECUTE dicabut dari
  `public`/`anon`/`authenticated` dan hanya diberikan ke `service_role` — kalau
  tidak, siapa pun bisa menghapus data anak orang lain dengan mengarang `p_actor`.
- **Yang ikut terhapus lewat cascade dari `children`:** devices, pairing_codes,
  app_rules, category_rules, web_rules, web_category_policy, schedules,
  policy_meta, daily_limits, access_requests, time_grants, usage_daily, alerts,
  app_events, web_events, device_tokens.
- **Baris `audit_log` milik anak** (`detail->>'child_id'`) ikut dihapus — isinya
  salinan baris aturan (nama paket, nama jadwal) yang tidak boleh tertinggal.
  Indeks `idx_audit_log_child_detail` mempercepat pencarian itu.
- **Satu baris `audit_log` sengaja DIBUAT** untuk penghapusan itu sendiri (aktor,
  waktu, jumlah baris, `child_id` saja) sebagai bukti bahwa permintaan telah
  dijalankan (`SECURITY-PRIVACY.md` §2). UUID saja tidak mengidentifikasi anak.
- Mengembalikan `null` bila anak tidak ada → Edge Function menjawab `404`, bukan
  `200` yang mengarang keberhasilan.
- **Akun auth perangkat** (`devices.auth_user_id`) dihapus terpisah lewat Admin
  API oleh Edge Function, setelah data terhapus. Bila gagal, jumlahnya dilaporkan
  apa adanya ke orang tua.

Karena `delete from children` memicu cascade ke semua tabel aturan, trigger
`bump_policy_version` dan `log_policy_change` **wajib** melewati baris yang
anaknya sudah tidak ada (§5.1, §5.2). Tanpa itu penghapusan anak gagal dengan
`violates foreign key constraint "policy_meta_child_id_fkey"` — hak hapus di UU
PDP tidak bisa dijalankan sama sekali, bahkan oleh operator.

---

## 6. Job Terjadwal (pg_cron)

| Job | Jadwal | Aksi |
|---|---|---|
| `aggregate_usage_daily` | Tiap 15 menit | Ringkas `app_events` → `usage_daily` untuk 3 hari terakhir (jaring pengaman; jalur utama adalah panggilan dari `events-batch`) |
| `repair_usage_daily` | Harian 03:00 WIB | Ringkas ulang 7 hari terakhir untuk event yang telat sinkron (perangkat offline) |
| `prune_events` | Harian 03:30 WIB | Hapus event (`app_events` + `web_events`) > 30 hari. Masa retensi 7–30 hari, diatur lewat `app.event_retention_days` (di luar rentang atau nilai rusak dijepit ke bawaan 30 — job pembersih yang gagal berjalan berarti data anak tersimpan selamanya) |
| `flag_offline_devices` | Tiap 15 menit | Set `protection_ok=false` + buat `alerts` bila `last_seen` > 45 menit |
| `expire_access_requests` | Tiap 30 menit | Tutup pending > TTL |
| `purge_expired_grants` | Tiap jam | Hapus `time_grants` kedaluwarsa |
| `purge_old_alerts` | Harian 03:45 WIB | Hapus `alerts` > 90 hari |

**Retensi vs hitung ulang (`aggregate_usage_range`):** `usage_daily` diringkas
dari `app_events` yang di-dedup saat masuk, jadi satu-satunya sebab hasil hitung
ulang lebih kecil adalah event mentahnya sudah dipangkas. Karena itu agregasi
memakai `greatest(usage_daily.total_ms, excluded.total_ms)` — hitung ulang
**tidak pernah menurunkan** angka yang sudah tercatat. Konsekuensinya angka yang
terlanjur terlalu tinggi karena bug tidak bisa diperbaiki lewat hitung ulang;
itu disengaja (menampilkan angka yang mungkin tinggi lebih baik daripada
menurunkan angka yang sudah benar setiap job pembersih berjalan).

### `devices.last_seen` dan heartbeat

`last_seen` **hanya** berarti "kapan perangkat terakhir mengirim laporan", bukan
"kapan anak terakhir memakai HP". Tidak ada pemantauan layar di aplikasi ini
(`ADR-008`); karena itu aplikasi orang tua menampilkannya sebagai **"Terakhir
melapor"**, dan baris itu tidak muncul bila belum pernah ada laporan.

Pengisinya `POST /heartbeat`:

| Kolom | Diisi dari | Catatan |
|---|---|---|
| `last_seen`, `heartbeat_at` | waktu server saat laporan diterima | Bukan jam perangkat — jam anak bisa diubah |
| `battery_pct` | `battery_pct` body | `null` bila perangkat tidak melaporkannya; **jangan** kirim `0` sebagai pengganti |
| `protection_ok` | `protection_ok` body | `false` bila field tidak dikirim — jangan mengklaim terlindungi tanpa bukti. Perangkat mengirim `true` hanya bila aturan sudah diterapkan **dan** izin Akses penggunaan + notifikasi masih ada |
| `policy_version_applied` | `applied_policy_version` body | Versi aturan yang **benar-benar tersimpan** di `policy_snapshot`, bukan yang diminta |
| `agent_version` | `agent_version` body | |

Frekuensi laporan 15 menit (`HeartbeatWorker`) + 10 menit selama launcher tampil.
Ambang offline 45 menit memberi margin tiga kali lipat; tanpa heartbeat, cron
`flag_offline_devices` menandai perangkat yang **hidup** sebagai offline dan orang
tua menerima peringatan palsu.

### `access_requests.target_type`

| Nilai | Arti | `target` berisi |
|---|---|---|
| `app` | Aplikasi tertentu | nama paket (`com.game.x`) |
| `domain` | Situs tertentu | domain (`contoh.com`) |
| `time` | Tambahan waktu bermain | `waktu-bermain` |

`time` ditambahkan di migrasi `0005_target_type_time.sql`. Sebelumnya permintaan
tambahan waktu dikirim sebagai `app`, sehingga saat disetujui server menulis baris
`app_rules` berisi `waktu-bermain` — entri yang tidak pernah cocok dengan paket
mana pun. Hanya `app` yang boleh menjadi `app_rules`.

---

## 7. Indeks Penting
```sql
create index on app_events (device_id, ts desc);
create index on web_events (device_id, ts desc);
create index on usage_daily (child_id, day);
create index on access_requests (child_id, status, created_at desc);
create index on alerts (child_id, seen, created_at desc);
create index on devices (child_id);
-- Pencarian baris audit milik satu anak saat penghapusan (migrasi 0011).
create index on audit_log ((detail ->> 'child_id'));
```

---

## 8. Partitioning Event
- `app_events` & `web_events` dipartisi per bulan (`range (ts)`).
- Buat partisi baru otomatis (job bulanan) atau via `pg_partman` bila tersedia.
- Retensi diterapkan dengan `drop partition` (cepat, hemat).

---

## 9. Backup & Pemulihan
- Ekspor mingguan via GitHub Actions (`pg_dump` subset) ke artefak privat.
- Uji pemulihan minimal sebulan sekali di proyek staging.
- Dokumen prosedur: `supabase/backup/README.md`.
