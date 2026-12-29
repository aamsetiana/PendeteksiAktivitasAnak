# API.md — Kontrak API (Edge Functions & PostgREST)

> Rujukan desain: `RANCANGAN.md` §5.3. Semua endpoint memakai HTTPS + JWT.
> **Dua jenis aktor:** orang tua (token user Supabase) dan perangkat anak (token perangkat terbatas, klaim `device_id`).

---

## 0. Konvensi Umum

| Aspek | Aturan |
|---|---|
| Base URL | `https://<project>.supabase.co/functions/v1` |
| Auth | `Authorization: Bearer <jwt>` |
| Content-Type | `application/json` |
| Waktu | ISO-8601 UTC (`2026-12-01T10:30:00Z`) |
| Error format | `{"error": {"code": "...", "message": "..."}}` |
| Rate limit | Per aktor; balas `429` dengan `Retry-After` |
| Idempotensi | Endpoint tulis menerima `Idempotency-Key` opsional |

### Konfigurasi base URL di aplikasi

Klien Android mengambil base URL dari `BuildConfig.API_BASE_URL` (`core-data`):

```bash
# default: https://example.invalid/ (sengaja tidak valid agar tidak ada
# panggilan tak sengaja ke server nyata)
./gradlew :app-parent:assembleDebug -PapiBaseUrl=https://<project>.supabase.co/functions/v1/
```

Supabase Auth memakai base URL sendiri, `BuildConfig.AUTH_BASE_URL`. Bila tidak
diisi, nilainya **diturunkan** dari `apiBaseUrl` dengan mengambil asal (skema +
host + port) lalu menambahkan `/auth/v1/`:

| `apiBaseUrl` | `authBaseUrl` turunan |
|---|---|
| `https://<project>.supabase.co/functions/v1/` | `https://<project>.supabase.co/auth/v1/` |
| `http://10.0.2.2:8099/` (server uji) | `http://10.0.2.2:8099/auth/v1/` |

Isi eksplisit bila perlu: `-PauthBaseUrl=…`.

Anon key diisi lewat `-PsupabaseAnonKey=…` (kunci **publik**, dilindungi RLS).
Bila kosong, login tidak dikirim ke server dan aplikasi menyatakan belum
dikonfigurasi — bukan gagal dengan galat jaringan yang membingungkan.

Aturan keamanan jaringan (`network_security_config`), berlaku untuk **kedua**
aplikasi:

| Build | HTTP polos | HTTPS |
|---|---|---|
| release | **dilarang** | wajib |
| debug | hanya ke `10.0.2.2`, `localhost`, `127.0.0.1` (emulator/uji lokal) | wajib |

**Kode error standar:**

| HTTP | code | Arti |
|---|---|---|
| 400 | `bad_request` | Payload tidak valid |
| 401 | `unauthenticated` | Token hilang/kedaluwarsa |
| 403 | `forbidden` | Token valid tapi tidak berhak |
| 404 | `not_found` | Resource tidak ada |
| 409 | `conflict` | Duplikat / state bentrok |
| 422 | `unprocessable` | Validasi bisnis gagal |
| 429 | `rate_limited` | Terlalu banyak permintaan |
| 500 | `internal` | Kesalahan server |

---

## 1. Pairing

### GET `/children` (orang tua)
Daftar profil anak milik akun ini. Kosong bila belum ada.

**Response 200**
```json
{
  "children": [
    {
      "id": "uuid",
      "name": "Aisyah",
      "birth_year": 2016,
      "age_profile": "sd_awal",
      "created_at": "2026-01-05T02:00:00Z",
      "device_count": 1,
      "last_seen_at": "2026-01-05T09:00:00Z",
      "protection_ok": true
    }
  ]
}
```

**catatan status perangkat:** `device_count` = jumlah HP anak yang sudah pairing ke
profil ini; `last_seen_at` = waktu terakhir perangkat tercatat aktif.
Keduanya **bukan** hiasan: kartu status di Beranda hanya boleh menyebut
"Anak Anda terlindungi" bila `device_count > 0`. Profil anak yang ada tanpa
perangkat berarti tidak ada aturan yang ditegakkan di mana pun (Larangan L8).

`protection_ok` = klaim **perangkat** (dari `POST /heartbeat`) bahwa aturan orang
tua sudah diterapkan **dan** izin Akses penggunaan + notifikasi masih ada.
`true` hanya bila **semua** perangkat anak itu melapor `true` — satu HP yang bocor
sudah cukup membuat perlindungan tidak utuh. `null` = belum ada perangkat yang
pernah melapor (bukan `false`): "belum tahu" dan "tidak terlindungi" berbeda.
Catatan: cron `flag_offline_devices` (`0004_cron_jobs.sql`) juga menyetel
`protection_ok = false` saat perangkat berhenti melapor > 45 menit, jadi klien
harus memeriksa `last_seen_at` lebih dulu sebelum menyimpulkan izin dicabut.

`last_seen_at` diperbarui oleh `POST /heartbeat` dari HP anak (tiap 15 menit lewat
`HeartbeatWorker`, dan tiap 10 menit saat launcher terbuka). Aplikasi
menampilkannya sebagai **"Terakhir melapor"**, bukan "terakhir terlihat": tidak ada
pemantauan layar di aplikasi ini (`ADR-008`), jadi yang diketahui hanyalah kapan
perangkat terakhir mengirim laporan. Bila belum pernah ada laporan, baris itu
tidak ditampilkan sama sekali — lebih baik diam daripada menampilkan waktu
karangan.

### POST `/children` (orang tua)
Membuat profil anak. Keluarga dibuat otomatis saat anak pertama ditambahkan.

**Request**
```json
{ "name": "Aisyah", "birth_year": 2016 }
```
**Response 201**
```json
{ "id": "uuid", "name": "Aisyah", "birth_year": 2016, "age_profile": "sd_awal" }
```
**catatan:** `age_profile` diturunkan dari tahun lahir (≤ 9 → `sd_awal`, 10–12 → `sd_akhir`);
di luar rentang wajar → `null` (dianggap belum diisi, aturan paling ketat).
Hanya sesi orang tua; sesi perangkat ditolak `401`.

### POST `/pair/create` (orang tua)
Membuat kode pairing untuk satu anak.

**Request**
```json
{ "child_id": "uuid" }
```
**Response 200**
```json
{ "code": "483920", "qr_payload": "penjagaanak://pair?c=483920", "expires_at": "2026-12-01T10:10:00Z" }
```
**catatan:** kode 6 digit, berlaku ±10 menit, sekali pakai.

### POST `/pair/redeem` (perangkat anak)
Menukar kode menjadi token perangkat.

**Request**
```json
{ "code": "483920", "device": { "model": "Redmi Note 12", "agent_version": "1.0.0", "android": 34 } }
```
**Response 200**
```json
{
  "device_id": "uuid",
  "device_token": "<jwt terbatas>",
  "refresh_token": "<refresh token Supabase>",
  "expires_in": 3600,
  "child_id": "uuid",
  "policy_version": 1
}
```
**catatan:** token device hanya bisa baca aturan anaknya, kirim event miliknya, buat permintaan izin.

**catatan masa berlaku token:** `device_token` adalah *access token* Supabase yang
berumur ±1 jam (`expires_in`). Perangkat **wajib** memakai `refresh_token` untuk
memperbaruinya (endpoint yang sama dengan orang tua:
`POST /auth/v1/token?grant_type=refresh_token`). Tanpa itu, setelah satu jam
`GET /policy` dijawab `401` dan aturan orang tua berhenti sampai ke HP anak tanpa
galat yang terlihat — perangkat tampak terlindungi padahal aturannya membeku.

Karena itu aplikasi anak menyimpan `refresh_token` + waktu kedaluwarsa, dan:

- memperbarui token **sebelum** kedaluwarsa (60 detik lebih awal);
- bila server menolak refresh (`4xx`), sesi perangkat dihapus dan HP menampilkan
  "minta orang tua menghubungkan ulang" — **bukan** memakai aturan tersimpan;
- bila hanya tidak ada internet, sesi **tidak** dihapus dan aturan terakhir tetap
  dipakai;
- `401` pada `GET /policy` diperlakukan sama seperti refresh ditolak: sesi
  dihapus, karena hubungannya sudah tidak berlaku di server.

Server versi lama yang belum mengirim `refresh_token` tetap bisa dipakai: klien
memakai token apa adanya sampai kedaluwarsa, lalu meminta pairing ulang.

---

## 2. Policy

### GET `/policy?since=<version>[&child_id=<uuid>]`
Mengambil snapshot aturan. **Dua jenis pemanggil** dilayani endpoint yang sama:

| Pemanggil | Query | Yang dibaca |
|---|---|---|
| Perangkat anak | `?since=<versi>` | anak dari klaim token; `child_id` diabaikan |
| Orang tua | `?child_id=<uuid>&since=0` | anak yang diminta, setelah dicek kepemilikannya |

- `since = 0` **selalu** mengembalikan isi lengkap (dipakai tab Aplikasi orang tua).
- `since >= versi` → `304` tanpa body (perangkat tidak perlu data ulang).
- Sesi orang tua tanpa `child_id` → `400`; anak milik akun lain → `403`.
- Sesi perangkat **tidak** boleh memilih anak lain lewat `child_id`.

**Response 200** (bila ada versi baru)
```json
{
  "policy_version": 42,
  "age_profile": "sd_akhir",
  "generated_at": "2026-12-01T09:00:00Z",
  "daily_limit_min": 120,
  "app_rules": [
    { "package_name": "com.game.x", "category": "games", "status": "limited", "daily_limit_min": 60 }
  ],
  "category_rules": [ { "category": "social", "status": "blocked", "daily_limit_min": null } ],
  "web_rules": [ { "domain": "youtube.com", "status": "allow" } ],
  "web_category_policy": [ { "category": "adult", "action": "block" } ],
  "schedules": [
    { "id": "uuid", "name": "Jam Belajar", "days": [1,2,3,4,5], "start_time": "18:00", "end_time": "20:00",
      "mode": "allow_only", "allowed_packages": ["com.duolingo"], "enabled": true }
  ],
  "emergency_allowlist": ["com.android.dialer", "com.android.mms", "<parent_app_package>"],
  "time_grants": [ { "target": "com.game.x", "expires_at": "2026-12-01T10:30:00Z" } ]
}
```
**Response 304 Not Modified** bila `since == current version` (atau `200` dengan `policy_version` saja — pilih satu dan konsisten).

- `daily_limit_min` = batas pemakaian **total semua aplikasi** per hari, ditetapkan
  orang tua lewat `PUT /policy/daily-limit`. `null` = belum ditetapkan; klien
  **tidak boleh** menggantinya dengan angka bawaan (Larangan L8). Nilai ini
  dibandingkan dengan jumlah pemakaian seluruh aplikasi hari itu oleh
  `PolicyEngine` (langkah 7), sehingga berlaku juga untuk aplikasi `allowed`.
- `schedules[].enabled` = sakelar aktif/nonaktif di tab Jadwal. `false` berarti
  jadwal **disimpan tetapi tidak ditegakkan**; `PolicyEngine` mengabaikannya dan
  tidak ada aplikasi yang dikunci karenanya. Klien lama yang tidak mengenal field
  ini membacanya `true` (jadwal tetap ditegakkan) — lebih baik mengunci daripada
  membebaskan anak dari jadwal yang tidak pernah dimatikan orang tua.

### PUT `/policy/app-rules` (orang tua)
Mengubah aturan satu atau beberapa aplikasi. Dipakai tab **Aplikasi** di app orang tua.

```json
// Request — hanya aplikasi yang berubah (bukan seluruh daftar)
[
  { "package_name": "com.instagram.android", "status": "allowed" },
  { "package_name": "com.google.android.youtube", "status": "limited", "daily_limit_min": 60 }
]
```
**Response 200** `{ "policy_version": 43 }`

Aturan:
- `status` ∈ `allowed` | `blocked` | `pending` | `limited`. `pending` = "belum diatur".
- Mengirim sebagian mencegah perubahan saling menimpa bila dua orang tua membuka layar bersamaan.
- **`daily_limit_min` adalah keadaan lengkap aturan satu paket**, bukan tambalan:
  - wajib untuk `status = "limited"` — bilangan bulat 1..1440 (24 jam). `limited` tanpa angka, atau angka di luar rentang, ditolak `400 bad_request`;
  - **dilarang** untuk `status` lain (`allowed`/`blocked`/`pending`) — membawanya ditolak `400 bad_request`. Alasannya: `allowed` langsung menghasilkan ALLOW di `PolicyEngine` sehingga batasnya tidak akan pernah ditegakkan, dan `blocked` sudah tertutup tanpa perlu angka;
  - karena itu field yang **tidak dikirim** = tanpa batas (`null` di DB). Menghapus batas dilakukan dengan mengirim `status = "allowed"` tanpa `daily_limit_min` — bukan dengan mengirim `null` (klien memakai `explicitNulls = false`, jadi `null` tidak pernah sampai ke kabel).
- Klien tidak boleh memakai jalur ini untuk "mengubah status tanpa menyentuh batas": setiap permintaan menetapkan keadaan lengkap paket itu (`app_rules.daily_limit_min` ditulis apa adanya).
- Menaikkan `policy_version` anak sehingga perangkat menarik aturan baru (API.md §2).
- Hanya pemilik keluarga; `403` bila bukan.

### PUT `/policy/daily-limit?child_id=<uuid>` (orang tua)
Mengatur **batas pemakaian total semua aplikasi** per hari. Dipakai kartu
"Batas waktu harian" di tab **Jadwal** app orang tua.

```json
// Request
{ "daily_limit_min": 120 }   // 1..1440 menit
{ "daily_limit_min": null }  // hapus batas total
```
**Response 200** `{ "policy_version": 43 }`

Aturan:
- `daily_limit_min` wajib ada di body. `null` = hapus batas (baris dihapus dari
  `daily_limits`); bilangan bulat 1..1440 = tetapkan. Di luar itu ditolak
  `400 bad_request`.
- Field yang **tidak dikirim** juga berarti hapus batas — klien memakai
  `explicitNulls = false`, jadi `null` tidak pernah sampai ke kabel; server
  memperlakukan body tanpa `daily_limit_min` sebagai penghapusan.
- Hanya pemilik keluarga; `403` bila bukan. `child_id` wajib (`400` bila tidak ada).
- Menaikkan `policy_version` anak sehingga perangkat menarik aturan baru.
- Batas ini dibandingkan dengan **jumlah seluruh aplikasi** hari itu, bukan per
  aplikasi. Batas per aplikasi diatur lewat `PUT /policy/app-rules`
  (`daily_limit_min` pada status `limited`).
- Tambahan waktu (`target = "waktu-bermain"`) melonggarkan batas ini sampai
  kedaluwarsa, tetapi tidak membuka aplikasi berstatus `blocked`.

### POST `/schedules?child_id=<uuid>` (orang tua)
### PUT `/schedules/{id}` (orang tua)
### DELETE `/schedules/{id}` (orang tua)

Membuat, mengganti, dan menghapus jadwal jam belajar/tidur anak (FR-08). Dipakai
dialog jadwal di tab **Jadwal** app orang tua. Ketiganya ditangani satu Edge
Function `schedules`.

```json
// POST — buat jadwal baru
{
  "name": "Jam Belajar",
  "days": [1, 2, 3, 4, 5],
  "start_time": "18:00",
  "end_time": "20:00",
  "mode": "allow_only",
  "allowed_packages": ["com.duolingo"]
}

// PUT — ganti seluruh isi jadwal
{ "name": "Jam Belajar", "days": [1,2,3,4,5], "start_time": "19:00", "end_time": "20:30",
  "mode": "lock_all", "enabled": false }

// DELETE — tanpa body
```
**Response 200** (POST, PUT, DELETE)
```json
{ "id": "uuid", "policy_version": 43 }
```

Aturan:
- `name` 1..60 karakter (setelah dipangkas spasi).
- `days` himpunan bagian tak kosong dari `1..7` (Senin = 1). Duplikat dibuang dan
  diurutkan server; `[]` ditolak `400`. `days` adalah himpunan hari, bukan daftar
  — `[1,1,2]` sama dengan `[1,2]`.
- `start_time` dan `end_time` berformat `HH:MM` (detik opsional, `HH:MM:SS`).
  Rentang lintas tengah malam (mis. `21:00`–`06:00`) sah dan ditafsirkan
  `PolicyEngine` sebagai malam hari mulainya + pagi setelahnya.
- `mode` ∈ `lock_all` (kunci semua aplikasi) | `allow_only` (hanya
  `allowed_packages`).
- **`allowed_packages` dilarang untuk `lock_all`** — `400 bad_request`.
  `PolicyEngine` tidak membacanya pada mode itu, jadi menyimpannya berarti
  menjanjikan aturan yang tidak pernah ditegakkan (Larangan L8). **Wajib minimal
  satu paket untuk `allow_only`** — `allow_only` tanpa paket berarti mengunci
  semua aplikasi dengan nama yang menjanjikan sebaliknya.
- `enabled` (opsional, boolean, bawaan `true`) = sakelar aktif/nonaktif. Pada
  **PUT**, field yang tidak dikirim berarti **nilai yang tersimpan** — klien yang
  belum mengenal sakelar ini tidak menyalakan jadwal yang sengaja dimatikan
  orang tua.
- **PUT adalah keadaan lengkap**, bukan tambalan: seluruh isi jadwal dikirim.
  Bila PUT hanya menambal field yang dikirim, dua orang tua yang membuka layar
  bersamaan bisa menghasilkan jadwal yang tidak pernah dipilih siapa pun (nama
  baru dengan jam lama, atau sebaliknya).
- Maksimal 20 jadwal per anak (`400` bila lewat) — penjaga salah pakai, bukan
  aturan keamanan.
- Kepemilikan diperiksa lewat baris jadwal itu sendiri (`children → families →
  owner_id`); `PUT`/`DELETE` tidak menerima `child_id` dari klien. Bukan milik
  akun ini → `403`; id tidak ada → `404`.
- Versi kebijakan dibaca setelah menulis: trigger `trg_schedules_ver` sudah
  menaikkan `policy_meta.version` dan `trg_schedules_audit` mencatat perubahan di
  `audit_log`, jadi respons mengembalikan versi yang sudah naik itu.
- Hanya sesi orang tua; perangkat anak tidak boleh melonggarkan jadwalnya
  sendiri (`401`).

### POST `/policy/ack` (perangkat anak)
```json
{ "device_id": "uuid", "policy_version_applied": 42 }
```
**Response 200** `{ "ok": true }`

---

## 3. Event & Heartbeat (perangkat anak)

### POST `/events/batch`
```json
{
  "device_id": "uuid",
  "policy_version": 42,
  "events": [
    { "event_id": "uuid", "ts": "2026-12-01T09:00:00Z", "type": "app", "package_name": "com.game.x", "action": "session", "duration_ms": 120000 },
    { "event_id": "uuid", "ts": "2026-12-01T09:05:00Z", "type": "web", "domain": "contoh.com", "action": "block" }
  ]
}
```
**Response 200**
```json
{ "accepted": 2, "duplicates": 0, "policy_version": 42 }
```
**aturan:**
- dedup via `event_id` (`on conflict do nothing`). Jika `policy_version` respons > milik agent → tarik `/policy`.
- Identitas perangkat diambil dari **token**, bukan dari `device_id` di body.
- Nama paket memakai field `package_name` (bukan `package`) — sama dengan kolom
  `app_events.package_name` yang dibaca `events-batch`.
- Untuk `type = "app"`, `action` berisi `"session"`: satu baris mewakili **satu
  sesi** dengan durasinya, dan `job_aggregate_usage_daily` menjumlahkan
  `duration_ms` per paket. Nilai `"open"`/`"close"` akan membuat pembaca laporan
  mengira itu hitungan pembukaan aplikasi.
- `duration_ms` wajib untuk `type = "app"`; bila tidak ada, server menyimpan `0`.
- `local_day` (opsional, `YYYY-MM-DD`) = **tanggal lokal perangkat** saat
  pemakaian terjadi. Dikirim karena hanya perangkat yang tahu zona waktunya:
  tanpa ini server mengelompokkan `usage_daily` memakai tanggal **UTC**, sehingga
  pemakaian 00:00–07:00 WIB tampil sebagai hari kemarin di Beranda orang tua.
  Nilai yang tidak valid atau tidak dikirim disimpan `NULL` dan agregasi memakai
  tanggal UTC sebagai perkiraan — batch tidak ditolak karena satu field rusak.
  Event `type = "web"` tidak memakai field ini.
- Setelah event `app` tersimpan, server langsung menjalankan
  `aggregate_usage_range` untuk anak pemilik token pada rentang hari di batch
  itu (dibatasi 7 hari terakhir), sehingga `GET /reports/daily` untuk **hari
  berjalan** sudah berisi dalam hitungan detik. Bila agregasi gagal, event tetap
  diterima dan cron `aggregate_usage_daily` (tiap 15 menit) menghitungnya ulang.

### POST `/heartbeat`
```json
{ "device_id": "uuid", "battery_pct": 82, "protection_ok": true, "agent_version": "1.0.0", "applied_policy_version": 42 }
```
**Response 200** `{ "policy_version": 42 }`

**aturan:**
- Identitas perangkat diambil dari **token**, bukan dari `device_id` di body.
- `battery_pct` boleh `null` bila sistem tidak melaporkannya. Jangan kirim `0`
  sebagai pengganti — angka itu akan tampil di HP orang tua sebagai data nyata.
- `applied_policy_version` = versi aturan yang **benar-benar tersimpan** di
  perangkat (`policy_snapshot`), bukan yang diminta. `0` = belum pernah menerima
  aturan dari server.
- `protection_ok` hanya `true` bila perangkat terhubung **dan** aturan orang tua
  sudah diterapkan **dan** izin yang dibutuhkan masih ada: Akses penggunaan
  (`AppOpsManager` `OPSTR_GET_USAGE_STATS`) dan notifikasi (layanan latar depan
  adalah janji transparansi, RANCANGAN §1.4 no. 3). Tanpa Akses penggunaan durasi
  pemakaian tidak bisa dibaca sehingga batas waktu tidak pernah tercapai. Semua
  syarat diperiksa di perangkat; "tidak bisa ditanya" dilaporkan `false`.
- Perangkat mengirim laporan tiap 15 menit lewat `HeartbeatWorker`, ditambah tiap
  10 menit selama launcher terbuka. Cron server menandai perangkat offline bila
  `last_seen` lebih dari 45 menit (`DATABASE.md`), jadi jeda ini memberi margin
  tiga kali lipat.
- Bila `policy_version` balasan lebih baru dari yang dipakai, perangkat langsung
  menarik `/policy`.

---

## 4. Access Requests

### POST `/access-requests` (perangkat anak)
```json
{ "child_id": "uuid", "target_type": "app", "target": "com.game.x", "reason": "mau main 15 menit" }
```

`target_type` ∈ `app` | `domain` | `time`:
- `app` — aplikasi tertentu (`target` = nama paket)
- `domain` — situs tertentu (`target` = domain)
- `time` — tambahan waktu bermain (`target` = `waktu-bermain`). **Jangan** kirim
  sebagai `app`: server akan menganggapnya nama paket dan menulis baris
  `app_rules` palsu saat disetujui.
**Response 200** `{ "request_id": "uuid", "status": "pending" }`

- `child_id` di body **diabaikan**; server memakai klaim perangkat. Satu perangkat
  tidak boleh mengajukan permintaan untuk anak lain.
- Target yang masih `pending` tidak dibuatkan baris baru (mencegah antrean ganda
  saat anak menekan tombol berkali-kali); id yang sudah ada dikembalikan.

### GET `/access-requests?status=pending` (orang tua)
**Response 200**
```json
{ "items": [ { "id": "uuid", "child_id": "uuid", "target_type": "app", "target": "com.game.x", "reason": "...", "created_at": "..." } ] }
```

### POST `/access-requests/{id}/decision` (orang tua)
```json
{ "decision": "approve", "grant_minutes": 30 }
```
- `decision`: `approve` | `reject`
- `grant_minutes`: 1–240, atau `null`. Nilai di luar rentang → `400`.
- Hanya permintaan `pending` yang bisa diputuskan; yang sudah diputuskan → `409`
  (mencegah dua orang tua saling menimpa keputusan).
- Menyetujui permintaan **aplikasi** membuka aplikasinya di `app_rules` dan membuat
  `time_grants`. Menyetujui permintaan **domain** hanya membuat `time_grants` —
  domain tidak ditulis ke `app_rules` (tabel itu berisi nama paket).
**Response 200** `{ "status": "approved", "grant_expires_at": "...", "policy_version": 43 }`

---

## 5. Laporan

### GET `/reports/daily?child_id=<uuid>&from=2026-11-01&to=2026-11-30`
**Response 200**
```json
{
  "days": [
    { "day": "2026-11-30", "total_ms": 7200000,
      "by_package": [ { "package_name": "com.game.x", "total_ms": 3600000 } ] }
  ]
}
```

---

## 6. Pesan Push (FCM)

### Ke HP anak (data message, high priority)
```json
{"type":"policy_changed","version":42}
{"type":"grant","target":"com.game.x","expires_at":"2026-12-01T10:30:00Z"}
{"type":"lock_now"}
{"type":"otp","purpose":"disable_protection","code":"123456"}
```

### Ke HP orang tua
```json
{"type":"access_request","request_id":"...","child_id":"...","target":"com.game.x"}
{"type":"alert","alert_type":"vpn_revoked","child_id":"..."}
{"type":"device_offline","child_id":"...","last_seen":"..."}
```

**Aturan push:** selalu `data` (bukan `notification`) untuk aksi; agent menangani di `FirebaseMessagingService`. Validasi `type` dan tolak yang tidak dikenal.

---

## 6a. Privasi & Persetujuan

### POST `/privacy-consent` (orang tua)
Mencatat persetujuan Kebijakan Privasi orang tua/wali (FR-01 AC2, `RANCANGAN.md` §10.1). Dipakai layar masuk tepat setelah sesi terbentuk.

```json
// Request
{ "policy_version": "1" }
```
**Response 200**
```json
{
  "policy_version": "1",
  "consented_at": "2026-12-29T10:00:00Z",
  "current_policy_version": "1"
}
```

Aturan:
- `policy_version` wajib; bentuknya `1`, `1.1`, `2.0.1` (hanya angka dan titik, maks 20 karakter). Selain itu `400 bad_request`.
- **Versi berasal dari klien, bukan dari server.** Yang dicatat adalah versi teks yang benar-benar ditampilkan aplikasi saat orang tua mencentang. Server tidak menaikkannya ke versi terbaru — mencatat "versi 2" untuk orang yang membaca teks versi 1 adalah catatan palsu.
- **Identitas pemberi diambil dari sesi**, bukan dari body: `user_id = claims.sub`, email dari akun Supabase Auth. Kolom `consented_email` disimpan terpisah karena email akun bisa berubah — catatan harus tetap menyebut siapa yang menyetujui waktu itu.
- **Idempoten:** `unique (user_id, policy_version)` + `ignoreDuplicates`. Mengulang setelah jaringan putus tidak menghasilkan baris kembar dan **tidak mengubah** `consented_at` pertama.
- Waktu dicatat server (`now()`), bukan jam perangkat — jam HP orang tua bisa diubah.
- Sesi perangkat ditolak `401 unauthorized`.

### GET `/privacy-consent` (orang tua)
Riwayat persetujuan akun ini, terbaru dulu. Dipakai layar **Privasi & persetujuan** di tab Lainnya.

**Response 200**
```json
{
  "current_policy_version": "1",
  "consents": [
    { "policy_version": "1", "consented_at": "2026-12-29T10:00:00Z" }
  ]
}
```

- `consents: []` berarti **belum pernah tercatat** — bukan "sudah setuju". Klien wajib menampilkannya apa adanya (Larangan L8).
- `current_policy_version` = versi yang dikenal server saat ini; `null` bila server versi lama belum mengirimnya.
- Klien membandingkan riwayat dengan `PrivacyPolicy.VERSION` (versi teks di layarnya), bukan dengan `current_policy_version`: orang tua hanya bisa diminta menyetujui teks yang benar-benar ia baca.
- Bila versi aplikasi belum ada di riwayat, layar menawarkan tombol "Setujui versi ini" yang memanggil `POST /privacy-consent`.

---

## 6b. Hak Subjek Data Anak (Ekspor & Hapus)

Dua hak yang dijamin UU PDP No. 27/2022 (FR-15, `RANCANGAN.md` §10.1). Keduanya
dilayani satu Edge Function `child-data` karena berbagi pemeriksaan kepemilikan
yang sama — dua function terpisah menggandakan bagian yang paling mahal bila salah.

**Keduanya butuh sesi orang tua.** Sesi perangkat ditolak `401`: HP anak tidak
boleh mengekspor atau menghapus datanya sendiri.

### GET `/child-data?child_id=<uuid>` (orang tua)
Ekspor seluruh data satu anak sebagai satu berkas JSON. Dipakai tombol
**Ekspor data** di layar "Data anak" (tab Lainnya).

**Response 200** — struktur berkas:
```json
{
  "exported_at": "2026-12-29T10:00:00Z",
  "format_version": 1,
  "child": { "id": "…", "name": "Aisyah", "birth_year": 2018, "age_profile": "sd_awal", "created_at": "…" },
  "devices": [
    { "id": "…", "model": "Redmi 9A", "agent_version": "0.1.0", "mode": "standard",
      "last_seen": "…", "protection_ok": true, "policy_version_applied": 42, "created_at": "…" }
  ],
  "rules": {
    "apps": [ { "package_name": "com.game.x", "app_label": "Game X", "category": "game", "status": "blocked", "daily_limit_min": 30 } ],
    "categories": [ { "category": "game", "status": "limited", "daily_limit_min": 60 } ],
    "web_domains": [ { "domain": "contoh.id", "status": "block" } ],
    "web_categories": [ { "category": "adult", "action": "block" } ],
    "schedules": [ { "id": "…", "name": "Jam belajar", "days": [1,2,3,4,5],
                     "start_time": "18:00", "end_time": "20:00", "mode": "lock_all",
                     "allowed_packages": [], "enabled": true } ],
    "daily_limit_min": 120
  },
  "access_requests": [ … ],
  "time_grants": [ … ],
  "usage_daily": [ { "day": "2026-12-28", "package_name": "com.game.x", "total_ms": 3600000 } ],
  "alerts": [ { "type": "vpn_revoked", "detail": { }, "created_at": "…", "seen": false } ],
  "app_events": [ { "package_name": "com.game.x", "event": "session", "duration_ms": 120000, "local_day": "2026-12-28", "ts": "…" } ],
  "web_events": [ { "domain": "contoh.id", "action": "block", "ts": "…" } ],
  "events_truncated": false,
  "events_total": { "app": 812, "web": 34 }
}
```

Aturan:
- **Kepemilikan diperiksa eksplisit** (anak → keluarga → `owner_id = claims.sub`).
  Bukan milik akun ini → `403 forbidden`; `child_id` tidak ada → juga `403`, bukan
  `404` — membedakannya memberi tahu penyerang anak mana yang ada.
- `child_id` wajib; tanpa itu `400 bad_request`.
- **`devices.fcm_token` tidak pernah ikut diekspor.** Itu kredensial push perangkat,
  bukan data tentang anak; berkas ekspor yang dibagikan ke mana saja tidak boleh
  menjadi kunci untuk mengirim notifikasi ke HP anak.
- `events_total` berisi jumlah **sebenarnya** di server; `events_truncated: true`
  berarti berkas memuat `MAX_EVENTS = 2000` baris terbaru per jenis. Yang dipotong
  **dinyatakan**, bukan disembunyikan (Larangan L8).
- Event mentah hanya mencakup rentang retensi (7–30 hari, `DATABASE.md` §6); yang
  lebih lama memang sudah dipangkas. Agregat `usage_daily` disimpan lebih lama.
- `daily_limit_min: null` berarti orang tua belum menetapkan batas total — **bukan**
  nol.
- Gagal membaca salah satu bagian → `500 internal`, bukan berkas yang tampak
  lengkap padahal isinya bolong.
- Bentuk JSON di atas adalah kontrak berkas, bukan DTO di klien: `core-data`
  menyimpan `ResponseBody` mentah agar field yang belum dikenal aplikasi versi ini
  tidak terbuang saat berkas ditulis.

### DELETE `/child-data?child_id=<uuid>` (orang tua)
Hapus permanen seluruh data satu anak (FR-15 AC2). Tidak bisa dibatalkan.

**Response 200**
```json
{
  "deleted": { "children": 1, "app_rules": 3, "schedules": 2, "devices": 1, "app_events": 812 },
  "device_accounts_deleted": 1,
  "device_accounts_failed": 0
}
```

Aturan:
- Penghapusan dijalankan **satu transaksi** lewat RPC `delete_child_data(p_child, p_actor)`
  (`DATABASE.md` §5.5): anak, perangkat, aturan, jadwal, event, pemakaian harian,
  permintaan izin, dan alert ikut terhapus — atau tidak sama sekali. Baris
  `families` (wadah akun orang tua) tetap ada; yang dihapus adalah anak beserta
  seluruh datanya.
- `p_actor` dikirim eksplisit karena Edge Function memakai service role tanpa JWT
  pengguna; aktor tetap harus tercatat di audit.
- **Satu baris `audit_log` dibuat** untuk penghapusan ini sendiri (aktor, waktu,
  jumlah baris, `child_id` saja) sebagai bukti; baris audit lama milik anak dihapus.
- Anak tidak ada / sudah dihapus lebih dulu → `404 not_found` (RPC mengembalikan
  `null`), bukan `200` karangan.
- **Akun auth perangkat** (`devices.auth_user_id`) ikut dihapus lewat Admin API
  setelah data terhapus. `device_accounts_failed > 0` berarti ada token perangkat
  yang masih bisa di-refresh — klien wajib menyebut angka itu apa adanya
  (Larangan L8), bukan mengklaim penghapusan tuntas.
- Urutan sengaja: data dulu, akun auth terakhir. Bila penghapusan data gagal, HP
  anak masih punya kredensial yang berfungsi dan orang tua cukup mengulang.
- Sesi perangkat ditolak `401`; bukan milik akun ini ditolak `403`.

---

## 7. Otorisasi per Endpoint

| Endpoint | Orang tua | Perangkat anak | Service role |
|---|---|---|---|
| `/children` (GET/POST) | ✔ | — | ✔ |
| `/pair/create` | ✔ | — | ✔ |
| `/pair/redeem` | — | ✔ (kode) | ✔ |
| `/policy` | ✔ (baca anak sendiri) | ✔ (anak sendiri) | ✔ |
| `/policy/app-rules` (PUT) | ✔ | — | ✔ |
| `/policy/daily-limit` (PUT) | ✔ | — | ✔ |
| `/schedules` (POST) | ✔ | — | ✔ |
| `/schedules/{id}` (PUT/DELETE) | ✔ | — | ✔ |
| `/policy/ack` | — | ✔ | ✔ |
| `/events/batch` | — | ✔ (device_id sendiri) | ✔ |
| `/heartbeat` | — | ✔ | ✔ |
| `/access-requests` (POST) | — | ✔ | ✔ |
| `/access-requests` (GET) | ✔ | — | ✔ |
| `/access-requests/{id}/decision` | ✔ | — | ✔ |
| `/reports/daily` | ✔ | — | ✔ |
| `/privacy-consent` (GET/POST) | ✔ (riwayat sendiri) | — | ✔ |
| `/child-data` (GET) | ✔ (anak sendiri) | — | ✔ |
| `/child-data` (DELETE) | ✔ (anak sendiri) | — | ✔ |

---

## 8. Versi & Kompatibilitas
- Header opsional `X-Api-Version: 1`. Default `1`.
- Perubahan **breaking** → naikkan versi, jaga versi lama 1 rilis.
- Klien lama: endpoint mengembalikan `426 Upgrade Required` bila terlalu usang? → **Tidak.** Selama mungkin, tetap kompatibel (kid devices jarang update). Catat di `CHANGELOG.md`.
